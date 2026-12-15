package com.mikebear.hyperturbo

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val AGSL_GAMING_GRID = """
uniform float2 uResolution;
uniform float uTime;
uniform float4 uPrimary;
uniform float4 uSecondary;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uResolution, float2(1.0, 1.0));
    float2 grid = abs(fract((fragCoord / 42.0) - float2(0.0, uTime * 0.25)) - 0.5);
    float line = smoothstep(0.47, 0.5, max(grid.x, grid.y)) * 0.14;
    float pulse = sin((uv.x * 4.5) + uTime * 2.4) * cos((uv.y * 3.5) - uTime * 1.8) * 0.5 + 0.5;
    float3 baseBg = float3(0.027, 0.035, 0.055);
    float3 glowCol = mix(uPrimary.rgb, uSecondary.rgb, uv.x);
    float3 col = baseBg + glowCol * (line + pulse * 0.16 * (1.0 - uv.y));
    return half4(col, 1.0);
}
"""

fun formatNetSpeed(kbps: Int): String {
    return if (kbps >= 1024) {
        String.format("%.1f MB/s", kbps / 1024f)
    } else {
        "$kbps KB/s"
    }
}

@Composable
fun HyperTurboBrandLogo(
    accent: Color,
    secondary: Color,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "logo_spin")
    val ringAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring_angle"
    )

    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.minDimension * 0.46f

        val hex = Path()
        for (i in 0 until 6) {
            val rad = (PI / 3.0 * i) - (PI / 6.0)
            val x = cx + (r * cos(rad)).toFloat()
            val y = cy + (r * sin(rad)).toFloat()
            if (i == 0) hex.moveTo(x, y) else hex.lineTo(x, y)
        }
        hex.close()

        drawPath(
            path = hex,
            brush = Brush.linearGradient(listOf(Color(0xFF151C2C), Color(0xFF0A0E17)))
        )
        drawPath(
            path = hex,
            brush = Brush.linearGradient(listOf(accent, secondary)),
            style = Stroke(width = 3.2f)
        )

        drawArc(
            color = accent,
            startAngle = ringAngle,
            sweepAngle = 110f,
            useCenter = false,
            topLeft = Offset(cx - r * 0.72f, cy - r * 0.72f),
            size = Size(r * 1.44f, r * 1.44f),
            style = Stroke(width = 2.6f, cap = StrokeCap.Round)
        )

        val bolt = Path().apply {
            moveTo(cx + r * 0.08f, cy - r * 0.44f)
            lineTo(cx - r * 0.24f, cy + r * 0.04f)
            lineTo(cx + r * 0.02f, cy + r * 0.04f)
            lineTo(cx - r * 0.10f, cy + r * 0.44f)
            lineTo(cx + r * 0.26f, cy - r * 0.04f)
            lineTo(cx + r * 0.00f, cy - r * 0.04f)
            close()
        }
        drawPath(path = bolt, brush = Brush.verticalGradient(listOf(secondary, accent)))
    }
}

@Composable
fun TurboGaugeRing(
    title: String,
    valueText: String,
    subText: String,
    progress: Float,
    accent: Color,
    secondary: Color,
    modifier: Modifier = Modifier
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 240f),
        label = "gauge_prog"
    )

    Box(contentAlignment = Alignment.Center, modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 7.dp.toPx()
            val pad = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)

            drawArc(
                color = Color(0xFF1B2336),
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = Offset(pad, pad),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            drawArc(
                brush = Brush.sweepGradient(listOf(secondary, accent, secondary)),
                startAngle = 135f,
                sweepAngle = 270f * animatedProgress,
                useCenter = false,
                topLeft = Offset(pad, pad),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = title,
                color = Color(0xFF8E9BB2),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = valueText,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = subText,
                color = accent,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun ShaderBackdropBox(
    mode: PerformanceMode,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "shader_time")
    val animTime by transition.animateFloat(
        initialValue = 0f,
        targetValue = 120f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 60000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "time_val"
    )
    val effectiveTime = animTime * mode.shaderSpeed

    Box(modifier = modifier.background(Color(0xFF07090E))) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val shader = remember { RuntimeShader(AGSL_GAMING_GRID) }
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
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(
                            mode.accentColor.copy(alpha = 0.16f),
                            Color(0xFF07090E),
                            Color(0xFF05070B)
                        )
                    )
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
    val context = LocalContext.current
    val games by controller.games.collectAsState()
    val candidates by controller.manualCandidates.collectAsState()
    val selectedGame by controller.selectedGame.collectAsState()
    val activeMode by controller.activeMode.collectAsState()
    val telemetry by controller.telemetry.collectAsState()
    val soundEnabled by controller.soundEnabled.collectAsState()
    val soundPreset by controller.selectedSoundPreset.collectAsState()
    val subtleNotice by controller.overlayToastMessage.collectAsState()
    val miniHudEnabled by controller.miniHudEnabled.collectAsState()
    val recQuality by controller.recordingQuality.collectAsState()
    val cleanRecHide by controller.cleanRecordHideOverlays.collectAsState()

    var showAddGameDialog by remember { mutableStateOf(false) }

    val turbineSpin = rememberInfiniteTransition(label = "turbine")
    val turbineDeg by turbineSpin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (activeMode == PerformanceMode.TURBO_PRO) 1400 else 3600,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "turbine_deg"
    )

    if (showAddGameDialog) {
        AlertDialog(
            onDismissRequest = { showAddGameDialog = false },
            containerColor = Color(0xFF101522),
            title = {
                Text("Agregar juego manual", color = Color.White, fontWeight = FontWeight.Bold)
            },
            text = {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.height(280.dp)
                ) {
                    items(candidates, key = { it.packageName }) { app ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF182032))
                                .clickable {
                                    controller.addManualGame(app.packageName)
                                    showAddGameDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.appName, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(app.packageName, color = Color(0xFF8B97AD), fontSize = 10.sp, maxLines = 1)
                            }
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = activeMode.accentColor)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddGameDialog = false }) {
                    Text("Cerrar", color = activeMode.accentColor)
                }
            }
        )
    }

    ShaderBackdropBox(mode = activeMode, modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    val headerShape = CutCornerShape(topStart = 18.dp, bottomEnd = 18.dp, topEnd = 6.dp, bottomStart = 6.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(headerShape)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xE6111726), Color(0xCC0C111D))
                                )
                            )
                            .border(1.2.dp, activeMode.accentColor.copy(alpha = 0.65f), headerShape)
                            .padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                HyperTurboBrandLogo(
                                    accent = activeMode.accentColor,
                                    secondary = activeMode.secondaryColor,
                                    modifier = Modifier.size(48.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "HYPERTURBO",
                                            color = Color.White,
                                            fontWeight = FontWeight.Black,
                                            fontSize = 18.sp,
                                            letterSpacing = 1.sp
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(activeMode.accentColor)
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "D7400 v5",
                                                color = Color(0xFF07090E),
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 10.sp
                                            )
                                        }
                                    }
                                    Text(
                                        text = "Alldocube 80 Mini Turbo • Mali-G615 MC2",
                                        color = Color(0xFF94A1B8),
                                        fontSize = 11.sp
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "Creador: Mike 🐻",
                                    color = activeMode.secondaryColor,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                                Text(
                                    text = if (telemetry.shizukuConnected) "SHIZUKU ONLINE" else "MODO LOCAL",
                                    color = if (telemetry.shizukuConnected) Color(0xFF00E676) else Color(0xFFFFAB00),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        val avgCpuMhz = telemetry.coreFreqsMhz.take(4).average().toInt()
                        val ramPct = (telemetry.ramUsedMb.toFloat() / telemetry.ramTotalMb.coerceAtLeast(1L).toFloat())
                        Row(
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            TurboGaugeRing(
                                title = "FPS / CPU",
                                valueText = "${telemetry.realFps}",
                                subText = "$avgCpuMhz MHz",
                                progress = telemetry.realFps / 120f,
                                accent = activeMode.accentColor,
                                secondary = activeMode.secondaryColor,
                                modifier = Modifier.size(86.dp)
                            )
                            TurboGaugeRing(
                                title = "RED / PING",
                                valueText = "${telemetry.pingMs}ms",
                                subText = formatNetSpeed(telemetry.netDownKbps),
                                progress = (1f - (telemetry.pingMs / 150f)).coerceIn(0.15f, 1f),
                                accent = activeMode.secondaryColor,
                                secondary = activeMode.accentColor,
                                modifier = Modifier.size(86.dp)
                            )
                            TurboGaugeRing(
                                title = "RAM / TEMP",
                                valueText = "${(ramPct * 100).toInt()}%",
                                subText = "${telemetry.tempCelsius}°C • ${telemetry.batteryPct}%",
                                progress = ramPct,
                                accent = activeMode.accentColor,
                                secondary = activeMode.secondaryColor,
                                modifier = Modifier.size(86.dp)
                            )
                        }
                    }
                }

                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xD90E1320))
                            .border(1.dp, Color(0xFF212B42), RoundedCornerShape(20.dp))
                            .padding(14.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                Text(
                                    text = "BIBLIOTECA DE JUEGOS",
                                    color = Color.White,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 14.sp,
                                    letterSpacing = 0.8.sp
                                )
                                Text(
                                    text = "Sincronizada con Widget de Escritorio (${games.size})",
                                    color = Color(0xFF8C99B0),
                                    fontSize = 11.sp
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { showAddGameDialog = true },
                                    border = BorderStroke(1.dp, activeMode.accentColor.copy(alpha = 0.6f)),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, tint = activeMode.accentColor, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text("Agregar", color = Color.White, fontSize = 11.sp)
                                }
                                Button(
                                    onClick = { controller.scanInstalledGames() },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = activeMode.accentColor,
                                        contentColor = Color(0xFF07090E)
                                    ),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Rounded.Radar, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text("Escanear", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        if (games.isEmpty()) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF141B2B))
                                    .padding(18.dp)
                            ) {
                                Text(
                                    text = "No se detectaron juegos con CATEGORY_GAME. Usa Escanear o + Agregar.",
                                    color = Color(0xFF94A1B8),
                                    fontSize = 12.sp
                                )
                            }
                        } else {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(games, key = { it.packageName }) { game ->
                                    val isSelected = selectedGame?.packageName == game.packageName
                                    val iconDrawable = remember(game.packageName) {
                                        controller.getAppIcon(game.packageName)
                                    }
                                    val cardShape = CutCornerShape(topStart = 14.dp, bottomEnd = 14.dp, topEnd = 6.dp, bottomStart = 6.dp)
                                    Box(
                                        modifier = Modifier
                                            .width(136.dp)
                                            .clip(cardShape)
                                            .background(
                                                if (isSelected) {
                                                    Brush.verticalGradient(
                                                        listOf(
                                                            activeMode.accentColor.copy(alpha = 0.28f),
                                                            Color(0xFF141B2B)
                                                        )
                                                    )
                                                } else {
                                                    Brush.verticalGradient(
                                                        listOf(Color(0xFF171F30), Color(0xFF101624))
                                                    )
                                                }
                                            )
                                            .border(
                                                width = if (isSelected) 1.6.dp else 1.dp,
                                                color = if (isSelected) activeMode.accentColor else Color(0xFF253048),
                                                shape = cardShape
                                            )
                                            .clickable { controller.selectGame(game) }
                                            .padding(10.dp)
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                                            Row(
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(game.mode.accentColor.copy(alpha = 0.22f))
                                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                                ) {
                                                    Text(
                                                        text = game.mode.shortLabel,
                                                        color = game.mode.accentColor,
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.ExtraBold
                                                    )
                                                }
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = "Quitar",
                                                    tint = Color(0xFF6E7B94),
                                                    modifier = Modifier
                                                        .size(14.dp)
                                                        .clickable { controller.removeGameFromLibrary(game.packageName) }
                                                )
                                            }

                                            Spacer(modifier = Modifier.height(6.dp))

                                            if (iconDrawable != null) {
                                                Image(
                                                    bitmap = iconDrawable.toBitmap(112, 112).asImageBitmap(),
                                                    contentDescription = game.appName,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier
                                                        .size(58.dp)
                                                        .clip(RoundedCornerShape(14.dp))
                                                        .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(14.dp))
                                                )
                                            } else {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .size(58.dp)
                                                        .clip(RoundedCornerShape(14.dp))
                                                        .background(Color(0xFF222C42))
                                                ) {
                                                    Icon(Icons.Rounded.Speed, contentDescription = null, tint = Color.White)
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(8.dp))

                                            Text(
                                                text = game.appName,
                                                color = Color.White,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )

                                            Spacer(modifier = Modifier.height(6.dp))

                                            Button(
                                                onClick = {
                                                    controller.selectGame(game)
                                                    controller.launchSelectedGame()
                                                },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = if (isSelected) activeMode.accentColor else Color(0xFF242F47),
                                                    contentColor = if (isSelected) Color(0xFF07090E) else Color.White
                                                ),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(28.dp)
                                            ) {
                                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(14.dp))
                                                Spacer(modifier = Modifier.width(3.dp))
                                                Text("JUGAR", fontSize = 10.sp, fontWeight = FontWeight.Black)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedButton(
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    val mgr = context.getSystemService(AppWidgetManager::class.java)
                                    val provider = ComponentName(context, HyperTurboWidgetProvider::class.java)
                                    if (mgr != null && mgr.isRequestPinAppWidgetSupported) {
                                        mgr.requestPinAppWidget(provider, null, null)
                                    } else {
                                        controller.showSubtleOverlayNotice("Añade HyperTurbo D7400 desde Widgets de tu pantalla")
                                    }
                                }
                            },
                            border = BorderStroke(1.dp, activeMode.secondaryColor.copy(alpha = 0.65f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Widgets, contentDescription = null, tint = activeMode.secondaryColor, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Fijar Widget Gamer en Pantalla de Inicio", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xD90E1320))
                            .border(1.dp, Color(0xFF212B42), RoundedCornerShape(20.dp))
                            .padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Tune, contentDescription = null, tint = activeMode.accentColor)
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = "PERFILES DE RENDIMIENTO",
                                        color = Color.White,
                                        fontWeight = FontWeight.Black,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = selectedGame?.appName ?: "Perfil Global Dimensity 7400",
                                        color = activeMode.accentColor,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Rounded.RocketLaunch,
                                contentDescription = null,
                                tint = activeMode.secondaryColor,
                                modifier = Modifier
                                    .size(22.dp)
                                    .rotate(turbineDeg)
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            PerformanceMode.entries.forEach { mode ->
                                val selected = activeMode == mode
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (selected) mode.accentColor.copy(alpha = 0.22f)
                                            else Color(0xFF151C2C)
                                        )
                                        .border(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) mode.accentColor else Color(0xFF26314A),
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .clickable { controller.applyPerformanceMode(mode) }
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        text = mode.label,
                                        color = if (selected) mode.accentColor else Color.White,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 12.sp
                                    )
                                    Text(
                                        text = mode.badge,
                                        color = Color(0xFF94A1B8),
                                        fontSize = 10.sp
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        val touchSens = selectedGame?.touchSensitivity ?: 0.88f
                        val touchResp = selectedGame?.touchResponse ?: 0.92f
                        val vulkanOn = selectedGame?.vulkanBoost ?: true
                        val dndOn = selectedGame?.dndEnabled ?: true

                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.TouchApp, contentDescription = null, tint = activeMode.accentColor, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Respuesta Táctil (${(touchResp * 240).toInt()} Hz)",
                                color = Color(0xFFD0D9E8),
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Text("${(touchResp * 100).toInt()}%", color = activeMode.accentColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Slider(
                            value = touchResp,
                            onValueChange = { controller.updateGameTuning(touchResponse = it) },
                            colors = SliderDefaults.colors(
                                thumbColor = activeMode.accentColor,
                                activeTrackColor = activeMode.accentColor,
                                inactiveTrackColor = Color(0xFF1F283D)
                            )
                        )

                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.Speed, contentDescription = null, tint = activeMode.secondaryColor, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Sensibilidad de Deslizamiento",
                                color = Color(0xFFD0D9E8),
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Text("${(touchSens * 100).toInt()}%", color = activeMode.secondaryColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Slider(
                            value = touchSens,
                            onValueChange = { controller.updateGameTuning(touchSensitivity = it) },
                            colors = SliderDefaults.colors(
                                thumbColor = activeMode.secondaryColor,
                                activeTrackColor = activeMode.secondaryColor,
                                inactiveTrackColor = Color(0xFF1F283D)
                            )
                        )

                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.NotificationsOff, contentDescription = null, tint = Color(0xFF94A1B8), modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("No Molestar + Vulkan Mali-G615", color = Color.White, fontSize = 12.sp)
                            }
                            Switch(
                                checked = vulkanOn && dndOn,
                                onCheckedChange = {
                                    controller.updateGameTuning(vulkanBoost = it, dndEnabled = it)
                                },
                                colors = SwitchDefaults.colors(checkedTrackColor = activeMode.accentColor)
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Visibility, contentDescription = null, tint = activeMode.secondaryColor, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Mini-HUD No Invasivo (FPS/Red/Ping)", color = Color.White, fontSize = 12.sp)
                            }
                            Switch(
                                checked = miniHudEnabled,
                                onCheckedChange = { controller.setMiniHudEnabled(it) },
                                colors = SwitchDefaults.colors(checkedTrackColor = activeMode.secondaryColor)
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { controller.purgeRamAndBoost() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF1B2438),
                                    contentColor = Color.White
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Memory, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Purgar RAM", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = onOpenFloatingOverlay,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = activeMode.accentColor,
                                    contentColor = Color(0xFF07090E)
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Barra + Mini-HUD", fontSize = 12.sp, fontWeight = FontWeight.Black)
                            }
                        }
                    }
                }

                // GRABACIÓN LIMPIA Y CALIDAD (v5)
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xD90E1320))
                            .border(1.dp, Color(0xFF212B42), RoundedCornerShape(20.dp))
                            .padding(14.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Videocam, contentDescription = null, tint = activeMode.secondaryColor)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("GRABACIÓN DE PARTIDA HD", color = Color.White, fontWeight = FontWeight.Black, fontSize = 13.sp)
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Ocultar barra y HUD al grabar (video limpio)", color = Color(0xFFD0D9E8), fontSize = 12.sp)
                            Switch(
                                checked = cleanRecHide,
                                onCheckedChange = { controller.setCleanRecordHideOverlays(it) },
                                colors = SwitchDefaults.colors(checkedTrackColor = activeMode.secondaryColor)
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            RecordingQuality.entries.forEach { q ->
                                OutlinedButton(
                                    onClick = { controller.setRecordingQuality(q) },
                                    border = BorderStroke(
                                        1.dp,
                                        if (recQuality == q) activeMode.secondaryColor else Color(0xFF2A3652)
                                    )
                                ) {
                                    Text(
                                        text = q.label,
                                        color = if (recQuality == q) activeMode.secondaryColor else Color.White,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xD90E1320))
                            .border(1.dp, Color(0xFF212B42), RoundedCornerShape(20.dp))
                            .padding(14.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = activeMode.accentColor)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("SONIDOS DE TURBINA", color = Color.White, fontWeight = FontWeight.Black, fontSize = 13.sp)
                            }
                            Switch(
                                checked = soundEnabled,
                                onCheckedChange = { controller.toggleSoundEnabled(it) },
                                colors = SwitchDefaults.colors(checkedTrackColor = activeMode.accentColor)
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
                                        if (soundPreset == preset) activeMode.accentColor else Color(0xFF2A3652)
                                    )
                                ) {
                                    Text(
                                        text = preset.title,
                                        color = if (soundPreset == preset) activeMode.accentColor else Color.White,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xD90E1320))
                            .border(1.dp, Color(0xFF212B42), RoundedCornerShape(20.dp))
                            .padding(14.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("NÚCLEOS DIMENSITY 7400", color = Color.White, fontWeight = FontWeight.Black, fontSize = 13.sp)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Thermostat, contentDescription = null, tint = activeMode.accentColor, modifier = Modifier.size(15.dp))
                                Text("${telemetry.tempCelsius}°C", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(telemetry.lastShellLog, color = Color(0xFF8C99B0), fontSize = 11.sp)
                        Spacer(modifier = Modifier.height(10.dp))

                        telemetry.coreFreqsMhz.forEachIndexed { idx, mhz ->
                            val isBig = idx < 4
                            val maxMhz = if (isBig) 2600f else 2000f
                            val ratio = (mhz / maxMhz).coerceIn(0f, 1f)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                            ) {
                                Text(
                                    text = if (isBig) "A78 #$idx" else "A55 #$idx",
                                    color = Color(0xFFBAC5D9),
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.width(56.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(7.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF1A2236))
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(ratio)
                                            .fillMaxHeight()
                                            .background(
                                                Brush.horizontalGradient(
                                                    listOf(
                                                        if (isBig) activeMode.accentColor else activeMode.secondaryColor,
                                                        activeMode.secondaryColor
                                                    )
                                                )
                                            )
                                    )
                                }
                                Text(
                                    text = "$mhz MHz",
                                    color = activeMode.accentColor,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.width(68.dp),
                                    textAlign = TextAlign.End
                                )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = subtleNotice != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 18.dp, start = 20.dp, end = 20.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xCC0D1322))
                        .border(1.dp, activeMode.accentColor.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = subtleNotice.orEmpty(),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
