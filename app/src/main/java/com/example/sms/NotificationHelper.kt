package com.example.sms

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.BudgetEvaluation
import com.example.core.LedgerTransaction
import com.example.core.PaymentReminder
import java.text.NumberFormat
import java.util.Locale

object NotificationHelper {

    private const val CHANNEL_BUDGET_ALERTS = "ledgerpulse_budget_alerts"
    private const val CHANNEL_REMINDERS = "ledgerpulse_debt_reminders"
    private const val CHANNEL_SMS_CAPTURE = "ledgerpulse_sms_capture"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val budgetChannel = NotificationChannel(
                CHANNEL_BUDGET_ALERTS,
                context.getString(R.string.budget_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.budget_channel_desc)
            }
            val reminderChannel = NotificationChannel(
                CHANNEL_REMINDERS,
                context.getString(R.string.reminder_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.reminder_channel_desc)
            }
            val captureChannel = NotificationChannel(
                CHANNEL_SMS_CAPTURE,
                "Auto-Captured Transactions",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Confirms when a bank SMS or notification is parsed into your ledger."
            }
            manager.createNotificationChannel(budgetChannel)
            manager.createNotificationChannel(reminderChannel)
            manager.createNotificationChannel(captureChannel)
        }
    }

    private fun canPostNotifications(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun launchAppPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun showTransactionCaptured(context: Context, tx: LedgerTransaction) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)
        val amountFormatted = formatCurrency(tx.amount)
        val notification = NotificationCompat.Builder(context, CHANNEL_SMS_CAPTURE)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("${tx.type.name.lowercase().replaceFirstChar { it.uppercase() }} Captured: $amountFormatted")
            .setContentText("${tx.title} • ${tx.category} (${tx.bankName})")
            .setContentIntent(launchAppPendingIntent(context))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(tx.id.hashCode(), notification)
    }

    fun showBudgetAlert(context: Context, evaluation: BudgetEvaluation) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)
        val spent = formatCurrency(evaluation.spentAmount)
        val limit = formatCurrency(evaluation.budget.limitAmount)
        val title = if (evaluation.isExceeded) {
            "Budget Exceeded: ${evaluation.budget.category}"
        } else {
            "Budget Warning (${evaluation.utilizationPct}%): ${evaluation.budget.category}"
        }
        val body = "Spent $spent of $limit monthly limit."
        val notification = NotificationCompat.Builder(context, CHANNEL_BUDGET_ALERTS)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(launchAppPendingIntent(context))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(
            ("budget_${evaluation.budget.category}").hashCode(),
            notification
        )
    }

    fun showReminderDue(context: Context, reminder: PaymentReminder, daysRemaining: Int) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)
        val amount = formatCurrency(reminder.amount)
        val dueText = when {
            daysRemaining < 0 -> "Overdue by ${-daysRemaining} day(s)"
            daysRemaining == 0 -> "Due today"
            daysRemaining == 1 -> "Due tomorrow"
            else -> "Due in $daysRemaining days"
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("${reminder.kind.name.lowercase().replaceFirstChar { it.uppercase() }} Reminder: ${reminder.title}")
            .setContentText("$amount • $dueText")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(launchAppPendingIntent(context))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(reminder.id.hashCode(), notification)
    }

    private fun formatCurrency(amount: Double): String =
        NumberFormat.getCurrencyInstance(Locale.US).format(amount)
}
