package com.omniread.app.updater

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.security.MessageDigest

/**
 * Android side of API #7: installs a verified APK through PackageInstaller (with a FileProvider URI for
 * the system prompt / legacy fallback) and checks that the APK is signed by the same certificate as
 * the currently installed app, so updates never hit INSTALL_FAILED_UPDATE_INCOMPATIBLE.
 */
object ApkInstaller {
    private const val ACTION_INSTALL_RESULT = "com.omniread.app.action.INSTALL_RESULT"

    fun ownCertificateSha256(context: Context): String? {
        val pm = context.packageManager
        val info =
            if (Build.VERSION.SDK_INT >=
                33
            ) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            }
        val signers = info.signingInfo?.apkContentsSigners ?: return null
        return signers.firstOrNull()?.toByteArray()?.let { sha256(it) }
    }

    fun archiveCertificateSha256(
        context: Context,
        apk: File,
    ): String? {
        val pm = context.packageManager
        val info =
            if (Build.VERSION.SDK_INT >=
                33
            ) {
                pm.getPackageArchiveInfo(
                    apk.absolutePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            }
        val signers = info?.signingInfo?.apkContentsSigners ?: return null
        return signers.firstOrNull()?.toByteArray()?.let { sha256(it) }
    }

    /** True only when the new APK and the installed app share the same signing certificate. */
    fun isSameSigner(
        context: Context,
        apk: File,
    ): Boolean {
        val mine = ownCertificateSha256(context) ?: return false
        val theirs = archiveCertificateSha256(context, apk) ?: return false
        return MessageDigest.isEqual(mine.toByteArray(), theirs.toByteArray())
    }

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun canInstallPackages(context: Context): Boolean = Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        context.startActivity(
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    fun contentUri(
        context: Context,
        apk: File,
    ): Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)

    /** Starts a PackageInstaller session; result is delivered through [onResult] (true = installed). */
    fun install(
        context: Context,
        apk: File,
        onResult: (Boolean, String) -> Unit,
    ) {
        val installer = context.packageManager.packageInstaller
        val params =
            PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(apk.length())
            }
        val sessionId = installer.createSession(params)
        try {
            installer.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0, apk.length()).use { out ->
                    apk.inputStream().use { input -> input.copyTo(out) }
                    session.fsync(out)
                }
                val resultIntent = Intent(ACTION_INSTALL_RESULT).setPackage(context.packageName)
                val pending =
                    PendingIntent.getBroadcast(
                        context,
                        sessionId,
                        resultIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                    )
                session.commit(pending.intentSender)
            }
        } catch (e: Exception) {
            installer.abandonSession(sessionId)
            onResult(false, e.message ?: "PackageInstaller error")
        }
    }

    /** Registers a one-shot receiver for the install result. Caller must unregister or rely on RECEIVER_NOT_EXPORTED. */
    fun registerResultReceiver(
        context: Context,
        onResult: (Boolean, String) -> Unit,
    ): BroadcastReceiver {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    c: Context,
                    intent: Intent,
                ) {
                    val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                    val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: ""
                    onResult(status == PackageInstaller.STATUS_PENDING_USER_ACTION || status == PackageInstaller.STATUS_SUCCESS, message)
                }
            }
        val filter = IntentFilter(ACTION_INSTALL_RESULT)
        if (Build.VERSION.SDK_INT >=
            33
        ) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        return receiver
    }
}
