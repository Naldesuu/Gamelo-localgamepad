package com.naldo.gamepad

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

/** Simula toques locais (qualquer app/navegador) nas coordenadas definidas por botão. */
class TouchService : AccessibilityService() {
    companion object {
        @Volatile var inst: TouchService? = null
        fun tap(points: List<Pair<Float, Float>>) { inst?.doTap(points) }
    }

    override fun onServiceConnected() { inst = this }
    override fun onUnbind(intent: Intent?): Boolean { inst = null; return super.onUnbind(intent) }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    private fun doTap(points: List<Pair<Float, Float>>) {
        val g = GestureDescription.Builder()
        for ((x, y) in points.take(10)) {
            val p = Path().apply { moveTo(x, y); lineTo(x + 1f, y) }
            g.addStroke(GestureDescription.StrokeDescription(p, 0, 40))
        }
        dispatchGesture(g.build(), null, null)
    }
}
