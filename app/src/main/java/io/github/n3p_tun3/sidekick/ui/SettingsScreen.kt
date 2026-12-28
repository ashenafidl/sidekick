package io.github.n3p_tun3.sidekick.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.n3p_tun3.sidekick.Apps
import io.github.n3p_tun3.sidekick.Guard
import io.github.n3p_tun3.sidekick.GuardState
import io.github.n3p_tun3.sidekick.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(state: GuardState, onBack: () -> Unit, onShowSetup: () -> Unit) {
    val ctx = LocalContext.current
    BackHandler(onBack = onBack)
    val version = remember {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
    }
    val sourceUrl = stringResource(R.string.source_url)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {
            ListItem(
                modifier = Modifier.clickable { Guard.setToggleAdb(ctx, !state.toggleAdb) },
                headlineContent = { Text(stringResource(R.string.settings_usb_title)) },
                supportingContent = { Text(stringResource(R.string.settings_usb_body)) },
                trailingContent = {
                    Switch(checked = state.toggleAdb, onCheckedChange = { Guard.setToggleAdb(ctx, it) })
                },
            )
            if (Build.VERSION.SDK_INT >= 30) {
                ListItem(
                    modifier = Modifier.clickable { Guard.setToggleWifiAdb(ctx, !state.toggleWifiAdb) },
                    headlineContent = { Text(stringResource(R.string.settings_wifi_title)) },
                    supportingContent = { Text(stringResource(R.string.settings_wifi_body)) },
                    trailingContent = {
                        Switch(
                            checked = state.toggleWifiAdb,
                            onCheckedChange = { Guard.setToggleWifiAdb(ctx, it) },
                        )
                    },
                )
            }
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_auto_title)) },
                supportingContent = {
                    Text(
                        stringResource(
                            if (state.hasUsageAccess) R.string.settings_auto_on else R.string.settings_auto_off
                        )
                    )
                },
                trailingContent = if (state.hasUsageAccess) null else {
                    {
                        TextButton(onClick = { Apps.openUsageAccessSettings(ctx) }) {
                            Text(stringResource(R.string.allow))
                        }
                    }
                },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_tile_title)) },
                supportingContent = {
                    Text(
                        stringResource(
                            if (Build.VERSION.SDK_INT >= 33) R.string.settings_tile_body
                            else R.string.settings_tile_manual
                        )
                    )
                },
                trailingContent = if (Build.VERSION.SDK_INT >= 33) {
                    {
                        TextButton(onClick = { Apps.requestTile(ctx) }) {
                            Text(stringResource(R.string.settings_tile_add))
                        }
                    }
                } else null,
            )

            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            ListItem(
                modifier = Modifier.clickable(onClick = onShowSetup),
                headlineContent = { Text(stringResource(R.string.settings_setup)) },
            )

            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            ListItem(
                leadingContent = { MaskBadge(40.dp) },
                headlineContent = { Text(stringResource(R.string.app_name)) },
                supportingContent = { Text(stringResource(R.string.settings_version, version)) },
            )
            ListItem(
                modifier = Modifier.clickable { Apps.openUrl(ctx, sourceUrl) },
                headlineContent = { Text(stringResource(R.string.settings_source)) },
                supportingContent = {
                    Text(sourceUrl.removePrefix("https://"), color = MaterialTheme.colorScheme.primary)
                },
            )
        }
    }
}
