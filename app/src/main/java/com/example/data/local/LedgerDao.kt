package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LedgerDao {
    @Query("SELECT * FROM transactions WHERE userId = :userId ORDER BY occurredAtMillis DESC")
    fun observeTransactions(userId: String): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE userId = :userId ORDER BY occurredAtMillis DESC")
    suspend fun getTransactionsOnce(userId: String): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE userId = :userId AND syncedToCloud = 0")
    suspend fun getUnsyncedTransactions(userId: String): List<TransactionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransaction(item: TransactionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransactions(items: List<TransactionEntity>)

    @Query("UPDATE transactions SET syncedToCloud = 1 WHERE id = :id")
    suspend fun markTransactionSynced(id: String)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteTransactionById(id: String)

    @Query("SELECT * FROM category_budgets WHERE userId = :userId ORDER BY category ASC")
    fun observeBudgets(userId: String): Flow<List<CategoryBudgetEntity>>

    @Query("SELECT * FROM category_budgets WHERE userId = :userId ORDER BY category ASC")
    suspend fun getBudgetsOnce(userId: String): List<CategoryBudgetEntity>

    @Query("SELECT * FROM category_budgets WHERE userId = :userId AND syncedToCloud = 0")
    suspend fun getUnsyncedBudgets(userId: String): List<CategoryBudgetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBudget(item: CategoryBudgetEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBudgets(items: List<CategoryBudgetEntity>)

    @Query("UPDATE category_budgets SET syncedToCloud = 1 WHERE id = :id")
    suspend fun markBudgetSynced(id: String)

    @Query("DELETE FROM category_budgets WHERE id = :id")
    suspend fun deleteBudgetById(id: String)

    @Query("SELECT * FROM reminders WHERE userId = :userId ORDER BY dueDayMillis ASC")
    fun observeReminders(userId: String): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE userId = :userId AND syncedToCloud = 0")
    suspend fun getUnsyncedReminders(userId: String): List<ReminderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReminder(item: ReminderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReminders(items: List<ReminderEntity>)

    @Query("UPDATE reminders SET syncedToCloud = 1 WHERE id = :id")
    suspend fun markReminderSynced(id: String)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun deleteReminderById(id: String)

    @Query("DELETE FROM transactions WHERE userId = :userId")
    suspend fun deleteAllTransactionsForUser(userId: String)

    @Query("DELETE FROM category_budgets WHERE userId = :userId")
    suspend fun deleteAllBudgetsForUser(userId: String)

    @Query("DELETE FROM reminders WHERE userId = :userId")
    suspend fun deleteAllRemindersForUser(userId: String)

    @androidx.room.Transaction
    suspend fun clearAllUserData(userId: String) {
        deleteAllTransactionsForUser(userId)
        deleteAllBudgetsForUser(userId)
        deleteAllRemindersForUser(userId)
    }
}
