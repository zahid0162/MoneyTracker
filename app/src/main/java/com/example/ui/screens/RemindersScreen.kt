package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.core.PaymentReminder
import com.example.core.ReminderEvaluation
import com.example.core.ReminderKind
import com.example.ui.components.formatCurrency
import com.example.ui.theme.MonoFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RemindersScreen(
    evaluations: List<ReminderEvaluation>,
    onAddReminder: () -> Unit,
    onTogglePaid: (PaymentReminder) -> Unit,
    onDeleteReminder: (String) -> Unit,
    onSendAlertsNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val upcomingTotal = evaluations.filter { !it.reminder.paid }.sumOf { it.reminder.amount }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Debt & Recurring Bills",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${formatCurrency(upcomingTotal)} unpaid upcoming",
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        Button(
                            onClick = onAddReminder,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("add_reminder_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Add")
                        }
                    }

                    OutlinedButton(
                        onClick = onSendAlertsNow,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("check_due_alerts_button")
                    ) {
                        Icon(Icons.Filled.NotificationsActive, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Trigger Due-Date Notification Check")
                    }
                }
            }
        }

        if (evaluations.isEmpty()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Text(
                        text = "No debt due dates or recurring subscriptions scheduled yet. Add a reminder or parse a bank statement SMS.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            }
        } else {
            items(evaluations, key = { it.reminder.id }) { eval ->
                ReminderCard(
                    evaluation = eval,
                    onTogglePaid = { onTogglePaid(eval.reminder) },
                    onDelete = { onDeleteReminder(eval.reminder.id) }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(72.dp)) }
    }
}

@Composable
private fun ReminderCard(
    evaluation: ReminderEvaluation,
    onTogglePaid: () -> Unit,
    onDelete: () -> Unit
) {
    val rem = evaluation.reminder
    val dateFormat = remember { SimpleDateFormat("MMM d, yyyy", Locale.US) }
    val statusBadgeColor = when {
        rem.paid -> MaterialTheme.colorScheme.primaryContainer
        evaluation.isOverdue -> MaterialTheme.colorScheme.errorContainer
        evaluation.isDueSoon -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val statusTextColor = when {
        rem.paid -> MaterialTheme.colorScheme.onPrimaryContainer
        evaluation.isOverdue -> MaterialTheme.colorScheme.onErrorContainer
        evaluation.isDueSoon -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val dueLabel = when {
        rem.paid -> "PAID"
        evaluation.daysRemaining < 0 -> "OVERDUE ${-evaluation.daysRemaining}D"
        evaluation.daysRemaining == 0 -> "DUE TODAY"
        evaluation.daysRemaining == 1 -> "DUE TOMORROW"
        else -> "IN ${evaluation.daysRemaining}D"
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            .testTag("reminder_card_${rem.id}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = rem.paid,
                onCheckedChange = { onTogglePaid() },
                modifier = Modifier.testTag("toggle_paid_${rem.id}")
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = rem.title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            textDecoration = if (rem.paid) TextDecoration.LineThrough else TextDecoration.None
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        color = statusBadgeColor,
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = dueLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = statusTextColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                val kindLabel = if (rem.kind == ReminderKind.DEBT) "Debt" else "Recurring"
                val party = if (rem.counterparty.isNotBlank()) " • ${rem.counterparty}" else ""
                Text(
                    text = "$kindLabel • ${rem.cadence.name.lowercase().replaceFirstChar { it.uppercase() }}$party",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Due ${dateFormat.format(Date(rem.dueDayMillis))}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = formatCurrency(rem.amount),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_reminder_${rem.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Delete reminder",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
