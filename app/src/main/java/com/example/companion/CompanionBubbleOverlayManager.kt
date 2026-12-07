package com.example.companion

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.data.local.FastBlockStateStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Optional Android-wide Floating Companion Bubble & Expandable Pop-Up Menu.
 *
 * Strictly user opt-in (off by default) and requires standard `SYSTEM_ALERT_WINDOW` overlay permission.
 *  - Collapsed state: lightweight edge-docked draggable Vrindavan twilight-gold lotus badge (52dp).
 *  - Expanded state: compact floating pop-up card displaying reviewable live spoken/typed captions,
 *    typed reply input, one-tap Voice Reply trigger, situational Bhagavatam/teacher wisdom button,
 *    and mute/collapse controls.
 *  - Suppresses proactive notifications automatically while the pop-up dialogue menu is expanded.
 */
class CompanionBubbleOverlayManager(
    private val appContext: Context,
    private val fastStore: FastBlockStateStore,
    private val coordinator: UnifiedIntelligenceCoordinator,
    private val voiceEngine: CompanionVoiceEngine
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var windowManager: WindowManager? = null
    private var bubbleView: View? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var popupView: View? = null
    private var captionObserverJob: Job? = null

    @Volatile
    private var isShowingBubble: Boolean = false

    @Volatile
    private var isPopupExpanded: Boolean = false

    fun canShowOverlay(): Boolean = Settings.canDrawOverlays(appContext)

    fun syncWithPreference() {
        val enabled = fastStore.isCompanionBubbleEnabled()
        if (enabled && canShowOverlay()) {
            showBubble()
        } else {
            hideAll()
        }
    }

    fun setBubbleEnabled(enabled: Boolean): Boolean {
        fastStore.setCompanionBubbleEnabled(enabled)
        if (!enabled) {
            hideAll()
            return true
        }
        if (!canShowOverlay()) {
            return false
        }
        showBubble()
        return true
    }

    fun showBubble() {
        if (!canShowOverlay()) return
        mainHandler.post {
            if (isShowingBubble) return@post
            val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
            windowManager = wm

            val badgeSizePx = dp(52)
            val badge = FrameLayout(appContext).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(Color.parseColor("#242B45"), Color.parseColor("#14192B"))
                ).apply {
                    shape = GradientDrawable.OVAL
                    setStroke(dp(2), Color.parseColor("#E8C574"))
                }
                elevation = dp(8).toFloat()
                contentDescription = "Open Krishna-Smaranam companion menu"
            }

            val glyph = TextView(appContext).apply {
                text = "ॐ"
                setTextColor(Color.parseColor("#F5D88E"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
            }
            badge.addView(
                glyph,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )

            val params = WindowManager.LayoutParams(
                badgeSizePx,
                badgeSizePx,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.END
                x = dp(12)
                y = dp(220)
            }

            var initialX = 0
            var initialY = 0
            var downRawX = 0f
            var downRawY = 0f
            var moved = false

            badge.setOnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = params.x
                        initialY = params.y
                        downRawX = event.rawX
                        downRawY = event.rawY
                        moved = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (downRawX - event.rawX).toInt()
                        val dy = (event.rawY - downRawY).toInt()
                        if (abs(dx) > dp(6) || abs(dy) > dp(6)) {
                            moved = true
                        }
                        params.x = (initialX + dx).coerceAtLeast(0)
                        params.y = (initialY + dy).coerceAtLeast(dp(48))
                        runCatching { wm.updateViewLayout(badge, params) }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) {
                            togglePopupMenu()
                        }
                        true
                    }
                    else -> false
                }
            }

            runCatching {
                wm.addView(badge, params)
                bubbleView = badge
                bubbleParams = params
                isShowingBubble = true
            }
        }
    }

    fun togglePopupMenu() {
        mainHandler.post {
            if (isPopupExpanded) {
                collapsePopupInternal()
            } else {
                expandPopupInternal()
            }
        }
    }

    fun hideAll() {
        mainHandler.post {
            collapsePopupInternal()
            val wm = windowManager
            val bv = bubbleView
            if (wm != null && bv != null) {
                runCatching { wm.removeView(bv) }
            }
            bubbleView = null
            bubbleParams = null
            isShowingBubble = false
        }
    }

    private fun expandPopupInternal() {
        val wm = windowManager ?: return
        if (isPopupExpanded) return
        coordinator.setConversationActive(true)

        val card = LinearLayout(appContext).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F5151A2B"))
                cornerRadius = dp(22).toFloat()
                setStroke(dp(1), Color.parseColor("#77E8C574"))
            }
            elevation = dp(12).toFloat()
        }

        // Header row
        val headerRow = LinearLayout(appContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleView = TextView(appContext).apply {
            text = "Krishna-Smaranam"
            setTextColor(Color.parseColor("#F5D88E"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeBtn = TextView(appContext).apply {
            text = "✕"
            setTextColor(Color.parseColor("#B5BBD1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding(dp(10), dp(4), dp(4), dp(4))
            contentDescription = "Collapse companion menu"
            setOnClickListener { collapsePopupInternal() }
        }
        headerRow.addView(titleView)
        headerRow.addView(closeBtn)
        card.addView(headerRow)

        val backendBadge = TextView(appContext).apply {
            text = "${coordinator.reasoningMode.value.label} · Notifications paused"
            setTextColor(Color.parseColor("#9AA3BF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(0, dp(2), 0, dp(8))
        }
        card.addView(backendBadge)

        // Reviewable Live Caption Scroll Area
        val captionView = TextView(appContext).apply {
            text = coordinator.liveCaption.value.currentCaptionText
                .ifBlank { coordinator.currentWisdomCard.value.spokenMessage }
            setTextColor(Color.parseColor("#F2F4FA"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setLineSpacing(dp(2).toFloat(), 1.15f)
        }
        val scrollContainer = ScrollView(appContext).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#242B45"))
                cornerRadius = dp(14).toFloat()
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
            addView(captionView)
        }
        card.addView(
            scrollContainer,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(126)
            )
        )

        // Input row
        val inputRow = LinearLayout(appContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(8))
        }
        val editInput = EditText(appContext).apply {
            hint = "Ask, check link, or switch AI…"
            setHintTextColor(Color.parseColor("#8A93B2"))
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEND
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1D2338"))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.parseColor("#44E8C574"))
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        fun submitBubbleQuery() {
            val q = editInput.text?.toString()?.trim().orEmpty()
            if (q.isEmpty()) return
            editInput.setText("")
            scope.launch {
                val reply = coordinator.converse(q)
                voiceEngine.speakWithCaption(
                    message = reply.text,
                    allowSpokenAudio = fastStore.isCompanionVoiceSpokenEnabled()
                )
            }
        }
        editInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                submitBubbleQuery()
                true
            } else false
        }
        val sendBtn = createActionChip("Send", "#E8C574", "#14192B") {
            submitBubbleQuery()
        }
        inputRow.addView(editInput)
        inputRow.addView(sendBtn, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            dp(40)
        ).apply { marginStart = dp(6) })
        card.addView(inputRow)

        // Quick action row: Speak | Wisdom | Mute
        val actionRow = LinearLayout(appContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val speakBtn = createActionChip("Speak", "#3A4773", "#FFFFFF") {
            collapsePopupInternal()
            val intent = Intent(appContext, CompanionVoiceReplyActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(CompanionVoiceReplyActivity.EXTRA_AUTO_LISTEN, true)
            }
            runCatching { appContext.startActivity(intent) }
        }
        val wisdomBtn = createActionChip("Wisdom", "#2B385B", "#F5D88E") {
            scope.launch {
                val reply = coordinator.converse("Share situational Bhagavatam wisdom for right now")
                voiceEngine.speakWithCaption(
                    message = reply.text,
                    allowSpokenAudio = fastStore.isCompanionVoiceSpokenEnabled()
                )
            }
        }
        val muteBtn = createActionChip("Mute", "#2B2639", "#E5B4C8") {
            voiceEngine.stopSpeaking()
        }
        actionRow.addView(speakBtn, LinearLayout.LayoutParams(0, dp(38), 1f))
        actionRow.addView(wisdomBtn, LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginStart = dp(6) })
        actionRow.addView(muteBtn, LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginStart = dp(6) })
        card.addView(actionRow)

        val popupParams = WindowManager.LayoutParams(
            dp(312),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP
            y = dp(96)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }

        runCatching {
            wm.addView(card, popupParams)
            popupView = card
            isPopupExpanded = true
        }

        captionObserverJob?.cancel()
        captionObserverJob = scope.launch {
            coordinator.liveCaption.collectLatest { cap ->
                mainHandler.post {
                    if (!isPopupExpanded) return@post
                    backendBadge.text = buildString {
                        append(cap.activeBackendLabel)
                        if (cap.isSpeaking) append(" · Speaking")
                        else if (cap.isThinking) append(" · Thinking")
                        append(" · Notifications paused")
                    }
                    if (cap.currentCaptionText.isNotBlank()) {
                        captionView.text = cap.currentCaptionText
                    }
                }
            }
        }
    }

    private fun collapsePopupInternal() {
        captionObserverJob?.cancel()
        captionObserverJob = null
        val wm = windowManager
        val pv = popupView
        if (wm != null && pv != null) {
            runCatching { wm.removeView(pv) }
        }
        popupView = null
        isPopupExpanded = false
        coordinator.setConversationActive(false)
    }

    private fun createActionChip(
        label: String,
        bgHex: String,
        fgHex: String,
        onClick: () -> Unit
    ): Button = Button(appContext).apply {
        text = label
        isAllCaps = false
        setTextColor(Color.parseColor(fgHex))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        setPadding(dp(10), 0, dp(10), 0)
        background = GradientDrawable().apply {
            setColor(Color.parseColor(bgHex))
            cornerRadius = dp(12).toFloat()
        }
        setOnClickListener { onClick() }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            appContext.resources.displayMetrics
        ).toInt()
}
