package com.example.pocketnt.data

import androidx.annotation.StringRes
import com.example.pocketnt.R

data class WindowsFeature(
    val id: String,
    @StringRes val nameRes: Int,
    @StringRes val aboutRes: Int,
    val defaultEnabled: Boolean,
    val services: List<String>
)

object WindowsFeatures {
    val ALL: List<WindowsFeature> = listOf(
        WindowsFeature("install", R.string.feature_install, R.string.feature_install_about, true, listOf("msiserver", "VSS", "swprv")),
        WindowsFeature("packages", R.string.feature_packages, R.string.feature_packages_about, true, listOf("AppXSvc", "ClipSVC", "InstallService", "LicenseManager")),
        WindowsFeature("look", R.string.feature_look, R.string.feature_look_about, true, listOf("Themes")),
        WindowsFeature("health", R.string.feature_health, R.string.feature_health_about, true, listOf("Winmgmt", "EventLog")),
        WindowsFeature("devices", R.string.feature_devices, R.string.feature_devices_about, false, listOf("fdPHost", "SSDPSRV")),
        WindowsFeature("reports", R.string.feature_reports, R.string.feature_reports_about, false, listOf("WerSvc")),
        WindowsFeature("place", R.string.feature_place, R.string.feature_place_about, false, listOf("lfsvc", "PhoneSvc")),
        WindowsFeature("fingerprint", R.string.feature_fingerprint, R.string.feature_fingerprint_about, false, listOf("WbioSrvc"))
    )

    fun buildEnvString(enabledMap: Map<String, Boolean>): String {
        return ALL.flatMap { feature ->
            val on = enabledMap[feature.id] ?: feature.defaultEnabled
            feature.services.map { svc -> "$svc=${if (on) 3 else 4}" }
        }.joinToString(",")
    }
}
