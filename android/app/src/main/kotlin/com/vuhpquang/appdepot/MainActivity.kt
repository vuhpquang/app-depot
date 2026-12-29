package com.vuhpquang.appdepot

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import android.view.Menu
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
import com.vuhpquang.appdepot.ui.AppDepotRoot
import com.vuhpquang.appdepot.ui.AppDepotViewModel
import com.vuhpquang.appdepot.ui.ReleaseNotes
import com.vuhpquang.appdepot.ui.Shortcut
import com.vuhpquang.appdepot.ui.theme.AppDepotTheme
import kotlinx.coroutines.flow.MutableSharedFlow

class MainActivity : ComponentActivity() {
    private val vm: AppDepotViewModel by viewModels()

    /** Hardware-keyboard shortcuts on their way to the screens. */
    private val shortcuts = MutableSharedFlow<Shortcut>(extraBufferCapacity = 4)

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
                    AppDepotRoot(vm, shortcuts)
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
        (application as AppDepotApplication).show(this)
    }

    override fun onStop() {
        val app = application as AppDepotApplication
        app.hide(this)
        if (!isChangingConfigurations) app.pulse.onBackground()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
    }

    // --- Keyboard ------------------------------------------------------------------------------

    /** Ctrl+key that no text field or button wanted. */
    override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean {
        val shortcut = when (keyCode) {
            KeyEvent.KEYCODE_F -> Shortcut.Search
            KeyEvent.KEYCODE_R -> Shortcut.Refresh
            KeyEvent.KEYCODE_1 -> Shortcut.DeviceApps
            KeyEvent.KEYCODE_2 -> Shortcut.AllApps
            KeyEvent.KEYCODE_COMMA -> Shortcut.Settings
            else -> null
        }
        if (shortcut == null || !event.hasModifiers(KeyEvent.META_CTRL_ON)) return super.onKeyShortcut(keyCode, event)
        return shortcuts.tryEmit(shortcut)
    }

    // Esc is taken on both edges: an unhandled Esc can come back from the system as Back and leave the app.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean =
        keyCode == KeyEvent.KEYCODE_ESCAPE || super.onKeyDown(keyCode, event)

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_ESCAPE -> shortcuts.tryEmit(Shortcut.Escape)
        KeyEvent.KEYCODE_F5, KeyEvent.KEYCODE_REFRESH -> shortcuts.tryEmit(Shortcut.Refresh)
        else -> super.onKeyUp(keyCode, event)
    }

    /** The system's shortcut sheet (Meta + /). */
    override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>, menu: Menu?, deviceId: Int) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        fun ctrl(label: Int, key: Int) = KeyboardShortcutInfo(getString(label), key, KeyEvent.META_CTRL_ON)
        data += KeyboardShortcutGroup(
            getString(R.string.app_name),
            listOf(
                ctrl(R.string.action_search, KeyEvent.KEYCODE_F),
                ctrl(R.string.check_for_updates, KeyEvent.KEYCODE_R),
                ctrl(R.string.shortcut_device_apps, KeyEvent.KEYCODE_1),
                ctrl(R.string.action_show_all, KeyEvent.KEYCODE_2),
                ctrl(R.string.action_settings, KeyEvent.KEYCODE_COMMA),
            ),
        )
    }
}
