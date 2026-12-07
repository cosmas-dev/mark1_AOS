package com.cosmasbio.mark1.analyzer

import com.cosmasbio.mark1.data.input.ReaderInput

internal fun ReaderInput.alignmentFrameHold(): KitAlignment.Reason? = when {
    imageFormat == "JPEG" -> KitAlignment.Reason.LOSSY_JPEG
    quantitationHold != "VERIFIED_FULL_FRAME" || imageFormat != "PNG" ||
        width != 1700 || height != 1700 || command == "IMG_TRANS_CROP" -> KitAlignment.Reason.UNVERIFIED_FRAME
    else -> null
}

internal data class KitAlignmentProfile(
    val version: String,
    val readerModel: String,
    val panel: String,
    val calibration: Int,
    val referencePng: ByteArray,
    val whitePng: ByteArray,
    // Four rectangles in the reference window, each encoded as x, y, width, height.
    val anchorRects: IntArray,
    val maxErrorPx: Double,
    val minInlierRatio: Double,
    val whiteFloor: Int,
)

internal sealed interface KitAlignment {
    data class Aligned(
        val captureId: String,
        val sourceSha256: String,
        val profileVersion: String,
        val windowToFrame: DoubleArray,
        // Row-major grayscale signal / white reference. Pixel (0, 0) is the window's top left.
        val normalized: FloatArray,
    ) : KitAlignment

    data class Held(val reason: Reason) : KitAlignment

    enum class Reason {
        LOSSY_JPEG, UNVERIFIED_FRAME, NO_PROFILE, INVALID_PROFILE, INVALID_FRAME, INVALID_WHITE,
        MISSING_ANCHOR, LOW_CONFIDENCE, INVALID_ORIENTATION, OUTSIDE_FRAME, ALIGNMENT_FAILED,
    }

    companion object {
        const val WIDTH = 814
        const val HEIGHT = 933
    }
}
