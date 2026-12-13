package com.example

import com.example.core.AnalyticsEngine
import com.example.core.BankSmsParser
import com.example.core.CategoryBudget
import com.example.core.PaymentReminder
import com.example.core.ReminderCadence
import com.example.core.ReminderKind
import com.example.core.TransactionSource
import com.example.core.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreLogicUnitTest {

    @Test
    fun parsesUsdCardDebitSms() {
        val result = BankSmsParser.parse(
            sender = "CHASE",
            body = "Chase: You spent $84.20 at Whole Foods Market on card ending 4821.",
            userId = "u1",
            source = TransactionSource.SMS,
            nowMillis = 1_700_000_000_000L
        )
        val tx = result.transaction
        assertNotNull(tx)
        assertEquals(84.20, tx!!.amount, 0.001)
        assertEquals(TransactionType.EXPENSE, tx.type)
        assertEquals("Food", tx.category)
        assertEquals("4821", tx.accountLast4)
        assertEquals("Chase", tx.bankName)
        assertTrue(tx.title.contains("Whole Foods", ignoreCase = true))
    }

    @Test
    fun parsesUpiAndIncomeSmsAndIgnoresOtp() {
        val otp = BankSmsParser.parse(
            sender = "HDFCBK",
            body = "Your OTP is 492811 for login. Do not share with anyone.",
            userId = "u1",
            nowMillis = 1_700_000_000_000L
        )
        assertNull(otp.transaction)
        assertNull(otp.detectedReminder)

        val income = BankSmsParser.parse(
            sender = "PAYROLL",
            body = "Employer Payroll: $3,250.00 credited to acct xx9012.",
            userId = "u1",
            nowMillis = 1_700_000_000_000L
        )
        assertNotNull(income.transaction)
        assertEquals(TransactionType.INCOME, income.transaction!!.type)
        assertEquals(3250.0, income.transaction!!.amount, 0.001)
        assertEquals("9012", income.transaction!!.accountLast4)
    }

    @Test
    fun parsesDebtDueNoticeIntoReminder() {
        val result = BankSmsParser.parse(
            sender = "CITI",
            body = "Citibank: Your statement balance of $450.00 is due in 3 days.",
            userId = "u1",
            nowMillis = 1_700_000_000_000L
        )
        assertNull(result.transaction)
        assertNotNull(result.detectedReminder)
        assertEquals(ReminderKind.DEBT, result.detectedReminder!!.kind)
        assertEquals(450.0, result.detectedReminder!!.amount, 0.001)
    }

    @Test
    fun analyticsEngineDetectsExceededBudgetAndUrgentReminder() {
        val now = 1_700_000_000_000L
        val txs = listOf(
            BankSmsParser.parse(
                sender = "CHASE",
                body = "Chase: Spent $260.00 at Trader Joes on card ending 1122.",
                userId = "u1",
                nowMillis = now
            ).transaction!!
        )
        val budgets = listOf(
            CategoryBudget(
                id = "cat_food",
                userId = "u1",
                category = "Food",
                limitAmount = 200.0,
                alertThresholdPct = 80
            )
        )
        val reminders = listOf(
            PaymentReminder(
                id = "r1",
                userId = "u1",
                title = "Amex Gold",
                kind = ReminderKind.DEBT,
                amount = 300.0,
                category = "Debt",
                counterparty = "Amex",
                dueDayMillis = now + 2 * 86_400_000L,
                cadence = ReminderCadence.MONTHLY,
                paid = false
            )
        )

        val summary = AnalyticsEngine.summarize(txs, budgets, reminders, now)
        assertEquals(260.0, summary.totalSpentThisMonth, 0.001)
        assertTrue(summary.budgetEvaluations.first().isExceeded)
        assertEquals(130, summary.budgetEvaluations.first().utilizationPct)
        assertTrue(summary.reminderEvaluations.first().isDueSoon)
    }
}
