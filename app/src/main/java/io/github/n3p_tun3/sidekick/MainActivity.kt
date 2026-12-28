package io.github.n3p_tun3.sidekick

import android.content.Context
import android.content.SharedPreferences
import android.database.ContentObserver
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import io.github.n3p_tun3.sidekick.ui.HomeScreen
import io.github.n3p_tun3.sidekick.ui.SettingsScreen
import io.github.n3p_tun3.sidekick.ui.SetupScreen
import io.github.n3p_tun3.sidekick.ui.SidekickTheme

/** A snapshot of everything the UI shows. Re-read whenever something may have changed. */
data class GuardState(
    val hasPermission: Boolean,
    val hasUsageAccess: Boolean,
    val setupDone: Boolean,
    val devOn: Boolean,
    val adbOn: Boolean,
    val wifiAdbOn: Boolean,
    val hiddenFor: String?,
    val protected: Set<String>,
    val toggleAdb: Boolean,
    val toggleWifiAdb: Boolean,
) {
    companion object {
        fun read(ctx: Context) = GuardState(
            hasPermission = Guard.hasPermission(ctx),
            hasUsageAccess = Guard.hasUsageAccess(ctx),
            setupDone = Guard.setupDone(ctx),
            devOn = Guard.devOptionsOn(ctx),
            adbOn = Guard.adbOn(ctx),
            wifiAdbOn = Guard.wifiAdbOn(ctx),
            hiddenFor = Guard.hiddenFor(ctx),
            protected = Guard.protectedPackages(ctx),
            toggleAdb = Guard.toggleAdb(ctx),
            toggleWifiAdb = Guard.toggleWifiAdb(ctx),
        )
    }
}

class MainActivity : ComponentActivity() {

    /** Bumped whenever settings or preferences change; the UI re-reads [GuardState]. */
    private var tick by mutableIntStateOf(0)

    private val settingsObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            tick++
        }
    }

    // Kept in a field: SharedPreferences only holds listeners weakly.
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> tick++ }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        contentResolver.registerContentObserver(Guard.devUri, false, settingsObserver)
        contentResolver.registerContentObserver(Guard.adbUri, false, settingsObserver)
        if (Build.VERSION.SDK_INT >= 30) {
            contentResolver.registerContentObserver(Guard.wifiAdbUri, false, settingsObserver)
        }
        Guard.prefs(this).registerOnSharedPreferenceChangeListener(prefsListener)

        setContent {
            SidekickTheme {
                val t = tick
                val state = remember(t) { GuardState.read(this) }
                SidekickApp(state, refresh = { tick++ })
            }
        }
    }

    override fun onResume() {
        super.onResume()
        tick++ // permissions may have changed in system settings
    }

    override fun onDestroy() {
        contentResolver.unregisterContentObserver(settingsObserver)
        Guard.prefs(this).unregisterOnSharedPreferenceChangeListener(prefsListener)
        super.onDestroy()
    }
}

@Composable
private fun SidekickApp(state: GuardState, refresh: () -> Unit) {
    val ctx = LocalContext.current
    var showSettings by rememberSaveable { mutableStateOf(false) }

    when {
        !state.hasPermission || !state.setupDone -> SetupScreen(
            state = state,
            refresh = refresh,
            onDone = { Guard.setSetupDone(ctx, true) },
        )
        showSettings -> SettingsScreen(
            state = state,
            onBack = { showSettings = false },
            onShowSetup = {
                showSettings = false
                Guard.setSetupDone(ctx, false)
            },
        )
        else -> HomeScreen(state = state, onOpenSettings = { showSettings = true })
    }
}
