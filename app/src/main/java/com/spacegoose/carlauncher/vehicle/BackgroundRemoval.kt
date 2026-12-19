package com.spacegoose.carlauncher.vehicle

/**
 * The fallback cut-out for the car photo when Google's on-device model isn't available (no Play services, or no
 * signal to download it): flood-fills the background in from the photo's edges, taking any pixel close in colour
 * to the edge it grew from. Works well for a car shot against a plain wall, sky or studio backdrop; busy
 * backgrounds need the model. Pure (ARGB ints in, ARGB ints out) so it can be unit tested.
 */
object BackgroundRemoval {
    /** How different (0 to 441, RGB distance) a pixel may be from its neighbour and still count as background. */
    const val DEFAULT_TOLERANCE = 28

    /**
     * Returns a copy of [pixels] (ARGB, [width] x [height]) with the background made transparent, or null when
     * the fill took nearly everything or nearly nothing (the photo isn't one this can cut out).
     */
    fun cutOut(pixels: IntArray, width: Int, height: Int, tolerance: Int = DEFAULT_TOLERANCE): IntArray? {
        require(pixels.size == width * height)
        if (width < 3 || height < 3) return null
        val background = BooleanArray(pixels.size)
        val queue = IntArray(pixels.size)
        var head = 0
        var tail = 0
        fun seed(i: Int) {
            if (!background[i]) {
                background[i] = true
                queue[tail++] = i
            }
        }
        for (x in 0 until width) {
            seed(x)
            seed((height - 1) * width + x)
        }
        for (y in 0 until height) {
            seed(y * width)
            seed(y * width + width - 1)
        }
        val limit = tolerance * tolerance
        while (head < tail) {
            val i = queue[head++]
            val x = i % width
            val y = i / width
            val c = pixels[i]
            if (x > 0) visit(i - 1, c, pixels, background, limit)?.let { queue[tail++] = it }
            if (x < width - 1) visit(i + 1, c, pixels, background, limit)?.let { queue[tail++] = it }
            if (y > 0) visit(i - width, c, pixels, background, limit)?.let { queue[tail++] = it }
            if (y < height - 1) visit(i + width, c, pixels, background, limit)?.let { queue[tail++] = it }
        }
        val share = tail.toDouble() / pixels.size
        if (share < 0.08 || share > 0.92) return null
        return IntArray(pixels.size) { i -> if (background[i]) 0 else pixels[i] }
    }

    private fun visit(j: Int, from: Int, pixels: IntArray, background: BooleanArray, limit: Int): Int? {
        if (background[j]) return null
        if (distanceSquared(from, pixels[j]) > limit) return null
        background[j] = true
        return j
    }

    internal fun distanceSquared(a: Int, b: Int): Int {
        val dr = ((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)
        val dg = ((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)
        val db = (a and 0xFF) - (b and 0xFF)
        return dr * dr + dg * dg + db * db
    }
}
