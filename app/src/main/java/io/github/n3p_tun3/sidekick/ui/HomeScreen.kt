package io.github.n3p_tun3.sidekick.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.n3p_tun3.sidekick.Apps
import io.github.n3p_tun3.sidekick.Guard
import io.github.n3p_tun3.sidekick.GuardState
import io.github.n3p_tun3.sidekick.InstalledApp
import io.github.n3p_tun3.sidekick.R
import io.github.n3p_tun3.sidekick.WatchService
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(state: GuardState, onOpenSettings: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var showPicker by rememberSaveable { mutableStateOf(false) }

    // Sidekick's notification is how a user turns things back on by hand, so ask once.
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    val installed by produceState<List<InstalledApp>?>(null) { value = Apps.load(ctx) }
    val protectedApps = remember(installed, state.protected) {
        state.protected
            .map { pkg -> installed?.find { it.pkg == pkg } ?: InstalledApp(pkg, Apps.label(ctx, pkg)) }
            .sortedBy { it.label.lowercase() }
    }
    val addedMessage = stringResource(R.string.added_snackbar)
    val addToHome = stringResource(R.string.add_to_home)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings))
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showPicker = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.add_app)) },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val dir = LocalLayoutDirection.current
        LazyColumn(
            contentPadding = PaddingValues(
                start = padding.calculateStartPadding(dir),
                end = padding.calculateEndPadding(dir),
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 96.dp, // room for the button
            ),
        ) {
            item { StatusCard(state) }
            if (!state.hasUsageAccess) item { UsageBanner() }
            item {
                Text(
                    stringResource(R.string.apps_header),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 4.dp),
                )
            }
            if (protectedApps.isEmpty()) {
                item { EmptyState() }
            } else {
                items(protectedApps, key = { it.pkg }) { app ->
                    ProtectedAppRow(
                        app = app,
                        installed = installed == null || installed!!.any { it.pkg == app.pkg },
                        onOpen = { Apps.open(ctx, app.pkg) },
                        onAddToHome = { Apps.pinShortcut(ctx, app) },
                        onRemove = { Apps.unprotect(ctx, app.pkg) },
                    )
                }
            }
        }
    }

    if (showPicker) {
        AppPickerSheet(
            apps = installed,
            exclude = state.protected,
            onPick = { app ->
                showPicker = false
                Guard.setProtected(ctx, app.pkg, true)
                scope.launch {
                    val result = snackbar.showSnackbar(addedMessage.format(app.label), actionLabel = addToHome)
                    if (result == SnackbarResult.ActionPerformed) Apps.pinShortcut(ctx, app)
                }
            },
            onDismiss = { showPicker = false },
        )
    }
}

@Composable
private fun StatusCard(state: GuardState) {
    val ctx = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val subtitle = when {
        state.hiddenFor != null -> stringResource(R.string.status_hidden_for, Apps.label(ctx, state.hiddenFor))
        state.adbOn -> stringResource(R.string.status_usb_on)
        else -> stringResource(R.string.status_usb_off)
    }
    val wifiSubtitle = if (state.hiddenFor == null && Build.VERSION.SDK_INT >= 30) {
        stringResource(if (state.wifiAdbOn) R.string.status_wifi_on else R.string.status_wifi_off)
    } else null
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (state.devOn) colors.primaryContainer else colors.surfaceContainerHigh,
            contentColor = if (state.devOn) colors.onPrimaryContainer else colors.onSurface,
        ),
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MaskBadge(48.dp)
            Column(
                Modifier
                    .weight(1f)
                    .padding(horizontal = 16.dp)
            ) {
                Text(
                    stringResource(if (state.devOn) R.string.status_on else R.string.status_off),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(subtitle, style = MaterialTheme.typography.bodyMedium)
                if (wifiSubtitle != null) {
                    Text(wifiSubtitle, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Switch(
                checked = state.devOn,
                onCheckedChange = {
                    Guard.toggle(ctx)
                    if (!Guard.isHidden(ctx)) WatchService.stop(ctx)
                },
            )
        }
    }
}

@Composable
private fun UsageBanner() {
    val ctx = LocalContext.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.usage_banner),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { Apps.openUsageAccessSettings(ctx) }) {
                Text(stringResource(R.string.allow))
            }
        }
    }
}

@Composable
private fun EmptyState() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MaskBadge(72.dp)
        Text(
            stringResource(R.string.apps_empty_title),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.apps_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ProtectedAppRow(
    app: InstalledApp,
    installed: Boolean,
    onOpen: () -> Unit,
    onAddToHome: () -> Unit,
    onRemove: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    ListItem(
        modifier = Modifier.clickable(enabled = installed, onClick = onOpen),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        leadingContent = { AppIcon(app.pkg) },
        headlineContent = { Text(app.label) },
        supportingContent = {
            Text(stringResource(if (installed) R.string.app_item_hint else R.string.app_not_installed))
        },
        trailingContent = {
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more_options))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (installed) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.add_to_home)) },
                            leadingIcon = { Icon(Icons.Filled.Home, contentDescription = null) },
                            onClick = { menu = false; onAddToHome() },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.remove)) },
                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                        onClick = { menu = false; onRemove() },
                    )
                }
            }
        },
    )
}
