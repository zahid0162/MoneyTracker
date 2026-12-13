package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.core.CategoryBudget
import com.example.core.LedgerTransaction
import com.example.core.PaymentReminder
import com.example.core.ReminderCadence
import com.example.core.ReminderKind
import com.example.core.TransactionSource
import com.example.core.TransactionType

@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val title: String,
    val amount: Double,
    val type: String,
    val category: String,
    val source: String,
    val bankName: String,
    val accountLast4: String,
    val rawMessage: String?,
    val occurredAtMillis: Long,
    val syncedToCloud: Boolean = false
)

@Entity(tableName = "category_budgets")
data class CategoryBudgetEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val category: String,
    val limitAmount: Double,
    val alertThresholdPct: Int,
    val syncedToCloud: Boolean = false
)

@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val title: String,
    val kind: String,
    val amount: Double,
    val category: String,
    val counterparty: String,
    val dueDayMillis: Long,
    val cadence: String,
    val paid: Boolean,
    val syncedToCloud: Boolean = false
)

fun TransactionEntity.toDomain(): LedgerTransaction = LedgerTransaction(
    id = id,
    userId = userId,
    title = title,
    amount = amount,
    type = TransactionType.fromRaw(type),
    category = category,
    source = TransactionSource.fromRaw(source),
    bankName = bankName,
    accountLast4 = accountLast4,
    rawMessage = rawMessage,
    occurredAtMillis = occurredAtMillis
)

fun LedgerTransaction.toEntity(syncedToCloud: Boolean): TransactionEntity = TransactionEntity(
    id = id,
    userId = userId,
    title = title,
    amount = amount,
    type = type.name,
    category = category,
    source = source.name,
    bankName = bankName,
    accountLast4 = accountLast4,
    rawMessage = rawMessage,
    occurredAtMillis = occurredAtMillis,
    syncedToCloud = syncedToCloud
)

fun CategoryBudgetEntity.toDomain(): CategoryBudget = CategoryBudget(
    id = id,
    userId = userId,
    category = category,
    limitAmount = limitAmount,
    alertThresholdPct = alertThresholdPct
)

fun CategoryBudget.toEntity(syncedToCloud: Boolean): CategoryBudgetEntity = CategoryBudgetEntity(
    id = id,
    userId = userId,
    category = category,
    limitAmount = limitAmount,
    alertThresholdPct = alertThresholdPct,
    syncedToCloud = syncedToCloud
)

fun ReminderEntity.toDomain(): PaymentReminder = PaymentReminder(
    id = id,
    userId = userId,
    title = title,
    kind = ReminderKind.fromRaw(kind),
    amount = amount,
    category = category,
    counterparty = counterparty,
    dueDayMillis = dueDayMillis,
    cadence = ReminderCadence.fromRaw(cadence),
    paid = paid
)

fun PaymentReminder.toEntity(syncedToCloud: Boolean): ReminderEntity = ReminderEntity(
    id = id,
    userId = userId,
    title = title,
    kind = kind.name,
    amount = amount,
    category = category,
    counterparty = counterparty,
    dueDayMillis = dueDayMillis,
    cadence = cadence.name,
    paid = paid,
    syncedToCloud = syncedToCloud
)
