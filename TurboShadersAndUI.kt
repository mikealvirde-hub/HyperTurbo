package com.mikebear.hyperturbo

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap

private const val AGSL_TURBO_PLASMA = """
uniform float2 uResolution;
uniform float uTime;
uniform float4 uPrimary;
uniform float4 uSecondary;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uResolution, float2(1.0, 1.0));
    float wave1 = sin((uv.x * 5.0) + uTime * 2.2) * 0.5 + 0.5;
    float wave2 = cos((uv.y * 4.0) - uTime * 1.6 + wave1 * 1.5) * 0.5 + 0.5;
    float mixFactor = clamp(wave1 * 0.6 + wave2 * 0.4, 0.0, 1.0);
    float3 baseDark = float3(0.035, 0.043, 0.063);
    float3 accent = mix(uPrimary.rgb, uSecondary.rgb, mixFactor);
    float glow = smoothstep(0.35, 0.95, wave1 * wave2) * 0.28;
    float3 finalColor = baseDark + accent * glow;
    return half4(finalColor, 1.0);
}
"""

@Composable
fun ShaderBackdropBox(
    mode: PerformanceMode,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "shader_time")
    val animTime by transition.animateFloat(
        initialValue = 0f,
        targetValue = 100f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 60000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "time_val"
    )

    val effectiveTime = animTime * mode.shaderSpeed

    Box(modifier = modifier.background(Color(0xFF090B10))) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val shader = remember { RuntimeShader(AGSL_TURBO_PLASMA) }
            Canvas(modifier = Modifier.fillMaxSize()) {
                shader.setFloatUniform("uResolution", size.width, size.height)
                shader.setFloatUniform("uTime", effectiveTime)
                shader.setFloatUniform(
                    "uPrimary",
                    mode.accentColor.red,
                    mode.accentColor.green,
                    mode.accentColor.blue,
                    1f
                )
                shader.setFloatUniform(
                    "uSecondary",
                    mode.secondaryColor.red,
                    mode.secondaryColor.green,
                    mode.secondaryColor.blue,
                    1f
                )
                drawRect(brush = ShaderBrush(shader))
            }
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val radius = size.minDimension * (0.65f + 0.1f * kotlin.math.sin(effectiveTime))
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(mode.accentColor.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(size.width * 0.8f, size.height * 0.18f),
                        radius = radius
                    ),
                    radius = radius,
                    center = Offset(size.width * 0.8f, size.height * 0.18f)
                )
            }
        }
        content()
    }
}

@Composable
fun HyperTurboDashboard(
    controller: TurboController,
    onOpenFloatingOverlay: () -> Unit,
    modifier: Modifier = Modifier
) {
    val games by controller.games.collectAsState()
    val selectedGame by controller.selectedGame.collectAsState()
    val activeMode by controller.activeMode.collectAsState()
    val telemetry by controller.telemetry.collectAsState()
    val soundEnabled by controller.soundEnabled.collectAsState()
    val soundPreset by controller.selectedSoundPreset.collectAsState()

    ShaderBackdropBox(mode = activeMode, modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xCC121622)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, activeMode.accentColor.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            Brush.linearGradient(
                                                listOf(activeMode.accentColor, activeMode.secondaryColor)
                                            )
                                        )
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Bolt,
                                        contentDescription = null,
                                        tint = Color(0xFF090B10),
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "HyperTurbo D7400",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 19.sp
                                    )
                                    Text(
                                        text = "Alldocube 80 Mini Turbo • Mali-G615 MC2",
                                        color = Color(0xFF9AA5B8),
                                        fontSize = 12.sp
                                    )
                                }
                            }
                            Text(
                                text = "Creador: Mike 🐻",
                                color = activeMode.accentColor,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = telemetry.lastShellLog,
                            color = Color(0xFFC7D0E0),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xCC121622)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                Text(
                                    text = "Biblioteca de Videojuegos",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                                Text(
                                    text = "Escaneo previo con icono y nombre original",
                                    color = Color(0xFF9AA5B8),
                                    fontSize = 12.sp
                                )
                            }
                            Button(
                                onClick = { controller.scanInstalledGames() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = activeMode.accentColor,
                                    contentColor = Color(0xFF090B10)
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Rounded.Radar, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Escanear", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        if (games.isEmpty()) {
                            Text(
                                text = "Toca \"Escanear\" para detectar los videojuegos instalados en tu tablet.",
                                color = Color(0xFF8893A6),
                                fontSize = 13.sp,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        } else {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(games, key = { it.packageName }) { game ->
                                    val isSelected = selectedGame?.packageName == game.packageName
                                    val iconDrawable = remember(game.packageName) {
                                        controller.getAppIcon(game.packageName)
                                    }
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .width(96.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(
                                                if (isSelected) activeMode.accentColor.copy(alpha = 0.20f)
                                                else Color(0xFF1A2030)
                                            )
                                            .border(
                                                width = if (isSelected) 1.5.dp else 1.dp,
                                                color = if (isSelected) activeMode.accentColor else Color(0xFF283147),
                                                shape = RoundedCornerShape(16.dp)
                                            )
                                            .clickable { controller.selectGame(game) }
                                            .padding(10.dp)
                                    ) {
                                        if (iconDrawable != null) {
                                            Image(
                                                bitmap = iconDrawable.toBitmap(96, 96).asImageBitmap(),
                                                contentDescription = game.appName,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(52.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                            )
                                        } else {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(52.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(Color(0xFF273046))
                                            ) {
                                                Icon(Icons.Rounded.Speed, contentDescription = null, tint = Color.White)
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = game.appName,
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xCC121622)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Perfiles de Rendimiento",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Text(
                            text = "Objetivo: ${selectedGame?.appName ?: "Sistema General"}",
                            color = activeMode.accentColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            PerformanceMode.entries.forEach { mode ->
                                val selected = activeMode == mode
                                FilterChip(
                                    selected = selected,
                                    onClick = { controller.applyPerformanceMode(mode) },
                                    label = { Text(mode.label, fontWeight = FontWeight.SemiBold) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = mode.accentColor,
                                        selectedLabelColor = Color(0xFF090B10),
                                        containerColor = Color(0xFF1A2030),
                                        labelColor = Color.White
                                    )
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = { controller.purgeRamAndBoost() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF1E2638),
                                    contentColor = Color.White
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Memory, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Purgar RAM", fontSize = 13.sp)
                            }
                            Button(
                                onClick = onOpenFloatingOverlay,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = activeMode.accentColor,
                                    contentColor = Color(0xFF090B10)
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Panel Lateral", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xCC121622)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.VolumeUp, contentDescription = null, tint = activeMode.accentColor)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Sonidos Preestablecidos",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                            }
                            Switch(
                                checked = soundEnabled,
                                onCheckedChange = { controller.toggleSoundEnabled(it) }
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            SoundPreset.entries.forEach { preset ->
                                OutlinedButton(
                                    onClick = { controller.setSoundPreset(preset) },
                                    border = BorderStroke(
                                        1.dp,
                                        if (soundPreset == preset) activeMode.accentColor else Color(0xFF2B354D)
                                    )
                                ) {
                                    Text(
                                        text = preset.title,
                                        color = if (soundPreset == preset) activeMode.accentColor else Color.White,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xCC121622)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Telemetría Dimensity 7400",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.Thermostat,
                                    contentDescription = null,
                                    tint = activeMode.accentColor,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "${telemetry.tempCelsius}°C",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        val ramRatio = (telemetry.ramUsedMb.toFloat() / telemetry.ramTotalMb.coerceAtLeast(1L).toFloat())
                            .coerceIn(0f, 1f)
                        Text(
                            text = "RAM: ${telemetry.ramUsedMb} / ${telemetry.ramTotalMb} MB",
                            color = Color(0xFF9AA5B8),
                            fontSize = 12.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { ramRatio },
                            color = activeMode.accentColor,
                            trackColor = Color(0xFF1F273B),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(CircleShape)
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        telemetry.coreFreqsMhz.forEachIndexed { idx, mhz ->
                            val isBigCore = idx < 4
                            val maxMhz = if (isBigCore) 2600f else 2000f
                            val ratio = (mhz.toFloat() / maxMhz).coerceIn(0f, 1f)
                            Column(modifier = Modifier.padding(vertical = 3.dp)) {
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = if (isBigCore) "CPU$idx (Cortex-A78)" else "CPU$idx (Cortex-A55)",
                                        color = Color(0xFFC7D0E0),
                                        fontSize = 11.sp
                                    )
                                    Text(
                                        text = "$mhz MHz",
                                        color = activeMode.accentColor,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { ratio },
                                    color = if (isBigCore) activeMode.accentColor else activeMode.secondaryColor,
                                    trackColor = Color(0xFF1F273B),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .clip(CircleShape)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
