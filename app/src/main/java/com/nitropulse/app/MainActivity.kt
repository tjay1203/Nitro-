package com.nitropulse.app

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class MainActivity : AppCompatActivity() {

    private lateinit var status: TextView
    private lateinit var btnEnable: Button
    private lateinit var adapter: GameAdapter
    private var lastReport = ""
    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() { refresh(); handler.postDelayed(this, 3000) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
                val crashPrefs = getSharedPreferences("crash", MODE_PRIVATE)
        Thread.setDefaultUncaughtExceptionHandler { _, e ->
            crashPrefs.edit().putString("log", android.util.Log.getStackTraceString(e)).commit()
            android.os.Process.killProcess(android.os.Process.myPid())
        }
        setContentView(R.layout.activity_main)
        status = findViewById(R.id.status)
        btnEnable = findViewById(R.id.btnEnable)

        adapter = GameAdapter(
            onPlay = { launchGame(it) },
            onRemove = { game ->
                GameStore.remove(this, game.pkg)
                refresh()
            }
        )
        findViewById<RecyclerView>(R.id.list).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = this@MainActivity.adapter
        }
                crashPrefs.getString("log", null)?.let { log ->
            AlertDialog.Builder(this)
                .setTitle("Last crash")
                .setMessage(log.take(1500))
                .setPositiveButton("OK") { _, _ -> crashPrefs.edit().remove("log").apply() }
                .show()
        }

        btnEnable.setOnClickListener {
            val r = if (Tweaks.isActive(this)) Tweaks.restore(this) else Tweaks.apply(this)
            lastReport = r.joinToString("\n")
            refresh()
        }
        findViewById<Button>(R.id.btnAdd).setOnClickListener { pickGame() }
        findViewById<Button>(R.id.btnSetup).setOnClickListener { showSetup() }
        findViewById<Button>(R.id.btnTurbo).setOnClickListener { openGameTurbo() }
    }

    override fun onResume() { super.onResume(); handler.post(ticker) }
    override fun onPause() { super.onPause(); handler.removeCallbacks(ticker) }

    private fun refresh() {
        val on = Tweaks.isActive(this)
        btnEnable.text = if (on) "DISABLE (restore settings)" else "ENABLE"
        fun ck(b: Boolean) = if (b) "✓" else "✗"
        status.text = "Boost: ${if (on) "ON" else "OFF"}\n" +
            Tweaks.thermalText(this) + "\n" +
            "Access: secure ${ck(Tweaks.hasSecure(this))}  system ${ck(Tweaks.hasSystemWrite(this))}  DND ${ck(Tweaks.hasDnd(this))}" +
            (if (lastReport.isNotEmpty()) "\n\n$lastReport" else "")
        adapter.submit(GameStore.load(this))
    }

    private fun launchGame(g: Game) {
        if (!Tweaks.isActive(this)) lastReport = Tweaks.apply(this).joinToString("\n")
        refresh()
        val i = packageManager.getLaunchIntentForPackage(g.pkg)
        if (i != null) startActivity(i) else Toast.makeText(this, "Can't launch ${g.label}", Toast.LENGTH_SHORT).show()
    }

    private fun pickGame() {
        val pm = packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(main, 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .filter { it.first != packageName }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
        AlertDialog.Builder(this)
            .setTitle("Add a game")
            .setItems(apps.map { it.second }.toTypedArray()) { _, which ->
                GameStore.add(this, apps[which].first)
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showSetup() {
        val cmd = "adb shell pm grant $packageName android.permission.WRITE_SECURE_SETTINGS"
        AlertDialog.Builder(this)
            .setTitle("One-time setup")
            .setMessage(
                "1. Modify system settings: allows the 120Hz request.\n" +
                "2. Do Not Disturb access: allows silencing during games.\n" +
                "3. Animation tweak needs this command run once from a PC " +
                "(enable USB debugging first):\n\n$cmd"
            )
            .setPositiveButton("System settings") { _, _ ->
                startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
            }
            .setNeutralButton("DND access") { _, _ ->
                startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openGameTurbo() {
        val tries = listOf(
            Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.gamebooster.ui.GameBoosterRealMainActivity")),
            packageManager.getLaunchIntentForPackage("com.miui.securitycenter")
        )
        for (i in tries) {
            try { if (i != null) { startActivity(i); return } } catch (_: Exception) {}
        }
        Toast.makeText(this, "Open Security app > Game Turbo manually", Toast.LENGTH_LONG).show()
    }
}

class GameAdapter(
    private val onPlay: (Game) -> Unit,
    private val onRemove: (Game) -> Unit
) : RecyclerView.Adapter<GameAdapter.VH>() {

    private var items = listOf<Game>()
    fun submit(list: List<Game>) { items = list; notifyDataSetChanged() }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val icon: ImageView = v.findViewById(R.id.icon)
        val name: TextView = v.findViewById(R.id.name)
        val play: Button = v.findViewById(R.id.btnPlay)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_game, parent, false))

    override fun onBindViewHolder(h: VH, pos: Int) {
        val g = items[pos]
        h.icon.setImageDrawable(g.icon)
        h.name.text = g.label
        h.play.setOnClickListener { onPlay(g) }
        h.itemView.setOnLongClickListener { onRemove(g); true }
    }

    override fun getItemCount() = items.size
}
