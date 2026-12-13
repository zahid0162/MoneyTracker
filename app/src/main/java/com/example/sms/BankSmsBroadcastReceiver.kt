package com.example.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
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
import kotlinx.coroutines.launch

/**
 * Listens for incoming bank SMS messages, parses transaction details in real time,
 * persists to the local Room database, syncs to Firestore when signed in, and dispatches alerts.
 */
class BankSmsBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return

        val groupedBySender = messages.groupBy { it.displayOriginatingAddress.orEmpty() }
        val pendingResult = goAsync()

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val uid = Firebase.auth.currentUser?.uid ?: return@launch
                val dao = LedgerDatabase.getInstance(context).ledgerDao()
                val remote = FirestoreSyncDataSource(context)
                val repo = LedgerRepository(dao, remote)

                groupedBySender.forEach { (sender, parts) ->
                    val fullBody = parts.joinToString(separator = "") { it.messageBody.orEmpty() }
                    val result = repo.ingestBankMessage(
                        userId = uid,
                        sender = sender,
                        body = fullBody,
                        source = TransactionSource.SMS
                    ).getOrNull() ?: return@forEach

                    result.parsed.transaction?.let { tx ->
                        NotificationHelper.showTransactionCaptured(context, tx)
                    }
                    result.triggeredBudgetAlert?.let { alert ->
                        NotificationHelper.showBudgetAlert(context, alert)
                    }
                    result.parsed.detectedReminder?.let { reminder ->
                        NotificationHelper.showReminderDue(context, reminder, daysRemaining = 3)
                    }
                }
            } catch (e: Exception) {
                Log.e("BankSmsReceiver", "Error processing incoming bank SMS", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
