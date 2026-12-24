package org.learningkeyboard.learning.swipe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Random
import kotlin.math.hypot

/** Swipes drawn by the computer the way a finger would: near the letters, with rounded corners. */
class SwipeDecoderTest {
    private val keyWidth = 100f
    private val keys: Map<Char, Point> = buildMap {
        // a QWERTY keyboard with keys 1.45 times as tall as they are wide, like a phone's
        listOf("qwertyuiop" to 0f, "asdfghjkl" to 0.5f, "zxcvbnm" to 1.5f).forEachIndexed { row, (letters, offset) ->
            letters.forEachIndexed { i, c -> put(c, Point((offset + i + 0.5f) * keyWidth, (row + 0.5f) * 145f)) }
        }
    }
    private val words: List<Pair<String, Float>> = File("src/main/assets/brain/freq.tsv").readLines()
        .mapNotNull { line -> line.split('\t').takeIf { it.size == 2 }?.let { it[0] to it[1].toFloat() } }
    private val decoder = SwipeDecoder(words)

    private fun swipe(word: String, random: Random): Pair<FloatArray, FloatArray> {
        val targets = SwipeDecoder.letters(word).map { c ->
            val k = keys.getValue(c)
            Point(k.x + (random.nextGaussian() * 0.17 * keyWidth).toFloat(), k.y + (random.nextGaussian() * 0.2 * keyWidth).toFloat())
        }
        val dense = ArrayList<Point>()
        for (i in 1 until targets.size) {
            val (a, b) = targets[i - 1] to targets[i]
            val steps = maxOf(1, (hypot(b.x - a.x, b.y - a.y) / (keyWidth * 0.12f)).toInt())
            for (s in 0 until steps) dense.add(Point(a.x + (b.x - a.x) * s / steps, a.y + (b.y - a.y) * s / steps))
        }
        dense.add(targets.last())
        // a finger rounds corners and wobbles a little
        val xs = FloatArray(dense.size)
        val ys = FloatArray(dense.size)
        for (i in dense.indices) {
            val window = dense.subList(maxOf(0, i - 3), minOf(dense.size, i + 4))
            val still = i == 0 || i == dense.size - 1
            xs[i] = if (still) dense[i].x else (window.sumOf { it.x.toDouble() } / window.size + random.nextGaussian() * 3).toFloat()
            ys[i] = if (still) dense[i].y else (window.sumOf { it.y.toDouble() } / window.size + random.nextGaussian() * 3).toFloat()
        }
        return xs to ys
    }

    private fun decode(word: String, seed: Long): List<String> {
        val (xs, ys) = swipe(word, Random(seed))
        return decoder.decode(xs, ys, xs.size, keys, keyWidth).map { it.word }
    }

    @Test
    fun readsTheCommonestWords() {
        val common = words.filter { (w, _) -> SwipeDecoder.letters(w).length >= 2 && w.all { it in 'a'..'z' } }
            .sortedByDescending { it.second }.take(1000)
        var first = 0
        var listed = 0
        common.forEachIndexed { i, (word, _) ->
            val found = decode(word, i.toLong())
            if (found.firstOrNull() == word) first++
            if (word in found.take(3)) listed++
        }
        println("swipes of the 1000 commonest words: right word first ${first / 10.0}%, among the first three ${listed / 10.0}%")
        assertTrue("first: $first", first >= 800)
        assertTrue("first three: $listed", listed >= 930)
    }

    @Test
    fun readsEverydayAndSavedWords() {
        for ((i, word) in listOf("hello", "good", "morning", "thanks", "because", "exhausted", "starving", "grateful").withIndex())
            assertEquals(word, decode(word, 100L + i).first())
    }

    @Test
    fun aTapIsNotASwipe() {
        assertEquals(emptyList<SwipeMatch>(), decoder.decode(floatArrayOf(50f, 52f), floatArrayOf(70f, 71f), 2, keys, keyWidth))
    }
}
