package com.unknown.optimizerogg

internal object NativeOptiVorbis {
    // Loaded only when optimization starts, so a missing native library cannot crash app startup.
    private val loaded: Boolean by lazy {
        System.loadLibrary("optimizer_native")
        true
    }

    external fun optimize(inputPath: String, outputPath: String): Int

    fun run(inputPath: String, outputPath: String): Int {
        check(loaded)
        return optimize(inputPath, outputPath)
    }
}
