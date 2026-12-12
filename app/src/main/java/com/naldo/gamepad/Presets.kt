package com.naldo.gamepad

import android.util.DisplayMetrics
import android.view.KeyEvent as K
import kotlin.math.min

data class Btn(
    val id: String, val l: String, var x: Int, var y: Int, var s: Int, val shape: Int,
    var tx: Float = -1f, var ty: Float = -1f, var key: Int = 0, var wu: Float = 1f
) {
    // shape: 0 = redondo, 1 = retangular (gatilhos), 2 = pílula (start/select), 3 = tecla de teclado (largura = s * wu)
    val w: Int get() = when (shape) { 1 -> (s * 1.3f).toInt(); 2 -> (s * 1.6f).toInt(); 3 -> (s * wu).toInt(); else -> s }
    val hh: Int get() = when (shape) { 1 -> (s * 0.75f).toInt(); 2 -> (s * 0.5f).toInt(); else -> s }
}

/** name = rótulo, code = keycode do Android, scan = scancode Linux (evdev) — o navegador usa o scancode para event.code. */
class Key(val name: String, val code: Int, val scan: Int)

object Keys {
    val all: List<Key> = buildList {
        add(Key("—", 0, 0))
        val letters = intArrayOf(30, 48, 46, 32, 18, 33, 34, 35, 23, 36, 37, 38, 50, 49, 24, 25, 16, 19, 31, 20, 22, 47, 17, 45, 21, 44)
        for (i in 0..25) add(Key(('A' + i).toString(), K.KEYCODE_A + i, letters[i]))
        val digits = intArrayOf(11, 2, 3, 4, 5, 6, 7, 8, 9, 10)
        for (i in 0..9) add(Key(i.toString(), K.KEYCODE_0 + i, digits[i]))
        add(Key("↑", K.KEYCODE_DPAD_UP, 103)); add(Key("↓", K.KEYCODE_DPAD_DOWN, 108))
        add(Key("←", K.KEYCODE_DPAD_LEFT, 105)); add(Key("→", K.KEYCODE_DPAD_RIGHT, 106))
        add(Key("Enter", K.KEYCODE_ENTER, 28)); add(Key("Espaço", K.KEYCODE_SPACE, 57))
        add(Key("Shift", K.KEYCODE_SHIFT_LEFT, 42)); add(Key("Shift D", K.KEYCODE_SHIFT_RIGHT, 54))
        add(Key("Ctrl", K.KEYCODE_CTRL_LEFT, 29)); add(Key("Ctrl D", K.KEYCODE_CTRL_RIGHT, 97))
        add(Key("Alt", K.KEYCODE_ALT_LEFT, 56)); add(Key("Alt D", K.KEYCODE_ALT_RIGHT, 100))
        add(Key("Win", K.KEYCODE_META_LEFT, 125)); add(Key("Caps", K.KEYCODE_CAPS_LOCK, 58))
        add(Key("Tab", K.KEYCODE_TAB, 15)); add(Key("Esc", K.KEYCODE_ESCAPE, 1))
        add(Key("Bksp", K.KEYCODE_DEL, 14)); add(Key("Del", K.KEYCODE_FORWARD_DEL, 111))
        add(Key("Home", K.KEYCODE_MOVE_HOME, 102)); add(Key("End", K.KEYCODE_MOVE_END, 107))
        add(Key("PgUp", K.KEYCODE_PAGE_UP, 104)); add(Key("PgDn", K.KEYCODE_PAGE_DOWN, 109))
        add(Key("Ins", K.KEYCODE_INSERT, 110))
        add(Key("`", K.KEYCODE_GRAVE, 41)); add(Key("-", K.KEYCODE_MINUS, 12)); add(Key("=", K.KEYCODE_EQUALS, 13))
        add(Key("[", K.KEYCODE_LEFT_BRACKET, 26)); add(Key("]", K.KEYCODE_RIGHT_BRACKET, 27))
        add(Key("\\", K.KEYCODE_BACKSLASH, 43)); add(Key(";", K.KEYCODE_SEMICOLON, 39))
        add(Key("'", K.KEYCODE_APOSTROPHE, 40)); add(Key(",", K.KEYCODE_COMMA, 51))
        add(Key(".", K.KEYCODE_PERIOD, 52)); add(Key("/", K.KEYCODE_SLASH, 53))
        val fscan = intArrayOf(59, 60, 61, 62, 63, 64, 65, 66, 67, 68, 87, 88)
        for (i in 0..11) add(Key("F${i + 1}", K.KEYCODE_F1 + i, fscan[i]))
    }
    private val byCode: Map<Int, Key> = HashMap<Int, Key>().also { m -> all.forEach { if (!m.containsKey(it.code)) m[it.code] = it } }
    fun name(code: Int) = byCode[code]?.name ?: "?"
    fun scan(code: Int) = byCode[code]?.scan ?: 0
}

object Presets {
    class D(val l: String, val fx: Float, val fy: Float, val dx: Float = 0f, val dy: Float = 0f,
            val s: Int = 60, val shape: Int = 0, val key: Int = 0)
    class P(val id: String, val name: String, val d: List<D>)

    private fun dpad(fx: Float, fy: Float) = listOf(
        D("▲", fx, fy, 0f, -50f, key = K.KEYCODE_DPAD_UP), D("▼", fx, fy, 0f, 50f, key = K.KEYCODE_DPAD_DOWN),
        D("◀", fx, fy, -50f, 0f, key = K.KEYCODE_DPAD_LEFT), D("▶", fx, fy, 50f, 0f, key = K.KEYCODE_DPAD_RIGHT))
    // padrão de teclado dos emuladores (RetroArch): A=X, B=Z, X=S, Y=A, L=Q, R=W, Start=Enter, Select=Shift direito
    private fun face(fx: Float, fy: Float, t: String, r: String, b: String, l: String) = listOf(
        D(t, fx, fy, 0f, -50f, key = K.KEYCODE_S), D(r, fx, fy, 50f, 0f, key = K.KEYCODE_X),
        D(b, fx, fy, 0f, 50f, key = K.KEYCODE_Z), D(l, fx, fy, -50f, 0f, key = K.KEYCODE_A))
    private fun shoulders(l1: String, l2: String, r1: String, r2: String) = listOf(
        D(l1, 0.08f, 0.32f, shape = 1, key = K.KEYCODE_Q), D(l2, 0.08f, 0.12f, shape = 1, key = K.KEYCODE_E),
        D(r1, 0.92f, 0.32f, shape = 1, key = K.KEYCODE_W), D(r2, 0.92f, 0.12f, shape = 1, key = K.KEYCODE_R))
    private fun mid(a: String, b: String) = listOf(
        D(a, 0.40f, 0.88f, s = 48, shape = 2, key = K.KEYCODE_SHIFT_RIGHT),
        D(b, 0.60f, 0.88f, s = 48, shape = 2, key = K.KEYCODE_ENTER))

    val all: List<P> = listOf(
        P("ps", "PlayStation", dpad(.18f, .62f) + face(.82f, .62f, "△", "○", "✕", "□") +
            shoulders("L1", "L2", "R1", "R2") + mid("Select", "Start")),
        P("xbox", "Xbox", dpad(.18f, .62f) + face(.82f, .62f, "Y", "B", "A", "X") +
            shoulders("LB", "LT", "RB", "RT") + mid("View", "Menu")),
        P("switch", "Nintendo Switch", dpad(.18f, .62f) + face(.82f, .62f, "X", "A", "B", "Y") +
            shoulders("L", "ZL", "R", "ZR") + mid("−", "+")),
        P("snes", "Super Nintendo", dpad(.18f, .62f) + face(.82f, .62f, "X", "A", "B", "Y") +
            listOf(D("L", .08f, .12f, shape = 1, key = K.KEYCODE_Q), D("R", .92f, .12f, shape = 1, key = K.KEYCODE_W)) +
            mid("Select", "Start")),
        P("nes", "NES", dpad(.18f, .62f) +
            listOf(D("B", .76f, .66f, key = K.KEYCODE_Z), D("A", .90f, .58f, key = K.KEYCODE_X)) + mid("Select", "Start")),
        P("md", "Mega Drive", dpad(.18f, .62f) +
            listOf(D("A", .70f, .68f, key = K.KEYCODE_Z), D("B", .82f, .60f, key = K.KEYCODE_X),
                D("C", .94f, .52f, key = K.KEYCODE_C),
                D("Start", .50f, .88f, s = 48, shape = 2, key = K.KEYCODE_ENTER))),
        P("gh", "Guitar Hero", listOf(
            D("G", .15f, .80f, key = K.KEYCODE_A), D("R", .30f, .80f, key = K.KEYCODE_S),
            D("Y", .45f, .80f, key = K.KEYCODE_D), D("B", .60f, .80f, key = K.KEYCODE_F),
            D("O", .75f, .80f, key = K.KEYCODE_G),
            D("Strum▲", .90f, .50f, shape = 1, key = K.KEYCODE_DPAD_UP),
            D("Strum▼", .90f, .78f, shape = 1, key = K.KEYCODE_DPAD_DOWN),
            D("Start", .50f, .14f, s = 48, shape = 2, key = K.KEYCODE_ENTER),
            D("Star", .90f, .14f, s = 48, shape = 2, key = K.KEYCODE_SPACE))),
        P("kb", "Teclado (WASD)", listOf(
            D("W", .14f, .45f, key = K.KEYCODE_W), D("A", .07f, .65f, key = K.KEYCODE_A),
            D("S", .14f, .85f, key = K.KEYCODE_S), D("D", .21f, .65f, key = K.KEYCODE_D),
            D("Espaço", .86f, .80f, shape = 1, key = K.KEYCODE_SPACE),
            D("Shift", .72f, .80f, shape = 1, key = K.KEYCODE_SHIFT_LEFT),
            D("E", .90f, .50f, key = K.KEYCODE_E), D("Q", .78f, .50f, key = K.KEYCODE_Q))),
        P("kb70", "Teclado 70%", emptyList())
    )

    fun defaultKey(pid: String, label: String): Int =
        all.firstOrNull { it.id == pid }?.d?.firstOrNull { it.l == label }?.key ?: 0

    // ---------- teclado 70% (F-row + 65%: setas e coluna PgUp/PgDn/Home/End) ----------
    private class KK(val label: String, val key: Int, val wu: Float = 1f, val gap: Float = 0f)

    private fun kbRows(): List<List<KK>> {
        fun ltr(s: String) = s.map { KK(it.toString(), K.KEYCODE_A + (it - 'A')) }
        val r0 = listOf(KK("Esc", K.KEYCODE_ESCAPE)) + (1..12).map { KK("F$it", K.KEYCODE_F1 + it - 1) } +
            KK("Del", K.KEYCODE_FORWARD_DEL, gap = 2f)
        val r1 = listOf(KK("`", K.KEYCODE_GRAVE)) + "1234567890".map { KK(it.toString(), K.KEYCODE_0 + (it - '0')) } +
            listOf(KK("-", K.KEYCODE_MINUS), KK("=", K.KEYCODE_EQUALS), KK("⌫", K.KEYCODE_DEL, 2f), KK("PgUp", K.KEYCODE_PAGE_UP))
        val r2 = listOf(KK("Tab", K.KEYCODE_TAB, 1.5f)) + ltr("QWERTYUIOP") +
            listOf(KK("[", K.KEYCODE_LEFT_BRACKET), KK("]", K.KEYCODE_RIGHT_BRACKET),
                KK("\\", K.KEYCODE_BACKSLASH, 1.5f), KK("PgDn", K.KEYCODE_PAGE_DOWN))
        val r3 = listOf(KK("Caps", K.KEYCODE_CAPS_LOCK, 1.75f)) + ltr("ASDFGHJKL") +
            listOf(KK(";", K.KEYCODE_SEMICOLON), KK("'", K.KEYCODE_APOSTROPHE),
                KK("Enter", K.KEYCODE_ENTER, 2.25f), KK("Home", K.KEYCODE_MOVE_HOME))
        val r4 = listOf(KK("Shift", K.KEYCODE_SHIFT_LEFT, 2.25f)) + ltr("ZXCVBNM") +
            listOf(KK(",", K.KEYCODE_COMMA), KK(".", K.KEYCODE_PERIOD), KK("/", K.KEYCODE_SLASH),
                KK("Shift", K.KEYCODE_SHIFT_RIGHT, 1.75f), KK("▲", K.KEYCODE_DPAD_UP), KK("End", K.KEYCODE_MOVE_END))
        val r5 = listOf(KK("Ctrl", K.KEYCODE_CTRL_LEFT, 1.25f), KK("Win", K.KEYCODE_META_LEFT, 1.25f),
            KK("Alt", K.KEYCODE_ALT_LEFT, 1.25f), KK("Space", K.KEYCODE_SPACE, 6.25f),
            KK("Alt", K.KEYCODE_ALT_RIGHT), KK("Ctrl", K.KEYCODE_CTRL_RIGHT),
            KK("◀", K.KEYCODE_DPAD_LEFT, gap = 1f), KK("▼", K.KEYCODE_DPAD_DOWN), KK("▶", K.KEYCODE_DPAD_RIGHT))
        return listOf(r0, r1, r2, r3, r4, r5)
    }

    private fun buildKb(dm: DisplayMetrics): MutableList<Btn> {
        val u = min(dm.widthPixels * 0.94f / 16f, dm.heightPixels * 0.5f / 6f)
        val s = (u * 0.92f).toInt()
        val x0 = (dm.widthPixels - 16f * u) / 2f
        val y0 = dm.heightPixels - 6f * u - u * 0.3f
        val out = mutableListOf<Btn>()
        kbRows().forEachIndexed { r, row ->
            var col = 0f
            row.forEachIndexed { i, k ->
                col += k.gap
                val b = Btn("r${r}c$i", k.label, 0, 0, s, 3, key = k.key, wu = k.wu)
                b.x = (x0 + col * u + (u * k.wu - b.w) / 2f).toInt()
                b.y = (y0 + r * u + (u - b.hh) / 2f).toInt()
                out.add(b)
                col += k.wu
            }
        }
        return out
    }

    fun build(id: String, dm: DisplayMetrics, dens: Float): MutableList<Btn> {
        if (id == "kb70") return buildKb(dm)
        val p = all.firstOrNull { it.id == id } ?: all[0]
        return p.d.map { d ->
            val b = Btn(d.l, d.l, 0, 0, (d.s * dens).toInt(), d.shape, key = d.key)
            b.x = (d.fx * dm.widthPixels + d.dx * dens - b.w / 2).toInt()
            b.y = (d.fy * dm.heightPixels + d.dy * dens - b.hh / 2).toInt()
            b
        }.toMutableList()
    }
}
