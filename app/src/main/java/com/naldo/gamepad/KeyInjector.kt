package com.naldo.gamepad

import android.content.Context
import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import java.io.OutputStream

/** Abre (via Shizuku) um processo shell que injeta teclas reais no Android. */
object KeyInjector {
    @Volatile var status = "Teclas: desligado"
    @Volatile var ready = false
    private var proc: Process? = null
    private var out: OutputStream? = null

    fun start(ctx: Context) {
        if (ready) return
        stop()
        try {
            if (!Shizuku.pingBinder()) { status = "Teclas: Shizuku não está rodando"; return }
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                status = "Teclas: falta permissão do Shizuku"; return
            }
            val m = Shizuku::class.java.getDeclaredMethod(
                "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java)
            m.isAccessible = true
            val cmd = arrayOf("sh", "-c",
                "CLASSPATH=${ctx.applicationInfo.sourceDir} exec app_process /system/bin com.naldo.gamepad.Injector")
            val p = m.invoke(null, cmd, null, null) as Process
            proc = p
            out = p.outputStream
            status = "Teclas: iniciando…"
            Thread {
                try {
                    p.inputStream.bufferedReader().forEachLine { l ->
                        if (l.startsWith("READY")) { ready = true; status = "Teclas: pronto ✔" }
                        else status = "Teclas: $l"
                    }
                } catch (_: Exception) {}
                if (proc === p) { ready = false; if (!status.contains("ERR")) status = "Teclas: processo encerrou" }
            }.start()
            Thread {
                try {
                    p.errorStream.bufferedReader().forEachLine { l -> if (!ready) status = "Teclas erro: $l" }
                } catch (_: Exception) {}
            }.start()
        } catch (t: Throwable) {
            status = "Teclas erro: ${t.javaClass.simpleName} ${t.message}"
        }
    }

    fun send(code: Int, down: Boolean) {
        if (!ready) return
        try {
            out?.write(("${if (down) "D" else "U"} $code ${Keys.scan(code)}\n").toByteArray())
            out?.flush()
        } catch (_: Exception) {
            ready = false; status = "Teclas: conexão perdida"
        }
    }

    fun stop() {
        ready = false
        try { out?.close() } catch (_: Exception) {}
        try { proc?.destroy() } catch (_: Exception) {}
        proc = null; out = null
        status = "Teclas: desligado"
    }
}
