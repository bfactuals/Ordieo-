package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.offline.OfflineLanguageOption
import com.example.data.offline.TinyAsrPackId
import com.example.data.offline.TinyAsrPackState
import com.example.ui.theme.TranscribeTextStyles
import com.example.ui.theme.TranscribeThemeTokens
import com.example.ui.theme.withTabularNums

@Composable
fun OfflineModelsSubScreen(
    packStates: List<TinyAsrPackState>,
    onDownloadPack: (TinyAsrPackId) -> Unit,
    onCancelDownload: (TinyAsrPackId) -> Unit,
    onDeletePack: (TinyAsrPackId) -> Unit
) {
    val colors = TranscribeThemeTokens.colors
    val totalBytes = packStates.sumOf { it.installedSizeBytes }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "No models are bundled inside the app. Download only the language packs you need to transcribe offline on your phone.",
            style = TranscribeTextStyles.SubText,
            color = colors.muted
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.goodBg)
                .border(1.dp, colors.line, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Downloaded on device",
                style = TranscribeTextStyles.SubText,
                color = colors.good,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = formatBytesReadable(totalBytes),
                style = TranscribeTextStyles.SubText.withTabularNums(),
                color = colors.good,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(modifier = Modifier.height(2.dp))

        packStates.forEach { state ->
            val pack = state.pack
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.card2)
                    .border(
                        width = 1.dp,
                        color = if (state.isInstalled) colors.accent else colors.line,
                        shape = RoundedCornerShape(20.dp)
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = pack.title,
                            style = TranscribeTextStyles.CardTitle,
                            color = colors.text,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        val sizeText = if (state.isInstalled) {
                            "Installed · ${formatBytesReadable(state.installedSizeBytes)}"
                        } else {
                            "~${pack.approxSizeMb} MiB download"
                        }
                        Text(
                            text = "${pack.subtitle}\n$sizeText",
                            style = TranscribeTextStyles.SubText,
                            color = colors.muted
                        )
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    when {
                        state.isDownloading -> {
                            IconButton(
                                onClick = { onCancelDownload(pack) },
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Cancel download",
                                    tint = colors.muted
                                )
                            }
                        }
                        state.isInstalled -> {
                            IconButton(
                                onClick = { onDeletePack(pack) },
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "Delete pack",
                                    tint = colors.danger
                                )
                            }
                        }
                        else -> {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.accent)
                                    .clickable { onDownloadPack(pack) }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Download,
                                    contentDescription = null,
                                    tint = colors.bg,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Get",
                                    style = TranscribeTextStyles.SubText,
                                    color = colors.bg,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                if (state.isDownloading) {
                    val pct = (state.progress * 100f).toInt().coerceIn(0, 100)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LinearProgressIndicator(
                            progress = { state.progress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .weight(1f)
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = colors.accent,
                            trackColor = colors.line
                        )
                        Text(
                            text = "$pct%",
                            style = TranscribeTextStyles.SubText.withTabularNums(),
                            color = colors.text
                        )
                    }
                }

                if (!state.error.isNullOrBlank()) {
                    Text(
                        text = state.error,
                        style = TranscribeTextStyles.SubText,
                        color = colors.danger
                    )
                }
            }
        }

        Text(
            text = "Hindi & Hinglish mode lock Devanagari recognition so no Urdu-script words appear. English words stay in English.",
            style = TranscribeTextStyles.SubText,
            color = colors.muted
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranscribeChooserSheet(
    hasApiKey: Boolean,
    apiProviderLabel: String,
    packStates: List<TinyAsrPackState>,
    onDismiss: () -> Unit,
    onUseApi: () -> Unit,
    onSelectOfflineLanguage: (OfflineLanguageOption) -> Unit,
    onDownloadPack: (TinyAsrPackId) -> Unit,
    onOpenOfflineModels: () -> Unit
) {
    val colors = TranscribeThemeTokens.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val stateByPack = packStates.associateBy { it.pack }
    val vadReady = stateByPack[TinyAsrPackId.VAD]?.isInstalled == true

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = colors.card,
        contentColor = colors.text,
        scrimColor = colors.overlay,
        dragHandle = { SheetDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (hasApiKey) "Choose Transcription Engine" else "Transcribe On Phone",
                    style = TranscribeTextStyles.ScreenTitle,
                    color = colors.text
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = colors.muted
                    )
                }
            }

            if (hasApiKey) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.soft)
                        .border(1.dp, colors.accent, RoundedCornerShape(20.dp))
                        .clickable {
                            onDismiss()
                            onUseApi()
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CloudDownload,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Use API ($apiProviderLabel)",
                            style = TranscribeTextStyles.CardTitle,
                            color = colors.text,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Cloud transcription using your saved API key only",
                            style = TranscribeTextStyles.SubText,
                            color = colors.muted
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Or transcribe directly on your phone (offline)",
                    style = TranscribeTextStyles.SubText,
                    color = colors.muted
                )
            } else {
                Text(
                    text = "No API key set, so transcription runs directly on your phone. Pick the spoken language:",
                    style = TranscribeTextStyles.SubText,
                    color = colors.muted
                )
            }

            OfflineLanguageOption.entries.forEach { option ->
                val requiredPack = option.requiredPack
                val packState = requiredPack?.let { stateByPack[it] }
                val ready = if (option == OfflineLanguageOption.AUTO) {
                    (packState?.isInstalled == true) && vadReady &&
                        packStates.any { !it.pack.isHelper && it.isInstalled }
                } else {
                    packState?.isInstalled == true
                }
                val isDownloading = packState?.isDownloading == true

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.card2)
                        .border(1.dp, if (ready) colors.line else colors.line, RoundedCornerShape(18.dp))
                        .clickable {
                            if (ready) {
                                onDismiss()
                                onSelectOfflineLanguage(option)
                            } else if (requiredPack != null && !isDownloading) {
                                onDownloadPack(requiredPack)
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PhoneAndroid,
                        contentDescription = null,
                        tint = if (ready) colors.accent else colors.muted,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = option.label,
                            style = TranscribeTextStyles.CardTitle,
                            color = colors.text,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = option.subtitle,
                            style = TranscribeTextStyles.SubText,
                            color = colors.muted
                        )
                    }
                    when {
                        isDownloading -> {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = colors.accent
                            )
                        }
                        ready -> {
                            Text(
                                text = "Run",
                                style = TranscribeTextStyles.SubText,
                                color = colors.accent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        requiredPack != null -> {
                            Text(
                                text = "${requiredPack.approxSizeMb} MiB",
                                style = TranscribeTextStyles.SubText.withTabularNums(),
                                color = colors.muted,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            TextButton(
                onClick = {
                    onDismiss()
                    onOpenOfflineModels()
                },
                modifier = Modifier.align(Alignment.End)
            ) {
                Text(
                    text = "Manage offline models",
                    color = colors.accent
                )
            }
        }
    }
}

@Composable
fun EngineChoiceDialog(
    title: String,
    subtitle: String,
    apiProviderLabel: String,
    onUsePhone: () -> Unit,
    onUseApi: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = TranscribeThemeTokens.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.card,
        titleContentColor = colors.text,
        textContentColor = colors.muted,
        title = {
            Text(
                text = title,
                style = TranscribeTextStyles.ScreenTitle,
                color = colors.text
            )
        },
        text = {
            Text(
                text = subtitle,
                style = TranscribeTextStyles.SubText,
                color = colors.muted
            )
        },
        dismissButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onUsePhone()
                }
            ) {
                Text(text = "Phone (Offline)", color = colors.text)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onUseApi()
                }
            ) {
                Text(text = "API ($apiProviderLabel)", color = colors.accent)
            }
        }
    )
}
