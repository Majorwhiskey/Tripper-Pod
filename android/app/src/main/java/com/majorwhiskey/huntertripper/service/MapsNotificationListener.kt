package com.majorwhiskey.huntertripper.service

import android.app.Notification
import android.graphics.Bitmap
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.majorwhiskey.huntertripper.data.TripperRepository
import com.majorwhiskey.huntertripper.parser.MapsNotificationParser
import com.majorwhiskey.huntertripper.protocol.IconBitmapEncoder

/**
 * Listens for active Google Maps ongoing navigation notifications and forwards
 * parsed turn-by-turn state to TripperRepository and TripperBleManager.
 */
class MapsNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        TripperRepository.setListenerEnabled(true)
        TripperRepository.appendLog("MAPS", "Notification listener connected")
        try {
            activeNotifications?.firstOrNull { isMapsNavNotification(it) }?.let {
                processMapsNotification(it)
            }
        } catch (t: Throwable) {
            TripperRepository.appendLog("MAPS", "Active check failed: ${t.message}")
        }
    }

    override fun onListenerDisconnected() {
        TripperRepository.setListenerEnabled(false)
        TripperRepository.appendLog("MAPS", "Notification listener disconnected")
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        try {
            if (sbn == null || !isMapsNavNotification(sbn)) return
            processMapsNotification(sbn)
        } catch (t: Throwable) {
            TripperRepository.appendLog("MAPS", "Notification parse error: ${t.message}")
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        try {
            if (sbn == null || sbn.packageName != MAPS_PACKAGE) return
            val flags = sbn.notification.flags
            if ((flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
            if ((flags and Notification.FLAG_ONGOING_EVENT) == 0) return

            // Avoid ending navigation if another ongoing Maps notification is still active.
            val stillNavigating = try {
                activeNotifications?.any { it.key != sbn.key && isMapsNavNotification(it) } == true
            } catch (_: Throwable) {
                false
            }
            if (!stillNavigating) {
                TripperRepository.handleMapsEnded(applicationContext)
            }
        } catch (t: Throwable) {
            TripperRepository.appendLog("MAPS", "Notification removal error: ${t.message}")
        }
    }

    private fun isMapsNavNotification(sbn: StatusBarNotification): Boolean {
        if (sbn.packageName != MAPS_PACKAGE) return false
        val flags = sbn.notification.flags
        val isOngoing = (flags and Notification.FLAG_ONGOING_EVENT) != 0
        val isGroupSummary = (flags and Notification.FLAG_GROUP_SUMMARY) != 0
        return isOngoing && !isGroupSummary
    }

    private fun processMapsNotification(sbn: StatusBarNotification) {
        val notification = sbn.notification
        val extras = notification.extras

        val rawTitle = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val rawText = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val rawSubText = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
        val rawBigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()

        val bitmap512 = extractIconSafely(notification)
        val parsed = MapsNotificationParser.parse(
            title = rawTitle,
            text = rawText,
            subText = rawSubText,
            bigText = rawBigText,
            hasIcon = bitmap512 != null
        )

        TripperRepository.appendLog(
            "MAPS",
            "mode=${parsed.mode} dist=${parsed.distM} eta=${parsed.etaMin} " +
                "rem=${parsed.remainingM} instr=\"${parsed.instr}\" " +
                "[title=\"$rawTitle\" text=\"$rawText\" sub=\"$rawSubText\"]"
        )
        TripperRepository.handleMapsUpdate(
            context = applicationContext,
            parsed = parsed,
            bitmap512 = bitmap512,
            rawTitle = rawTitle,
            rawText = rawText,
            rawSubText = rawSubText
        )
    }

    private fun extractIconSafely(notification: Notification): ByteArray? {
        return try {
            val largeIcon = notification.getLargeIcon()
            if (largeIcon != null) {
                IconBitmapEncoder.encodeTo1Bpp(largeIcon, applicationContext)
            } else {
                @Suppress("DEPRECATION")
                val legacyBitmap = notification.extras?.getParcelable<Bitmap>(Notification.EXTRA_LARGE_ICON)
                legacyBitmap?.let { IconBitmapEncoder.encodeTo1Bpp(it) }
            }
        } catch (t: Throwable) {
            TripperRepository.appendLog("MAPS", "Icon encode fallback to text-only: ${t.message}")
            null
        }
    }

    companion object {
        const val MAPS_PACKAGE = "com.google.android.apps.maps"
    }
}
