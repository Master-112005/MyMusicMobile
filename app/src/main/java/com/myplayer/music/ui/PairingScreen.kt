package com.myplayer.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myplayer.music.MusicViewModel

@Composable
private fun pairingFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = MusicColors.Ink,
    unfocusedTextColor = MusicColors.Ink,
    disabledTextColor = MusicColors.Muted,
    focusedContainerColor = MusicColors.Glass,
    unfocusedContainerColor = MusicColors.Glass,
    disabledContainerColor = MusicColors.Glass,
    cursorColor = MusicColors.Ink,
    focusedBorderColor = MusicColors.HairStrong,
    unfocusedBorderColor = MusicColors.Hair,
    disabledBorderColor = MusicColors.Hair,
    focusedLabelColor = MusicColors.InkDim,
    unfocusedLabelColor = MusicColors.Muted,
    focusedPlaceholderColor = MusicColors.Faint,
    unfocusedPlaceholderColor = MusicColors.Faint,
    focusedSupportingTextColor = MusicColors.Muted,
    unfocusedSupportingTextColor = MusicColors.Muted,
)

@Composable
fun PairingScreen(vm: MusicViewModel) {
    val state = vm.pairing
    val tailscale = vm.pairingTailscaleUi()
    var scannerOpen by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MusicColors.Background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(MusicColors.GlassHigh, MusicColors.Glass)))
                    .border(1.dp, MusicColors.HairStrong, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = MusicColors.Ink,
                    modifier = Modifier.size(28.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF272727), Color(0xFF1C1C1C))))
                    .border(1.dp, MusicColors.Hair, RoundedCornerShape(24.dp))
                    .padding(horizontal = 20.dp, vertical = 22.dp),
            ) {
                Kicker(state.kicker)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = state.title,
                    color = MusicColors.Ink,
                    fontSize = 23.sp,
                    lineHeight = 29.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = state.message,
                    color = MusicColors.InkDim,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                )

                if (!state.offline) {
                    Spacer(Modifier.height(16.dp))
                    PillButton(
                        text = "Scan QR code",
                        onClick = { scannerOpen = true },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.busy,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Point your camera at the QR code in the HomeTunes window on your PC to connect in one step.",
                        color = MusicColors.Muted,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                    )

                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MusicColors.Glass)
                            .border(1.dp, MusicColors.Hair, RoundedCornerShape(16.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = null,
                            tint = MusicColors.InkDim,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Tailscale", color = MusicColors.Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(tailscale.text, color = MusicColors.Muted, fontSize = 11.sp, lineHeight = 15.sp)
                        }
                        Spacer(Modifier.width(8.dp))
                        PillButton(
                            text = tailscale.action,
                            onClick = vm::signInTailscaleFromPairingClick,
                            enabled = !tailscale.disabled,
                            primary = false,
                        )
                    }

                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        value = state.serverUrl,
                        onValueChange = vm::setPairingServerUrl,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.busy,
                        singleLine = true,
                        label = { Text("HomeTunes address") },
                        placeholder = { Text("http://192.168.1.20:8080") },
                        supportingText = {
                            Text("Use the Home Wi-Fi address, or a Tailscale 100.x address after signing in to Tailscale.")
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        shape = RoundedCornerShape(14.dp),
                        colors = pairingFieldColors(),
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = state.code,
                        onValueChange = vm::setPairingCode,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.busy,
                        singleLine = true,
                        label = { Text("6-digit pairing code") },
                        placeholder = { Text("123 456") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(14.dp),
                        colors = pairingFieldColors(),
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = state.deviceName,
                        onValueChange = vm::setPairingDeviceName,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.busy,
                        singleLine = true,
                        label = { Text("Name this phone") },
                        placeholder = { Text("My phone") },
                        shape = RoundedCornerShape(14.dp),
                        colors = pairingFieldColors(),
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = state.uri,
                        onValueChange = vm::setPairingUri,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.busy,
                        singleLine = true,
                        label = { Text("Or paste a pairing link") },
                        placeholder = { Text("hometunes://pair?host=...&port=...&code=...") },
                        supportingText = {
                            Text("Scanning the QR code with your camera usually opens a link like this.")
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        shape = RoundedCornerShape(14.dp),
                        colors = pairingFieldColors(),
                    )
                }

                if (state.errorText.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = state.errorText,
                        color = MusicColors.Danger,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MusicColors.DangerSoft)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                    )
                }

                Spacer(Modifier.height(18.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (state.offline) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            PillButton(
                                text = state.retryLabel,
                                onClick = vm::retryConnection,
                                modifier = Modifier.weight(1f),
                                enabled = !state.retryBusy,
                            )
                            if (state.allowBack) {
                                PillButton(
                                    text = "Back to settings",
                                    onClick = vm::closePairing,
                                    modifier = Modifier.weight(1f),
                                    primary = false,
                                )
                            }
                        }
                    } else {
                        PillButton(
                            text = state.submitLabel,
                            onClick = vm::submitPairing,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = state.submitEnabled,
                        )
                        if (state.allowBack) {
                            PillButton(
                                text = "Back to settings",
                                onClick = vm::closePairing,
                                modifier = Modifier.fillMaxWidth(),
                                primary = false,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MusicColors.Faint,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(14.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Your key stays on this phone. Music streams directly from your PC over your home network or Tailscale.",
                    color = MusicColors.Muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(18.dp))
        }

        if (scannerOpen) {
            QrScannerOverlay(
                onScanned = { text -> vm.pairWithQr(text) },
                onClose = { scannerOpen = false },
            )
        }
    }
}
