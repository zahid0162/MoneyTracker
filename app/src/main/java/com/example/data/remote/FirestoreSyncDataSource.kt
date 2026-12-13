package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.core.CategoryBudget
import com.example.core.LedgerTransaction
import com.example.core.PaymentReminder
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FirestoreSyncDataSource(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun sanitizeDocId(rawId: String): String =
        rawId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128).ifEmpty { "doc_${System.currentTimeMillis()}" }

    fun observeTransactions(userId: String): Flow<List<LedgerTransaction>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid/transactions"
        emitAll(
            db.collection("users").document(uid).collection("transactions")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FirestoreTransactionDto::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { it.toDomain() }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeBudgets(userId: String): Flow<List<CategoryBudget>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid/budgets"
        emitAll(
            db.collection("users").document(uid).collection("budgets")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FirestoreBudgetDto::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { it.toDomain() }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeReminders(userId: String): Flow<List<PaymentReminder>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid/reminders"
        emitAll(
            db.collection("users").document(uid).collection("reminders")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FirestoreReminderDto::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { it.toDomain() }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveTransaction(tx: LedgerTransaction): Result<Unit> {
        val docId = sanitizeDocId(tx.id)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/transactions/$docId"
        return try {
            val uid = requireUserId()
            require(tx.amount > 0.0) { "Amount must be positive" }
            val docRef = db.collection("users").document(uid).collection("transactions").document(docId)
            docPath = docRef.path
            val exists = docRef.get().await().exists()
            if (!exists) {
                docRef.set(tx.toCreateFirestoreMap(uid)).await()
            } else {
                val updates = mapOf(
                    "title" to tx.title.trim().take(120).ifEmpty { "Transaction" },
                    "amount" to tx.amount.coerceIn(0.01, 1_000_000_000.0),
                    "type" to tx.type.name,
                    "category" to tx.category.trim().take(40).ifEmpty { "Other" },
                    "bankName" to tx.bankName.trim().take(60),
                    "accountLast4" to tx.accountLast4.trim().take(10),
                    "rawMessage" to tx.rawMessage?.trim()?.take(1000),
                    "occurredAtMillis" to tx.occurredAtMillis.coerceAtLeast(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteTransaction(txId: String): Result<Unit> {
        val docId = sanitizeDocId(txId)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/transactions/$docId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("transactions").document(docId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveBudget(budget: CategoryBudget): Result<Unit> {
        val docId = sanitizeDocId(budget.id)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/budgets/$docId"
        return try {
            val uid = requireUserId()
            require(budget.limitAmount > 0.0) { "Budget limit must be positive" }
            val docRef = db.collection("users").document(uid).collection("budgets").document(docId)
            docPath = docRef.path
            val exists = docRef.get().await().exists()
            if (!exists) {
                docRef.set(budget.toCreateFirestoreMap(uid)).await()
            } else {
                docRef.update(budget.toUpdateFirestoreMap()).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteBudget(budgetId: String): Result<Unit> {
        val docId = sanitizeDocId(budgetId)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/budgets/$docId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("budgets").document(docId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveReminder(reminder: PaymentReminder): Result<Unit> {
        val docId = sanitizeDocId(reminder.id)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/reminders/$docId"
        return try {
            val uid = requireUserId()
            require(reminder.amount > 0.0) { "Amount must be positive" }
            val docRef = db.collection("users").document(uid).collection("reminders").document(docId)
            docPath = docRef.path
            val exists = docRef.get().await().exists()
            if (!exists) {
                docRef.set(reminder.toCreateFirestoreMap(uid)).await()
            } else {
                docRef.update(reminder.toUpdateFirestoreMap()).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteReminder(reminderId: String): Result<Unit> {
        val docId = sanitizeDocId(reminderId)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/reminders/$docId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("reminders").document(docId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteAllUserData(userId: String): Result<Unit> {
        var currentPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch" }
            val userDoc = db.collection("users").document(uid)
            val subcollections = listOf("transactions", "budgets", "reminders")
            for (sub in subcollections) {
                currentPath = "users/$uid/$sub"
                val snapshot = userDoc.collection(sub).get().await()
                val docs = snapshot.documents
                for (chunk in docs.chunked(450)) {
                    val batch = db.batch()
                    chunk.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, currentPath)
            Result.failure(e)
        }
    }
}
