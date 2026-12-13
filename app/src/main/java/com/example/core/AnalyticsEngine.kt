package com.example.core

import java.util.Calendar
import kotlin.math.ceil
import kotlin.math.max

data class CategoryBreakdown(
    val category: String,
    val totalAmount: Double,
    val percentage: Float,
    val transactionCount: Int
)

data class DailySpendPoint(
    val dayLabel: String,
    val dayStartMillis: Long,
    val spentAmount: Double,
    val incomeAmount: Double
)

data class BudgetEvaluation(
    val budget: CategoryBudget,
    val spentAmount: Double,
    val utilizationPct: Int,
    val isApproaching: Boolean,
    val isExceeded: Boolean
)

data class ReminderEvaluation(
    val reminder: PaymentReminder,
    val daysRemaining: Int,
    val isOverdue: Boolean,
    val isDueSoon: Boolean
)

data class DashboardSummary(
    val totalSpentThisMonth: Double,
    val totalIncomeThisMonth: Double,
    val netCashFlow: Double,
    val savingsRatePct: Int,
    val categoryBreakdown: List<CategoryBreakdown>,
    val dailyTrend: List<DailySpendPoint>,
    val budgetEvaluations: List<BudgetEvaluation>,
    val reminderEvaluations: List<ReminderEvaluation>,
    val smsAutoCapturedCount: Int
)

/**
 * Pure-Kotlin spending analytics, budget alert evaluator, and reminder urgency calculator.
 */
object AnalyticsEngine {

    fun monthStartMillis(nowMillis: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun dayStartMillis(timestampMillis: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = timestampMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun summarize(
        transactions: List<LedgerTransaction>,
        budgets: List<CategoryBudget>,
        reminders: List<PaymentReminder>,
        nowMillis: Long
    ): DashboardSummary {
        val monthStart = monthStartMillis(nowMillis)
        val monthTxs = transactions.filter { it.occurredAtMillis >= monthStart }

        val totalSpent = monthTxs
            .filter { it.type == TransactionType.EXPENSE }
            .sumOf { it.amount }

        val totalIncome = monthTxs
            .filter { it.type == TransactionType.INCOME }
            .sumOf { it.amount }

        val net = totalIncome - totalSpent
        val savingsRate = if (totalIncome > 0.0) {
            (((totalIncome - totalSpent) / totalIncome) * 100.0).toInt().coerceIn(-100, 100)
        } else {
            0
        }

        val expenseByCategory = monthTxs
            .filter { it.type == TransactionType.EXPENSE }
            .groupBy { it.category }

        val breakdown = expenseByCategory.map { (cat, list) ->
            val sum = list.sumOf { it.amount }
            val pct = if (totalSpent > 0.0) (sum / totalSpent).toFloat() else 0f
            CategoryBreakdown(
                category = cat,
                totalAmount = sum,
                percentage = pct,
                transactionCount = list.size
            )
        }.sortedByDescending { it.totalAmount }

        val trend = buildDailyTrend(transactions, nowMillis, days = 7)
        val budgetEvaluations = evaluateBudgets(monthTxs, budgets)
        val reminderEvaluations = evaluateReminders(reminders, nowMillis)
        val smsCount = transactions.count {
            it.source == TransactionSource.SMS || it.source == TransactionSource.NOTIFICATION
        }

        return DashboardSummary(
            totalSpentThisMonth = totalSpent,
            totalIncomeThisMonth = totalIncome,
            netCashFlow = net,
            savingsRatePct = savingsRate,
            categoryBreakdown = breakdown,
            dailyTrend = trend,
            budgetEvaluations = budgetEvaluations,
            reminderEvaluations = reminderEvaluations,
            smsAutoCapturedCount = smsCount
        )
    }

    fun evaluateBudgets(
        monthTransactions: List<LedgerTransaction>,
        budgets: List<CategoryBudget>
    ): List<BudgetEvaluation> {
        val spentByCategory = monthTransactions
            .filter { it.type == TransactionType.EXPENSE }
            .groupBy { it.category.lowercase() }
            .mapValues { (_, items) -> items.sumOf { it.amount } }

        return budgets.map { budget ->
            val spent = spentByCategory[budget.category.lowercase()] ?: 0.0
            val pct = if (budget.limitAmount > 0.0) {
                ((spent / budget.limitAmount) * 100.0).toInt()
            } else 0
            BudgetEvaluation(
                budget = budget,
                spentAmount = spent,
                utilizationPct = pct,
                isApproaching = pct >= budget.alertThresholdPct && pct < 100,
                isExceeded = pct >= 100
            )
        }.sortedByDescending { it.utilizationPct }
    }

    fun evaluateReminders(
        reminders: List<PaymentReminder>,
        nowMillis: Long
    ): List<ReminderEvaluation> {
        val todayStart = dayStartMillis(nowMillis)
        return reminders.map { rem ->
            val dueStart = dayStartMillis(rem.dueDayMillis)
            val diffDays = ceil((dueStart - todayStart).toDouble() / 86_400_000.0).toInt()
            ReminderEvaluation(
                reminder = rem,
                daysRemaining = diffDays,
                isOverdue = !rem.paid && diffDays < 0,
                isDueSoon = !rem.paid && diffDays in 0..5
            )
        }.sortedWith(
            compareBy<ReminderEvaluation> { it.reminder.paid }
                .thenBy { it.daysRemaining }
        )
    }

    private fun buildDailyTrend(
        transactions: List<LedgerTransaction>,
        nowMillis: Long,
        days: Int
    ): List<DailySpendPoint> {
        val todayStart = dayStartMillis(nowMillis)
        val dayLabels = arrayOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
        val points = mutableListOf<DailySpendPoint>()
        val cal = Calendar.getInstance()

        for (offset in (days - 1) downTo 0) {
            val start = todayStart - offset * 86_400_000L
            val end = start + 86_400_000L
            cal.timeInMillis = start
            val label = dayLabels[max(0, cal.get(Calendar.DAY_OF_WEEK) - 1)]
            val dayTxs = transactions.filter { it.occurredAtMillis in start until end }
            points.add(
                DailySpendPoint(
                    dayLabel = label,
                    dayStartMillis = start,
                    spentAmount = dayTxs.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amount },
                    incomeAmount = dayTxs.filter { it.type == TransactionType.INCOME }.sumOf { it.amount }
                )
            )
        }
        return points
    }
}
