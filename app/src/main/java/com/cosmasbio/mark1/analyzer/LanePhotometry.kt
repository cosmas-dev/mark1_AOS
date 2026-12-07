package com.cosmasbio.mark1.analyzer

import com.cosmasbio.mark1.data.input.KitQr
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName

@Serializable
internal data class SpotCenter(val x: Int, val y: Int)
@Serializable
internal data class LaneLayout(val id: String, val analyte: String, val control: SpotCenter, val test: SpotCenter)
@Serializable
internal data class SamplingRadii(val spot: Int, val ringInner: Int, val ringOuter: Int)

@Serializable
internal data class PhotometryCalibration(
    val version: String, val lot: Long, val panel: String, val calibrationId: Int,
    val alignmentVersion: String, val lanes: List<LaneLayout>, val radii: SamplingRadii,
    val absentControlContrast: Double, val minControlContrast: Double,
    val minBackground: Double, val maxBackground: Double, val maxBackgroundSd: Double,
    val bubbleContrast: Double, val minBubblePixels: Int,
) {
    fun matches(kit: KitQr, alignment: KitAlignment.Aligned) =
        lot == kit.lot && panel == kit.panel && calibrationId == kit.calibration &&
            alignmentVersion == alignment.profileVersion

    fun isValid(): Boolean {
        if (version.isBlank() || alignmentVersion.isBlank() || panel.isBlank() || lanes.size != 2 ||
            lanes.map { it.id }.toSet() != setOf("L1", "L2") ||
            lanes.any { it.analyte.isBlank() } || lanes[0].analyte == lanes[1].analyte) return false
        val (spot, inner, outer) = radii
        if (spot < 1 || inner <= spot || outer <= inner || outer >= KitAlignment.WIDTH / 2) return false
        val centers = lanes.flatMap { listOf(it.control, it.test) }
        if (centers.any { it.x !in outer until KitAlignment.WIDTH - outer ||
                it.y !in outer until KitAlignment.HEIGHT - outer }) return false
        for (i in centers.indices) for (j in 0 until i) {
            val dx = centers[i].x - centers[j].x
            val dy = centers[i].y - centers[j].y
            if (dx*dx + dy*dy <= 4*outer*outer) return false
        }
        return absentControlContrast.isFinite() && minControlContrast.isFinite() &&
            absentControlContrast >= 0 && minControlContrast > absentControlContrast &&
            minBackground.isFinite() && maxBackground.isFinite() &&
            minBackground >= 0 && maxBackground > minBackground &&
            maxBackgroundSd.isFinite() && maxBackgroundSd >= 0 &&
            bubbleContrast.isFinite() && bubbleContrast > 0 && minBubblePixels > 0 &&
            minBubblePixels <= (2*spot+1)*(2*spot+1)
    }
}

internal enum class PhotometryQc(val code: String) {
    CONTROL_MISSING("INV-C1"), BOTH_CONTROLS_MISSING("INV-C-ALL"), LOW_CONTROL("INV-LOW"),
    BACKGROUND("INV-BG"), BUBBLE("INV-BUBBLE"), CAPTURE("CAP-NG"),
}

@Serializable
internal data class SpotMeasurement(
    val center: SpotCenter, val integral: Double, val area: Int, val background: Double,
    val backgroundSd: Double, val bubblePixels: Int,
)
@Serializable
internal data class LaneMeasurement(
    val lane: String, val analyte: String, val control: SpotMeasurement, val test: SpotMeasurement,
    val tc: Double?, val qc: Set<PhotometryQc>,
)

internal const val PHOTOMETRY_METHOD_VERSION = "s2-dark-disk-ring/1"

@Serializable
internal sealed interface PhotometryResult {
    enum class Hold { ALIGNMENT, NO_CALIBRATION, INVALID_CALIBRATION, INVALID_IMAGE }
    @Serializable
    @SerialName("held")
    data class Held(val reason: Hold, val upstream: KitAlignment.Reason? = null,
                    val qc: Set<PhotometryQc> = emptySet()) : PhotometryResult
    @Serializable
    @SerialName("measured")
    data class Measured(
        val captureId: String, val sourceSha256: String, val lot: Long, val serial: Long,
        val panel: String, val calibrationId: Int, val calibrationVersion: String,
        val alignmentVersion: String, val radii: SamplingRadii, val lanes: List<LaneMeasurement>,
        val methodVersion: String = PHOTOMETRY_METHOD_VERSION,
    ) : PhotometryResult
}

internal fun KitAlignment.Reason.photometryHold(): PhotometryResult.Held {
    val qc = when (this) {
        KitAlignment.Reason.NO_PROFILE, KitAlignment.Reason.INVALID_PROFILE,
        KitAlignment.Reason.LOSSY_JPEG, KitAlignment.Reason.UNVERIFIED_FRAME -> emptySet()
        else -> setOf(PhotometryQc.CAPTURE)
    }
    return PhotometryResult.Held(PhotometryResult.Hold.ALIGNMENT, this, qc)
}

internal fun NativeIvdAnalyzer.measureLanes(
    alignment: KitAlignment, kit: KitQr, calibration: PhotometryCalibration?,
): PhotometryResult {
    if (alignment is KitAlignment.Held) return alignment.reason.photometryHold()
    alignment as KitAlignment.Aligned
    if (calibration == null || !calibration.matches(kit, alignment))
        return PhotometryResult.Held(PhotometryResult.Hold.NO_CALIBRATION)
    if (!calibration.isValid()) return PhotometryResult.Held(PhotometryResult.Hold.INVALID_CALIBRATION)
    val centers = calibration.lanes.flatMap { listOf(it.control, it.test) }
    val xy = centers.flatMap { listOf(it.x, it.y) }.toIntArray()
    val (spot, inner, outer) = calibration.radii
    val values = nativeMeasureSpots(alignment.normalized, KitAlignment.WIDTH, KitAlignment.HEIGHT,
        xy, spot, inner, outer, calibration.bubbleContrast)
        ?: return PhotometryResult.Held(PhotometryResult.Hold.INVALID_IMAGE, qc = setOf(PhotometryQc.CAPTURE))
    // The native result carries integral, disk area, ring mean, ring SD and bright component area per spot.
    val spots = centers.mapIndexed { index, center ->
        val i = index * 5
        SpotMeasurement(center, values[i], values[i+1].toInt(), values[i+2], values[i+3], values[i+4].toInt())
    }
    fun contrast(c: SpotMeasurement) = c.integral / c.area
    fun missing(c: SpotMeasurement) = contrast(c) <= calibration.absentControlContrast
    val bothMissing = missing(spots[0]) && missing(spots[2])
    val lanes = calibration.lanes.mapIndexed { i, lane ->
        val c = spots[2*i]
        val t = spots[2*i+1]
        val qc = buildSet {
            when {
                bothMissing -> add(PhotometryQc.BOTH_CONTROLS_MISSING)
                missing(c) -> add(PhotometryQc.CONTROL_MISSING)
                contrast(c) < calibration.minControlContrast -> add(PhotometryQc.LOW_CONTROL)
            }
            for (sample in listOf(c, t)) {
                if (sample.background !in calibration.minBackground..calibration.maxBackground ||
                    sample.backgroundSd > calibration.maxBackgroundSd) add(PhotometryQc.BACKGROUND)
                if (sample.bubblePixels >= calibration.minBubblePixels) add(PhotometryQc.BUBBLE)
            }
        }
        LaneMeasurement(lane.id, lane.analyte, c, t, if (qc.isEmpty()) t.integral / c.integral else null, qc)
    }
    return PhotometryResult.Measured(alignment.captureId, alignment.sourceSha256, kit.lot, kit.serial,
        kit.panel, kit.calibration, calibration.version, alignment.profileVersion, calibration.radii, lanes)
}
