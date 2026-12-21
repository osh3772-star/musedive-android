// Copyright 2026 osh3772-star
// SPDX-License-Identifier: Apache-2.0
// Added in this fork (MuseDive KR).

package gg.neighbor.musedive.safety

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import gg.neighbor.musedive.R
import gg.neighbor.musedive.a11y.PilotAccessibilityService
import gg.neighbor.musedive.core.command.Ask
import gg.neighbor.musedive.core.command.JudgePolicy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * "Really do this?" above every app, as an accessibility overlay. Only a finger answers it: the command queue
 * holds this one command while the card is up, so no gesture of Muse's can run, and none can press it.
 * No answer within 20 seconds, Stop, or the service going away all count as no.
 */
object ConfirmCard {
    private const val TIMEOUT_MS = 20_000L

    suspend fun ask(ask: Ask): Boolean {
        val service = PilotAccessibilityService.current ?: return false
        val yes = withContext(Dispatchers.Main) {
            val answer = CompletableDeferred<Boolean>()
            val wm = service.getSystemService(WindowManager::class.java)
            val card = build(service, ask, answer)
            try {
                wm.addView(card, params())
            } catch (_: Exception) {
                return@withContext false
            }
            try {
                withTimeoutOrNull(TIMEOUT_MS) { answer.await() } ?: false
            } finally {
                runCatching { wm.removeViewImmediate(card) }
            }
        }
        if (yes) delay(150) // let the app underneath become the active window again
        return yes
    }

    private fun params() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.BOTTOM
        title = "MuseDive KR confirm"
    }

    private fun appLabel(context: Context, pkg: String): String = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) {
        pkg
    }

    private fun build(context: Context, ask: Ask, answer: CompletableDeferred<Boolean>): View {
        val d = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val why = context.getString(when (ask.reason) {
            JudgePolicy.Reason.OFF_TASK -> R.string.confirm_off_task
            else -> if (ask.alsoOffTask) R.string.confirm_irreversible_off_task else R.string.confirm_irreversible
        })
        fun label(text: String, size: Float, color: Int) = TextView(context).apply {
            this.text = text
            textSize = size
            setTextColor(color)
        }
        fun choice(text: String, bg: Int, yes: Boolean) = Button(context).apply {
            this.text = text
            textSize = 17f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = 14 * d
                setColor(bg)
            }
            // A window drawn over the card must not be able to pass a touch through to it.
            filterTouchesWhenObscured = true
            setOnClickListener { answer.complete(yes) }
            layoutParams = LinearLayout.LayoutParams(0, dp(54), 1f).apply { setMargins(dp(5), dp(14), dp(5), 0) }
        }
        val row = LinearLayout(context).apply {
            addView(choice(context.getString(R.string.confirm_cancel), Color.rgb(0x55, 0x5B, 0x64), false))
            addView(choice(context.getString(R.string.confirm_run), Color.rgb(0xC2, 0x41, 0x0C), true))
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setPadding(dp(20), dp(18), dp(20), dp(30))
            background = GradientDrawable().apply {
                setColor(Color.rgb(0x1B, 0x1E, 0x23))
                cornerRadii = floatArrayOf(22 * d, 22 * d, 22 * d, 22 * d, 0f, 0f, 0f, 0f)
            }
            addView(label(context.getString(R.string.confirm_title, appLabel(context, ask.app), ask.target), 18f, Color.WHITE))
            addView(label(why, 14f, Color.rgb(0xC9, 0xCE, 0xD6)).apply {
                setPadding(0, dp(6), 0, 0)
                maxLines = 4
            })
            addView(row)
        }
    }
}
