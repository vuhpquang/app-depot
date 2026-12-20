package com.vuhpquang.appdepot

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.vuhpquang.appdepot.ui.AppDepotViewModel
import com.vuhpquang.appdepot.ui.AppDetailScreen
import com.vuhpquang.appdepot.ui.Features
import com.vuhpquang.appdepot.ui.HistoryScreen
import com.vuhpquang.appdepot.ui.HomeScreen
import com.vuhpquang.appdepot.ui.ReleaseNotes
import com.vuhpquang.appdepot.ui.SettingsScreen
import com.vuhpquang.appdepot.ui.theme.AppDepotTheme

class MainActivity : ComponentActivity() {
    private val vm: AppDepotViewModel by viewModels()

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* denied: checks still run, just silently */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        (application as AppDepotApplication).pulse.launched()
        askForNotificationsOnce()
        enableEdgeToEdge()
        setContent {
            val prefs by vm.settingsUi.collectAsStateWithLifecycle()
            AppDepotTheme(dynamicColor = prefs.dynamicColor) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val nav = rememberNavController()
                    NavHost(nav, startDestination = "home") {
                        composable("home") {
                            HomeScreen(
                                vm,
                                onOpenApp = { vm.feature(Features.APP_DETAIL); nav.navigate("app/$it") },
                                onSettings = { vm.feature(Features.SETTINGS); nav.navigate("settings") },
                                onHistory = { vm.feature(Features.HISTORY); nav.navigate("history") },
                            )
                        }
                        composable("app/{slug}", arguments = listOf(navArgument("slug") { type = NavType.StringType })) { entry ->
                            AppDetailScreen(vm, entry.arguments?.getString("slug").orEmpty(), onBack = { nav.popBackStack() })
                        }
                        composable("history") { HistoryScreen(vm, onBack = { nav.popBackStack() }) }
                        composable("settings") { SettingsScreen(vm, onBack = { nav.popBackStack() }) }
                    }
                    val whatsNew by vm.whatsNew.collectAsStateWithLifecycle()
                    whatsNew?.let { w ->
                        AlertDialog(
                            onDismissRequest = vm::dismissWhatsNew,
                            icon = { Icon(Icons.Outlined.NewReleases, contentDescription = null) },
                            title = { Text(stringResource(R.string.whats_new_title, w.version)) },
                            text = { ReleaseNotes(w.notes, Modifier.verticalScroll(rememberScrollState())) },
                            confirmButton = { TextButton(vm::dismissWhatsNew) { Text(stringResource(R.string.action_ok)) } },
                        )
                    }
                }
            }
        }
    }

    private fun askForNotificationsOnce() {
        val settings = (application as AppDepotApplication).settings
        if (Build.VERSION.SDK_INT < 33 || settings.notificationsAsked) return
        settings.notificationsAsked = true
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onStart() {
        super.onStart()
        (application as AppDepotApplication).foreground = true
    }

    override fun onStop() {
        val app = application as AppDepotApplication
        app.foreground = false
        if (!isChangingConfigurations) app.pulse.onBackground()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
    }
}
