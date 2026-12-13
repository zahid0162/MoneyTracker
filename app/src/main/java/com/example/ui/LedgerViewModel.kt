package com.example.ui

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.AnalyticsEngine
import com.example.core.CategoryBudget
import com.example.core.DashboardSummary
import com.example.core.LedgerTransaction
import com.example.core.PaymentReminder
import com.example.core.ReminderCadence
import com.example.core.ReminderKind
import com.example.core.TransactionSource
import com.example.core.TransactionType
import com.example.data.LedgerRepository
import com.example.sms.NotificationHelper
import com.example.ui.auth.clearCredentialSession
import androidx.credentials.CredentialManager
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface LedgerUiState {
    data object Loading : LedgerUiState
    data class Ready(
        val transactions: List<LedgerTransaction>,
        val budgets: List<CategoryBudget>,
        val reminders: List<PaymentReminder>,
        val summary: DashboardSummary,
        val isCloudSynced: Boolean,
        val syncErrorMessage: String?
    ) : LedgerUiState
}

class LedgerViewModel(
    private val repository: LedgerRepository,
    private val currentUserId: String
) : ViewModel() {

    private val _syncError = MutableStateFlow<String?>(null)
    private val _isCloudSynced = MutableStateFlow(false)

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    val uiState: StateFlow<LedgerUiState> = combine(
        repository.observeTransactions(currentUserId),
        repository.observeBudgets(currentUserId),
        repository.observeReminders(currentUserId),
        _isCloudSynced,
        _syncError
    ) { txs, budgets, reminders, synced, syncErr ->
        val summary = AnalyticsEngine.summarize(
            transactions = txs,
            budgets = budgets,
            reminders = reminders,
            nowMillis = System.currentTimeMillis()
        )
        LedgerUiState.Ready(
            transactions = txs,
            budgets = budgets,
            reminders = reminders,
            summary = summary,
            isCloudSynced = synced,
            syncErrorMessage = syncErr
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = LedgerUiState.Loading
    )

    init {
        startCloudSync()
    }

    private fun startCloudSync() {
        viewModelScope.launch {
            try {
                repository.pushUnsyncedLocalRecords(currentUserId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Pending local push failed", e)
            }

            repository.observeRemoteSyncPipeline(currentUserId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Cloud sync stream interrupted", rootError)
                    _isCloudSynced.value = false
                    _syncError.value = "Working offline — your data is saved locally and will sync automatically."
                }
                .collect {
                    _isCloudSynced.value = true
                    _syncError.value = null
                }
        }
    }

    fun dismissSyncError() {
        _syncError.value = null
    }

    fun ingestBankMessage(
        context: Context,
        sender: String,
        body: String,
        source: TransactionSource = TransactionSource.SMS
    ) {
        viewModelScope.launch {
            val result = repository.ingestBankMessage(
                userId = currentUserId,
                sender = sender,
                body = body,
                source = source
            ).getOrNull()

            if (result == null) {
                _toastEvents.tryEmit("Unable to process message.")
                return@launch
            }

            val tx = result.parsed.transaction
            val rem = result.parsed.detectedReminder
            when {
                tx != null -> {
                    NotificationHelper.showTransactionCaptured(context, tx)
                    _toastEvents.tryEmit("Captured ${tx.title} ($${"%.2f".format(tx.amount)}) in ${tx.category}")
                    result.triggeredBudgetAlert?.let { alert ->
                        NotificationHelper.showBudgetAlert(context, alert)
                        val prefix = if (alert.isExceeded) "Limit EXCEEDED" else "Budget warning"
                        _toastEvents.tryEmit("$prefix for ${alert.budget.category} (${alert.utilizationPct}%)")
                    }
                }
                rem != null -> {
                    NotificationHelper.showReminderDue(context, rem, daysRemaining = 3)
                    _toastEvents.tryEmit("Added ${rem.kind.name.lowercase()} reminder: ${rem.title}")
                }
                else -> {
                    _toastEvents.tryEmit(result.parsed.reason)
                }
            }
        }
    }

    fun addManualTransaction(
        context: Context,
        title: String,
        amount: Double,
        type: TransactionType,
        category: String,
        bankName: String
    ) {
        if (title.isBlank() || amount <= 0.0) {
            _toastEvents.tryEmit("Enter a valid merchant title and positive amount.")
            return
        }
        viewModelScope.launch {
            val tx = LedgerTransaction(
                id = "tx_${UUID.randomUUID().toString().replace("-", "").take(16)}",
                userId = currentUserId,
                title = title.trim(),
                amount = amount,
                type = type,
                category = category,
                source = TransactionSource.MANUAL,
                bankName = bankName.trim().ifBlank { "Manual Entry" },
                accountLast4 = "",
                rawMessage = null,
                occurredAtMillis = System.currentTimeMillis()
            )
            val res = repository.saveTransaction(tx)
            res.onSuccess { alert ->
                _toastEvents.tryEmit("Saved ${tx.title}")
                if (alert != null) {
                    NotificationHelper.showBudgetAlert(context, alert)
                    val label = if (alert.isExceeded) "Limit EXCEEDED" else "Budget warning"
                    _toastEvents.tryEmit("$label: ${alert.budget.category} at ${alert.utilizationPct}%")
                }
            }.onFailure { err ->
                _toastEvents.tryEmit("Saved locally (${err.localizedMessage ?: "sync pending"})")
            }
        }
    }

    fun deleteTransaction(txId: String) {
        viewModelScope.launch {
            repository.deleteTransaction(txId)
            _toastEvents.tryEmit("Transaction removed")
        }
    }

    fun saveCategoryBudget(category: String, limitAmount: Double, alertThresholdPct: Int) {
        if (category.isBlank() || limitAmount <= 0.0) {
            _toastEvents.tryEmit("Enter a valid category and positive budget limit.")
            return
        }
        viewModelScope.launch {
            val id = "cat_${category.lowercase().replace(Regex("[^a-z0-9]"), "_")}"
            val budget = CategoryBudget(
                id = id,
                userId = currentUserId,
                category = category,
                limitAmount = limitAmount,
                alertThresholdPct = alertThresholdPct.coerceIn(50, 100)
            )
            repository.saveBudget(budget).onSuccess {
                _toastEvents.tryEmit("Saved $category budget limit")
            }.onFailure {
                _toastEvents.tryEmit("Saved limit locally; cloud sync pending")
            }
        }
    }

    fun deleteBudget(budgetId: String) {
        viewModelScope.launch {
            repository.deleteBudget(budgetId)
            _toastEvents.tryEmit("Budget limit deleted")
        }
    }

    fun saveReminder(
        title: String,
        kind: ReminderKind,
        amount: Double,
        category: String,
        counterparty: String,
        daysFromNow: Int,
        cadence: ReminderCadence
    ) {
        if (title.isBlank() || amount <= 0.0) {
            _toastEvents.tryEmit("Enter a valid reminder title and positive amount.")
            return
        }
        viewModelScope.launch {
            val dueMillis = System.currentTimeMillis() + daysFromNow * 86_400_000L
            val reminder = PaymentReminder(
                id = "rem_${UUID.randomUUID().toString().replace("-", "").take(16)}",
                userId = currentUserId,
                title = title.trim(),
                kind = kind,
                amount = amount,
                category = category,
                counterparty = counterparty.trim(),
                dueDayMillis = dueMillis,
                cadence = cadence,
                paid = false
            )
            repository.saveReminder(reminder).onSuccess {
                _toastEvents.tryEmit("Reminder scheduled: ${reminder.title}")
            }.onFailure {
                _toastEvents.tryEmit("Saved reminder locally; cloud sync pending")
            }
        }
    }

    fun toggleReminderPaid(reminder: PaymentReminder) {
        viewModelScope.launch {
            repository.toggleReminderPaid(reminder)
        }
    }

    fun deleteReminder(reminderId: String) {
        viewModelScope.launch {
            repository.deleteReminder(reminderId)
            _toastEvents.tryEmit("Reminder deleted")
        }
    }

    fun sendDueRemindersCheck(context: Context, quietIfEmpty: Boolean = false) {
        val state = uiState.value as? LedgerUiState.Ready ?: return
        val urgent = state.summary.reminderEvaluations.filter { it.isOverdue || it.isDueSoon }
        if (urgent.isEmpty()) {
            if (!quietIfEmpty) {
                _toastEvents.tryEmit("No overdue or upcoming payments within 5 days.")
            }
        } else {
            urgent.forEach { eval ->
                NotificationHelper.showReminderDue(context, eval.reminder, eval.daysRemaining)
            }
        }
    }

    fun deleteAllData(successMessage: String) {
        viewModelScope.launch {
            repository.deleteAllUserData(currentUserId)
            _toastEvents.tryEmit(successMessage)
        }
    }

    fun deleteAccount(
        credentialManager: CredentialManager,
        successMessage: String,
        recentLoginRequiredMessage: String
    ) {
        viewModelScope.launch {
            try {
                repository.deleteAllUserData(currentUserId)
                val user = Firebase.auth.currentUser
                if (user != null) {
                    user.delete().await()
                }
                clearCredentialSession(credentialManager)
                _toastEvents.tryEmit(successMessage)
            } catch (e: CancellationException) {
                throw e
            } catch (e: FirebaseAuthRecentLoginRequiredException) {
                Log.w(TAG, "Recent login required before deleting account", e)
                _toastEvents.tryEmit(recentLoginRequiredMessage)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to delete account", e)
                _toastEvents.tryEmit(e.localizedMessage ?: recentLoginRequiredMessage)
            }
        }
    }

    private companion object {
        const val TAG = "LedgerVM"
    }
}
