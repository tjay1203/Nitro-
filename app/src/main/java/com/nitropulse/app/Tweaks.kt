package com.nitropulse.app

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.PowerManager
import android.provider.Settings

object Tweaks {
    private const val PREFS = "tweaks"
    private val ANIM_KEYS = listOf(
        "window_animation_scale", "transition_animation_scale", "animator_duration_scale"
    )

    fun hasSecure(ctx: Context) = try {
        ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
    } catch (e: Exception) { false }

    fun hasSystemWrite(ctx: Context) = try { Settings.System.canWrite(ctx) } catch (e: Exception) { false }

    fun hasDnd(ctx: Context) = try {
        (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .isNotificationPolicyAccessGranted
    } catch (e: Exception) { false }

    fun isActive(ctx: Context) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("active", false)

    fun apply(ctx: Context): List<String> {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cr = ctx.contentResolver
        val report = mutableListOf<String>()
        val first = !isActive(ctx)

        if (hasSecure(ctx)) {
            try {
                val e = p.edit()
                ANIM_KEYS.forEach { k ->
                    if (first) e.putString("prev_$k", Settings.Global.getString(cr, k) ?: "1.0")
                    Settings.Global.putString(cr, k, "0.5")
                }
                e.apply()
                report += "✓ Animations set to 0.5x"
            } catch (ex: Exception) { report += "✗ Animations failed: ${ex.javaClass.simpleName}" }
        } else report += "✗ Animations skipped (run the adb command in Setup)"

        if (hasSystemWrite(ctx)) {
            try {
                if (first) {
                    p.edit()
                        .putFloat("prev_min", Settings.System.getFloat(cr, "min_refresh_rate", 0f))
                        .putFloat("prev_peak", Settings.System.getFloat(cr, "peak_refresh_rate", 120f))
                        .apply()
                }
                Settings.System.putFloat(cr, "min_refresh_rate", 120f)
                Settings.System.putFloat(cr, "peak_refresh_rate", 120f)
                report += "✓ 120Hz requested (also set 120Hz in Display settings)"
            } catch (ex: Exception) { report += "✗ 120Hz failed: ${ex.javaClass.simpleName}" }
        } else report += "✗ 120Hz skipped (grant 'Modify system settings' in Setup)"

        if (hasDnd(ctx)) {
            try {
                val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (first) p.edit().putInt("prev_dnd", nm.currentInterruptionFilter).apply()
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                report += "✓ Do Not Disturb on"
            } catch (ex: Exception) { report += "✗ Do Not Disturb failed: ${ex.javaClass.simpleName}" }
        } else report += "✗ Do Not Disturb skipped (grant access in Setup)"

        p.edit().putBoolean("active", true).apply()
        return report
    }

    fun restore(ctx: Context): List<String> {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cr = ctx.contentResolver
        val report = mutableListOf<String>()

        if (hasSecure(ctx)) {
            try {
                ANIM_KEYS.forEach { k -> Settings.Global.putString(cr, k, p.getString("prev_$k", "1.0")) }
                report += "✓ Animations restored"
            } catch (ex: Exception) { report += "✗ Animations restore failed" }
        }
                if (hasSystemWrite(ctx)) {
            val tried = mutableListOf<String>()
            fun trySet(name: String, block: () -> Unit) {
                try { block(); tried += "✓ $name" }
                catch (ex: Exception) { tried += "✗ $name (${ex.javaClass.simpleName})" }
            }
            trySet("min") { Settings.System.putFloat(cr, "min_refresh_rate", 120f) }
            trySet("peak") { Settings.System.putFloat(cr, "peak_refresh_rate", 120f) }
            trySet("user") { Settings.System.putInt(cr, "user_refresh_rate", 120) }
            report += "120Hz attempts: " + tried.joinToString(", ")
        } else report += "✗ 120Hz skipped (grant 'Modify system settings' in Setup)"
        if (hasDnd(ctx)) {
            try {
                val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.setInterruptionFilter(
                    p.getInt("prev_dnd", NotificationManager.INTERRUPTION_FILTER_ALL)
                )
                report += "✓ Do Not Disturb restored"
            } catch (ex: Exception) { report += "✗ Do Not Disturb restore failed" }
        }
        p.edit().putBoolean("active", false).apply()
        return report
    }

    fun thermalText(ctx: Context): String = try {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        val names = listOf("None", "Light", "Moderate", "Severe", "Critical", "Emergency", "Shutdown")
        val s = pm.currentThermalStatus
        val t = names.getOrElse(s) { "Unknown" }
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val temp = (i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1) / 10.0
        val warn = if (s >= 2) "  ⚠ throttling likely, let it cool" else ""
        "Thermal: $t | Battery: ${"%.1f".format(temp)}°C$warn"
    } catch (e: Exception) { "Thermal: unavailable" }
}
