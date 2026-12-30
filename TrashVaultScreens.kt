package com.rl.fastgallery

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import coil.compose.AsyncImage
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(
    state: GalleryUiState,
    vm: GalleryViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var showEmptyConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад")
                }
            },
            title = {
                Column {
                    Text("Корзина", fontWeight = FontWeight.Bold)
                    Text(
                        if (state.settings.trashRetentionDays > 0) "Автоочистка через ${state.settings.trashRetentionDays} дн."
                        else "Автоочистка выключена",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            actions = {
                if (state.trashEntries.isNotEmpty()) {
                    IconButton(onClick = { showEmptyConfirm = true }) {
                        Icon(Icons.Rounded.DeleteSweep, "Очистить корзину", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        )

        if (state.trashEntries.isEmpty()) {
            EmptyStateView(
                icon = Icons.Rounded.RestoreFromTrash,
                title = "Корзина пуста",
                subtitle = "Удалённые фото и видео появятся здесь",
                modifier = Modifier.weight(1f)
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(state.trashEntries, key = { it.id }) { entry ->
                    val file = remember(entry.storedFileName) {
                        File(FileOps.trashDir(context), entry.storedFileName)
                    }
                    val ageDays = ((System.currentTimeMillis() - entry.trashedAtMs) / (24L * 3600L * 1000L)).toInt()
                    val leftDays = (state.settings.trashRetentionDays - ageDays).coerceAtLeast(0)

                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            ) {
                                AsyncImage(
                                    model = FileOps.fileUriForAppFile(context, file),
                                    contentDescription = entry.originalName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (entry.isVideo) {
                                    Icon(
                                        Icons.Rounded.PlayArrow,
                                        null,
                                        tint = Color.White,
                                        modifier = Modifier.align(Alignment.Center).size(22.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    entry.originalName,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    buildString {
                                        append(formatBytes(entry.sizeBytes))
                                        if (state.settings.trashRetentionDays > 0) append(" · осталось $leftDays дн.")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { vm.restoreTrashEntry(entry) }) {
                                Icon(Icons.Rounded.RestoreFromTrash, "Восстановить", tint = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = { vm.deleteTrashPermanently(entry) }) {
                                Icon(Icons.Rounded.DeleteForever, "Удалить навсегда", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEmptyConfirm) {
        AlertDialog(
            onDismissRequest = { showEmptyConfirm = false },
            title = { Text("Очистить корзину?") },
            text = { Text("Все файлы (${state.trashEntries.size} шт.) будут удалены безвозвратно.") },
            confirmButton = {
                Button(onClick = { vm.emptyTrash(); showEmptyConfirm = false }) { Text("Очистить") }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyConfirm = false }) { Text("Отмена") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultScreen(
    state: GalleryUiState,
    vm: GalleryViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    var showPinDialog by remember { mutableStateOf(false) }
    var pinError by remember { mutableStateOf<String?>(null) }
    var showCreatePinDialog by remember { mutableStateOf(false) }

    val canBiometric = remember(context) {
        val mgr = BiometricManager.from(context)
        mgr.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun launchBiometric() {
        if (activity == null || !canBiometric) {
            showPinDialog = true
            return
        }
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(context),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    vm.unlockVault()
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode != BiometricPrompt.ERROR_USER_CANCELED) {
                        showPinDialog = true
                    }
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Вход в сейф")
            .setSubtitle("Подтвердите личность для доступа к скрытым файлам")
            .setNegativeButtonText("Использовать PIN")
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK
            )
            .build()
        prompt.authenticate(info)
    }

    LaunchedEffect(state.isVaultUnlocked, state.hasVaultPin) {
        if (!state.isVaultUnlocked && state.hasVaultPin && state.settings.vaultUseBiometric && canBiometric) {
            launchBiometric()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад")
                }
            },
            title = { Text("Сейф", fontWeight = FontWeight.Bold) },
            actions = {
                if (state.isVaultUnlocked) {
                    IconButton(onClick = { vm.lockVault() }) {
                        Icon(Icons.Rounded.Lock, "Заблокировать")
                    }
                }
            }
        )

        if (!state.hasVaultPin) {
            EmptyStateView(
                icon = Icons.Rounded.Lock,
                title = "Настройте защиту сейфа",
                subtitle = "Файлы из сейфа хранятся с меткой .nomedia и скрыты от других приложений. Задайте PIN-код.",
                actionLabel = "Задать PIN-код",
                onAction = { showCreatePinDialog = true },
                modifier = Modifier.weight(1f)
            )
        } else if (!state.isVaultUnlocked) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(84.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Lock,
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text("Сейф заблокирован", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Скрытых файлов: ${state.vaultEntries.size}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(24.dp))
                if (canBiometric && state.settings.vaultUseBiometric) {
                    Button(onClick = { launchBiometric() }) {
                        Icon(Icons.Rounded.Fingerprint, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Войти по отпечатку")
                    }
                    Spacer(Modifier.height(10.dp))
                }
                OutlinedButton(onClick = { pinError = null; showPinDialog = true }) {
                    Icon(Icons.Rounded.LockOpen, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Ввести PIN-код")
                }
            }
        } else {
            if (state.vaultEntries.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Rounded.LockOpen,
                    title = "Сейф пуст",
                    subtitle = "Выделите фото в ленте или меню просмотрщика и нажмите «Сейф»",
                    modifier = Modifier.weight(1f)
                )
            } else {
                val mediaList = remember(state.vaultEntries) {
                    state.vaultEntries.map { FileOps.vaultEntryToMedia(context, it) }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(state.vaultEntries, key = { it.id }) { entry ->
                        var menuOpen by remember { mutableStateOf(false) }
                        val idx = state.vaultEntries.indexOfFirst { it.id == entry.id }.coerceAtLeast(0)
                        val media = mediaList[idx]

                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .clickable {
                                    vm.pushScreen(AppScreen.Viewer(mediaList, idx, isFromVault = true))
                                }
                        ) {
                            AsyncImage(
                                model = media.uri,
                                contentDescription = entry.originalName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (entry.isVideo) {
                                Icon(
                                    Icons.Rounded.PlayArrow,
                                    null,
                                    tint = Color.White,
                                    modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).size(18.dp)
                                )
                            }
                            Box(modifier = Modifier.align(Alignment.TopEnd)) {
                                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.MoreVert, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Вернуть в галерею") },
                                        onClick = { vm.restoreVaultEntry(entry); menuOpen = false }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Удалить навсегда") },
                                        onClick = { vm.deleteVaultEntry(entry); menuOpen = false }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreatePinDialog) {
        PinDialog(
            title = "Задайте PIN-код сейфа",
            onDismiss = { showCreatePinDialog = false },
            onSubmit = { pin ->
                vm.setVaultPin(pin)
                showCreatePinDialog = false
            }
        )
    }

    if (showPinDialog) {
        PinDialog(
            title = "Введите PIN-код",
            errorText = pinError,
            onDismiss = { showPinDialog = false; pinError = null },
            onSubmit = { pin ->
                if (vm.verifyVaultPin(pin)) {
                    showPinDialog = false
                    pinError = null
                } else {
                    pinError = "Неверный PIN-код"
                }
            }
        )
    }
}
