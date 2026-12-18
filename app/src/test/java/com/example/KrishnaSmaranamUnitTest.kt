package com.example

import com.example.blocker.GuardPermissionStatus
import com.example.domain.KrishnaSmaranamCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KrishnaSmaranamUnitTest {

    @Test
    fun mahamantraAndActiveServiceReminders_areCompleteAndRotateCleanly() {
        assertEquals(
            listOf(
                "Hare Krishna Hare Krishna",
                "Krishna Krishna Hare Hare",
                "Hare Rama Hare Rama",
                "Rama Rama Hare Hare"
            ),
            KrishnaSmaranamCatalog.MAHAMANTRA_LINES
        )
        assertEquals(4, KrishnaSmaranamCatalog.MAHAMANTRA_TEXT.lines().size)

        val total = KrishnaSmaranamCatalog.ACTIVE_SERVICE_REMINDERS.size
        assertTrue(total >= 6)
        val sampled = (0 until total).map { KrishnaSmaranamCatalog.nextActiveServiceReminder(seed = it) }.toSet()
        assertEquals(total, sampled.size)
    }

    @Test
    fun guardPermissionStatusReadiness_areValid() {
        val enabledButDisconnected = GuardPermissionStatus(
            accessibilityEnabled = true,
            accessibilityServiceConnected = false,
            deviceAdminEnabled = false,
            overlayGranted = true,
            notificationListenerEnabled = false,
            dndPolicyAccessGranted = false,
            exactAlarmGranted = true,
            notificationsGranted = true,
            batteryOptimizationIgnored = true
        )
        assertEquals(false, enabledButDisconnected.isCoreBlockingReady)
        val accessibilityAndAdminReady = enabledButDisconnected.copy(
            accessibilityServiceConnected = true,
            deviceAdminEnabled = true
        )
        assertEquals(false, accessibilityAndAdminReady.isCoreBlockingReady)
        assertEquals(
            true,
            accessibilityAndAdminReady.copy(notificationListenerEnabled = true).isCoreBlockingReady
        )
        assertEquals(3, enabledButDisconnected.totalChecks)
        assertEquals(2, accessibilityAndAdminReady.readinessScore)
    }
}
