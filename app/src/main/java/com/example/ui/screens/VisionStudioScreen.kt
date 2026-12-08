package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.CustomObjectProfileEntity
import com.example.data.model.ObjectRole
import com.example.ui.ScreenshotStudioState
import com.example.ui.theme.AmberAlert
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.OutlineTactical
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceHigh
import com.example.ui.theme.TacticalLime
import com.example.ui.theme.ThreatCoral

@Composable
fun VisionStudioScreen(
    profiles: List<CustomObjectProfileEntity>,
    screenshotState: ScreenshotStudioState,
    onPickScreenshot: () -> Unit,
    onSampleScreenshotPoint: (Float, Float) -> Unit,
    onReanalyzeScreenshot: () -> Unit,
    onAddProfile: (
        name: String,
        role: ObjectRole,
        hueMin: Float,
        hueMax: Float,
        satMin: Float,
        valMin: Float,
        minRadiusPx: Int,
        maxRadiusPx: Int,
        previewColorHex: Long
    ) -> Unit,
    onToggleProfile: (CustomObjectProfileEntity) -> Unit,
    onDeleteProfile: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var draftHueCenter by remember { mutableFloatStateOf(190f) }
    var draftHueSpread by remember { mutableFloatStateOf(22f) }
    var draftSatMin by remember { mutableFloatStateOf(0.45f) }
    var draftValMin by remember { mutableFloatStateOf(0.45f) }
    var draftColorHex by remember { mutableStateOf(0xFF00E5FFL) }

    if (showAddDialog) {
        AddObjectProfileDialog(
            initialHueCenter = draftHueCenter,
            initialHueSpread = draftHueSpread,
            initialSatMin = draftSatMin,
            initialValMin = draftValMin,
            initialColorHex = draftColorHex,
            onDismiss = { showAddDialog = false },
            onSave = { name, role, hMin, hMax, sMin, vMin, minR, maxR, hex ->
                onAddProfile(name, role, hMin, hMax, sMin, vMin, minR, maxR, hex)
                showAddDialog = false
            }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "사용자 지정 객체 인식",
                            style = MaterialTheme.typography.headlineMedium
                        )
                        Text(
                            text = "다른 게임의 스크린샷에서 색상을 찍어 적군·투사체·플레이어 규칙을 직접 등록하세요",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = {
                            draftHueCenter = 185f
                            draftSatMin = 0.45f
                            draftValMin = 0.45f
                            draftColorHex = 0xFF00E5FFL
                            showAddDialog = true
                        },
                        modifier = Modifier.testTag("open_add_profile_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("추가")
                    }
                }

                // Screenshot Calibration Card (Zero-permission Android Photo Picker)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = SlateSurface,
                    border = BorderStroke(1.dp, OutlineTactical)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "스크린샷 스포이드 색상 보정",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            OutlinedButton(
                                onClick = onPickScreenshot,
                                modifier = Modifier.testTag("pick_screenshot_btn")
                            ) {
                                Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("게임 스크린샷 불러오기")
                            }
                        }

                        if (screenshotState.bitmap != null) {
                            val bmp = screenshotState.bitmap
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(260.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .pointerInput(bmp) {
                                        detectTapGestures { offset ->
                                            val nx = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                            val ny = (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                                            onSampleScreenshotPoint(nx, ny)
                                        }
                                    }
                            ) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "선택된 게임 스크린샷",
                                    contentScale = ContentScale.FillBounds,
                                    modifier = Modifier.fillMaxSize()
                                )

                                // Draw detected objects & sampled point overlay
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val w = size.width
                                    val h = size.height
                                    val vr = screenshotState.visionResult
                                    if (vr != null) {
                                        vr.playerPos?.let { p ->
                                            drawCircle(
                                                color = CyberCyan,
                                                radius = 18f,
                                                center = Offset(p.x * w, p.y * h),
                                                style = Stroke(width = 3f)
                                            )
                                        }
                                        vr.enemies.forEach { e ->
                                            drawCircle(
                                                color = AmberAlert,
                                                radius = (e.radius * w).coerceIn(10f, 26f),
                                                center = Offset(e.center.x * w, e.center.y * h),
                                                style = Stroke(width = 2.5f)
                                            )
                                        }
                                        vr.projectiles.forEach { pr ->
                                            drawCircle(
                                                color = ThreatCoral,
                                                radius = (pr.radius * w).coerceIn(6f, 14f),
                                                center = Offset(pr.position.x * w, pr.position.y * h),
                                                style = Stroke(width = 2.5f)
                                            )
                                        }
                                    }
                                    screenshotState.sampledPoint?.let { sp ->
                                        drawCircle(
                                            color = Color.White,
                                            radius = 14f,
                                            center = Offset(sp.x * w, sp.y * h),
                                            style = Stroke(width = 3f)
                                        )
                                    }
                                }
                            }

                            screenshotState.visionResult?.let { vr ->
                                Text(
                                    text = "인식 결과: 적군 ${vr.enemies.size} · 투사체 ${vr.projectiles.size} · 경험치 ${vr.loot.size} (${vr.analysisTimeMs}ms)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CyberCyan
                                )
                            }

                            screenshotState.sampledColor?.let { sampled ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = SlateSurfaceHigh
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(sampled.argb))
                                            )
                                            Column {
                                                Text(
                                                    text = "HSV (${sampled.hue.toInt()}°, ${(sampled.saturation * 100).toInt()}%, ${(sampled.value * 100).toInt()}%)",
                                                    style = MaterialTheme.typography.labelLarge
                                                )
                                                Text(
                                                    text = "사진을 탭하여 다른 픽셀을 추출할 수 있습니다",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Button(
                                            onClick = {
                                                draftHueCenter = sampled.hue
                                                draftSatMin = (sampled.saturation - 0.18f).coerceIn(0.15f, 0.85f)
                                                draftValMin = (sampled.value - 0.22f).coerceIn(0.15f, 0.85f)
                                                draftColorHex = sampled.argb.toLong() and 0xFFFFFFFFL or 0xFF000000L
                                                showAddDialog = true
                                            }
                                        ) {
                                            Icon(Icons.Default.Colorize, contentDescription = null)
                                            Spacer(Modifier.width(4.dp))
                                            Text("규칙 저장")
                                        }
                                    }
                                }
                            } ?: Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "스크린샷의 적군/투사체 위를 탭해 색상을 추출하세요.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                TextButton(onClick = onReanalyzeScreenshot) {
                                    Text("재분석")
                                }
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = SlateSurfaceHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(110.dp)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "플레이하려는 슈팅 게임의 스크린샷을 선택하면\n터치 한 번으로 HSV 색상·크기 인식 규칙을 생성합니다.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "등록된 인식 객체 프로필 (${profiles.size}개)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        items(profiles, key = { it.id }) { profile ->
            val roleLabel = runCatching { ObjectRole.valueOf(profile.roleName).labelKo }.getOrDefault(profile.roleName)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp),
                shape = RoundedCornerShape(14.dp),
                color = SlateSurface,
                border = BorderStroke(
                    1.dp,
                    if (profile.enabled) Color(profile.previewColorHex).copy(alpha = 0.5f) else OutlineTactical
                )
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(profile.previewColorHex))
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = profile.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = SlateSurfaceHigh
                            ) {
                                Text(
                                    text = roleLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CyberCyan,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = "Hue ${profile.hueMin.toInt()}°~${profile.hueMax.toInt()}° · Sat≥${(profile.satMin * 100).toInt()}% · 반경 ${profile.minRadiusPx}~${profile.maxRadiusPx}px",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = profile.enabled,
                        onCheckedChange = { onToggleProfile(profile) }
                    )
                    if (!profile.isPreset) {
                        IconButton(onClick = { onDeleteProfile(profile.id) }) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "객체 프로필 삭제",
                                tint = ThreatCoral
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddObjectProfileDialog(
    initialHueCenter: Float,
    initialHueSpread: Float,
    initialSatMin: Float,
    initialValMin: Float,
    initialColorHex: Long,
    onDismiss: () -> Unit,
    onSave: (String, ObjectRole, Float, Float, Float, Float, Int, Int, Long) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selectedRole by remember { mutableStateOf(ObjectRole.PROJECTILE) }
    var hueCenter by remember { mutableFloatStateOf(initialHueCenter) }
    var hueSpread by remember { mutableFloatStateOf(initialHueSpread) }
    var satMin by remember { mutableFloatStateOf(initialSatMin) }
    var valMin by remember { mutableFloatStateOf(initialValMin) }

    val hMin = (hueCenter - hueSpread + 360f) % 360f
    val hMax = (hueCenter + hueSpread) % 360f

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("사용자 지정 객체 프로필 추가") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("객체 이름 (예: 보스 레이저탄)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("객체 역할:", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(ObjectRole.PLAYER, ObjectRole.ENEMY, ObjectRole.PROJECTILE, ObjectRole.XP_LOOT).forEach { role ->
                        FilterChip(
                            selected = selectedRole == role,
                            onClick = { selectedRole = role },
                            label = { Text(role.labelKo, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Text("중심 색상 Hue: ${hueCenter.toInt()}° (±${hueSpread.toInt()}°)", style = MaterialTheme.typography.labelMedium)
                Slider(value = hueCenter, onValueChange = { hueCenter = it }, valueRange = 0f..360f)
                Text("최소 채도: ${(satMin * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(value = satMin, onValueChange = { satMin = it }, valueRange = 0.1f..0.9f)
                Text("최소 명도: ${(valMin * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(value = valMin, onValueChange = { valMin = it }, valueRange = 0.1f..0.9f)
            }
        },
        confirmButton = {
            Button(onClick = {
                val minR = if (selectedRole == ObjectRole.PROJECTILE || selectedRole == ObjectRole.XP_LOOT) 2 else 6
                val maxR = if (selectedRole == ObjectRole.PROJECTILE || selectedRole == ObjectRole.XP_LOOT) 16 else 48
                val preview = when (selectedRole) {
                    ObjectRole.PLAYER -> 0xFF00E5FFL
                    ObjectRole.PROJECTILE -> 0xFFFF4D6DL
                    ObjectRole.ENEMY -> 0xFFFFB020L
                    ObjectRole.XP_LOOT -> 0xFF4ADE80L
                    else -> initialColorHex
                }
                onSave(name, selectedRole, hMin, hMax, satMin, valMin, minR, maxR, preview)
            }) {
                Text("저장")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("취소") }
        }
    )
}
