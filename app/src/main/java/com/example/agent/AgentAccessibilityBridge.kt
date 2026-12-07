package com.example.agent

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.delay

/**
 * Stage 5: Safe, Scoped Android UI Navigation Bridge into `FreedomAccessibilityService`.
 *
 * Strictly user-initiated — never runs autonomously in the background and never interferes
 * with Smaranam's content-protection inspection pipeline.
 *
 * Uses a single WeakReference / volatile provider registered by `FreedomAccessibilityService`
 * on `onServiceConnected()` and cleared on `onDestroy()`.
 */
object AgentAccessibilityBridge {

    interface ServiceDelegate {
        fun getActiveRootNode(): AccessibilityNodeInfo?
        fun getCurrentForegroundPackage(): String
        fun performSystemGlobalAction(globalAction: Int): Boolean
    }

    @Volatile
    private var delegate: ServiceDelegate? = null

    fun attach(serviceDelegate: ServiceDelegate) {
        delegate = serviceDelegate
    }

    fun detach() {
        delegate = null
    }

    fun isServiceConnected(): Boolean = delegate != null

    fun getCurrentForegroundPackage(): String = delegate?.getCurrentForegroundPackage().orEmpty()

    suspend fun waitForForegroundPackage(
        expectedPackagePrefix: String,
        timeoutMs: Long = 2_800L
    ): Boolean {
        val target = expectedPackagePrefix.lowercase()
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val current = getCurrentForegroundPackage().lowercase()
            if (current.isNotEmpty() && (current == target || current.startsWith(target))) {
                return true
            }
            delay(180L)
        }
        return false
    }

    fun performGlobalNavigation(actionKey: String): Boolean {
        val d = delegate ?: return false
        val code = when (actionKey.uppercase()) {
            "HOME" -> AccessibilityService.GLOBAL_ACTION_HOME
            "BACK" -> AccessibilityService.GLOBAL_ACTION_BACK
            "RECENTS" -> AccessibilityService.GLOBAL_ACTION_RECENTS
            "NOTIFICATIONS" -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            "QUICK_SETTINGS" -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
            else -> return false
        }
        return d.performSystemGlobalAction(code)
    }

    /**
     * Locates a toggle / switch / row matching [label] (with one safe scroll retry if offscreen),
     * verifies whether it already matches [desiredChecked], and toggles it if needed.
     */
    suspend fun toggleControlNearLabel(
        label: String,
        desiredChecked: Boolean
    ): Pair<Boolean, String> {
        val d = delegate ?: return false to "Accessibility Service is not enabled."
        repeat(2) { attempt ->
            val root = d.getActiveRootNode() ?: return false to "Active window not readable."
            val match = findNodeMatchingText(root, label)
            if (match != null) {
                val toggleNode = findSwitchOrCheckableNear(match) ?: findClickableAncestor(match)
                if (toggleNode != null) {
                    if (toggleNode.isCheckable && toggleNode.isChecked == desiredChecked) {
                        return true to "\"$label\" is already ${if (desiredChecked) "ON" else "OFF"}."
                    }
                    val clicked = toggleNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    if (clicked) {
                        delay(450L)
                        // Re-verify post-click state
                        val verifyRoot = d.getActiveRootNode()
                        val verifyMatch = verifyRoot?.let { findNodeMatchingText(it, label) }
                        val verifyToggle = verifyMatch?.let { findSwitchOrCheckableNear(it) }
                        if (verifyToggle != null && verifyToggle.isCheckable) {
                            val actual = verifyToggle.isChecked
                            return if (actual == desiredChecked) {
                                true to "Verified \"$label\" is now ${if (actual) "ON" else "OFF"}."
                            } else {
                                false to "Android did not confirm \"$label\" toggle — manual tap available."
                            }
                        }
                        return true to "Activated \"$label\" control in Settings."
                    }
                }
            }
            if (attempt == 0) {
                scrollFirstScrollableForward(root)
                delay(400L)
            }
        }
        return false to "Could not locate \"$label\" switch on this screen (OEM Settings layout may vary)."
    }

    /**
     * Attempts to locate an editable search input or Search button in the current app and enter [query].
     */
    suspend fun inputSearchText(query: String): Pair<Boolean, String> {
        val d = delegate ?: return false to "Accessibility Service is not enabled."
        val root = d.getActiveRootNode() ?: return false to "Active screen not readable."

        var editNode = findFirstEditableNode(root)
        if (editNode == null) {
            val searchBtn = findNodeMatchingText(root, "Search")
            val clickable = searchBtn?.let(::findClickableAncestor)
            if (clickable != null) {
                clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                delay(450L)
                editNode = d.getActiveRootNode()?.let(::findFirstEditableNode)
            }
        }
        if (editNode == null) {
            return false to "No search input box found on the current screen."
        }
        editNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query)
        }
        val setOk = editNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        return if (setOk) {
            true to "Entered \"$query\" into the active search field."
        } else {
            false to "App did not allow automated text entry into its search field."
        }
    }

    private fun findNodeMatchingText(root: AccessibilityNodeInfo, needle: String): AccessibilityNodeInfo? {
        val lowerNeedle = needle.trim().lowercase()
        if (lowerNeedle.isEmpty()) return null
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 220) {
            val node = queue.removeFirst()
            visited++
            val text = node.text?.toString()?.lowercase().orEmpty()
            val desc = node.contentDescription?.toString()?.lowercase().orEmpty()
            if (text.contains(lowerNeedle) || desc.contains(lowerNeedle)) {
                return node
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    private fun findFirstEditableNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 220) {
            val node = queue.removeFirst()
            visited++
            val cls = node.className?.toString().orEmpty()
            if (node.isEditable || cls.contains("EditText", ignoreCase = true)) {
                return node
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    private fun findSwitchOrCheckableNear(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isCheckable) return node
        val parent = node.parent ?: return null
        for (i in 0 until parent.childCount) {
            val sibling = parent.getChild(i) ?: continue
            if (sibling.isCheckable) return sibling
            for (j in 0 until sibling.childCount) {
                val grand = sibling.getChild(j) ?: continue
                if (grand.isCheckable) return grand
            }
        }
        return if (parent.isCheckable) parent else null
    }

    private fun findClickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var cur: AccessibilityNodeInfo? = node
        var depth = 0
        while (cur != null && depth < 5) {
            if (cur.isClickable) return cur
            cur = cur.parent
            depth++
        }
        return null
    }

    private fun scrollFirstScrollableForward(root: AccessibilityNodeInfo): Boolean {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 150) {
            val node = queue.removeFirst()
            visited++
            if (node.isScrollable) {
                return node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return false
    }
}
