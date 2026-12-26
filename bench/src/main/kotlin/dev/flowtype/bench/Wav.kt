package dev.flowtype.bench

import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 16-bit PCM mono WAV, the only format the benchmark uses. */
object Wav {
    const val SAMPLE_RATE = 16_000

    fun read(file: File): FloatArray = parse(file.readBytes())

    fun parse(bytes: ByteArray): FloatArray {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        require(bytes.size >= 12 && tag(buf, 0) == "RIFF" && tag(buf, 8) == "WAVE") { "not a WAV file" }
        var pos = 12
        var format: Triple<Int, Int, Int>? = null // encoding, channels, bits
        var rate = 0
        while (pos + 8 <= bytes.size) {
            val id = tag(buf, pos)
            val size = buf.getInt(pos + 4)
            val body = pos + 8
            when (id) {
                "fmt " -> {
                    format = Triple(buf.getShort(body).toInt(), buf.getShort(body + 2).toInt(), buf.getShort(body + 14).toInt())
                    rate = buf.getInt(body + 4)
                }
                "data" -> {
                    require(format == Triple(1, 1, 16) && rate == SAMPLE_RATE) {
                        "need 16 kHz mono 16-bit PCM, got $format at $rate Hz"
                    }
                    val count = minOf(size, bytes.size - body) / 2
                    return FloatArray(count) { buf.getShort(body + it * 2) / 32768f }
                }
            }
            pos = body + size + (size and 1)
        }
        error("no data chunk")
    }

    fun write(out: OutputStream, samples: ShortArray, count: Int) {
        val data = count * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + data); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
            putInt(SAMPLE_RATE); putInt(SAMPLE_RATE * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(data)
        }
        out.write(header.array())
        val body = ByteBuffer.allocate(data).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until count) body.putShort(samples[i])
        out.write(body.array())
    }

    private fun tag(buf: ByteBuffer, at: Int) = String(ByteArray(4) { buf.get(at + it) }, Charsets.US_ASCII)
}
