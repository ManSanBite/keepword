package org.learningkeyboard.learning.swipe

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/** Where a letter's key is, in the same units as the finger's path (pixels). */
data class Point(val x: Float, val y: Float)

/** A word the swipe might mean. [score] is a natural logarithm: higher is more likely. */
data class SwipeMatch(val word: String, val score: Float)

/** How much each part of the match counts. Tuned on computer-drawn swipes (SwipeDecoderTest). */
data class SwipeTuning(
    val shapeSpread: Float = 0.1f,     // how different the shape may be (the path scaled to size 1)
    val placeSpread: Float = 0.4f,     // how far from the letters the path may run, in key widths
    val endSpread: Float = 0.45f,      // how far the start and end may be from the first and last letter
    val frequencyWeight: Float = 0.55f, // how much common words are preferred
)

/**
 * Finds the word a swipe across the keys most likely means. It compares the finger's path with the
 * path through each word's letters, both where it runs and what shape it has, and prefers common
 * words. The method is SHARK2 (Kristensson and Zhai), as in AnySoftKeyboard's and FlorisBoard's
 * statistical swipe typing; this is our own, smaller version.
 *
 * @param words each word with the natural logarithm of its frequency
 */
class SwipeDecoder(words: Iterable<Pair<String, Float>>, private val tuning: SwipeTuning = SwipeTuning()) {
    private class Word(val text: String, val letters: String, val logFrequency: Float)

    /** Words by their first and last letter, so only those that fit where the finger started and ended are compared. */
    private val groups = HashMap<Int, ArrayList<Word>>()

    init {
        val seen = HashSet<String>()
        for ((text, logFrequency) in words) {
            val letters = letters(text)
            if (letters.length < 2 || !seen.add(text)) continue
            groups.getOrPut(group(letters.first(), letters.last())) { ArrayList() }.add(Word(text, letters, logFrequency))
        }
    }

    val isEmpty get() = groups.isEmpty()

    /**
     * The most likely words for the path [xs], [ys] (its first [size] points), best first.
     * [keys] gives the middle of each letter key; [keyWidth] is the width of one.
     */
    fun decode(xs: FloatArray, ys: FloatArray, size: Int, keys: Map<Char, Point>, keyWidth: Float, count: Int = 6): List<SwipeMatch> {
        if (size < 2 || keys.isEmpty() || keyWidth <= 0f) return emptyList()
        var length = 0f
        for (i in 1 until size) length += hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
        if (length < keyWidth * 0.4f) return emptyList() // a tap, not a swipe
        val path = resample(xs, ys, size, length)
        val shape = normalize(path, keyWidth)

        val firsts = nearest(keys, xs[0], ys[0], keyWidth)
        val lasts = nearest(keys, xs[size - 1], ys[size - 1], keyWidth)
        val best = ArrayList<SwipeMatch>(count + 1) // highest score first
        val wordX = FloatArray(MAX_LETTERS)
        val wordY = FloatArray(MAX_LETTERS)
        for (first in firsts) for (last in lasts) {
            val candidates = groups[group(first, last)] ?: continue
            next@ for (word in candidates) {
                val n = minOf(word.letters.length, MAX_LETTERS)
                var ideal = 0f
                for (i in 0 until n) {
                    val key = keys[word.letters[i]] ?: continue@next
                    wordX[i] = key.x
                    wordY[i] = key.y
                    if (i > 0) ideal += hypot(wordX[i] - wordX[i - 1], wordY[i] - wordY[i - 1])
                }
                // a path much longer or shorter than the word's cannot be it
                if (abs(ideal - length) > max(keyWidth * 2.5f, max(ideal, length) * 0.35f)) continue
                val wordPath = resample(wordX, wordY, n, ideal)
                val startOff = hypot(xs[0] - wordX[0], ys[0] - wordY[0]) / keyWidth
                val endOff = hypot(xs[size - 1] - wordX[n - 1], ys[size - 1] - wordY[n - 1]) / keyWidth
                val place = distance(path, wordPath) / keyWidth
                val wordShape = distance(shape, normalize(wordPath, keyWidth))
                val score = -half(wordShape / tuning.shapeSpread) - half(place / tuning.placeSpread) -
                    half(startOff / tuning.endSpread) - half(endOff / tuning.endSpread) +
                    tuning.frequencyWeight * word.logFrequency
                if (best.size == count && score <= best.last().score) continue
                var at = best.size
                while (at > 0 && best[at - 1].score < score) at--
                best.add(at, SwipeMatch(word.text, score))
                if (best.size > count) best.removeAt(count)
            }
        }
        return best
    }

    private fun half(x: Float) = x * x / 2f

    private fun nearest(keys: Map<Char, Point>, x: Float, y: Float, keyWidth: Float): List<Char> =
        keys.entries.map { it.key to hypot(it.value.x - x, it.value.y - y) }
            .filter { it.second < keyWidth * 1.6f }
            .sortedBy { it.second }.take(3).map { it.first }

    /** [SAMPLES] points spaced evenly along the path, as x0, y0, x1, y1, ... */
    private fun resample(xs: FloatArray, ys: FloatArray, size: Int, length: Float): FloatArray {
        val out = FloatArray(SAMPLES * 2)
        var segment = 1
        var walked = 0f // length of the path before the current segment
        for (i in 0 until SAMPLES) {
            val target = length * i / (SAMPLES - 1)
            var step = hypot(xs[segment] - xs[segment - 1], ys[segment] - ys[segment - 1])
            while (walked + step < target && segment < size - 1) {
                walked += step
                segment++
                step = hypot(xs[segment] - xs[segment - 1], ys[segment] - ys[segment - 1])
            }
            val t = if (step > 0f) ((target - walked) / step).coerceIn(0f, 1f) else 0f
            out[i * 2] = xs[segment - 1] + (xs[segment] - xs[segment - 1]) * t
            out[i * 2 + 1] = ys[segment - 1] + (ys[segment] - ys[segment - 1]) * t
        }
        return out
    }

    /** The path moved to its middle and scaled so its longer side is 1: only its shape is left. */
    private fun normalize(path: FloatArray, keyWidth: Float): FloatArray {
        var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        var sumX = 0f; var sumY = 0f
        for (i in 0 until SAMPLES) {
            val x = path[i * 2]; val y = path[i * 2 + 1]
            minX = minOf(minX, x); maxX = maxOf(maxX, x); minY = minOf(minY, y); maxY = maxOf(maxY, y)
            sumX += x; sumY += y
        }
        val side = maxOf(maxX - minX, maxY - minY, keyWidth) // never blow up a tiny path
        val cx = sumX / SAMPLES; val cy = sumY / SAMPLES
        return FloatArray(SAMPLES * 2) { (path[it] - if (it % 2 == 0) cx else cy) / side }
    }

    /** The average distance between the two paths, point by point. */
    private fun distance(a: FloatArray, b: FloatArray): Float {
        var total = 0f
        for (i in 0 until SAMPLES) total += hypot(a[i * 2] - b[i * 2], a[i * 2 + 1] - b[i * 2 + 1])
        return total / SAMPLES
    }

    companion object {
        private const val SAMPLES = 48
        private const val MAX_LETTERS = 32

        /** The keys a word is swiped over: lowercase letters without accents, a doubled letter once. */
        fun letters(word: String): String {
            val out = StringBuilder()
            val lower = word.lowercase()
            // splitting accents off is slow, and plain words have none
            for (c in if (lower.all { it.code < 128 }) lower else Normalizer.normalize(lower, Normalizer.Form.NFD)) {
                if (!c.isLetter()) continue // apostrophes, hyphens and accent marks have no key of their own
                if (out.isEmpty() || out.last() != c) out.append(c)
            }
            return out.toString()
        }

        private fun group(first: Char, last: Char) = first.code * 65536 + last.code
    }
}
