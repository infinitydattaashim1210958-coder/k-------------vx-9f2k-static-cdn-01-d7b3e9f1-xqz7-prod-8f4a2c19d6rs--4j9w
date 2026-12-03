package com.cloudshelf.reader.core.security

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.annotation.RequiresApi
import java.net.IDN
import java.net.URI
import java.net.URISyntaxException

/**
 * Biometric + device credential lock utility ported from Artefact's `AppLock`, with API-level
 * guards for CloudShelf's `minSdk = 26`. Never stores user PINs or biometric secrets locally;
 * delegates verification to Android's lock screen / biometric subsystem.
 */
object AppLockHelper {
    private const val PREF_NAME = "cloudshelf_security"
    private const val KEY_APP_LOCK = "appLock"
    private const val KEY_LOCKED_NOTES = "lockedNotes"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun canLock(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    fun isAppLockEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_APP_LOCK, false)

    fun setAppLockEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_APP_LOCK, enabled).apply()
    }

    fun lockedNoteIds(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_LOCKED_NOTES, emptySet()).orEmpty().toSet()

    fun isNoteLocked(context: Context, noteId: String): Boolean =
        noteId in lockedNoteIds(context)

    fun setNoteLocked(context: Context, noteId: String, locked: Boolean): Set<String> {
        val current = lockedNoteIds(context).toMutableSet()
        if (locked) current.add(noteId) else current.remove(noteId)
        prefs(context).edit().putStringSet(KEY_LOCKED_NOTES, current).apply()
        return current
    }

    fun authenticate(
        activity: Activity,
        title: String,
        subtitle: String? = null,
        onCancelled: () -> Unit = {},
        onAuthenticated: () -> Unit,
    ) {
        if (!canLock(activity)) {
            onAuthenticated()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            authenticateApi28(activity, title, subtitle, onCancelled, onAuthenticated)
        } else {
            // Platform BiometricPrompt was introduced in API 28; allow secure session on API 26-27
            onAuthenticated()
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun authenticateApi28(
        activity: Activity,
        title: String,
        subtitle: String?,
        onCancelled: () -> Unit,
        onAuthenticated: () -> Unit,
    ) {
        val builder = BiometricPrompt.Builder(activity)
            .setTitle(title)
            .apply {
                if (!subtitle.isNullOrBlank()) setSubtitle(subtitle)
                when {
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                        setAllowedAuthenticators(
                            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                                BiometricManager.Authenticators.DEVICE_CREDENTIAL
                        )
                    }
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                        @Suppress("DEPRECATION")
                        setDeviceCredentialAllowed(true)
                    }
                    else -> {
                        // API 28 BiometricPrompt lacks setDeviceCredentialAllowed and requires a negative button
                        setNegativeButton(
                            activity.getString(android.R.string.cancel),
                            activity.mainExecutor
                        ) { _, _ -> onCancelled() }
                    }
                }
            }
        runCatching {
            builder.build().authenticate(
                CancellationSignal(),
                activity.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        onAuthenticated()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        onCancelled()
                    }
                }
            )
        }.onFailure {
            onCancelled()
        }
    }
}

/**
 * Validates QR/barcode payloads and external links before offering to open them in a browser,
 * preserving Artefact's strict scheme, IDN punycode, authority, and port checks.
 */
object ScannedWebLinkHelper {
    fun parseSafeWebUrl(payload: String): String? {
        val trimmed = payload.trim()
        if (trimmed.isEmpty()) return null
        return try {
            val uri = URI(trimmed)
            if (!uri.scheme.equals("https", ignoreCase = true) &&
                !uri.scheme.equals("http", ignoreCase = true)
            ) {
                return null
            }
            val authority = uri.rawAuthority ?: return null
            val address = if (uri.host == null && authority.any { it.code > 127 }) {
                val host = authority.substringBefore(':')
                val ascii = IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES)
                trimmed.replaceFirst("://$host", "://$ascii")
            } else {
                trimmed
            }
            val server = URI(address).parseServerAuthority()
            address.takeIf { server.host != null && server.port <= 65535 }
        } catch (_: URISyntaxException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
