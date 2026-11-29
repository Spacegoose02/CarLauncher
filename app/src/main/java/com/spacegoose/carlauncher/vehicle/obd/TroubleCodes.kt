package com.spacegoose.carlauncher.vehicle.obd

/** Where a trouble code came from: mode 03 (stored, lights the check engine light), 07 (pending) or 0A (permanent). */
enum class DtcKind(val label: String, val mode: String, val answer: String) {
    STORED("Stored", "03", "43"),
    PENDING("Pending", "07", "47"),
    PERMANENT("Permanent", "0A", "4A"),
}

/** One diagnostic trouble code, such as "P0420", and which lists the car reported it in. */
data class TroubleCode(val code: String, val kinds: Set<DtcKind>) {
    val info: DtcInfo get() = DtcDescriptions.describe(code)
}

/** What happened the last time the codes were cleared. */
enum class ClearResult(val message: String) {
    CLEARED("Codes cleared. The check engine light should go off."),
    REFUSED("The car refused to clear the codes. Turn the engine off, leave the ignition on, and try again."),
    NO_ANSWER("The car didn't answer. Check the adapter and try again."),
}

/** Mode 01 PID 01: the check engine light and how many codes the car says it has stored. */
data class MonitorStatus(val milOn: Boolean, val storedCount: Int)

/** Everything the trouble codes screen shows. [scannedAt] is 0 before the first scan. */
data class TroubleCodeReport(
    val codes: List<TroubleCode> = emptyList(),
    val monitor: MonitorStatus? = null,
    val scannedAt: Long = 0L,
    val scanning: Boolean = false,
    val clearing: Boolean = false,
    val lastClear: ClearResult? = null,
) {
    /** The check engine light is on (as far as the car has told us). */
    val checkEngine: Boolean get() = monitor?.milOn == true

    /** Something worth flagging on the dashboard: the light is on, or there are codes of any kind. */
    val needsAttention: Boolean get() = checkEngine || codes.isNotEmpty()
}

/**
 * Pure parsing of ELM327 answers to the trouble code requests (modes 03, 07, 0A), mode 04 (clear) and
 * PID 0101 (monitor status). Unit tested without an adapter.
 */
object TroubleCodeProtocol {
    const val MONITOR_STATUS = "0101"
    const val CLEAR = "04"
    const val DESCRIBE_PROTOCOL = "ATDPN"

    /** Decodes the two bytes of one code; 00 00 is padding, not a code. */
    fun decode(a: Int, b: Int): String? {
        if (a == 0 && b == 0) return null
        val letter = "PCBU"[(a shr 6) and 3]
        return buildString {
            append(letter)
            append((a shr 4) and 3)
            append(HEX[a and 0xF])
            append(HEX[(b shr 4) and 0xF])
            append(HEX[b and 0xF])
        }
    }

    /**
     * True for the CAN protocols (6 to C), from the answer to ATDPN ("A6" while auto, or "6"). Null when the
     * answer can't be read.
     */
    fun isCanProtocol(response: String): Boolean? {
        val line = response.uppercase().split('\r', '\n').map { it.trim().removeSuffix(">").trim() }
            .firstOrNull { it.isNotEmpty() && it != "OK" } ?: return null
        val digit = line.removePrefix("A").singleOrNull() ?: return null
        return when (digit) {
            in '1'..'5' -> false
            in '6'..'9', in 'A'..'C' -> true
            else -> null
        }
    }

    /**
     * The codes in the answer to [kind]'s request. Handles one or several control modules answering, CAN
     * multi-frame answers ("0: 43 05 ..." / "1: ..."), and older protocols with three codes per line.
     * [can] is from ATDPN; when unknown, the shape of each answer decides. Empty for NO DATA or no codes.
     */
    fun parseCodes(response: String, kind: DtcKind, can: Boolean? = null): List<String> {
        val codes = LinkedHashSet<String>()
        for (message in messages(response, kind.answer)) {
            val bytes = message.bytes
            // CAN answers start with a count byte, so they have an odd number of bytes (1 + 2 per code); the older
            // protocols always send whole pairs, three codes to a line.
            val isCan = can ?: (message.multiFrame || bytes.size % 2 == 1)
            if (isCan) {
                if (bytes.isEmpty()) continue
                val count = bytes[0]
                for (i in 0 until count) {
                    val at = 1 + i * 2
                    if (at + 1 >= bytes.size) break
                    decode(bytes[at], bytes[at + 1])?.let(codes::add)
                }
            } else {
                for (at in 0 until bytes.size - 1 step 2) decode(bytes[at], bytes[at + 1])?.let(codes::add)
            }
        }
        return codes.toList()
    }

    /** The check engine light and stored code count, from the answer to 0101. */
    fun parseMonitorStatus(response: String): MonitorStatus? {
        // Each engine-related control module can answer; the light is on if any of them turned it on.
        val firsts = messages(response, "4101").mapNotNull { it.bytes.firstOrNull() }
        if (firsts.isEmpty()) return null
        return MonitorStatus(milOn = firsts.any { it and 0x80 != 0 }, storedCount = firsts.sumOf { it and 0x7F })
    }

    /** What the answer to mode 04 means. */
    fun parseClear(response: String): ClearResult {
        val hex = response.uppercase().filter { it.isLetterOrDigit() }
        return when {
            "7F04" in hex -> ClearResult.REFUSED // a negative answer, usually "conditions not correct" (engine running)
            "44" in hex -> ClearResult.CLEARED
            else -> ClearResult.NO_ANSWER
        }
    }

    /** Merges one scan's lists into codes that know every list they appeared in, stored first. */
    fun merge(found: Map<DtcKind, List<String>>): List<TroubleCode> {
        val kinds = LinkedHashMap<String, MutableSet<DtcKind>>()
        for (kind in DtcKind.entries) found[kind].orEmpty().forEach { kinds.getOrPut(it) { mutableSetOf() } += kind }
        return kinds.map { (code, k) -> TroubleCode(code, k) }
            .sortedWith(compareBy({ it.kinds.minOf { k -> k.ordinal } }, { it.code }))
    }

    private class Message(val bytes: List<Int>, val multiFrame: Boolean)

    /**
     * Splits an answer into one message per control module: lines starting with [prefix] (a single frame or a
     * CAN first frame "0:") plus any "1:", "2:" ... consecutive frames. The returned bytes follow the prefix.
     */
    private fun messages(response: String, prefix: String): List<Message> {
        val out = mutableListOf<Message>()
        var current: StringBuilder? = null
        var multi = false
        fun flush() {
            current?.let { hex ->
                val bytes = (0 until hex.length / 2).mapNotNull { hex.substring(it * 2, it * 2 + 2).toIntOrNull(16) }
                out += Message(bytes, multi)
            }
            current = null
            multi = false
        }
        for (raw in response.uppercase().replace("SEARCHING...", "").split('\r', '\n')) {
            val frame = FRAME.matchEntire(raw.trim())
            val body = (frame?.groupValues?.get(2) ?: raw).filter { it.isLetterOrDigit() }
            if (body.isEmpty() || body.any { it !in HEX }) continue
            val index = frame?.groupValues?.get(1)?.toInt(16)
            when {
                index != null && index > 0 -> current?.append(body)
                body.startsWith(prefix) -> {
                    flush()
                    current = StringBuilder(body.substring(prefix.length))
                    multi = index != null
                }
                // The byte count line before a multi-frame answer ("00A"), or something else: skip it.
            }
        }
        flush()
        return out
    }

    private const val HEX = "0123456789ABCDEF"
    private val FRAME = Regex("""([0-9A-F])\s*:\s*(.*)""")
}
