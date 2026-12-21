package com.dowa.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dowa.app.share.PendingShare
import com.dowa.app.ui.MainScreen
import com.dowa.app.ui.MainViewModel
import com.dowa.app.ui.theme.DowaTheme
import com.dowa.app.util.Intents

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val folderLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            viewModel.onFolderPicked(uri)
        }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* result ignored: downloads run silently if denied */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        viewModel.onSharedUrl(intent?.getStringExtra(PendingShare.EXTRA_URL))
        maybeRequestNotificationPermission()

        setContent {
            DowaTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                MainScreen(
                    state = state,
                    onPickFolder = { folderLauncher.launch(null) },
                    onSaveServer = viewModel::saveServerSettings,
                    onTestConnection = viewModel::testConnection,
                    onRetry = viewModel::retry,
                    onDelete = viewModel::delete,
                    onOpen = viewModel::open,
                    onClearCompleted = viewModel::clearCompleted,
                    onBatteryFix = ::requestBatteryExemption,
                    onMessageShown = viewModel::consumeMessage,
                )
            }
        }
    }

    /** singleTask: a second share while Dowa is open arrives here. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.onSharedUrl(intent.getStringExtra(PendingShare.EXTRA_URL))
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshBatteryStatus()
    }

    private fun maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun requestBatteryExemption() {
        runCatching { startActivity(Intents.requestBatteryExemption(this)) }
            .onFailure {
                // Some OEM builds block the direct dialog — fall back to app settings.
                runCatching {
                    startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:$packageName"),
                        ),
                    )
                }
            }
    }
}