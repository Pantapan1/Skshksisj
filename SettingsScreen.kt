package com.rl.fastgallery

import android.os.Build
import android.os.Environment
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: GalleryUiState,
    vm: GalleryViewModel,
    onRequestAllFilesAccess: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = state.settings
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var hasAllFiles by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager() else true
        )
    }
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                hasAllFiles = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Environment.isExternalStorageManager()
                } else true
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var showPinSetup by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            title = { Text("Настройки", fontWeight = FontWeight.Bold) }
        )

        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Theme
            item {
                SectionCard("Оформление") {
                    Text("Тема", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AppThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = s.themeMode == mode,
                                onClick = { vm.updateSettings { it.copy(themeMode = mode) } },
                                label = { Text(mode.title) }
                            )
                        }
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        SwitchRow(
                            "Цвета Material You",
                            "Адаптация акцентов под обои смартфона",
                            s.useDynamicColors
                        ) { on -> vm.updateSettings { it.copy(useDynamicColors = on) } }
                    }

                    if (!s.useDynamicColors || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                        Text("Акцентный цвет", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AccentPreset.entries.forEach { preset ->
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(preset.color)
                                        .border(
                                            width = if (s.accentPreset == preset) 3.dp else 0.dp,
                                            color = if (s.accentPreset == preset) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                            shape = CircleShape
                                        )
                                        .clickable { vm.updateSettings { it.copy(accentPreset = preset) } }
                                )
                            }
                        }
                    }
                }
            }

            // Grid
            item {
                SectionCard("Сетка и плитки") {
                    Text("Колонок в ленте: ${s.gridColumns}", style = MaterialTheme.typography.labelLarge)
                    Slider(
                        value = s.gridColumns.toFloat(),
                        onValueChange = { v -> vm.updateSettings { it.copy(gridColumns = v.toInt().coerceIn(2, 5)) } },
                        valueRange = 2f..5f,
                        steps = 2
                    )
                    Text("Скругление углов: ${s.tileCornerRadiusDp} dp", style = MaterialTheme.typography.labelLarge)
                    Slider(
                        value = s.tileCornerRadiusDp.toFloat(),
                        onValueChange = { v -> vm.updateSettings { it.copy(tileCornerRadiusDp = v.toInt()) } },
                        valueRange = 0f..18f
                    )
                    Text("Отступ между плитками: ${s.gridSpacingDp} dp", style = MaterialTheme.typography.labelLarge)
                    Slider(
                        value = s.gridSpacingDp.toFloat(),
                        onValueChange = { v -> vm.updateSettings { it.copy(gridSpacingDp = v.toInt()) } },
                        valueRange = 0f..8f
                    )
                    SwitchRow("Значки видео, GIF и избранного", null, s.showBadges) { on ->
                        vm.updateSettings { it.copy(showBadges = on) }
                    }
                    SwitchRow("Показывать расширение файла", "Например, HEIC, WEBP, PNG", s.showExtensionBadge) { on ->
                        vm.updateSettings { it.copy(showExtensionBadge = on) }
                    }
                }
            }

            // Files & Trash
            item {
                SectionCard("Файлы и корзина") {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Полный доступ к файлам", fontWeight = FontWeight.Medium)
                                Text(
                                    if (hasAllFiles) "Активно — перенос и удаление без системных окон"
                                    else "Выключено — включите для быстрого управления папками",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (hasAllFiles) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (!hasAllFiles) {
                                Button(onClick = onRequestAllFilesAccess) { Text("Включить") }
                            }
                        }
                    }

                    SwitchRow(
                        "Удалять в корзину",
                        "Хранение перед окончательным удалением",
                        s.deleteToTrash
                    ) { on -> vm.updateSettings { it.copy(deleteToTrash = on) } }

                    Text("Автоочистка корзины", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(7 to "7 дн.", 14 to "14 дн.", 30 to "30 дн.", 60 to "60 дн.", 0 to "Выкл.").forEach { (d, lbl) ->
                            FilterChip(
                                selected = s.trashRetentionDays == d,
                                onClick = { vm.updateSettings { it.copy(trashRetentionDays = d) } },
                                label = { Text(lbl) }
                            )
                        }
                    }
                }
            }

            // Video & Slideshow
            item {
                SectionCard("Просмотрщик и видео") {
                    SwitchRow("Зацикливать видео по умолчанию", null, s.videoAutoLoop) { on ->
                        vm.updateSettings { it.copy(videoAutoLoop = on) }
                    }
                    SwitchRow("Открывать видео без звука", null, s.videoRememberMute) { on ->
                        vm.updateSettings { it.copy(videoRememberMute = on) }
                    }
                    Text("Интервал слайд-шоу: ${s.slideshowIntervalSec} сек.", style = MaterialTheme.typography.labelLarge)
                    Slider(
                        value = s.slideshowIntervalSec.toFloat(),
                        onValueChange = { v -> vm.updateSettings { it.copy(slideshowIntervalSec = v.toInt().coerceIn(2, 15)) } },
                        valueRange = 2f..15f
                    )
                }
            }

            // Security
            item {
                SectionCard("Сейф и безопасность") {
                    SwitchRow("Вход по отпечатку / лицу", null, s.vaultUseBiometric) { on ->
                        vm.updateSettings { it.copy(vaultUseBiometric = on) }
                    }
                    Button(onClick = { showPinSetup = true }) {
                        Text(if (state.hasVaultPin) "Изменить PIN-код сейфа" else "Задать PIN-код сейфа")
                    }
                }
            }

            // Backup
            item {
                SectionCard("Резервное копирование") {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = onExportBackup, modifier = Modifier.weight(1f)) {
                            Text("Экспорт JSON")
                        }
                        Button(onClick = onImportBackup, modifier = Modifier.weight(1f)) {
                            Text("Импорт JSON")
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("FastGallery", fontWeight = FontWeight.Bold)
                        Text(
                            "Версия ${BuildConfig.VERSION_NAME} · Kotlin + Jetpack Compose + Coil + Media3\nБез рекламы, телеметрии и лишних облаков.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showPinSetup) {
        PinDialog(
            title = if (state.hasVaultPin) "Новый PIN-код" else "Задайте PIN-код",
            onDismiss = { showPinSetup = false },
            onSubmit = { pin ->
                vm.setVaultPin(pin)
                showPinSetup = false
            }
        )
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            content()
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
