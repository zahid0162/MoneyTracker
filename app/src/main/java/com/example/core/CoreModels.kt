package com.example.core

/**
 * Platform-agnostic domain models structured for Kotlin Multiplatform (commonMain) sharing
 * across Android and iOS targets.
 */
enum class TransactionType {
    EXPENSE,
    INCOME,
    TRANSFER;

    companion object {
        fun fromRaw(raw: String): TransactionType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: EXPENSE
    }
}

enum class TransactionSource {
    SMS,
    NOTIFICATION,
    MANUAL;

    companion object {
        fun fromRaw(raw: String): TransactionSource =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MANUAL
    }
}

enum class ReminderKind {
    DEBT,
    RECURRING;

    companion object {
        fun fromRaw(raw: String): ReminderKind =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: RECURRING
    }
}

enum class ReminderCadence {
    ONCE,
    WEEKLY,
    MONTHLY,
    YEARLY;

    companion object {
        fun fromRaw(raw: String): ReminderCadence =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MONTHLY
    }
}

data class LedgerTransaction(
    val id: String,
    val userId: String,
    val title: String,
    val amount: Double,
    val type: TransactionType,
    val category: String,
    val source: TransactionSource,
    val bankName: String = "",
    val accountLast4: String = "",
    val rawMessage: String? = null,
    val occurredAtMillis: Long
)

data class CategoryBudget(
    val id: String,
    val userId: String,
    val category: String,
    val limitAmount: Double,
    val alertThresholdPct: Int = 80
)

data class PaymentReminder(
    val id: String,
    val userId: String,
    val title: String,
    val kind: ReminderKind,
    val amount: Double,
    val category: String,
    val counterparty: String = "",
    val dueDayMillis: Long,
    val cadence: ReminderCadence = ReminderCadence.MONTHLY,
    val paid: Boolean = false
)

data class ParsedBankMessage(
    val transaction: LedgerTransaction?,
    val detectedReminder: PaymentReminder?,
    val confidence: Float,
    val reason: String
)

object DefaultCategories {
    val expenseCategories = listOf(
        "Food",
        "Shopping",
        "Transport",
        "Bills",
        "Entertainment",
        "Health",
        "Debt",
        "Other"
    )

    val allCategories = expenseCategories + listOf("Salary")
}
