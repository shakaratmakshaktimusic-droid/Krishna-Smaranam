package com.example.companion

import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.FreedomApplication
import com.example.R

/**
 * Official Android Quick Settings Tile replacing the removed floating bubble overlay.
 *
 * Launches the exact same unified Krishna-Smaranam Companion session from any app or the lock screen
 * (handling [isSecure] via [unlockAndRun] safely) with zero persistent floating overlay or idle RAM.
 */
class CompanionQuickSettingsTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        val app = applicationContext as? FreedomApplication
        val mode = app?.container?.fastStore?.getReasoningBackendMode() ?: ReasoningBackendMode.LOCAL_ONLY
        val isActive = app?.container?.intelligenceCoordinator?.isConversationActive?.value == true

        tile.label = "Smaranam AI"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (mode == ReasoningBackendMode.LOCAL_ONLY) "Local · Ready" else "Hybrid · Ready"
        }
        tile.state = if (isActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        val launchAction = Runnable {
            val intent = Intent(this, CompanionVoiceReplyActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(CompanionVoiceReplyActivity.EXTRA_AUTO_LISTEN, true)
                putExtra(CompanionVoiceReplyActivity.EXTRA_ENTRY_POINT, "QUICK_SETTINGS_TILE")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pi = PendingIntent.getActivity(
                    this,
                    REQ_TILE_LAUNCH,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pi)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }

        if (isLocked && isSecure) {
            unlockAndRun(launchAction)
        } else {
            launchAction.run()
        }
    }

    companion object {
        private const val REQ_TILE_LAUNCH = 4409

        /**
         * Android 13+ one-tap prompt to add the Smaranam Companion tile directly to Quick Settings.
         * Returns true if the system prompt was requested; false on Android <13 (user adds via shade edit).
         */
        fun requestAddTileToQuickSettings(
            context: Context,
            onResult: (String) -> Unit
        ): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                onResult("Pull down Quick Settings, tap Edit (pencil), and drag 'Smaranam AI' into your tiles.")
                return false
            }
            val sbm = context.getSystemService(StatusBarManager::class.java)
            if (sbm == null) {
                onResult("Pull down Quick Settings and add 'Smaranam AI' manually.")
                return false
            }
            return runCatching {
                sbm.requestAddTileService(
                    ComponentName(context, CompanionQuickSettingsTileService::class.java),
                    "Smaranam AI",
                    Icon.createWithResource(context, R.drawable.ic_launcher_foreground),
                    context.mainExecutor
                ) { resultCode ->
                    val note = when (resultCode) {
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                            "Smaranam AI tile added to Quick Settings."
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                            "Smaranam AI tile is already in your Quick Settings."
                        else ->
                            "You can add 'Smaranam AI' anytime from your Quick Settings panel."
                    }
                    onResult(note)
                }
                true
            }.getOrDefault(false)
        }
    }
}
