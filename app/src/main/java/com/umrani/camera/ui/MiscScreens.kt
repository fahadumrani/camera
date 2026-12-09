package com.umrani.camera.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.umrani.camera.data.MediaItem
import com.umrani.camera.data.MediaRepo
import com.umrani.camera.data.MetaStore

/**
 * Hidden Album. A PIN (stored only as a SHA-256 hash) gates the list.
 * "Hidden" items stay in MediaStore but are flagged in this app's metadata
 * and excluded from Gallery/Albums/Search/Memories until unhidden here.
 */
@Composable
fun HiddenAlbumScreen(
    onBack: () -> Unit,
    onOpenItem: (MediaItem) -> Unit
) {
    val context = LocalContext.current
    var unlocked by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var pinConfirm by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    val all = rememberMediaItems(reloadKey)
    val hiddenItems = all.filter { it.id in MetaStore.hidden(context) }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        SubTopBar("Hidden Album", onBack)
        if (!unlocked) {
            Column(Modifier.padding(20.dp)) {
                if (!MetaStore.hasPin(context)) {
                    Text(
                        "Set a PIN for the Hidden Album",
                        color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(12.dp))
                    PinField("New PIN", pinInput) { pinInput = it }
                    PinField("Confirm PIN", pinConfirm) { pinConfirm = it }
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = {
                        when {
                            pinInput.length < 4 -> message = "PIN must be at least 4 digits"
                            pinInput != pinConfirm -> message = "PINs do not match"
                            else -> {
                                MetaStore.setPin(context, pinInput)
                                unlocked = true
                                message = null
                            }
                        }
                    }) { Text("Set PIN and open") }
                } else {
                    Text(
                        "Enter your PIN",
                        color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(12.dp))
                    PinField("PIN", pinInput) { pinInput = it }
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = {
                        if (MetaStore.checkPin(context, pinInput)) {
                            unlocked = true
                            message = null
                        } else {
                            message = "Wrong PIN"
                        }
                    }) { Text("Unlock") }
                }
                message?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(it, color = Color.Yellow, fontSize = 13.sp)
                }
            }
        } else {
            if (hiddenItems.isEmpty()) {
                Text(
                    "Nothing hidden. Use Hide in the photo viewer to add items.",
                    color = Color.Gray, fontSize = 14.sp, modifier = Modifier.padding(24.dp)
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(hiddenItems) { item ->
                        Column {
                            MediaThumbnail(
                                item,
                                Modifier.aspectRatio(1f).clickable { onOpenItem(item) }
                            )
                            TextButton(onClick = {
                                MetaStore.setHidden(context, item.id, false)
                                reloadKey++
                            }) { Text("Unhide", fontSize = 11.sp) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PinField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= 8) onChange(it) },
        label = { Text(label) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
    )
}

/**
 * Trash: items flagged as deleted inside this app. Restore clears the flag;
 * "Delete permanently" removes the file from MediaStore for real.
 */
@Composable
fun TrashScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var reloadKey by remember { mutableIntStateOf(0) }
    val all = rememberMediaItems(reloadKey)
    val trashedItems = all.filter { it.id in MetaStore.trashed(context) }
    var message by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        SubTopBar("Trash", onBack)
        message?.let {
            Text(it, color = Color.Yellow, fontSize = 13.sp, modifier = Modifier.padding(14.dp))
        }
        if (trashedItems.isEmpty()) {
            Text(
                "Trash is empty.",
                color = Color.Gray, fontSize = 14.sp, modifier = Modifier.padding(24.dp)
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(trashedItems) { item ->
                    Column {
                        MediaThumbnail(item, Modifier.aspectRatio(1f))
                        Row {
                            TextButton(onClick = {
                                MetaStore.setTrashed(context, item.id, false)
                                reloadKey++
                            }) { Text("Restore", fontSize = 11.sp) }
                            TextButton(onClick = {
                                val ok = MediaRepo.deletePermanently(context, item)
                                if (ok) {
                                    MetaStore.setTrashed(context, item.id, false)
                                    MetaStore.setFavorite(context, item.id, false)
                                    MetaStore.setHidden(context, item.id, false)
                                    message = "Deleted permanently"
                                } else {
                                    message = "This item could not be deleted"
                                }
                                reloadKey++
                            }) { Text("Delete", fontSize = 11.sp, color = Color.Red) }
                        }
                    }
                }
            }
        }
    }
}

/** Settings: every switch is persisted on-device via MetaStore. */
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var grid by remember { mutableStateOf(MetaStore.gridEnabled(context)) }
    var level by remember { mutableStateOf(MetaStore.levelEnabled(context)) }
    var mirror by remember { mutableStateOf(MetaStore.mirrorFront(context)) }
    var preserve by remember { mutableStateOf(MetaStore.preserveSettings(context)) }
    var haptics by remember { mutableStateOf(MetaStore.hapticsEnabled(context)) }
    var lensCorr by remember { mutableStateOf(MetaStore.lensCorrection(context)) }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        SubTopBar("Settings", onBack)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(8.dp)
        ) {
            SettingSwitch("Grid", "Show rule-of-thirds lines on the camera", grid) {
                grid = it
                MetaStore.setGrid(context, it)
            }
            SettingSwitch("Level", "Show the horizon level line", level) {
                level = it
                MetaStore.setLevel(context, it)
            }
            SettingSwitch(
                "Mirror front camera", "Save selfies as they appear in the preview", mirror
            ) {
                mirror = it
                MetaStore.setMirrorFront(context, it)
            }
            SettingSwitch(
                "Preserve settings", "Remember the last mode and style", preserve
            ) {
                preserve = it
                MetaStore.setPreserveSettings(context, it)
            }
            SettingSwitch(
                "Haptics (vibration)", "Subtle taps on shutter, mode change and focus lock",
                haptics
            ) {
                haptics = it
                MetaStore.setHaptics(context, it)
            }
            SettingSwitch(
                "Lens correction", "Ask the hardware to correct lens distortion where it " +
                    "supports it (applied by CameraX when available)", lensCorr
            ) {
                lensCorr = it
                MetaStore.setLensCorrection(context, it)
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "Everything is stored on this phone only. This app has no " +
                    "account and no server.",
                color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(12.dp)
            )
        }
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 16.sp)
            Text(subtitle, color = Color.Gray, fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** About / Help screen. */
@Composable
fun AboutScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        SubTopBar("About", onBack)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            Text("Camera", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text("Version 1.0", color = Color.Gray, fontSize = 14.sp)
            Spacer(Modifier.height(16.dp))
            Text(
                "A simple, iPhone-style camera with professional controls. " +
                    "Everything runs on this phone — no account, no server, " +
                    "no internet needed.",
                color = Color.White, fontSize = 14.sp
            )
            Spacer(Modifier.height(16.dp))
            Text("What's inside", color = Color.White, fontWeight = FontWeight.SemiBold)
            val lines = listOf(
                "Photo, Video, Slo-Mo, Portrait and Panorama Guide modes",
                "QuickTake: hold the shutter in Photo mode to record video",
                "Tap to focus with exposure slider; long-press to lock AE/AF",
                "Photographic Styles: Standard, Vibrant, Warm, Cool, Mono",
                "Pro Camera with ISO, shutter, focus and white balance (hardware permitting)",
                "Document Scan with on-device text recognition and PDF export",
                "Built-in gallery, photo viewer, photo editor and video player",
                "Hidden Album (PIN) and Trash with restore"
            )
            lines.forEach {
                Text("•  $it", color = Color.White, fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 3.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "Some features depend on your phone's hardware (zoom range, " +
                    "portrait effect, high frame rates, manual controls). " +
                    "Controls your device does not support are hidden or " +
                    "disabled — the app never pretends a feature exists when " +
                    "the hardware cannot do it.",
                color = Color.Gray, fontSize = 12.sp
            )
        }
    }
}
