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

    fun hasSecure(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    fun hasSystemWrite(ctx: Context) = Settings.System.canWrite(ctx)

    fun hasDnd(ctx: Context) =
        (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .isNotificationPolicyAccessGranted

    fun isActive(ctx: Context) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("active", false)

    fun apply(ctx: Context): List<String> {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cr = ctx.contentResolver
        val report = mutableListOf<String>()
        val e = p.edit()

        if (hasSecure(ctx)) {
            ANIM_KEYS.forEach { k ->
                if (!isActive(ctx)) e.putString("prev_$k", Settings.Global.getString(cr, k) ?: "1.0")
                Settings.Global.putString(cr, k, "0.5")
            }
            report += "✓ Animations set to 0.5x"
        } else report += "✗ Animations skipped (run the adb command in Setup)"

        if (hasSystemWrite(ctx)) {
            if (!isActive(ctx)) {
                e.putFloat("prev_min", Settings.System.getFloat(cr, "min_refresh_rate", 0f))
                e.putFloat("prev_peak", Settings.System.getFloat(cr, "peak_refresh_rate", 120f))
            }
            Settings.System.putFloat(cr, "min_refresh_rate", 120f)
            Settings.System.putFloat(cr, "peak_refresh_rate", 120f)
            report += "✓ 120Hz requested (HyperOS may override; also set 120Hz in Display settings)"
        } else report += "✗ 120Hz skipped (grant 'Modify system settings' in Setup)"

        if (hasDnd(ctx)) {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (!isActive(ctx)) e.putInt("prev_dnd", nm.currentInterruptionFilter)
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            report += "✓ Do Not Disturb on"
        } else report += "✗ Do Not Disturb skipped (grant access in Setup)"

        e.putBoolean("active", true).apply()
        return report
    }

    fun restore(ctx: Context): List<String> {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cr = ctx.contentResolver
        val report = mutableListOf<String>()

        if (hasSecure(ctx)) {
            ANIM_KEYS.forEach { k -> Settings.Global.putString(cr, k, p.getString("prev_$k", "1.0")) }
            report += "✓ Animations restored"
        }
        if (hasSystemWrite(ctx)) {
            Settings.System.putFloat(cr, "min_refresh_rate", p.getFloat("prev_min", 0f))
            Settings.System.putFloat(cr, "peak_refresh_rate", p.getFloat("prev_peak", 120f))
            report += "✓ Refresh rate restored"
        }
        if (hasDnd(ctx)) {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.setInterruptionFilter(
                p.getInt("prev_dnd", NotificationManager.INTERRUPTION_FILTER_ALL)
            )
            report += "✓ Do Not Disturb restored"
        }
        p.edit().putBoolean("active", false).apply()
        return report
    }

    fun thermalText(ctx: Context): String {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        val names = listOf("None", "Light", "Moderate", "Severe", "Critical", "Emergency", "Shutdown")
        val s = pm.currentThermalStatus
        val t = names.getOrElse(s) { "Unknown" }
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val temp = (i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1) / 10.0
        val warn = if (s >= 2) "  ⚠ throttling likely, let it cool" else ""
        return "Thermal: $t | Battery: ${"%.1f".format(temp)}°C$warn"
    }
}
