package com.rl.fastgallery

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity

class MainActivity : FragmentActivity() {

    private val vm: GalleryViewModel by viewModels()
    private var isPickerIntent by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!vm.popScreen()) {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            }
        })

        setContent {
            val state by vm.state.collectAsState()
            val isDark = isDarkThemeForSettings(state.settings)
            val view = LocalView.current

            LaunchedEffect(isDark) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !isDark
                    isAppearanceLightNavigationBars = !isDark
                }
            }

            FastGalleryTheme(settings = state.settings) {
                FastGalleryRoot(
                    state = state,
                    vm = vm,
                    isPickerMode = isPickerIntent,
                    onPickMedia = { media ->
                        val resultIntent = Intent().apply {
                            data = media.uri
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        setResult(Activity.RESULT_OK, resultIntent)
                        finish()
                    },
                    onRequestAllFilesAccess = { requestAllFilesAccess() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_PICK, Intent.ACTION_GET_CONTENT -> {
                isPickerIntent = true
            }
            Intent.ACTION_VIEW, Intent.ACTION_ATTACH_DATA -> {
                isPickerIntent = false
                val uri: Uri? = intent.data
                if (uri != null) {
                    vm.openExternalUri(uri)
                }
            }
            else -> {
                isPickerIntent = false
            }
        }
    }

    private fun requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val directIntent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:$packageName")
            )
            val fallbackIntent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
            runCatching {
                startActivity(directIntent)
            }.onFailure {
                runCatching { startActivity(fallbackIntent) }
            }
        }
    }
}

private fun requiredMediaPermissions(): Array<String> {
    return when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO
        )
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
}

private fun hasMediaPermission(context: android.content.Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) {
        return true
    }
    return requiredMediaPermissions().all { perm ->
        ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }
}

@Composable
private fun FastGalleryRoot(
    state: GalleryUiState,
    vm: GalleryViewModel,
    isPickerMode: Boolean,
    onPickMedia: (GalleryMedia) -> Unit,
    onRequestAllFilesAccess: () -> Unit
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var permissionGranted by remember { mutableStateOf(hasMediaPermission(context)) }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permissionGranted = hasMediaPermission(context)
        if (permissionGranted) vm.startObservingIfPermitted()
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) vm.exportBackup(uri)
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importBackup(uri)
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                val nowGranted = hasMediaPermission(context)
                if (nowGranted != permissionGranted) {
                    permissionGranted = nowGranted
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(permissionGranted) {
        if (permissionGranted) {
            vm.startObservingIfPermitted()
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            vm.clearMessage()
        }
    }

    val currentScreen = state.currentScreen
    val showBottomBar = permissionGranted &&
        currentScreen is AppScreen.Main &&
        !state.isSelectionMode &&
        !isPickerMode

    // Allow external ACTION_VIEW without forcing media library permission
    val bypassPermForExternalViewer = currentScreen is AppScreen.Viewer && currentScreen.externalUriMode

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    MainTab.entries.forEach { tab ->
                        val icon = when (tab) {
                            MainTab.PHOTOS -> Icons.Rounded.PhotoLibrary
                            MainTab.ALBUMS -> Icons.Rounded.Folder
                            MainTab.TOOLS -> Icons.Rounded.Build
                            MainTab.SETTINGS -> Icons.Rounded.Settings
                        }
                        NavigationBarItem(
                            selected = state.currentTab == tab,
                            onClick = { vm.selectTab(tab) },
                            icon = { Icon(icon, contentDescription = tab.title) },
                            label = { Text(tab.title, maxLines = 1) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (currentScreen is AppScreen.Viewer || currentScreen is AppScreen.Editor) androidx.compose.foundation.layout.PaddingValues() else innerPadding)
        ) {
            if (!permissionGranted && !bypassPermForExternalViewer) {
                PermissionOnboarding(
                    onGrant = { permLauncher.launch(requiredMediaPermissions()) },
                    onGrantAllFiles = {
                        onRequestAllFilesAccess()
                        permissionGranted = hasMediaPermission(context)
                    }
                )
            } else {
                when (currentScreen) {
                    is AppScreen.Main -> {
                        when (state.currentTab) {
                            MainTab.PHOTOS -> {
                                val items = remember(
                                    state.allMedia,
                                    state.blacklist,
                                    state.favorites,
                                    state.tagAssignments,
                                    state.activeChip,
                                    state.activeTagId,
                                    state.searchQuery,
                                    state.settings.sortOrder
                                ) { vm.visiblePhotos() }

                                GalleryGridScreen(
                                    title = state.activeTagId?.let { tid ->
                                        state.tags.firstOrNull { it.id == tid }?.name
                                    } ?: "Галерея",
                                    items = items,
                                    state = state,
                                    vm = vm,
                                    isPickerMode = isPickerMode,
                                    onPickMedia = onPickMedia
                                )
                            }
                            MainTab.ALBUMS -> AlbumsScreen(state = state, vm = vm)
                            MainTab.TOOLS -> ToolsHubScreen(
                                state = state,
                                vm = vm,
                                onExportBackup = { exportBackupLauncher.launch("fastgallery_backup.json") },
                                onImportBackup = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) }
                            )
                            MainTab.SETTINGS -> SettingsScreen(
                                state = state,
                                vm = vm,
                                onRequestAllFilesAccess = onRequestAllFilesAccess,
                                onExportBackup = { exportBackupLauncher.launch("fastgallery_backup.json") },
                                onImportBackup = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) }
                            )
                        }
                    }
                    is AppScreen.AlbumDetail -> {
                        val albumItems = remember(
                            state.allMedia,
                            state.settings.sortOrder,
                            currentScreen.folderPath
                        ) { vm.albumPhotos(currentScreen.folderPath) }
                        GalleryGridScreen(
                            title = currentScreen.albumName,
                            items = albumItems,
                            state = state,
                            vm = vm,
                            isAlbumDetail = true,
                            isPickerMode = isPickerMode,
                            onPickMedia = onPickMedia,
                            onBack = { vm.popScreen() }
                        )
                    }
                    is AppScreen.Viewer -> {
                        ViewerScreen(
                            items = currentScreen.items,
                            initialIndex = currentScreen.initialIndex,
                            isFromVault = currentScreen.isFromVault,
                            externalUriMode = currentScreen.externalUriMode,
                            state = state,
                            vm = vm,
                            onBack = { vm.popScreen() }
                        )
                    }
                    is AppScreen.Editor -> {
                        EditorScreen(
                            media = currentScreen.media,
                            vm = vm,
                            onBack = { vm.popScreen() }
                        )
                    }
                    is AppScreen.Trash -> TrashScreen(state = state, vm = vm, onBack = { vm.popScreen() })
                    is AppScreen.Vault -> VaultScreen(state = state, vm = vm, onBack = { vm.popScreen() })
                    is AppScreen.Cleaner -> CleanerScreen(state = state, vm = vm, onBack = { vm.popScreen() })
                    is AppScreen.Blacklist -> BlacklistScreen(state = state, vm = vm, onBack = { vm.popScreen() })
                }
            }
        }
    }
}

@Composable
private fun PermissionOnboarding(
    onGrant: () -> Unit,
    onGrantAllFiles: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(88.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Rounded.PhotoLibrary,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp)
                )
            }
        }
        Spacer(Modifier.height(22.dp))
        Text(
            "Добро пожаловать в Галерею",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "Быстрый просмотр фото и видео прямо с устройства без рекламы и облаков. Выдайте доступ к медиа, чтобы загрузить ленту.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onGrant) {
            Text("Разрешить доступ к фото и видео")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = onGrantAllFiles) {
                Text("Полный доступ (перенос без окон)")
            }
        }
    }
}
