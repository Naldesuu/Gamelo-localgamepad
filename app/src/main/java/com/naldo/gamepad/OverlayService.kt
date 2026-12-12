package com.naldo.gamepad

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.min

class BtnView(ctx: Context, val b: Btn) : View(ctx) {
    var down = false
    var sel = false
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun shape(c: Canvas, r: RectF) {
        when (b.shape) {
            0 -> c.drawOval(r, p)
            3 -> c.drawRoundRect(r, r.height() * 0.2f, r.height() * 0.2f, p)
            else -> c.drawRoundRect(r, r.height() / 2.2f, r.height() / 2.2f, p)
        }
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = RectF(4f, 4f, w - 4f, h - 4f)
        p.style = Paint.Style.FILL
        p.color = if (down) 0xEEFFFFFF.toInt() else 0x99202020.toInt()
        shape(c, r)
        p.style = Paint.Style.STROKE
        p.strokeWidth = if (sel) 8f else 3f
        p.color = if (sel) 0xFFFFC107.toInt() else 0xCCFFFFFF.toInt()
        shape(c, r)
        p.style = Paint.Style.FILL
        p.color = if (down) Color.BLACK else Color.WHITE
        p.textAlign = Paint.Align.CENTER
        p.textSize = min(w, h) * 0.45f
        while (p.measureText(b.l) > w * 0.85f && p.textSize > 8f) p.textSize -= 1f
        c.drawText(b.l, w / 2f, h / 2f - (p.descent() + p.ascent()) / 2f, p)
    }
}

class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var prefs: SharedPreferences
    private val hd = Handler(Looper.getMainLooper())
    private var dens = 1f

    private var layout = mutableListOf<Btn>()
    private val views = mutableMapOf<String, BtnView>()
    private val lps = mutableMapOf<String, WindowManager.LayoutParams>()
    private val markers = mutableMapOf<String, View>()
    private var bar: View? = null
    private var mini: View? = null
    private var panel: View? = null
    private var menu: View? = null
    private var calib: View? = null
    private var picker: View? = null
    private val held = mutableSetOf<Int>()
    private var selLabel: TextView? = null

    private var presetId = "ps"
    private var edit = false
    private var selected: String? = null
    private var dragDX = 0f
    private var dragDY = 0f
    private val nextFire = mutableMapOf<String, Long>()

    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, f: Int, s: Int) = START_STICKY

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs = getSharedPreferences("gp", MODE_PRIVATE)
        dens = resources.displayMetrics.density
        startFg()
        KeyInjector.start(this)
        presetId = prefs.getString("preset", "ps") ?: "ps"
        buildBar()
        loadPreset(presetId, false)
        hd.post(loop)
    }

    override fun onDestroy() {
        hd.removeCallbacks(loop)
        releaseAll()
        clearButtons()
        listOf(bar, mini, panel, menu, calib, picker).forEach { v -> v?.let { rm(it) } }
        KeyInjector.stop()
        super.onDestroy()
    }

    // ---------- util ----------
    private fun dp(v: Int) = (v * dens).toInt()
    private fun rm(v: View) { try { wm.removeView(v) } catch (_: Exception) {} }
    private fun bg(color: Int, radius: Float) = GradientDrawable().apply { setColor(color); cornerRadius = radius * dens }

    private fun wlp(w: Int, h: Int, x: Int, y: Int, extra: Int = 0) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_SPLIT_TOUCH or extra,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START; this.x = x; this.y = y }

    private fun startFg() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("gp", "Gamepad", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "gp").setContentTitle("Gamepad ativo")
            .setSmallIcon(android.R.drawable.ic_media_play).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
    }

    // ---------- loop de toques (segurar = repetir) ----------
    private val loop = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            val pts = ArrayList<Pair<Float, Float>>()
            for ((id, t) in nextFire) {
                if (t <= now) {
                    val b = layout.firstOrNull { it.id == id }
                    if (b != null && b.tx >= 0f) pts.add(b.tx to b.ty)
                    nextFire[id] = now + (if (t == 0L) 300L else 90L)
                }
            }
            if (pts.isNotEmpty()) TouchService.tap(pts)
            hd.postDelayed(this, 16)
        }
    }

    // ---------- layout / presets ----------
    private fun loadPreset(id: String, reset: Boolean) {
        presetId = id
        clearButtons()
        val saved = if (reset) null else prefs.getString("layout_$id", null)
        layout = if (saved != null) parse(saved) else Presets.build(id, resources.displayMetrics, dens)
        layout.forEach { addBtn(it) }
        if (edit) showMarkers()
        refreshSel()
    }

    private fun parse(s: String): MutableList<Btn> {
        val a = JSONArray(s)
        val out = mutableListOf<Btn>()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            out.add(Btn(o.getString("id"), o.getString("l"), o.getInt("x"), o.getInt("y"), o.getInt("s"),
                o.getInt("shape"), o.getDouble("tx").toFloat(), o.getDouble("ty").toFloat(),
                if (o.has("k")) o.getInt("k") else Presets.defaultKey(presetId, o.getString("id")),
                o.optDouble("wu", 1.0).toFloat()))
        }
        return out
    }

    private fun save() {
        val a = JSONArray()
        layout.forEach {
            a.put(JSONObject().put("id", it.id).put("l", it.l).put("x", it.x).put("y", it.y)
                .put("s", it.s).put("shape", it.shape).put("tx", it.tx.toDouble()).put("ty", it.ty.toDouble()).put("k", it.key).put("wu", it.wu.toDouble()))
        }
        prefs.edit().putString("layout_$presetId", a.toString()).apply()
    }

    private fun clearButtons() {
        releaseAll()
        views.values.forEach { rm(it) }
        views.clear(); lps.clear(); nextFire.clear()
        hideMarkers()
    }

    private fun addBtn(b: Btn) {
        val v = BtnView(this, b)
        val lp = wlp(b.w, b.hh, b.x, b.y)
        v.setOnTouchListener { _, e -> onBtn(b, v, lp, e) }
        wm.addView(v, lp)
        views[b.id] = v; lps[b.id] = lp
    }

    private fun onBtn(b: Btn, v: BtnView, lp: WindowManager.LayoutParams, e: MotionEvent): Boolean {
        if (edit) {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { selected = b.id; dragDX = lp.x - e.rawX; dragDY = lp.y - e.rawY; refreshSel() }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = (e.rawX + dragDX).toInt(); lp.y = (e.rawY + dragDY).toInt()
                    wm.updateViewLayout(v, lp); b.x = lp.x; b.y = lp.y
                }
                MotionEvent.ACTION_UP -> save()
            }
            return true
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                v.down = true; v.invalidate()
                if (b.key != 0 && held.add(b.key)) KeyInjector.send(b.key, true)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                v.down = false; v.invalidate()
                if (b.key != 0 && held.remove(b.key)) KeyInjector.send(b.key, false)
            }
        }
        return true
    }

    // ---------- barra superior ----------
    private fun buildBar() {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; background = bg(0xCC000000.toInt(), 24f) }
        val lp = wlp(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, dp(8), dp(8))
        fun tv(t: String, f: (() -> Unit)?) = TextView(this).apply {
            text = t; textSize = 20f; setTextColor(Color.WHITE)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            if (f != null) setOnClickListener { f() }
        }
        val handle = tv("⠿", null)
        var dx = 0f
        var dy = 0f
        handle.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dx = lp.x - e.rawX; dy = lp.y - e.rawY }
                MotionEvent.ACTION_MOVE -> { lp.x = (e.rawX + dx).toInt(); lp.y = (e.rawY + dy).toInt(); wm.updateViewLayout(row, lp) }
            }
            true
        }
        row.addView(handle)
        row.addView(tv("✎") { setEdit(!edit) })
        row.addView(tv("▦") { toggleMenu() })
        row.addView(tv("—") { setMin(true) })
        row.addView(tv("✕") { stopSelf() })
        wm.addView(row, lp)
        bar = row
    }

    // ---------- minimizar ----------
    private fun setMin(on: Boolean) {
        val vis = if (on) View.GONE else View.VISIBLE
        if (on) { setEdit(false); hideMenu(); releaseAll() }
        bar?.visibility = vis
        views.values.forEach { it.visibility = vis }
        if (on) showMini() else hideMini()
    }

    private fun showMini() {
        hideMini()
        val t = TextView(this).apply {
            text = "🎮"; textSize = 24f; gravity = Gravity.CENTER; background = bg(0xCC202020.toInt(), 100f)
        }
        val lp = wlp(dp(52), dp(52), prefs.getInt("mx", dp(16)), prefs.getInt("my", dp(200)))
        var dx = 0f
        var dy = 0f
        var sx = 0f
        var sy = 0f
        var moved = false
        t.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dx = lp.x - e.rawX; dy = lp.y - e.rawY; sx = e.rawX; sy = e.rawY; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.rawX - sx) > dp(8) || abs(e.rawY - sy) > dp(8)) moved = true
                    if (moved) { lp.x = (e.rawX + dx).toInt(); lp.y = (e.rawY + dy).toInt(); wm.updateViewLayout(t, lp) }
                }
                MotionEvent.ACTION_UP -> {
                    prefs.edit().putInt("mx", lp.x).putInt("my", lp.y).apply()
                    if (!moved) setMin(false)
                }
            }
            true
        }
        wm.addView(t, lp)
        mini = t
    }

    private fun hideMini() { mini?.let { rm(it) }; mini = null }

    // ---------- menu de presets ----------
    private fun toggleMenu() {
        if (menu != null) { hideMenu(); return }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = bg(0xEE000000.toInt(), 16f)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        fun item(t: String, f: () -> Unit) = TextView(this).apply {
            text = t; textSize = 17f; setTextColor(Color.WHITE)
            setPadding(dp(16), dp(10), dp(16), dp(10)); setOnClickListener { f() }
        }
        Presets.all.forEach { p ->
            col.addView(item((if (p.id == presetId) "● " else "○ ") + p.name) {
                prefs.edit().putString("preset", p.id).apply()
                loadPreset(p.id, false); hideMenu()
            })
        }
        col.addView(item("↺ Restaurar posições deste preset") { loadPreset(presetId, true); save(); hideMenu() })
        col.addView(item("Fechar") { hideMenu() })
        val sv = ScrollView(this).apply { addView(col) }
        val lp = wlp(dp(290), dp(340), 0, 0)
        lp.gravity = Gravity.CENTER
        wm.addView(sv, lp)
        menu = sv
    }

    private fun hideMenu() { menu?.let { rm(it) }; menu = null }

    // ---------- modo editar ----------
    private fun setEdit(on: Boolean) {
        edit = on
        selected = null
        if (on) { showPanel(); showMarkers() } else { hidePanel(); hideMarkers(); save() }
        refreshSel()
    }

    private fun selB() = layout.firstOrNull { it.id == selected }

    private fun refreshSel() {
        views.forEach { (id, v) -> v.sel = edit && id == selected; v.invalidate() }
        val b = selB()
        selLabel?.text = if (b == null) "Toque num botão para selecionar · arraste para mover"
        else "${b.l} · tecla: ${Keys.name(b.key)}"
    }

    private fun showPanel() {
        hidePanel()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = bg(0xEE000000.toInt(), 16f)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        selLabel = TextView(this).apply { setTextColor(Color.WHITE); textSize = 14f; gravity = Gravity.CENTER }
        col.addView(selLabel)
        fun ab(t: String, f: () -> Unit) = Button(this).apply {
            text = t; textSize = 12f; isAllCaps = false; minWidth = 0; minimumWidth = 0
            setOnClickListener { f() }
        }
        fun row(vararg bs: Button) = LinearLayout(this).apply { bs.forEach { addView(it) } }
        col.addView(row(ab("Tam −") { resizeSel(-8) }, ab("Tam +") { resizeSel(8) },
            ab("Tecla") { showKeyPicker() }))
        col.addView(row(ab("Todos −") { resizeAll(-6) }, ab("Todos +") { resizeAll(6) },
            ab("Pronto") { setEdit(false) }))
        val lp = wlp(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, 0, dp(8))
        lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        wm.addView(col, lp)
        panel = col
    }

    private fun hidePanel() { panel?.let { rm(it) }; panel = null; selLabel = null }

    private fun applySize(b: Btn) {
        val lp = lps[b.id] ?: return
        val v = views[b.id] ?: return
        lp.width = b.w; lp.height = b.hh
        wm.updateViewLayout(v, lp); v.invalidate()
    }

    private fun resizeSel(d: Int) {
        val b = selB() ?: return
        b.s = (b.s + dp(d)).coerceIn(dp(30), dp(200)); applySize(b); save()
    }

    private fun resizeAll(d: Int) {
        layout.forEach { it.s = (it.s + dp(d)).coerceIn(dp(30), dp(200)); applySize(it) }
        save()
    }

    private fun clearTarget() {
        val b = selB() ?: return
        b.tx = -1f; b.ty = -1f; showMarkers(); refreshSel(); save()
    }

    private fun calibrate() {
        val b = selB() ?: return
        val t = TextView(this).apply {
            text = "Toque na tela onde \"${b.l}\" deve tocar"
            setTextColor(Color.WHITE); setBackgroundColor(0x88000000.toInt())
            gravity = Gravity.CENTER; textSize = 18f
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
        t.setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_UP) {
                b.tx = e.rawX; b.ty = e.rawY
                rm(t); calib = null
                showMarkers(); refreshSel(); save()
            }
            true
        }
        wm.addView(t, lp)
        calib = t
    }

    private fun showMarkers() {
        hideMarkers()
        layout.filter { it.tx >= 0f }.forEach { b ->
            val m = TextView(this).apply {
                text = "✛ ${b.l}"; textSize = 12f; setTextColor(Color.YELLOW); setBackgroundColor(0x66000000)
            }
            val lp = wlp(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                (b.tx - dp(8)).toInt(), (b.ty - dp(10)).toInt(), WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
            wm.addView(m, lp)
            markers[b.id] = m
        }
    }

    private fun hideMarkers() { markers.values.forEach { rm(it) }; markers.clear() }

    private fun releaseAll() {
        held.forEach { KeyInjector.send(it, false) }
        held.clear()
    }

    private fun showKeyPicker() {
        if (selB() == null) return
        hidePicker()
        val grid = android.widget.GridLayout(this).apply {
            columnCount = 6; setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        Keys.all.forEach { k ->
            grid.addView(Button(this).apply {
                text = k.name; textSize = 12f; isAllCaps = false; minWidth = 0; minimumWidth = 0
                setPadding(dp(4), 0, dp(4), 0)
                setOnClickListener { selB()?.key = k.code; save(); refreshSel(); hidePicker() }
            })
        }
        val sv = ScrollView(this).apply { background = bg(0xEE000000.toInt(), 16f); addView(grid) }
        val lp = wlp(dp(340), dp(300), 0, 0)
        lp.gravity = Gravity.CENTER
        wm.addView(sv, lp)
        picker = sv
    }

    private fun hidePicker() { picker?.let { rm(it) }; picker = null }
}
