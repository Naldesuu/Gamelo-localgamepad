package com.naldo.gamepad

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import rikka.shizuku.Shizuku

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var warn: TextView
    private val hd = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() { refresh(); hd.postDelayed(this, 1000) }
    }
    private val shizukuListener = Shizuku.OnRequestPermissionResultListener { _, result ->
        if (result == PackageManager.PERMISSION_GRANTED) KeyInjector.start(this)
        runOnUiThread { refresh() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val d = resources.displayMetrics.density
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * d).toInt(), (24 * d).toInt(), (20 * d).toInt(), (24 * d).toInt())
        }
        fun add(v: android.view.View) = root.addView(v)
        fun btn(t: String, f: () -> Unit) = Button(this).apply {
            text = t; isAllCaps = false; setOnClickListener { f() }
        }

        add(TextView(this).apply { text = "Gamepad Overlay"; textSize = 24f })
        status = TextView(this).apply { textSize = 15f; setPadding(0, (12 * d).toInt(), 0, (12 * d).toInt()) }
        add(status)
        warn = TextView(this).apply {
            textSize = 13f; setTextColor(0xFFC62828.toInt()); visibility = android.view.View.GONE
            setPadding(0, 0, 0, (8 * d).toInt())
            setOnClickListener {
                getSharedPreferences("gp", MODE_PRIVATE).edit().remove("last_unexpected").apply()
                visibility = android.view.View.GONE
            }
        }
        add(warn)
        add(btn("1. Permitir sobreposição na tela") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        add(btn("2. Ativar teclas reais (Shizuku)") { ensureShizuku() })
        add(btn("3. Iniciar gamepad") {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Permita a sobreposição primeiro", Toast.LENGTH_SHORT).show()
            } else startForegroundService(Intent(this, OverlayService::class.java))
        })
        add(btn("Parar gamepad") { stopService(Intent(this, OverlayService::class.java)) })
        add(btn("Navegador do app (controle virtual com analógicos)") {
            startActivity(Intent(this, BrowserActivity::class.java))
        })
        add(btn("⚙ Configurações do app (log, diagnóstico, proteção…)") {
            startActivity(Intent(this, SettingsActivity::class.java))
        })
        add(TextView(this).apply {
            textSize = 13f
            setPadding(0, (16 * d).toInt(), 0, 0)
            text = "Como funciona: cada botão envia uma tecla real do teclado para o app que está " +
                "em foco (ex.: o navegador). O Android só permite isso por meio do Shizuku.\n\n" +
                "Configurar o Shizuku (uma vez, e de novo após reiniciar o celular):\n" +
                "• Instale o app Shizuku.\n" +
                "• Ative Opções do desenvolvedor → Depuração sem fio (precisa de Wi-Fi).\n" +
                "• No Shizuku, toque em \"Iniciar via Depuração sem fio\" e faça o pareamento.\n" +
                "• Volte aqui e toque em \"Ativar teclas reais\" e permita.\n\n" +
                "Barra: ⠿ move · ✎ edita · ▦ presets · 👁 esconde/mostra os botões · ⚙ configurações · — minimiza só a barra " +
                "(vira o ícone 🎮, arraste para mover) · ✕ fecha.\n" +
                "Editar: arraste no vazio para selecionar vários botões (como no Steam Link); arraste um botão " +
                "selecionado para mover o grupo. Tam −/+ muda o tamanho; Toque −/+ aumenta/diminui a área de toque " +
                "(destacada em azul no botão selecionado) além do desenho; Tecla troca a tecla de 1 botão " +
                "(no analógico escolhe ↑ ↓ ← → ou o clique); Ocultar esconde só os botões selecionados; " +
                "↺ Padrão restaura o preset (só da orientação atual). O painel também se move pelo ⠿.\n" +
                "O layout é salvo separadamente na vertical e na horizontal.\n" +
                "Navegador do app: o jogo enxerga um controle de verdade (botões e analógicos como eixos), " +
                "sem Shizuku. Abra o navegador, depois toque em 🎮 nele para iniciar o gamepad. " +
                "Em ⚙ (barra) ficam: saída dos botões (automática = controle virtual quando o navegador do app " +
                "está na frente e teclas nos outros apps; sempre teclas; sempre controle virtual), restaurar presets, " +
                "trazer a barra de volta e reconectar as teclas do Shizuku. " +
                "\"Pad\" no painel de edição troca o botão/eixo do controle de cada botão.\n" +
                "Toque na tela do jogo uma vez para ele receber o foco do teclado."
        })
        setContentView(ScrollView(this).apply { addView(root) })

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        Shizuku.addRequestPermissionResultListener(shizukuListener)
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(shizukuListener)
        super.onDestroy()
    }

    override fun onResume() { super.onResume(); checkUnexpected(); hd.post(tick) }

    // se o serviço estava marcado como ativo mas o processo morreu, o sistema o encerrou sem aviso
    private fun checkUnexpected() {
        val p = getSharedPreferences("gp", MODE_PRIVATE)
        if (p.getBoolean("running", false) && !OverlayService.alive) {
            val msg = "⚠ O gamepad foi encerrado sem aviso. Último sinal: ${Logger.time(p.getLong("hb", 0L))}"
            p.edit().putBoolean("running", false).putString("last_unexpected", msg).apply()
            Logger.log(msg)
        }
        val m = p.getString("last_unexpected", "") ?: ""
        warn.text = if (m.isEmpty()) "" else "$m\n(toque para dispensar)"
        warn.visibility = if (m.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
    }
    override fun onPause() { hd.removeCallbacks(tick); super.onPause() }

    private fun ensureShizuku() {
        if (!Shizuku.pingBinder()) {
            Toast.makeText(this, "Abra o Shizuku e inicie o serviço primeiro", Toast.LENGTH_LONG).show()
            return
        }
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            Shizuku.requestPermission(10)
            return
        }
        KeyInjector.start(this)
        refresh()
    }

    private fun refresh() {
        val o = if (Settings.canDrawOverlays(this)) "✔" else "✘"
        status.text = "Sobreposição: $o\n${KeyInjector.status}"
    }
}
