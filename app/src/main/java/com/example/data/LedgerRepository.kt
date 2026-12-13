package com.example.data

import com.example.core.AnalyticsEngine
import com.example.core.BankSmsParser
import com.example.core.BudgetEvaluation
import com.example.core.CategoryBudget
import com.example.core.LedgerTransaction
import com.example.core.ParsedBankMessage
import com.example.core.PaymentReminder
import com.example.core.TransactionSource
import com.example.core.TransactionType
import com.example.data.local.LedgerDao
import com.example.data.local.toDomain
import com.example.data.local.toEntity
import com.example.data.remote.FirestoreSyncDataSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

data class IngestResult(
    val parsed: ParsedBankMessage,
    val triggeredBudgetAlert: BudgetEvaluation?,
    val syncedToCloud: Boolean
)

/**
 * Offline-first repository combining local Room SQLite storage with real-time Firebase Firestore sync.
 */
class LedgerRepository(
    private val dao: LedgerDao,
    private val remote: FirestoreSyncDataSource
) {
    fun observeTransactions(userId: String): Flow<List<LedgerTransaction>> =
        dao.observeTransactions(userId).map { rows -> rows.map { it.toDomain() } }

    fun observeBudgets(userId: String): Flow<List<CategoryBudget>> =
        dao.observeBudgets(userId).map { rows -> rows.map { it.toDomain() } }

    fun observeReminders(userId: String): Flow<List<PaymentReminder>> =
        dao.observeReminders(userId).map { rows -> rows.map { it.toDomain() } }

    /**
     * Collects real-time Firestore snapshot updates for the authenticated user and reconciles
     * them into the local Room database.
     */
    fun observeRemoteSyncPipeline(userId: String): Flow<Unit> =
        combine(
            remote.observeTransactions(userId).onEach { items ->
                if (items.isNotEmpty()) {
                    dao.upsertTransactions(items.map { it.toEntity(syncedToCloud = true) })
                }
            },
            remote.observeBudgets(userId).onEach { items ->
                if (items.isNotEmpty()) {
                    dao.upsertBudgets(items.map { it.toEntity(syncedToCloud = true) })
                }
            },
            remote.observeReminders(userId).onEach { items ->
                if (items.isNotEmpty()) {
                    dao.upsertReminders(items.map { it.toEntity(syncedToCloud = true) })
                }
            }
        ) { _, _, _ -> Unit }

    suspend fun pushUnsyncedLocalRecords(userId: String) {
        dao.getUnsyncedTransactions(userId).forEach { entity ->
            if (remote.saveTransaction(entity.toDomain()).isSuccess) {
                dao.markTransactionSynced(entity.id)
            }
        }
        dao.getUnsyncedBudgets(userId).forEach { entity ->
            if (remote.saveBudget(entity.toDomain()).isSuccess) {
                dao.markBudgetSynced(entity.id)
            }
        }
        dao.getUnsyncedReminders(userId).forEach { entity ->
            if (remote.saveReminder(entity.toDomain()).isSuccess) {
                dao.markReminderSynced(entity.id)
            }
        }
    }

    suspend fun ingestBankMessage(
        userId: String,
        sender: String,
        body: String,
        source: TransactionSource,
        nowMillis: Long = System.currentTimeMillis()
    ): Result<IngestResult> {
        val parsed = BankSmsParser.parse(
            sender = sender,
            body = body,
            userId = userId,
            source = source,
            nowMillis = nowMillis
        )
        var synced = false
        var budgetAlert: BudgetEvaluation? = null

        val tx = parsed.transaction
        if (tx != null) {
            dao.upsertTransaction(tx.toEntity(syncedToCloud = false))
            val remoteResult = remote.saveTransaction(tx)
            if (remoteResult.isSuccess) {
                dao.markTransactionSynced(tx.id)
                synced = true
            }
            if (tx.type == TransactionType.EXPENSE) {
                budgetAlert = evaluateCategoryAlert(userId, tx.category, nowMillis)
            }
        }

        val reminder = parsed.detectedReminder
        if (reminder != null) {
            dao.upsertReminder(reminder.toEntity(syncedToCloud = false))
            val remoteResult = remote.saveReminder(reminder)
            if (remoteResult.isSuccess) {
                dao.markReminderSynced(reminder.id)
                synced = true
            }
        }

        return Result.success(IngestResult(parsed, budgetAlert, synced))
    }

    suspend fun saveTransaction(tx: LedgerTransaction): Result<BudgetEvaluation?> {
        dao.upsertTransaction(tx.toEntity(syncedToCloud = false))
        val remoteRes = remote.saveTransaction(tx)
        if (remoteRes.isSuccess) {
            dao.markTransactionSynced(tx.id)
        }
        val alert = if (tx.type == TransactionType.EXPENSE) {
            evaluateCategoryAlert(tx.userId, tx.category, System.currentTimeMillis())
        } else null
        return if (remoteRes.isSuccess) Result.success(alert)
        else Result.failure(remoteRes.exceptionOrNull() ?: Exception("Saved locally; cloud sync pending."))
    }

    suspend fun deleteTransaction(txId: String): Result<Unit> {
        dao.deleteTransactionById(txId)
        return remote.deleteTransaction(txId)
    }

    suspend fun saveBudget(budget: CategoryBudget): Result<Unit> {
        dao.upsertBudget(budget.toEntity(syncedToCloud = false))
        val remoteRes = remote.saveBudget(budget)
        if (remoteRes.isSuccess) {
            dao.markBudgetSynced(budget.id)
        }
        return remoteRes
    }

    suspend fun deleteBudget(budgetId: String): Result<Unit> {
        dao.deleteBudgetById(budgetId)
        return remote.deleteBudget(budgetId)
    }

    suspend fun saveReminder(reminder: PaymentReminder): Result<Unit> {
        dao.upsertReminder(reminder.toEntity(syncedToCloud = false))
        val remoteRes = remote.saveReminder(reminder)
        if (remoteRes.isSuccess) {
            dao.markReminderSynced(reminder.id)
        }
        return remoteRes
    }

    suspend fun toggleReminderPaid(reminder: PaymentReminder): Result<Unit> {
        val updated = reminder.copy(paid = !reminder.paid)
        return saveReminder(updated)
    }

    suspend fun deleteReminder(reminderId: String): Result<Unit> {
        dao.deleteReminderById(reminderId)
        return remote.deleteReminder(reminderId)
    }

    suspend fun deleteAllUserData(userId: String): Result<Unit> {
        val remoteRes = remote.deleteAllUserData(userId)
        dao.clearAllUserData(userId)
        return remoteRes
    }

    private suspend fun evaluateCategoryAlert(
        userId: String,
        category: String,
        nowMillis: Long
    ): BudgetEvaluation? {
        val monthStart = AnalyticsEngine.monthStartMillis(nowMillis)
        val monthTxs = dao.getTransactionsOnce(userId)
            .map { it.toDomain() }
            .filter { it.occurredAtMillis >= monthStart }
        val budgets = dao.getBudgetsOnce(userId).map { it.toDomain() }
        return AnalyticsEngine.evaluateBudgets(monthTxs, budgets)
            .firstOrNull { it.budget.category.equals(category, ignoreCase = true) && (it.isExceeded || it.isApproaching) }
    }
}
