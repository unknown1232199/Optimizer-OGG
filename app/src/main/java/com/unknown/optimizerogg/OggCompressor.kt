package com.unknown.optimizerogg

import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File

object OggCompressor {
    fun compress(input: File, output: File, quality: Int): Boolean {
        output.delete()
        val q = quality.coerceIn(0, 10)
        val command = "-y -hide_banner -loglevel error -i ${quote(input.absolutePath)} " +
            "-map 0:a:0 -vn -c:a libvorbis -q:a $q -map_metadata 0 -map_chapters -1 ${quote(output.absolutePath)}"
        val session = FFmpegKit.execute(command)
        return ReturnCode.isSuccess(session.returnCode) && output.exists() && output.length() > 0L
    }
    private fun quote(value: String) = "'" + value.replace("'", "'\\''") + "'"
}
