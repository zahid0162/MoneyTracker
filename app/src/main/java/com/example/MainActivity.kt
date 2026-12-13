package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.CategoryBudget
import com.example.core.TransactionSource
import com.example.data.LedgerRepository
import com.example.data.local.LedgerDatabase
import com.example.data.local.ThemeMode
import com.example.data.local.UserPreferences
import com.example.data.local.UserPreferencesRepository
import com.example.data.remote.FirestoreSyncDataSource
import com.example.sms.BankNotificationListenerService
import com.example.sms.NotificationHelper
import com.example.ui.LedgerUiState
import com.example.ui.LedgerViewModel
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.components.AddTransactionDialog
import com.example.ui.components.BudgetEditorDialog
import com.example.ui.components.ImportBankSmsDialog
import com.example.ui.components.ReminderEditorDialog
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.stringsFor
import com.example.ui.screens.ActivityScreen
import com.example.ui.screens.BudgetsScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.RemindersScreen
import com.example.ui.theme.LedgerPulseTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        NotificationHelper.ensureChannels(this)
        val prefsRepo = UserPreferencesRepository(applicationContext)
        setContent {
            val prefs by prefsRepo.preferencesFlow.collectAsStateWithLifecycle(initialValue = UserPreferences())
            val isDark = when (prefs.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            SideEffect {
                enableEdgeToEdge(
                    statusBarStyle = if (isDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                    navigationBarStyle = if (isDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                )
            }
            val strings = stringsFor(prefs.language)
            val layoutDirection = if (prefs.language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            CompositionLocalProvider(
                LocalAppStrings provides strings,
                LocalLayoutDirection provides layoutDirection
            ) {
                LedgerPulseTheme(darkTheme = isDark) {
                    AppContent(
                        prefs = prefs,
                        prefsRepo = prefsRepo
                    )
                }
            }
        }
    }
}

private enum class MainTab(
    val icon: ImageVector,
    val testTag: String
) {
    OVERVIEW(Icons.Filled.Dashboard, "nav_overview"),
    ACTIVITY(Icons.AutoMirrored.Filled.ReceiptLong, "nav_activity"),
    BUDGETS(Icons.Filled.AccountBalanceWallet, "nav_budgets"),
    REMINDERS(Icons.Filled.EventRepeat, "nav_reminders"),
    PROFILE(Icons.Filled.Person, "nav_profile");

    fun label(strings: AppStrings): String = when (this) {
        OVERVIEW -> strings.navOverview
        ACTIVITY -> strings.navActivity
        BUDGETS -> strings.navBudgets
        REMINDERS -> strings.navReminders
        PROFILE -> strings.navProfile
    }
}

@Composable
fun AppContent(
    prefs: UserPreferences = UserPreferences(),
    prefsRepo: UserPreferencesRepository? = null
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            LedgerMainShell(
                currentUserId = user.uid,
                userDisplayName = user.displayName ?: user.email ?: "MoneyTrack User",
                userEmail = user.email.orEmpty(),
                prefs = prefs,
                prefsRepo = prefsRepo
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LedgerMainShell(
    currentUserId: String,
    userDisplayName: String,
    userEmail: String,
    prefs: UserPreferences,
    prefsRepo: UserPreferencesRepository?
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: LedgerViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val dao = LedgerDatabase.getInstance(app).ledgerDao()
                val repository = LedgerRepository(
                    dao = dao,
                    remote = FirestoreSyncDataSource(db)
                )
                LedgerViewModel(repository, currentUserId)
            }
        }
    )

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.toastEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    var smsGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var notifListenerEnabled by remember {
        mutableStateOf(BankNotificationListenerService.isEnabled(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                smsGranted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECEIVE_SMS
                ) == PackageManager.PERMISSION_GRANTED
                notifListenerEnabled = BankNotificationListenerService.isEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        smsGranted = results[Manifest.permission.RECEIVE_SMS] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) ==
            PackageManager.PERMISSION_GRANTED
    }

    val requestPermissionsAction = {
        val perms = buildList {
            add(Manifest.permission.RECEIVE_SMS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
        permissionLauncher.launch(perms)
    }

    var selectedTab by remember { mutableStateOf(MainTab.OVERVIEW) }
    var showImportSmsDialog by remember { mutableStateOf(false) }
    var showAddTransaction by remember { mutableStateOf(false) }
    var editingBudget by remember { mutableStateOf<CategoryBudget?>(null) }
    var showBudgetDialog by remember { mutableStateOf(false) }
    var showReminderDialog by remember { mutableStateOf(false) }

    if (selectedTab != MainTab.OVERVIEW) {
        BackHandler { selectedTab = MainTab.OVERVIEW }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    ),
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Text(
                                    text = if (selectedTab == MainTab.PROFILE) strings.profileTitle else strings.appName,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (selectedTab != MainTab.PROFILE) {
                                    Text(
                                        text = userDisplayName,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    },
                    actions = {
                        val ready = uiState as? LedgerUiState.Ready
                        val synced = ready?.isCloudSynced == true
                        Surface(
                            color = if (synced) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (synced) Icons.Filled.CloudDone else Icons.Filled.CloudOff,
                                    contentDescription = if (synced) strings.syncedLabel else strings.localLabel,
                                    tint = if (synced) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = if (synced) strings.syncedLabel else strings.localLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (synced) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(
                            onClick = { showImportSmsDialog = true },
                            modifier = Modifier.testTag("top_import_sms_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Sms,
                                contentDescription = strings.importSms
                            )
                        }
                        IconButton(
                            onClick = {
                                signOutUser(
                                    credentialManager = credentialManager,
                                    scope = scope
                                )
                            },
                            modifier = Modifier.testTag("sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                                contentDescription = strings.logoutAction
                            )
                        }
                    }
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        MainTab.entries.forEach { tab ->
                            val label = tab.label(strings)
                            NavigationBarItem(
                                selected = selectedTab == tab,
                                onClick = { selectedTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = label
                                    )
                                },
                                label = {
                                    Text(
                                        text = label,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            },
            floatingActionButton = {
                if (selectedTab != MainTab.PROFILE) {
                    FloatingActionButton(
                        onClick = {
                            when (selectedTab) {
                                MainTab.BUDGETS -> {
                                    editingBudget = null
                                    showBudgetDialog = true
                                }
                                MainTab.REMINDERS -> showReminderDialog = true
                                else -> showAddTransaction = true
                            }
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = CircleShape,
                        modifier = Modifier.testTag("primary_add_fab")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = strings.addButton
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(modifier = Modifier.weight(0.1f))
                        MainTab.entries.forEach { tab ->
                            val label = tab.label(strings)
                            NavigationRailItem(
                                selected = selectedTab == tab,
                                onClick = { selectedTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = label
                                    )
                                },
                                label = {
                                    Text(
                                        text = label,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.background),
                    contentAlignment = Alignment.TopCenter
                ) {
                    when (val state = uiState) {
                        LedgerUiState.Loading -> {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        }

                        is LedgerUiState.Ready -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .widthIn(max = 840.dp)
                                    .fillMaxWidth()
                            ) {
                                if (state.syncErrorMessage != null && selectedTab != MainTab.PROFILE) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = state.syncErrorMessage,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }

                                when (selectedTab) {
                                    MainTab.OVERVIEW -> OverviewScreen(
                                        state = state,
                                        smsPermissionGranted = smsGranted,
                                        notificationListenerEnabled = notifListenerEnabled,
                                        onRequestSmsPermissions = requestPermissionsAction,
                                        onOpenNotificationListenerSettings = {
                                            context.startActivity(
                                                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                            )
                                        },
                                        onOpenImportSms = { showImportSmsDialog = true },
                                        onNavigateToBudgets = { selectedTab = MainTab.BUDGETS },
                                        onNavigateToReminders = { selectedTab = MainTab.REMINDERS },
                                        onNavigateToActivity = { selectedTab = MainTab.ACTIVITY }
                                    )

                                    MainTab.ACTIVITY -> ActivityScreen(
                                        transactions = state.transactions,
                                        onDeleteTransaction = { viewModel.deleteTransaction(it) },
                                        onOpenImportSms = { showImportSmsDialog = true }
                                    )

                                    MainTab.BUDGETS -> BudgetsScreen(
                                        evaluations = state.summary.budgetEvaluations,
                                        onAddOrEditBudget = { budget ->
                                            editingBudget = budget
                                            showBudgetDialog = true
                                        },
                                        onDeleteBudget = { viewModel.deleteBudget(it) }
                                    )

                                    MainTab.REMINDERS -> RemindersScreen(
                                        evaluations = state.summary.reminderEvaluations,
                                        onAddReminder = { showReminderDialog = true },
                                        onTogglePaid = { viewModel.toggleReminderPaid(it) },
                                        onDeleteReminder = { viewModel.deleteReminder(it) }
                                    )

                                    MainTab.PROFILE -> ProfileScreen(
                                        displayName = userDisplayName,
                                        email = userEmail,
                                        themeMode = prefs.themeMode,
                                        language = prefs.language,
                                        smsPermissionGranted = smsGranted,
                                        notificationListenerEnabled = notifListenerEnabled,
                                        onSelectThemeMode = { mode ->
                                            scope.launch { prefsRepo?.setThemeMode(mode) }
                                        },
                                        onSelectLanguage = { lang ->
                                            scope.launch { prefsRepo?.setLanguage(lang) }
                                        },
                                        onRequestSmsPermission = requestPermissionsAction,
                                        onOpenNotificationSettings = {
                                            context.startActivity(
                                                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                            )
                                        },
                                        onSignOut = {
                                            signOutUser(
                                                credentialManager = credentialManager,
                                                scope = scope
                                            )
                                        },
                                        onDeleteAllData = {
                                            viewModel.deleteAllData(strings.allDataDeletedMsg)
                                        },
                                        onDeleteAccount = {
                                            viewModel.deleteAccount(
                                                credentialManager = credentialManager,
                                                successMessage = strings.accountDeletedMsg,
                                                recentLoginRequiredMessage = strings.recentLoginRequiredMsg
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(uiState is LedgerUiState.Ready) {
        if (uiState is LedgerUiState.Ready) {
            viewModel.sendDueRemindersCheck(context, quietIfEmpty = true)
        }
    }

    if (showImportSmsDialog) {
        ImportBankSmsDialog(
            onDismiss = { showImportSmsDialog = false },
            onParseSms = { sender, body ->
                viewModel.ingestBankMessage(
                    context = context,
                    sender = sender,
                    body = body,
                    source = TransactionSource.SMS
                )
            }
        )
    }

    if (showAddTransaction) {
        AddTransactionDialog(
            onDismiss = { showAddTransaction = false },
            onSave = { title, amount, type, category, bankName ->
                viewModel.addManualTransaction(
                    context = context,
                    title = title,
                    amount = amount,
                    type = type,
                    category = category,
                    bankName = bankName
                )
            }
        )
    }

    if (showBudgetDialog) {
        BudgetEditorDialog(
            existing = editingBudget,
            onDismiss = { showBudgetDialog = false },
            onSave = { category, limitAmount, thresholdPct ->
                viewModel.saveCategoryBudget(category, limitAmount, thresholdPct)
            }
        )
    }

    if (showReminderDialog) {
        ReminderEditorDialog(
            onDismiss = { showReminderDialog = false },
            onSave = { title, kind, amount, category, counterparty, daysFromNow, cadence ->
                viewModel.saveReminder(
                    title = title,
                    kind = kind,
                    amount = amount,
                    category = category,
                    counterparty = counterparty,
                    daysFromNow = daysFromNow,
                    cadence = cadence
                )
            }
        )
    }
}
