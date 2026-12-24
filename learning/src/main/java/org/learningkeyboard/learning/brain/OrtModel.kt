// SPDX-License-Identifier: GPL-3.0-only
// Runs the model file with ONNX Runtime. The same Java API exists on Android and on a computer,
// so the unit tests run this exact code.
package org.learningkeyboard.learning.brain

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.ByteBuffer
import java.nio.ByteOrder

class OrtModel(path: String, threads: Int = 2) : LanguageModel, AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private val session: OrtSession = OrtSession.SessionOptions().use { options ->
        options.setIntraOpNumThreads(threads)
        options.setCPUArenaAllocator(false) // a keyboard should not hold on to memory between words
        env.createSession(path, options)
    }

    override fun run(rows: List<ModelRow>): ModelAnswer {
        val count = rows.size
        val length = rows[0].ids.size
        fun longs(size: Int) = ByteBuffer.allocateDirect(size * 8).order(ByteOrder.nativeOrder()).asLongBuffer()
        fun floats(size: Int) = ByteBuffer.allocateDirect(size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        val ids = longs(count * length)
        val pos = longs(count)
        val target = longs(count)
        val old = floats(count * length)
        val new = floats(count * length)
        for (row in rows) {
            row.ids.forEach { ids.put(it.toLong()) }
            pos.put(row.pos.toLong())
            target.put(row.target.toLong())
            old.put(row.old)
            new.put(row.new)
        }
        ids.rewind(); pos.rewind(); target.rewind(); old.rewind(); new.rewind()
        val table = longArrayOf(count.toLong(), length.toLong())
        val one = longArrayOf(count.toLong())
        val inputs = mapOf(
            "ids" to OnnxTensor.createTensor(env, ids, table),
            "pos" to OnnxTensor.createTensor(env, pos, one),
            "target" to OnnxTensor.createTensor(env, target, one),
            "old" to OnnxTensor.createTensor(env, old, table),
            "new" to OnnxTensor.createTensor(env, new, table),
        )
        try {
            session.run(inputs).use { result ->
                fun output(name: String): FloatArray {
                    val buffer = (result.first { it.key == name }.value as OnnxTensor).floatBuffer
                    return FloatArray(buffer.remaining()).also { buffer.get(it) }
                }
                return ModelAnswer(output("score"), output("judge"))
            }
        } finally {
            inputs.values.forEach { it.close() }
        }
    }

    override fun close() = session.close()
}
