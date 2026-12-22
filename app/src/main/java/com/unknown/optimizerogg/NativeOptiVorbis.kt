package com.unknown.optimizerogg

internal object NativeOptiVorbis {
    const val STATUS_OK = 0
    const val STATUS_NOT_VORBIS = -1
    const val STATUS_INVALID_OGG = -2
    const val STATUS_MULTIPLE_STREAMS = -3
    const val STATUS_IO_ERROR = -4
    const val STATUS_NATIVE_UNAVAILABLE = -5

    private val loaded: Boolean by lazy {
        System.loadLibrary("optimizer_native")
        true
    }

    private external fun inspectNative(inputPath: String): Int
    private external fun optimize(inputPath: String, outputPath: String): Int
    private external fun optimizeSmart(inputPath: String, outputPath: String): Int

    fun inspect(inputPath: String): Int {
        check(loaded)
        return inspectNative(inputPath)
    }

    fun run(inputPath: String, outputPath: String): Int {
        check(loaded)
        return optimize(inputPath, outputPath)
    }

    fun runSmart(inputPath: String, outputPath: String): Int {
        check(loaded)
        return optimizeSmart(inputPath, outputPath)
    }

    fun statusText(status: Int): String = when (status) {
        STATUS_OK -> "Ogg Vorbis válido de un solo stream"
        STATUS_NOT_VORBIS -> "códec distinto de Vorbis"
        STATUS_INVALID_OGG -> "Ogg dañado, incompleto o ilegible"
        STATUS_MULTIPLE_STREAMS -> "varios streams lógicos; se conserva el original"
        STATUS_IO_ERROR -> "error de lectura o acceso nativo"
        STATUS_NATIVE_UNAVAILABLE -> "biblioteca nativa no disponible"
        -7 -> "se conserva: la compresión automática no ofrece una mejora segura"
        else -> "error nativo inesperado (código $status)"
    }
}
