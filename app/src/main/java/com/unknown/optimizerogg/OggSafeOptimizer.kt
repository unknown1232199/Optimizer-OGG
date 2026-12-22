package com.unknown.optimizerogg

import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile

/**
 * Conservative Ogg cleanup. Audio packets and all original bytes before the
 * final complete EOS page remain unchanged. No decoding or re-encoding occurs.
 * A temporary file keeps memory usage bounded for very large audio files.
 */
object OggSafeOptimizer {
    data class Result(val bytesRemoved: Long)

    fun copyAndTrim(input: InputStream, output: OutputStream, cacheDir: File): Result {
        val temp = File.createTempFile("ogg_scan_", ".tmp", cacheDir)
        try {
            input.use { source ->
                temp.outputStream().buffered().use { target ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        target.write(buffer, 0, count)
                    }
                }
            }

            val safeEnd = findSafeEnd(temp)
            FileInputStream(temp).use { source ->
                val buffer = ByteArray(64 * 1024)
                var remaining = safeEnd
                while (remaining > 0) {
                    val count = source.read(buffer, 0, minOf(buffer.size, remaining))
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    remaining -= count
                }
            }
            output.flush()
            return Result((temp.length() - safeEnd).coerceAtLeast(0L))
        } finally {
            temp.delete()
        }
    }

    private fun findSafeEnd(file: File): Long {
        RandomAccessFile(file, "r").use { raf ->
            val length = raf.length()
            var offset = 0L
            var lastEosEnd = -1L
            val header = ByteArray(27)

            while (offset < length) {
                if (length - offset < 27L) return lastEosEnd.takeIf { it >= 0 } ?: length
                raf.seek(offset)
                raf.readFully(header)
                if (header[0] != 'O'.code.toByte() ||
                    header[1] != 'g'.code.toByte() ||
                    header[2] != 'g'.code.toByte() ||
                    header[3] != 'S'.code.toByte() ||
                    header[4].toInt() != 0
                ) return lastEosEnd.takeIf { it >= 0 } ?: length

                val segmentCount = header[26].toInt() and 0xFF
                if (length - offset < 27L + segmentCount) {
                    return lastEosEnd.takeIf { it >= 0 } ?: length
                }
                val lacing = ByteArray(segmentCount)
                raf.readFully(lacing)
                var payloadLength = 0L
                for (value in lacing) payloadLength += (value.toInt() and 0xFF).toLong()
                val pageEnd = offset + 27L + segmentCount + payloadLength
                if (pageEnd > length || pageEnd <= offset) {
                    return lastEosEnd.takeIf { it >= 0 } ?: length
                }
                if ((header[5].toInt() and 0x04) != 0) lastEosEnd = pageEnd
                offset = pageEnd
            }
            return lastEosEnd.takeIf { it >= 0 } ?: length
        }
    }
}
