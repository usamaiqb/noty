package com.noty.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.noty.app.ui.theme.NotyTheme
import com.noty.app.utils.AppLanguage
import com.noty.app.utils.QuickNoteTileService
import com.noty.app.utils.ThemeManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    // The answer needs no handling here: NotyApp rechecks notification access whenever the
    // app resumes, which includes the moment this prompt closes.
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    // Opens the new-note editor: set by the Quick Settings tile, or by quick note mode.
    private var openNewNote by mutableStateOf(false)

    // Holds the splash screen until quick note mode has been read, so a launch straight
    // into the editor doesn't flash the notes list first.
    private var launchSettled = true

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        // The language picked in Settings, below Android 13. Android 13 and later apply it.
        AppLanguage.overrideConfiguration(newBase)?.let(::applyOverrideConfiguration)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { !launchSettled }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AppLanguage.moveToSystem(this)

        val viewModel = ViewModelProvider(
            this,
            NotyViewModelFactory(application)
        )[NotyViewModel::class.java]
        // The default factory builds an AndroidViewModel from the Application on its own.
        val backupViewModel = ViewModelProvider(this)[BackupViewModel::class.java]

        checkNotificationPermission()
        // Restores the notifications on app start. Also on each recreation: a language change
        // recreates this Activity, but not the ViewModel or the notifications it posted.
        viewModel.syncNotifications()

        if (intent?.action == QuickNoteTileService.ACTION_ADD_NOTE) {
            openNewNote = true
        } else if (savedInstanceState == null && intent.isLauncherStart()) {
            // Quick note mode acts on a fresh start from the launcher only: not on rotation
            // or process restore, and not when a note's notification opened the app.
            launchSettled = false
            lifecycleScope.launch {
                if (viewModel.quickNoteOnLaunchFlow.first()) openNewNote = true
                launchSettled = true
            }
        }

        setContent {
            val dynamicColors by viewModel.dynamicColorsFlow.collectAsStateWithLifecycle(true)
            val themeMode by viewModel.themeFlow
                .collectAsStateWithLifecycle(ThemeManager.ThemeMode.SYSTEM)
            NotyTheme(themeMode = themeMode, dynamicColor = dynamicColors) {
                NotyApp(
                    viewModel = viewModel,
                    backupViewModel = backupViewModel,
                    pendingAddNote = openNewNote,
                    onConsumeAddNote = { openNewNote = false }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == QuickNoteTileService.ACTION_ADD_NOTE) {
            openNewNote = true
        }
    }

    private fun Intent?.isLauncherStart() =
        this != null && action == Intent.ACTION_MAIN && hasCategory(Intent.CATEGORY_LAUNCHER)

    private fun checkNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
