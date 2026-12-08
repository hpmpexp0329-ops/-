package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.TrainingEpisodeEntity
import com.example.data.model.AgentRunState
import com.example.data.model.VisionFrameResult
import com.example.ui.theme.AmberAlert
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.OutlineTactical
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceHigh
import com.example.ui.theme.TacticalLime
import com.example.ui.theme.ThreatCoral
import kotlin.math.max

@Composable
fun TacticalStatusPill(runState: AgentRunState, modifier: Modifier = Modifier) {
    val (accent, bg) = when (runState) {
        AgentRunState.RUNNING_LIVE -> TacticalLime to TacticalLime.copy(alpha = 0.14f)
        AgentRunState.ARMED -> CyberCyan to CyberCyan.copy(alpha = 0.14f)
        AgentRunState.EMERGENCY_STOPPED -> ThreatCoral to ThreatCoral.copy(alpha = 0.18f)
        AgentRunState.PERMISSION_REQUIRED -> AmberAlert to AmberAlert.copy(alpha = 0.15f)
        AgentRunState.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant to SlateSurfaceHigh
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = bg,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Text(
                text = runState.labelKo,
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun EmergencyAndStartControlBar(
    runState: AgentRunState,
    canStart: Boolean,
    onStartOrPause: () -> Unit,
    onEmergencyStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isRunning = runState == AgentRunState.RUNNING_LIVE
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = SlateSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isRunning) TacticalLime.copy(alpha = 0.6f) else OutlineTactical
        )
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onStartOrPause,
                enabled = canStart || isRunning,
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .testTag("auto_start_pause_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isRunning) AmberAlert else TacticalLime,
                    contentColor = Color(0xFF061A0E),
                    disabledContainerColor = SlateSurfaceHigh,
                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            ) {
                Icon(
                    imageVector = if (isRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isRunning) "자동 조작 일시정지" else "자동 조작 시작"
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isRunning) "일시 정지" else "자동 조작 시작",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }

            Button(
                onClick = onEmergencyStop,
                modifier = Modifier
                    .weight(0.9f)
                    .height(52.dp)
                    .testTag("emergency_stop_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ThreatCoral,
                    contentColor = Color.White
                )
            ) {
                Icon(
                    imageVector = Icons.Default.Stop,
                    contentDescription = "긴급 중지"
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "긴급 중지",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun VisionRadarCanvas(
    frame: VisionFrameResult?,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF060A10),
        border = BorderStroke(1.dp, OutlineTactical)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // Tactical grid lines
                val stepX = w / 6f
                val stepY = h / 6f
                for (i in 1..5) {
                    drawLine(
                        color = Color(0xFF172234),
                        start = Offset(stepX * i, 0f),
                        end = Offset(stepX * i, h),
                        strokeWidth = 1f
                    )
                    drawLine(
                        color = Color(0xFF172234),
                        start = Offset(0f, stepY * i),
                        end = Offset(w, stepY * i),
                        strokeWidth = 1f
                    )
                }

                if (frame == null) return@Canvas

                // Loot
                frame.loot.forEach { loot ->
                    drawCircle(
                        color = TacticalLime,
                        radius = (loot.radius * w).coerceIn(4f, 10f),
                        center = Offset(loot.center.x * w, loot.center.y * h)
                    )
                }

                // Enemies
                frame.enemies.forEach { enemy ->
                    val cx = enemy.center.x * w
                    val cy = enemy.center.y * h
                    val r = (enemy.radius * w).coerceIn(8f, 24f)
                    drawCircle(
                        color = AmberAlert.copy(alpha = 0.28f),
                        radius = r,
                        center = Offset(cx, cy)
                    )
                    drawCircle(
                        color = AmberAlert,
                        radius = r,
                        center = Offset(cx, cy),
                        style = Stroke(width = 2f)
                    )
                }

                // Projectiles + predicted trajectory rays
                frame.projectiles.forEach { proj ->
                    val px = proj.position.x * w
                    val py = proj.position.y * h
                    val future = proj.predictedPositionAt(0.8f)
                    drawLine(
                        color = ThreatCoral.copy(alpha = 0.55f),
                        start = Offset(px, py),
                        end = Offset(future.x * w, future.y * h),
                        strokeWidth = 2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                    )
                    drawCircle(
                        color = ThreatCoral,
                        radius = (proj.radius * w).coerceIn(4f, 11f),
                        center = Offset(px, py)
                    )
                }

                // Collision impact alerts
                frame.decision.predictedCollisions.forEach { col ->
                    drawCircle(
                        color = ThreatCoral,
                        radius = 11f,
                        center = Offset(col.impactPoint.x * w, col.impactPoint.y * h),
                        style = Stroke(width = 2.5f)
                    )
                }

                // Player + Escape Direction Vector
                val pPos = frame.playerPos ?: return@Canvas
                val playerPx = Offset(pPos.x * w, pPos.y * h)
                drawCircle(
                    color = CyberCyan.copy(alpha = 0.25f),
                    radius = 22f,
                    center = playerPx
                )
                drawCircle(
                    color = CyberCyan,
                    radius = 10f,
                    center = playerPx
                )

                val moveDir = frame.decision.moveDirection
                if (moveDir.length() > 0.05f) {
                    val arrowEnd = Offset(
                        (playerPx.x + moveDir.x * 58f).coerceIn(10f, w - 10f),
                        (playerPx.y + moveDir.y * 58f).coerceIn(10f, h - 10f)
                    )
                    drawLine(
                        color = TacticalLime,
                        start = playerPx,
                        end = arrowEnd,
                        strokeWidth = 5f,
                        cap = StrokeCap.Round
                    )
                    drawCircle(
                        color = TacticalLime,
                        radius = 5f,
                        center = arrowEnd
                    )
                }
            }

            if (frame == null) {
                Text(
                    text = "실시간 화면 캡처 대기 중\n권한 허용 후 다른 슈팅 게임을 실행하면\n객체·탄막·회피 경로가 실시간 표시됩니다.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(16.dp)
                )
            } else {
                Surface(
                    color = Color(0xCC0B111C),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = "${frame.decision.reason} · 위협 ${frame.decision.predictedCollisions.size} · ${frame.analysisTimeMs}ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (frame.decision.panicDodgeActive) ThreatCoral else CyberCyan,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun LearningCurveChart(
    episodes: List<TrainingEpisodeEntity>,
    modifier: Modifier = Modifier
) {
    val chronological = episodes.sortedBy { it.timestampMs }.takeLast(30)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = SlateSurface,
        border = BorderStroke(1.dp, OutlineTactical)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "자가 학습 생존 시간 & 회피율 추이",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${chronological.size} 에피소드",
                    style = MaterialTheme.typography.labelMedium,
                    color = CyberCyan
                )
            }
            Spacer(Modifier.height(10.dp))
            if (chronological.size < 2) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "가상 전투 시뮬레이션이나 고속 자가 학습을 2회 이상 실행하면\nAI 전략 개선 곡선이 그려집니다.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                ) {
                    val w = size.width
                    val h = size.height
                    val maxSurv = max(15f, chronological.maxOf { it.survivalSec })
                    val stepX = w / (chronological.size - 1).coerceAtLeast(1)

                    // Grid lines
                    for (g in 1..3) {
                        val y = h * (g / 4f)
                        drawLine(
                            color = Color(0xFF1F2A3C),
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = 1f
                        )
                    }

                    val survPath = Path()
                    val fillPath = Path()
                    val dodgePath = Path()

                    chronological.forEachIndexed { idx, ep ->
                        val x = idx * stepX
                        val ySurv = h - ((ep.survivalSec / maxSurv).coerceIn(0f, 1f) * (h - 14f)) - 7f
                        val dodgeRatio = if (ep.projectilesDodged + ep.hitsTaken > 0) {
                            ep.projectilesDodged.toFloat() / (ep.projectilesDodged + ep.hitsTaken).toFloat()
                        } else 0.5f
                        val yDodge = h - (dodgeRatio.coerceIn(0f, 1f) * (h - 14f)) - 7f

                        if (idx == 0) {
                            survPath.moveTo(x, ySurv)
                            fillPath.moveTo(x, h)
                            fillPath.lineTo(x, ySurv)
                            dodgePath.moveTo(x, yDodge)
                        } else {
                            survPath.lineTo(x, ySurv)
                            fillPath.lineTo(x, ySurv)
                            dodgePath.lineTo(x, yDodge)
                        }
                        if (idx == chronological.lastIndex) {
                            fillPath.lineTo(x, h)
                            fillPath.close()
                        }
                    }

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(CyberCyan.copy(alpha = 0.28f), Color.Transparent)
                        )
                    )
                    drawPath(
                        path = survPath,
                        color = CyberCyan,
                        style = Stroke(width = 4f, cap = StrokeCap.Round)
                    )
                    drawPath(
                        path = dodgePath,
                        color = TacticalLime,
                        style = Stroke(
                            width = 2.5f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))
                        )
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    LegendDot(color = CyberCyan, label = "생존 시간(초)")
                    LegendDot(color = TacticalLime, label = "탄막 회피율")
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
