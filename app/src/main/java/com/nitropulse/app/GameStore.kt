package com.nitropulse.app

import android.content.Context
import android.graphics.drawable.Drawable

data class Game(val pkg: String, val label: String, val icon: Drawable)

object GameStore {
    private const val PREFS = "games"
    private const val KEY = "packages"

    private fun raw(ctx: Context): MutableSet<String> =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY, emptySet())!!.toMutableSet()

    private fun save(ctx: Context, set: Set<String>) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putStringSet(KEY, set).apply()
    }

    fun add(ctx: Context, pkg: String) = save(ctx, raw(ctx).apply { add(pkg) })
    fun remove(ctx: Context, pkg: String) = save(ctx, raw(ctx).apply { remove(pkg) })

    fun load(ctx: Context): List<Game> {
        val pm = ctx.packageManager
        return raw(ctx).mapNotNull { pkg ->
            try {
                val info = pm.getApplicationInfo(pkg, 0)
                Game(pkg, pm.getApplicationLabel(info).toString(), pm.getApplicationIcon(info))
            } catch (e: Exception) {
                null
            }
        }.sortedBy { it.label.lowercase() }
    }
}
