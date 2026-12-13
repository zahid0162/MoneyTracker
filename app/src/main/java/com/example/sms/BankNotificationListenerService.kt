package com.example.sms

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.example.core.TransactionSource
import com.example.data.LedgerRepository
import com.example.data.local.LedgerDatabase
import com.example.data.remote.FirestoreSyncDataSource
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Listens for banking and wallet push/SMS notifications when granted Notification Access,
 * providing an additional zero-SMS-permission ingestion channel.
 */
class BankNotificationListenerService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        if (sbn.packageName == applicationContext.packageName) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (text.isBlank()) return

        serviceScope.launch {
            try {
                val uid = Firebase.auth.currentUser?.uid ?: return@launch
                val dao = LedgerDatabase.getInstance(applicationContext).ledgerDao()
                val remote = FirestoreSyncDataSource(applicationContext)
                val repo = LedgerRepository(dao, remote)

                val result = repo.ingestBankMessage(
                    userId = uid,
                    sender = title,
                    body = "$title $text",
                    source = TransactionSource.NOTIFICATION
                ).getOrNull() ?: return@launch

                result.triggeredBudgetAlert?.let { alert ->
                    NotificationHelper.showBudgetAlert(applicationContext, alert)
                }
            } catch (e: Exception) {
                Log.w("BankNotifListener", "Failed to process notification", e)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    companion object {
        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val componentName = ComponentName(context, BankNotificationListenerService::class.java)
            return flat.contains(componentName.flattenToString())
        }
    }
}
