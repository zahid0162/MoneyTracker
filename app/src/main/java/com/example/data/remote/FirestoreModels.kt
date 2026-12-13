package com.example.data.remote

import androidx.annotation.Keep
import com.example.core.CategoryBudget
import com.example.core.LedgerTransaction
import com.example.core.PaymentReminder
import com.example.core.ReminderCadence
import com.example.core.ReminderKind
import com.example.core.TransactionSource
import com.example.core.TransactionType
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class FirestoreTransactionDto(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val amount: Double = 0.0,
    val type: String = TransactionType.EXPENSE.name,
    val category: String = "Other",
    val source: String = TransactionSource.MANUAL.name,
    val bankName: String = "",
    val accountLast4: String = "",
    val rawMessage: String? = null,
    val occurredAtMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toDomain(): LedgerTransaction = LedgerTransaction(
        id = id,
        userId = userId,
        title = title.ifBlank { "Transaction" },
        amount = amount,
        type = TransactionType.fromRaw(type),
        category = category.ifBlank { "Other" },
        source = TransactionSource.fromRaw(source),
        bankName = bankName,
        accountLast4 = accountLast4,
        rawMessage = rawMessage,
        occurredAtMillis = occurredAtMillis
    )
}

@Keep
@IgnoreExtraProperties
data class FirestoreBudgetDto(
    @DocumentId val id: String = "",
    val userId: String = "",
    val category: String = "",
    val limitAmount: Double = 0.0,
    val alertThresholdPct: Long = 80L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toDomain(): CategoryBudget = CategoryBudget(
        id = id,
        userId = userId,
        category = category,
        limitAmount = limitAmount,
        alertThresholdPct = alertThresholdPct.toInt().coerceIn(1, 100)
    )
}

@Keep
@IgnoreExtraProperties
data class FirestoreReminderDto(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val kind: String = ReminderKind.RECURRING.name,
    val amount: Double = 0.0,
    val category: String = "Bills",
    val counterparty: String = "",
    val dueDayMillis: Long = 0L,
    val cadence: String = ReminderCadence.MONTHLY.name,
    val paid: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toDomain(): PaymentReminder = PaymentReminder(
        id = id,
        userId = userId,
        title = title,
        kind = ReminderKind.fromRaw(kind),
        amount = amount,
        category = category.ifBlank { "Bills" },
        counterparty = counterparty,
        dueDayMillis = dueDayMillis,
        cadence = ReminderCadence.fromRaw(cadence),
        paid = paid
    )
}

fun LedgerTransaction.toCreateFirestoreMap(uid: String): Map<String, Any> {
    val raw = mapOf(
        "userId" to uid,
        "title" to title.trim().take(120).ifEmpty { "Transaction" },
        "amount" to amount.coerceIn(0.01, 1_000_000_000.0),
        "type" to type.name,
        "category" to category.trim().take(40).ifEmpty { "Other" },
        "source" to source.name,
        "bankName" to bankName.trim().take(60),
        "accountLast4" to accountLast4.trim().take(10),
        "rawMessage" to rawMessage?.trim()?.take(1000),
        "occurredAtMillis" to occurredAtMillis.coerceAtLeast(1L),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
    @Suppress("UNCHECKED_CAST")
    return raw.filterValues { it != null } as Map<String, Any>
}

fun CategoryBudget.toCreateFirestoreMap(uid: String): Map<String, Any> = mapOf(
    "userId" to uid,
    "category" to category.trim().take(40).ifEmpty { "Other" },
    "limitAmount" to limitAmount.coerceIn(0.01, 1_000_000_000.0),
    "alertThresholdPct" to alertThresholdPct.coerceIn(1, 100),
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

fun CategoryBudget.toUpdateFirestoreMap(): Map<String, Any> = mapOf(
    "category" to category.trim().take(40).ifEmpty { "Other" },
    "limitAmount" to limitAmount.coerceIn(0.01, 1_000_000_000.0),
    "alertThresholdPct" to alertThresholdPct.coerceIn(1, 100),
    "updatedAt" to FieldValue.serverTimestamp()
)

fun PaymentReminder.toCreateFirestoreMap(uid: String): Map<String, Any> = mapOf(
    "userId" to uid,
    "title" to title.trim().take(120).ifEmpty { "Payment" },
    "kind" to kind.name,
    "amount" to amount.coerceIn(0.01, 1_000_000_000.0),
    "category" to category.trim().take(40).ifEmpty { "Bills" },
    "counterparty" to counterparty.trim().take(80),
    "dueDayMillis" to dueDayMillis.coerceAtLeast(1L),
    "cadence" to cadence.name,
    "paid" to paid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

fun PaymentReminder.toUpdateFirestoreMap(): Map<String, Any> = mapOf(
    "title" to title.trim().take(120).ifEmpty { "Payment" },
    "kind" to kind.name,
    "amount" to amount.coerceIn(0.01, 1_000_000_000.0),
    "category" to category.trim().take(40).ifEmpty { "Bills" },
    "counterparty" to counterparty.trim().take(80),
    "dueDayMillis" to dueDayMillis.coerceAtLeast(1L),
    "cadence" to cadence.name,
    "paid" to paid,
    "updatedAt" to FieldValue.serverTimestamp()
)
