package com.example.security

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Debug
import com.example.BuildConfig
import java.io.File

data class RuntimeSecurityStatus(
    val isDebuggerAttached: Boolean = false,
    val isDebuggableTampered: Boolean = false,
    val isRootIndicatorDetected: Boolean = false,
    val isInstrumentationDetected: Boolean = false
) {
    val hasRiskIndicator: Boolean
        get() = isDebuggerAttached || isDebuggableTampered || isRootIndicatorDetected || isInstrumentationDetected

    fun summaryMessage(): String = when {
        isDebuggableTampered -> "Intégrité compromise : application modifiée détectée."
        isInstrumentationDetected -> "Outil d'analyse active détecté sur cet appareil."
        isDebuggerAttached -> "Un débogueur est connecté à l'application."
        isRootIndicatorDetected -> "Appareil potentiellement rooté — évitez d'exporter des dossiers sensibles sur cet appareil."
        else -> ""
    }
}

/**
 * Play-policy-compliant runtime integrity checks (no QUERY_ALL_PACKAGES,
 * no hard-kill that would break Google Play App Signing re-signing).
 * In debug builds, returns clean status so development/emulator previews run normally.
 */
object AppSecurityGuard {

    private val rootBinaryPaths = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/system/app/Superuser.apk",
        "/system/xbin/daemonsu",
        "/data/local/su",
        "/data/local/bin/su",
        "/data/local/xbin/su",
        "/system/sd/xbin/su",
        "/system/bin/failsafe/su",
        "/su/bin/su"
    )

    private val hookLibraryMarkers = listOf(
        "frida-agent",
        "frida-gadget",
        "libxposed",
        "libsubstrate",
        "zygisk"
    )

    fun evaluate(context: Context): RuntimeSecurityStatus {
        if (BuildConfig.DEBUG) {
            return RuntimeSecurityStatus()
        }

        val isDebuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val debuggerAttached = Debug.isDebuggerConnected() || Debug.waitingForDebugger()
        val rootDetected = hasRootIndicators()
        val instrumentationDetected = hasHookLibraryLoaded()

        return RuntimeSecurityStatus(
            isDebuggerAttached = debuggerAttached,
            isDebuggableTampered = isDebuggable,
            isRootIndicatorDetected = rootDetected,
            isInstrumentationDetected = instrumentationDetected
        )
    }

    private fun hasRootIndicators(): Boolean {
        val testKeys = Build.TAGS?.contains("test-keys") == true
        if (testKeys) return true
        return rootBinaryPaths.any { path ->
            runCatching { File(path).exists() }.getOrDefault(false)
        }
    }

    private fun hasHookLibraryLoaded(): Boolean = runCatching {
        val mapsFile = File("/proc/self/maps")
        if (!mapsFile.canRead()) return@runCatching false
        mapsFile.bufferedReader().useLines { lines ->
            lines.any { line ->
                val lower = line.lowercase()
                hookLibraryMarkers.any { marker -> lower.contains(marker) }
            }
        }
    }.getOrDefault(false)
}
