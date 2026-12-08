package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AgentRunState
import com.example.data.model.ControlConfig
import com.example.data.model.LiveTelemetryState
import com.example.ui.components.EmergencyAndStartControlBar
import com.example.ui.components.TacticalStatusPill
import com.example.ui.components.VisionRadarCanvas
import com.example.ui.theme.AmberAlert
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.OutlineTactical
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceHigh
import com.example.ui.theme.TacticalLime
import com.example.ui.theme.ThreatCoral

@Composable
fun LiveControlScreen(
    telemetry: LiveTelemetryState,
    config: ControlConfig,
    accessibilityEnabled: Boolean,
    needsNotificationPermission: Boolean,
    onRequestAccessibilitySettings: () -> Unit,
    onRequestMediaProjection: () -> Unit,
    onStopMediaProjection: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onStartOrPause: () -> Unit,
    onEmergencyStop: () -> Unit,
    onClearEmergency: () -> Unit,
    onUpdateConfig: ((ControlConfig) -> ControlConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    var showAccessibilityDisclosure by remember { mutableStateOf(false) }
    var showCalibrationPanel by remember { mutableStateOf(false) }

    if (showAccessibilityDisclosure) {
        AlertDialog(
            onDismissRequest = { showAccessibilityDisclosure = false },
            title = { Text("접근성 서비스 권한 안내") },
            text = {
                Text(
                    "ApexPilot은 사용자가 [자동 조작 시작]을 누른 동안에만 싱글플레이 슈팅 게임의 회피 드래그, " +
                        "레벨업 무기 선택, 재도전 터치 제스처를 수행하며, 화면 위 긴급 중지 플로팅 버튼을 표시합니다.\n\n" +
                        "개인정보나 다른 앱의 텍스트를 수집·전송하지 않으며, 언제든 [긴급 중지] 버튼으로 즉시 중단할 수 있습니다."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showAccessibilityDisclosure = false
                        onRequestAccessibilitySettings()
                    },
                    modifier = Modifier.testTag("confirm_accessibility_disclosure")
                ) {
                    Text("동의하고 설정으로 이동")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAccessibilityDisclosure = false }) {
                    Text("취소")
                }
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
                // Header Status
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "실시간 게임 제어",
                            style = MaterialTheme.typography.headlineMedium
                        )
                        Text(
                            text = "MediaProjection 인식 · 접근성 자동 회피",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TacticalStatusPill(runState = telemetry.runState)
                }

                if (telemetry.runState == AgentRunState.EMERGENCY_STOPPED) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ThreatCoral.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, ThreatCoral.copy(alpha = 0.6f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = ThreatCoral)
                                Text(
                                    text = "긴급 중지 상태입니다. 모든 제스처와 화면 캡처가 중단되었습니다.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ThreatCoral
                                )
                            }
                            TextButton(onClick = onClearEmergency) {
                                Text("해제", color = CyberCyan)
                            }
                        }
                    }
                }

                // Master Start / Emergency Stop Controls
                EmergencyAndStartControlBar(
                    runState = telemetry.runState,
                    canStart = accessibilityEnabled && telemetry.mediaProjectionActive,
                    onStartOrPause = onStartOrPause,
                    onEmergencyStop = onEmergencyStop
                )

                // Explicit Permission Gate Cards
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = SlateSurface,
                    border = BorderStroke(1.dp, OutlineTactical)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "필수 실행 권한 (사용자 명시적 허용)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )

                        PermissionRowCard(
                            icon = Icons.Default.AccessibilityNew,
                            title = "1. 접근성 자동 제스처 & 플로팅 긴급중지",
                            subtitle = if (accessibilityEnabled) "연결됨 · 게임 위 플로팅 제어바 활성" else "터치 드래그·재도전 제스처를 위해 허용 필요",
                            granted = accessibilityEnabled,
                            actionLabel = if (accessibilityEnabled) "설정 열기" else "권한 허용",
                            testTag = "grant_accessibility_btn",
                            onClick = { showAccessibilityDisclosure = true }
                        )

                        PermissionRowCard(
                            icon = Icons.Default.ScreenShare,
                            title = "2. 실시간 화면 인식 (MediaProjection)",
                            subtitle = if (telemetry.mediaProjectionActive) {
                                "캡처 활성 (${String.format("%.1f", telemetry.currentFps)} FPS · ${telemetry.inferenceLatencyMs}ms)"
                            } else {
                                "다른 게임의 투사체·적군·레벨업 창을 실시간 분석"
                            },
                            granted = telemetry.mediaProjectionActive,
                            actionLabel = if (telemetry.mediaProjectionActive) "캡처 중지" else "캡처 시작",
                            testTag = "grant_mediaprojection_btn",
                            onClick = {
                                if (telemetry.mediaProjectionActive) {
                                    onStopMediaProjection()
                                } else {
                                    onRequestMediaProjection()
                                }
                            }
                        )

                        if (needsNotificationPermission) {
                            PermissionRowCard(
                                icon = Icons.Default.NotificationsActive,
                                title = "3. 백그라운드 상태 & 긴급 중지 알림",
                                subtitle = if (telemetry.notificationGranted) "허용됨 · 상단바 긴급중지 버튼 표시" else "포그라운드 캡처 알림 표시를 위해 허용 권장",
                                granted = telemetry.notificationGranted,
                                actionLabel = if (telemetry.notificationGranted) "허용됨" else "허용 요청",
                                testTag = "grant_notification_btn",
                                onClick = onRequestNotificationPermission
                            )
                        }
                    }
                }

                // Live Radar Preview + Telemetry Metrics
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
                                text = "실시간 객체 인식 & 충돌 예측 레이더",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${String.format("%.1f", telemetry.currentFps)} FPS",
                                style = MaterialTheme.typography.labelLarge,
                                color = CyberCyan
                            )
                        }

                        VisionRadarCanvas(
                            frame = telemetry.lastVisionFrame,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MiniStatTile(
                                label = "최소 충돌시간",
                                value = telemetry.lastVisionFrame?.decision?.let {
                                    if (it.minPredictedTtcSec > 5f) "안전" else "${String.format("%.2f", it.minPredictedTtcSec)}s"
                                } ?: "--",
                                accent = if ((telemetry.lastVisionFrame?.decision?.minPredictedTtcSec ?: 9f) < 0.5f) ThreatCoral else TacticalLime,
                                modifier = Modifier.weight(1f)
                            )
                            MiniStatTile(
                                label = "긴급 회피",
                                value = "${telemetry.liveDodges}회",
                                accent = CyberCyan,
                                modifier = Modifier.weight(1f)
                            )
                            MiniStatTile(
                                label = "레벨업/재도전",
                                value = "${telemetry.liveLevelUps}/${telemetry.liveRetries}",
                                accent = AmberAlert,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Calibration Accordion Card
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = SlateSurface,
                    border = BorderStroke(1.dp, OutlineTactical)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Tune, contentDescription = null, tint = CyberCyan)
                                Text(
                                    text = "조작 좌표 & 자동 전투 설정",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            OutlinedButton(
                                onClick = { showCalibrationPanel = !showCalibrationPanel },
                                modifier = Modifier.testTag("toggle_calibration_btn")
                            ) {
                                Text(if (showCalibrationPanel) "접기" else "조정")
                            }
                        }

                        if (showCalibrationPanel) {
                            Spacer(Modifier.height(10.dp))
                            ConfigSliderRow(
                                label = "가상 조이스틱 중심 X (${(config.joystickCenterX * 100).toInt()}%)",
                                value = config.joystickCenterX,
                                valueRange = 0.15f..0.85f,
                                onValueChange = { v -> onUpdateConfig { it.copy(joystickCenterX = v) } }
                            )
                            ConfigSliderRow(
                                label = "가상 조이스틱 중심 Y (${(config.joystickCenterY * 100).toInt()}%)",
                                value = config.joystickCenterY,
                                valueRange = 0.45f..0.90f,
                                onValueChange = { v -> onUpdateConfig { it.copy(joystickCenterY = v) } }
                            )
                            ConfigSliderRow(
                                label = "드래그 반경 (${(config.joystickDragRadiusRatio * 100).toInt()}%)",
                                value = config.joystickDragRadiusRatio,
                                valueRange = 0.06f..0.22f,
                                onValueChange = { v -> onUpdateConfig { it.copy(joystickDragRadiusRatio = v) } }
                            )
                            ConfigSliderRow(
                                label = "화면 분석 속도 (${config.targetFps} FPS)",
                                value = config.targetFps.toFloat(),
                                valueRange = 6f..20f,
                                onValueChange = { v -> onUpdateConfig { it.copy(targetFps = v.toInt()) } }
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("레벨업 시 최적 무기 자동 선택", style = MaterialTheme.typography.bodyMedium)
                                Switch(
                                    checked = config.autoLevelUpEnabled,
                                    onCheckedChange = { c -> onUpdateConfig { it.copy(autoLevelUpEnabled = c) } }
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("게임 오버 시 자동 재도전", style = MaterialTheme.typography.bodyMedium)
                                Switch(
                                    checked = config.autoRetryEnabled,
                                    onCheckedChange = { c -> onUpdateConfig { it.copy(autoRetryEnabled = c) } }
                                )
                            }
                        }
                    }
                }

                // Live Action Log
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = SlateSurface,
                    border = BorderStroke(1.dp, OutlineTactical)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "실시간 에이전트 로그",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (telemetry.actionLogs.isEmpty()) {
                            Text(
                                text = "아직 기록된 제어 이벤트가 없습니다.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            telemetry.actionLogs.take(6).forEach { logLine ->
                                Text(
                                    text = logLine,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionRowCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    actionLabel: String,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SlateSurfaceHigh,
        border = BorderStroke(
            width = 1.dp,
            color = if (granted) TacticalLime.copy(alpha = 0.45f) else OutlineTactical
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (granted) Icons.Default.CheckCircle else icon,
                contentDescription = title,
                tint = if (granted) TacticalLime else CyberCyan,
                modifier = Modifier.size(26.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(
                onClick = onClick,
                modifier = Modifier.testTag(testTag),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (granted) SlateSurface else CyberCyan,
                    contentColor = if (granted) CyberCyan else Color(0xFF002026)
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(actionLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun MiniStatTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = SlateSurfaceHigh
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = accent,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun ConfigSliderRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = CyberCyan)
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(thumbColor = CyberCyan, activeTrackColor = CyberCyan)
        )
    }
}
