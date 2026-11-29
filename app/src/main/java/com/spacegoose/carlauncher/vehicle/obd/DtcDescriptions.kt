package com.spacegoose.carlauncher.vehicle.obd

/**
 * A trouble code in words. [title] is null for codes not in the table (most manufacturer codes), in which case
 * [system] still says which part of the car it's about. [urgent] codes can damage the engine if ignored.
 */
data class DtcInfo(val title: String?, val system: String, val urgent: Boolean = false) {
    /** The best single line to show. */
    val summary: String get() = title ?: system
}

/**
 * Descriptions of the common generic (SAE J2012) codes. Manufacturer codes (P1xxx, B1xxx, ...) mean different
 * things on each make, so those only get the system they belong to.
 */
object DtcDescriptions {
    const val URGENT_ADVICE = "Get this checked soon. Driving on it can damage the engine or catalytic converter."

    fun describe(code: String): DtcInfo {
        val c = code.uppercase()
        val title = TABLE[c] ?: generated(c)
        return DtcInfo(title, system(c), urgent = c in URGENT || c.isMisfire())
    }

    /** Which part of the car a code is about, from its letter and first digits. */
    fun system(code: String): String {
        if (code.length != 5) return "Unknown code"
        val letter = code[0]
        val group = code[1]
        if (group == '1' || (group == '2' && letter != 'P') || (group == '3' && letter == 'P' && code[2] < '4')) {
            return when (letter) {
                'P' -> "Manufacturer-specific engine or transmission code"
                'B' -> "Manufacturer-specific body code"
                'C' -> "Manufacturer-specific chassis code"
                else -> "Manufacturer-specific network code"
            }
        }
        return when (letter) {
            'B' -> "Body: airbags, seats, lights, climate or locks"
            'C' -> "Chassis: brakes, ABS, traction control, steering or suspension"
            'U' -> "Network: control modules not talking to each other"
            else -> when (code[2]) {
                '0', '1', '2' -> "Fuel and air metering"
                '3' -> "Ignition or misfire"
                '4' -> "Emission controls"
                '5' -> "Speed, idle control or engine inputs"
                '6' -> "Engine computer or its outputs"
                '7', '8', '9' -> "Transmission"
                'A' -> "Hybrid or electric drive"
                else -> "Engine or transmission"
            }
        }
    }

    /** The last three characters as a number, for codes that are all digits ("P0302" → 302). */
    private fun String.number(): Int? = if (length == 5 && startsWith("P0")) substring(2).toIntOrNull() else null

    private fun String.isMisfire() = number()?.let { it in 300..312 } == true

    /** Codes that follow a pattern: misfires, injectors, ignition coils and oxygen sensors. */
    private fun generated(code: String): String? {
        val n = code.number() ?: return null
        return when (n) {
            300 -> "Random or multiple cylinder misfire detected"
            in 301..312 -> "Cylinder ${n - 300} misfire detected"
            in 201..212 -> "Injector circuit, cylinder ${n - 200}"
            in 351..358 -> "Ignition coil ${'A' + (n - 351)} circuit (usually cylinder ${n - 350})"
            else -> oxygenSensor(n)
        }
    }

    private fun oxygenSensor(n: Int): String? {
        val (base, where) = O2_SENSORS.firstOrNull { n >= it.first && n < it.first + 6 } ?: return null
        val what = when (n - base) {
            0 -> "circuit"
            1 -> "circuit low voltage"
            2 -> "circuit high voltage"
            3 -> "slow response"
            4 -> "no activity detected"
            else -> "heater circuit"
        }
        return "Oxygen sensor $what ($where)"
    }

    private val O2_SENSORS = listOf(
        130 to "bank 1, sensor 1",
        136 to "bank 1, sensor 2",
        142 to "bank 1, sensor 3",
        150 to "bank 2, sensor 1",
        156 to "bank 2, sensor 2",
    )

    private val URGENT = setOf("P0217", "P0219", "P0524", "P0218")

    private val TABLE = mapOf(
        // Variable valve timing
        "P0010" to "Intake camshaft actuator circuit (bank 1)",
        "P0011" to "Intake camshaft timing over-advanced (bank 1)",
        "P0012" to "Intake camshaft timing over-retarded (bank 1)",
        "P0013" to "Exhaust camshaft actuator circuit (bank 1)",
        "P0014" to "Exhaust camshaft timing over-advanced (bank 1)",
        "P0015" to "Exhaust camshaft timing over-retarded (bank 1)",
        "P0016" to "Crankshaft and camshaft position don't agree (bank 1, sensor A)",
        "P0017" to "Crankshaft and camshaft position don't agree (bank 1, sensor B)",
        "P0018" to "Crankshaft and camshaft position don't agree (bank 2, sensor A)",
        "P0019" to "Crankshaft and camshaft position don't agree (bank 2, sensor B)",
        "P0020" to "Intake camshaft actuator circuit (bank 2)",
        "P0021" to "Intake camshaft timing over-advanced (bank 2)",
        "P0022" to "Intake camshaft timing over-retarded (bank 2)",
        "P0030" to "Oxygen sensor heater control circuit (bank 1, sensor 1)",
        "P0036" to "Oxygen sensor heater control circuit (bank 1, sensor 2)",
        "P0068" to "Manifold pressure or airflow doesn't match throttle position",
        "P0087" to "Fuel rail pressure too low",
        "P0088" to "Fuel rail pressure too high",
        "P0089" to "Fuel pressure regulator performance",
        "P0093" to "Large fuel system leak detected",
        // Air and fuel metering
        "P0100" to "Mass airflow (MAF) sensor circuit",
        "P0101" to "Mass airflow (MAF) sensor range or performance",
        "P0102" to "Mass airflow (MAF) sensor circuit low",
        "P0103" to "Mass airflow (MAF) sensor circuit high",
        "P0105" to "Manifold pressure (MAP) sensor circuit",
        "P0106" to "Manifold pressure (MAP) sensor range or performance",
        "P0107" to "Manifold pressure (MAP) sensor circuit low",
        "P0108" to "Manifold pressure (MAP) sensor circuit high",
        "P0110" to "Intake air temperature sensor circuit",
        "P0111" to "Intake air temperature sensor range or performance",
        "P0112" to "Intake air temperature sensor circuit low",
        "P0113" to "Intake air temperature sensor circuit high",
        "P0115" to "Coolant temperature sensor circuit",
        "P0116" to "Coolant temperature sensor range or performance",
        "P0117" to "Coolant temperature sensor circuit low",
        "P0118" to "Coolant temperature sensor circuit high",
        "P0119" to "Coolant temperature sensor intermittent",
        "P0120" to "Throttle position sensor A circuit",
        "P0121" to "Throttle position sensor A range or performance",
        "P0122" to "Throttle position sensor A circuit low",
        "P0123" to "Throttle position sensor A circuit high",
        "P0125" to "Engine takes too long to warm up for closed-loop fuel control",
        "P0128" to "Coolant below thermostat temperature (thermostat may be stuck open)",
        "P0171" to "System too lean (bank 1)",
        "P0172" to "System too rich (bank 1)",
        "P0174" to "System too lean (bank 2)",
        "P0175" to "System too rich (bank 2)",
        "P0191" to "Fuel rail pressure sensor range or performance",
        "P0217" to "Engine overheating",
        "P0218" to "Transmission fluid overheating",
        "P0219" to "Engine overspeed",
        "P0220" to "Throttle position sensor B circuit",
        "P0221" to "Throttle position sensor B range or performance",
        "P0222" to "Throttle position sensor B circuit low",
        "P0223" to "Throttle position sensor B circuit high",
        "P0230" to "Fuel pump primary circuit",
        "P0234" to "Turbo or supercharger overboost",
        "P0299" to "Turbo or supercharger underboost",
        // Ignition
        "P0325" to "Knock sensor 1 circuit (bank 1)",
        "P0326" to "Knock sensor 1 range or performance (bank 1)",
        "P0327" to "Knock sensor 1 circuit low (bank 1)",
        "P0328" to "Knock sensor 1 circuit high (bank 1)",
        "P0330" to "Knock sensor 2 circuit (bank 2)",
        "P0332" to "Knock sensor 2 circuit low (bank 2)",
        "P0335" to "Crankshaft position sensor A circuit",
        "P0336" to "Crankshaft position sensor A range or performance",
        "P0340" to "Camshaft position sensor A circuit (bank 1)",
        "P0341" to "Camshaft position sensor A range or performance (bank 1)",
        "P0345" to "Camshaft position sensor A circuit (bank 2)",
        "P0380" to "Glow plug circuit A",
        // Emission controls
        "P0400" to "Exhaust gas recirculation (EGR) flow",
        "P0401" to "Exhaust gas recirculation (EGR) flow too low",
        "P0402" to "Exhaust gas recirculation (EGR) flow too high",
        "P0403" to "Exhaust gas recirculation (EGR) control circuit",
        "P0404" to "Exhaust gas recirculation (EGR) range or performance",
        "P0410" to "Secondary air injection system",
        "P0411" to "Secondary air injection incorrect flow",
        "P0420" to "Catalytic converter efficiency below threshold (bank 1)",
        "P0421" to "Warm-up catalytic converter efficiency below threshold (bank 1)",
        "P0430" to "Catalytic converter efficiency below threshold (bank 2)",
        "P0440" to "Evaporative emission (EVAP) system",
        "P0441" to "Evaporative emission (EVAP) incorrect purge flow",
        "P0442" to "Evaporative emission (EVAP) small leak",
        "P0443" to "Evaporative emission (EVAP) purge valve circuit",
        "P0446" to "Evaporative emission (EVAP) vent control circuit",
        "P0449" to "Evaporative emission (EVAP) vent valve circuit",
        "P0451" to "Evaporative emission (EVAP) pressure sensor range or performance",
        "P0452" to "Evaporative emission (EVAP) pressure sensor low",
        "P0453" to "Evaporative emission (EVAP) pressure sensor high",
        "P0455" to "Evaporative emission (EVAP) large leak (check the fuel cap)",
        "P0456" to "Evaporative emission (EVAP) very small leak",
        "P0457" to "Evaporative emission (EVAP) leak: fuel cap loose or off",
        "P0460" to "Fuel level sensor circuit",
        "P0461" to "Fuel level sensor range or performance",
        "P0462" to "Fuel level sensor circuit low",
        "P0463" to "Fuel level sensor circuit high",
        "P0480" to "Cooling fan 1 control circuit",
        "P0496" to "Evaporative emission (EVAP) high purge flow",
        // Speed, idle and inputs
        "P0500" to "Vehicle speed sensor",
        "P0505" to "Idle air control system",
        "P0506" to "Idle speed lower than expected",
        "P0507" to "Idle speed higher than expected",
        "P0520" to "Oil pressure sensor or switch circuit",
        "P0521" to "Oil pressure sensor or switch range or performance",
        "P0522" to "Oil pressure sensor or switch circuit low",
        "P0523" to "Oil pressure sensor or switch circuit high",
        "P0524" to "Engine oil pressure too low",
        "P0530" to "A/C refrigerant pressure sensor circuit",
        "P0562" to "System voltage low",
        "P0563" to "System voltage high",
        "P0571" to "Brake switch circuit",
        // Engine computer
        "P0600" to "Serial communication link",
        "P0601" to "Engine computer memory checksum error",
        "P0602" to "Engine computer programming error",
        "P0603" to "Engine computer keep-alive memory error",
        "P0604" to "Engine computer RAM error",
        "P0606" to "Engine computer processor fault",
        "P0607" to "Engine computer performance",
        "P0620" to "Alternator control circuit",
        "P0627" to "Fuel pump control circuit open",
        "P0641" to "Sensor reference voltage A circuit open",
        // Transmission
        "P0700" to "Transmission control system fault (the transmission computer has more codes)",
        "P0705" to "Transmission range sensor circuit (PRNDL)",
        "P0715" to "Transmission input speed sensor circuit",
        "P0720" to "Transmission output speed sensor circuit",
        "P0730" to "Incorrect gear ratio",
        "P0740" to "Torque converter clutch circuit",
        "P0741" to "Torque converter clutch performance or stuck off",
        "P0750" to "Shift solenoid A",
        "P0755" to "Shift solenoid B",
        "P0760" to "Shift solenoid C",
        "P0765" to "Shift solenoid D",
        "P0841" to "Transmission fluid pressure sensor range or performance",
        "P0A80" to "Replace hybrid battery pack",
        // P2xxx
        "P2096" to "Fuel trim after the catalytic converter too lean (bank 1)",
        "P2097" to "Fuel trim after the catalytic converter too rich (bank 1)",
        "P2135" to "Throttle position sensors A and B don't agree",
        "P2187" to "System too lean at idle (bank 1)",
        "P2188" to "System too rich at idle (bank 1)",
        "P2195" to "Oxygen sensor stuck lean (bank 1, sensor 1)",
        "P2196" to "Oxygen sensor stuck rich (bank 1, sensor 1)",
        "P2270" to "Oxygen sensor stuck lean (bank 1, sensor 2)",
        "P2271" to "Oxygen sensor stuck rich (bank 1, sensor 2)",
        "P2A00" to "Air-fuel ratio sensor range or performance (bank 1, sensor 1)",
        // Network
        "U0001" to "High speed CAN communication bus",
        "U0073" to "Control module communication bus A off",
        "U0100" to "Lost communication with the engine computer",
        "U0101" to "Lost communication with the transmission computer",
        "U0121" to "Lost communication with the ABS module",
        "U0140" to "Lost communication with the body control module",
        "U0151" to "Lost communication with the airbag module",
        "U0155" to "Lost communication with the instrument cluster",
    )
}
