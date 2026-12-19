package com.naldo.gamepad

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

class SettingsActivity : Activity() {
    private lateinit var prefs: SharedPreferences
    private lateinit var status: TextView
    private lateinit var home: EditText
    private val hd = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() { refreshStatus(); hd.postDelayed(this, 2000) }
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    private fun copy(t: String) {
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("gamepad", t))
        toast("Copiado")
    }

    private fun share(subject: String, t: String) {
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, t)
        }
        startActivity(Intent.createChooser(i, "Compartilhar"))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("gp", MODE_PRIVATE)
        val d = resources.displayMetrics.density
        fun dpi(v: Int) = (v * d).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(20), dpi(20), dpi(20), dpi(28))
        }
        fun add(v: View) = root.addView(v)
        fun header(t: String) = TextView(this).apply {
            text = t; textSize = 13f; setTextColor(0xFF1E88E5.toInt()); setPadding(0, dpi(22), 0, dpi(4))
        }
        fun note(t: String) = TextView(this).apply { text = t; textSize = 12f; setPadding(0, 0, 0, dpi(4)) }
        fun btn(t: String, f: () -> Unit) = Button(this).apply { text = t; isAllCaps = false; setOnClickListener { f() } }
        fun sw(label: String, key: String, def: Boolean) = Switch(this).apply {
            text = label; isChecked = prefs.getBoolean(key, def)
            setPadding(0, dpi(6), 0, dpi(6))
            setOnCheckedChangeListener { _, c -> prefs.edit().putBoolean(key, c).apply() }
        }
        fun seek(label: String, key: String, lo: Int, hi: Int, def: Int, unit: String): View {
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dpi(6), 0, dpi(2)) }
            val tv = TextView(this)
            val sb = SeekBar(this)
            sb.max = hi - lo
            val cur = prefs.getInt(key, def).coerceIn(lo, hi)
            sb.progress = cur - lo
            tv.text = "$label: $cur$unit"
            sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                    val v = p + lo
                    tv.text = "$label: $v$unit"
                    if (fromUser) prefs.edit().putInt(key, v).apply()
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
            box.addView(tv); box.addView(sb)
            return box
        }
        fun radios(key: String, options: List<String>, def: Int): RadioGroup {
            val rg = RadioGroup(this)
            options.forEachIndexed { i, t ->
                rg.addView(RadioButton(this).apply { text = t; id = 1000 + i; isChecked = prefs.getInt(key, def) == i })
            }
            rg.setOnCheckedChangeListener { _, id -> prefs.edit().putInt(key, id - 1000).apply() }
            return rg
        }

        add(TextView(this).apply { text = "Configurações do app"; textSize = 22f })
        val un = prefs.getString("last_unexpected", "") ?: ""
        if (un.isNotEmpty()) add(TextView(this).apply { text = un; textSize = 13f; setTextColor(0xFFC62828.toInt()); setPadding(0, dpi(8), 0, 0) })

        // ---- log e diagnóstico ----
        add(header("LOG E DIAGNÓSTICO"))
        add(sw("Gravar log de eventos", "log_on", true))
        add(note("Arquivo: ${Logger.path()}\nO log registra eventos do sistema e do app (início, parada, Shizuku, ADB, memória). Não registra o que você aperta."))
        add(btn("Ver log") { showLog() })
        add(btn("Compartilhar log") { share("Log do Gamepad Overlay", Logger.tail(300)) })
        add(btn("Copiar diagnóstico") { copy(Diag.report(this)) })
        add(btn("Limpar log") { Logger.clear(); toast("Log limpo") })

        // ---- proteção contra encerramento ----
        add(header("PROTEÇÃO CONTRA ENCERRAMENTO"))
        status = TextView(this).apply { textSize = 13f; setPadding(0, 0, 0, dpi(6)) }
        add(status)
        add(btn("Isentar da otimização de bateria") {
            try {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                try { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                catch (_: Exception) { toast("Não consegui abrir essa tela") }
            }
        })
        add(btn("Abrir Info do app") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })
        add(btn("Inicialização automática (MIUI)") {
            try {
                startActivity(Intent().setComponent(ComponentName("com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity")))
            } catch (_: Exception) {
                toast("Não achei essa tela. Procure em Segurança → Permissões → Inicialização automática")
            }
        })
        add(btn("Abrir Shizuku") {
            val i = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
            if (i != null) startActivity(i) else toast("Shizuku não encontrado")
        })
        add(sw("Reconectar as teclas sozinho se o processo cair", "auto_reconnect", true))
        add(note("Dica MIUI: na lista de apps recentes, segure o card do Gamepad Overlay e toque no cadeado para travá-lo. " +
            "Em Info do app → Economia de bateria, escolha \"Sem restrições\"."))

        // ---- saída dos botões ----
        add(header("SAÍDA DOS BOTÕES"))
        add(radios("outmode", listOf(
            "Automática (controle virtual no navegador do app, teclas nos outros apps)",
            "Sempre teclas (Shizuku)",
            "Sempre controle virtual"), 0))
        add(btn("Restaurar todos os presets") {
            AlertDialog.Builder(this).setTitle("Restaurar todos os presets?")
                .setMessage("Posições, tamanhos e teclas que você mudou voltam ao padrão (vertical e horizontal).")
                .setPositiveButton("Restaurar") { _, _ ->
                    val ed = prefs.edit()
                    prefs.all.keys.filter { it.startsWith("layout") }.forEach { ed.remove(it) }
                    ed.apply()
                    Logger.log("presets restaurados pelas configurações do app")
                    toast("Restaurado. Reinicie o gamepad.")
                }.setNegativeButton("Cancelar", null).show()
        })
        add(btn("Reiniciar gamepad") { restartGamepad() })

        // ---- sensação ----
        add(header("SENSAÇÃO DOS BOTÕES"))
        add(sw("Mostrar nomes nos botões", "show_labels", true))
        add(seek("Vibração ao tocar (0 = desligada)", "vibe", 0, 3, 0, ""))
        add(seek("Opacidade dos botões", "opacity", 30, 100, 100, "%"))
        add(seek("Zona morta do analógico (modo controle virtual)", "stick_dz", 0, 40, 8, "%"))
        add(seek("Inclinação para virar tecla (analógico em modo teclas)", "stick_th", 20, 70, 40, "%"))
        add(seek("Área de toque padrão de botões novos", "pad_default", 0, 24, 6, " dp"))
        add(note("Vibração, zona morta e inclinação valem na hora. Os demais valem ao reiniciar o gamepad."))

        // ---- layouts ----
        add(header("LAYOUTS"))
        add(btn("Exportar layouts (copia e compartilha)") { exportLayouts() })
        add(btn("Importar layouts da área de transferência") { importLayouts() })

        // ---- navegador ----
        add(header("NAVEGADOR DO APP"))
        home = EditText(this).apply {
            setSingleLine(true); hint = "Página inicial (vazio = última página)"
            setText(prefs.getString("browser_home", "") ?: "")
        }
        add(home)
        add(sw("Modo computador (site para desktop)", "desktop_mode", false))
        add(note("Nome do controle virtual (alguns jogos escolhem o mapa de botões por ele):"))
        add(radios("pad_id", listOf("Xbox 360", "PlayStation", "Genérico"), 0))
        add(btn("Limpar cookies e cache do navegador") {
            CookieManager.getInstance().removeAllCookies(null)
            WebStorage.getInstance().deleteAllData()
            try { val w = WebView(this); w.clearCache(true); w.destroy() } catch (_: Throwable) {}
            toast("Cookies e cache limpos")
        })

        // ---- sobre ----
        add(header("SOBRE"))
        add(note("Gamepad Overlay ${Diag.appVersion(this)} · WebView ${Diag.webViewVersion()}"))

        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() { super.onResume(); hd.post(tick) }

    override fun onPause() {
        hd.removeCallbacks(tick)
        prefs.edit().putString("browser_home", home.text.toString().trim()).apply()
        super.onPause()
    }

    private fun refreshStatus() {
        fun yn(b: Boolean) = if (b) "✔" else "✘"
        status.text = "Otimização de bateria desativada para o app: ${yn(Diag.batteryIgnored(this))}\n" +
            "Depuração USB (ADB): ${if (Diag.adbOn(this)) "ligada" else "desligada"}\n" +
            "Shizuku rodando: ${yn(Diag.shizukuRunning())} · permissão: ${yn(Diag.shizukuPerm())}\n" +
            "${KeyInjector.status} · gamepad: ${if (OverlayService.alive) "ativo" else "parado"}"
    }

    private fun showLog() {
        val t = Logger.tail(200).ifEmpty { "(log vazio)" }
        val tv = TextView(this).apply {
            text = t; textSize = 11f; typeface = Typeface.MONOSPACE; setPadding(24, 16, 24, 16)
            setTextIsSelectable(true)
        }
        AlertDialog.Builder(this).setTitle("Log (últimas linhas)")
            .setView(ScrollView(this).apply { addView(tv) })
            .setPositiveButton("Fechar", null)
            .setNeutralButton("Copiar") { _, _ -> copy(t) }
            .show()
    }

    private fun restartGamepad() {
        if (!Settings.canDrawOverlays(this)) { toast("Permita a sobreposição na tela inicial do app"); return }
        stopService(Intent(this, OverlayService::class.java))
        hd.postDelayed({ startForegroundService(Intent(this, OverlayService::class.java)) }, 700)
    }

    private fun exportLayouts() {
        val o = JSONObject()
        prefs.all.forEach { (k, v) -> if (k.startsWith("layout2_") && v is String) o.put(k, v) }
        if (o.length() == 0) { toast("Nenhum layout salvo ainda"); return }
        val s = o.toString()
        copy(s)
        share("Layouts do Gamepad Overlay", s)
    }

    private fun importLayouts() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val txt = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString() ?: ""
        try {
            val o = JSONObject(txt)
            var n = 0
            val ed = prefs.edit()
            o.keys().forEach { k ->
                if (k.startsWith("layout2_")) {
                    val v = o.getString(k)
                    JSONArray(v) // valida
                    ed.putString(k, v); n++
                }
            }
            ed.apply()
            toast(if (n > 0) "$n layouts importados. Reinicie o gamepad." else "Nada para importar")
            if (n > 0) Logger.log("layouts importados: $n")
        } catch (_: Exception) {
            toast("O texto copiado não é um layout válido")
        }
    }
}
