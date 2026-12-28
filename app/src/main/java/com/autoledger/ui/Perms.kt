package com.autoledger.ui

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.autoledger.capture.A11yCatcher

object Perms {

    fun notifEnabled(ctx: Context): Boolean {
        val s = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
        return s.split(":").any { it.contains(ctx.packageName) }
    }

    fun a11yEnabled(ctx: Context): Boolean {
        val on = Settings.Secure.getInt(ctx.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0)
        if (on != 1) return false
        val list = Settings.Secure.getString(
            ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val me = ComponentName(ctx.packageName, A11yCatcher::class.java.name).flattenToString()
        val short = ComponentName(ctx.packageName, A11yCatcher::class.java.name).flattenToShortString()
        val full = ComponentName(ctx.packageName, A11yCatcher::class.java.name).flattenToString()
        return list.split(":").any { it.equals(me, true) || it.equals(short, true) || it.equals(full, true) }
    }

    fun smsGranted(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECEIVE_SMS) ==
            PackageManager.PERMISSION_GRANTED

    fun openNotifSettings(ctx: Context) {
        safeStart(ctx, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    fun openA11ySettings(ctx: Context) {
        safeStart(ctx, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    fun openAppSettings(ctx: Context) {
        safeStart(
            ctx,
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
        )
    }

    fun openBatterySettings(ctx: Context) {
        safeStart(ctx, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }

    private fun safeStart(ctx: Context, i: Intent) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ctx.startActivity(i)
        } catch (e: Exception) {
        }
    }
}
