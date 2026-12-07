package com.cosmasbio.mark1.model

/** Device location when registration was filled in, not the subject's home address. */
data class RegistrationLocation(
    val regionName: String,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float?,
    val capturedAt: Long,
) : java.io.Serializable {
    init {
        require(latitude.isFinite() && latitude in -90.0..90.0)
        require(longitude.isFinite() && longitude in -180.0..180.0)
    }
}
