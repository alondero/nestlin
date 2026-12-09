package com.github.alondero.nestlin

enum class Region(
    val totalScanlines: Int,
    val preRenderScanline: Int,
    val cpuFrequencyHz: Double,
    val refreshRateHz: Double,
    val ppuDotsPerCpuTimes10: Int,
    val cpuCyclesPerFrame: Long,
    val apuFourStepSequence: IntArray,
    val apuFiveStepSequence: IntArray,
    val apuFourStepMaxCycles: Int,
    val apuFiveStepMaxCycles: Int,
    val noisePeriods: IntArray,
    val dmcRates: IntArray
) {
    NTSC(
        totalScanlines = 262,
        preRenderScanline = 261,
        cpuFrequencyHz = 1_789_773.0,
        refreshRateHz = 60.0988,
        ppuDotsPerCpuTimes10 = 30,
        cpuCyclesPerFrame = 29781L,
        apuFourStepSequence = intArrayOf(7457, 14913, 22371, 29829),
        apuFiveStepSequence = intArrayOf(7457, 14913, 22371, 29829, 37281),
        apuFourStepMaxCycles = 29830,
        apuFiveStepMaxCycles = 37282,
        noisePeriods = intArrayOf(4, 8, 16, 32, 64, 96, 128, 160, 202, 254, 380, 508, 762, 1016, 2034, 4068),
        dmcRates = intArrayOf(428, 380, 340, 320, 286, 254, 226, 214, 190, 160, 142, 128, 106, 84, 72, 54)
    ),
    PAL(
        totalScanlines = 312,
        preRenderScanline = 311,
        cpuFrequencyHz = 1_662_607.0,
        refreshRateHz = 50.007,
        ppuDotsPerCpuTimes10 = 32,
        cpuCyclesPerFrame = 33248L,
        apuFourStepSequence = intArrayOf(8313, 16627, 24939, 33253),
        apuFiveStepSequence = intArrayOf(8313, 16627, 24939, 33253, 41565),
        apuFourStepMaxCycles = 33254,
        apuFiveStepMaxCycles = 41566,
        noisePeriods = intArrayOf(4, 8, 14, 30, 60, 88, 118, 148, 188, 236, 354, 472, 708, 944, 1890, 3778),
        dmcRates = intArrayOf(398, 354, 316, 298, 276, 236, 210, 198, 176, 148, 132, 118, 98, 78, 66, 50)
    )
}
