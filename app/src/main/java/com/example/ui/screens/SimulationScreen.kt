package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.AgentBrainEntity
import com.example.data.model.EnemyArchetype
import com.example.data.model.SimLevelUpOffer
import com.example.data.model.SimSnapshot
import com.example.data.model.Vec2
import com.example.ui.TurboTrainingUiState
import com.example.ui.theme.AmberAlert
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.OutlineTactical
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceHigh
import com.example.ui.theme.TacticalLime
import com.example.ui.theme.ThreatCoral
import kotlin.math.min

@Composable
fun SimulationScreen(
    snapshot: SimSnapshot,
    brain: AgentBrainEntity,
    turboState: TurboTrainingUiState,
    onStartOrPause: () -> Unit,
    onReset: () -> Unit,
    onToggleAutopilot: (Boolean) -> Unit,
    onSelectSpeed: (Int) -> Unit,
    onManualDrag: (Vec2) -> Unit,
    onChooseLevelUpOffer: (SimLevelUpOffer) -> Unit,
    onRunTurboTraining: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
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
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "가상 전투 시뮬레이션",
                            style = MaterialTheme.typography.headlineMedium
                        )
                        Text(
                            text = "세대 Gen.${brain.generation} · 총 ${brain.totalEpisodes}회 자가 학습 완료",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CyberCyan
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SlateSurfaceHigh
                    ) {
                        Text(
                            text = "Wave ${snapshot.wave} · Lv.${snapshot.playerLevel}",
                            style = MaterialTheme.typography.labelLarge,
                            color = AmberAlert,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                // Interactive Bullet-Hell Arena Canvas
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF060A11),
                    border = BorderStroke(
                        width = 1.5.dp,
                        color = if (snapshot.tacticalDecision?.panicDodgeActive == true) ThreatCoral else OutlineTactical
                    )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp)
                            .pointerInput(snapshot.aiAutopilot) {
                                detectDragGestures(
                                    onDragEnd = { onManualDrag(Vec2(0f, 0f)) },
                                    onDragCancel = { onManualDrag(Vec2(0f, 0f)) }
                                ) { change, dragAmount ->
                                    if (!snapshot.aiAutopilot) {
                                        change.consume()
                                        onManualDrag(Vec2(dragAmount.x, dragAmount.y).normalized())
                                    }
                                }
                            }
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height

                            // Subtle tactical grid
                            for (i in 1..7) {
                                drawLine(
                                    color = Color(0xFF121B2B),
                                    start = Offset(w * (i / 8f), 0f),
                                    end = Offset(w * (i / 8f), h),
                                    strokeWidth = 1f
                                )
                                drawLine(
                                    color = Color(0xFF121B2B),
                                    start = Offset(0f, h * (i / 8f)),
                                    end = Offset(w, h * (i / 8f)),
                                    strokeWidth = 1f
                                )
                            }

                            // XP Gems
                            snapshot.xpGems.forEach { gem ->
                                drawCircle(
                                    color = TacticalLime,
                                    radius = 6f,
                                    center = Offset(gem.pos.x * w, gem.pos.y * h)
                                )
                            }

                            // Predicted enemy projectile trajectories
                            snapshot.trackedProjectiles.forEach { proj ->
                                val start = Offset(proj.position.x * w, proj.position.y * h)
                                val endPos = proj.predictedPositionAt(0.75f)
                                drawLine(
                                    color = ThreatCoral.copy(alpha = 0.35f),
                                    start = start,
                                    end = Offset(endPos.x * w, endPos.y * h),
                                    strokeWidth = 1.6f,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 5f))
                                )
                            }

                            // Highlight high-danger collision prediction points
                            snapshot.tacticalDecision?.predictedCollisions?.forEach { col ->
                                drawCircle(
                                    color = ThreatCoral.copy(alpha = 0.85f),
                                    radius = 12f,
                                    center = Offset(col.impactPoint.x * w, col.impactPoint.y * h),
                                    style = Stroke(width = 2f)
                                )
                            }

                            // Player bullets
                            snapshot.playerBullets.forEach { b ->
                                drawCircle(
                                    color = Color(b.colorHex),
                                    radius = 5.5f,
                                    center = Offset(b.pos.x * w, b.pos.y * h)
                                )
                            }

                            // Enemy bullets
                            snapshot.enemyBullets.forEach { b ->
                                drawCircle(
                                    color = Color(b.colorHex),
                                    radius = 6.5f,
                                    center = Offset(b.pos.x * w, b.pos.y * h)
                                )
                            }

                            // Enemies + HP bars
                            snapshot.enemies.forEach { enemy ->
                                val ex = enemy.pos.x * w
                                val ey = enemy.pos.y * h
                                val r = (enemy.radius * min(w, h)).coerceIn(10f, 26f)
                                val enemyColor = when (enemy.type) {
                                    EnemyArchetype.ELITE -> Color(0xFFD946EF)
                                    EnemyArchetype.SPRAYER -> AmberAlert
                                    EnemyArchetype.SNIPER -> ThreatCoral
                                    EnemyArchetype.CHASER -> Color(0xFFFB923C)
                                }
                                drawCircle(
                                    color = enemyColor.copy(alpha = 0.28f),
                                    radius = r + 3f,
                                    center = Offset(ex, ey)
                                )
                                drawCircle(
                                    color = enemyColor,
                                    radius = r,
                                    center = Offset(ex, ey),
                                    style = Stroke(width = 2.5f)
                                )
                                val hpRatio = (enemy.hp / enemy.maxHp).coerceIn(0f, 1f)
                                drawLine(
                                    color = Color(0xFF334155),
                                    start = Offset(ex - r, ey - r - 6f),
                                    end = Offset(ex + r, ey - r - 6f),
                                    strokeWidth = 3f
                                )
                                drawLine(
                                    color = TacticalLime,
                                    start = Offset(ex - r, ey - r - 6f),
                                    end = Offset(ex - r + (r * 2f * hpRatio), ey - r - 6f),
                                    strokeWidth = 3f
                                )
                            }

                            // Player Ship + AI Escape Vector
                            val pPx = Offset(snapshot.playerPos.x * w, snapshot.playerPos.y * h)
                            drawCircle(
                                color = CyberCyan.copy(alpha = 0.20f),
                                radius = 24f,
                                center = pPx
                            )
                            drawCircle(
                                color = CyberCyan,
                                radius = 11f,
                                center = pPx
                            )
                            val moveDir = snapshot.tacticalDecision?.moveDirection
                            if (moveDir != null && moveDir.length() > 0.05f) {
                                val arrowEnd = Offset(
                                    (pPx.x + moveDir.x * 52f).coerceIn(8f, w - 8f),
                                    (pPx.y + moveDir.y * 52f).coerceIn(8f, h - 8f)
                                )
                                drawLine(
                                    color = TacticalLime,
                                    start = pPx,
                                    end = arrowEnd,
                                    strokeWidth = 4.5f,
                                    cap = StrokeCap.Round
                                )
                            }
                        }

                        // Top HUD overlay
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Surface(color = Color(0xCC0B111C), shape = RoundedCornerShape(8.dp)) {
                                Text(
                                    text = "HP ${snapshot.playerHp.toInt()}/${snapshot.playerMaxHp.toInt()} · 처치 ${snapshot.kills}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (snapshot.playerHp < 35f) ThreatCoral else TacticalLime,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            Surface(color = Color(0xCC0B111C), shape = RoundedCornerShape(8.dp)) {
                                Text(
                                    text = "${String.format("%.1f", snapshot.elapsedSec)}초 · 회피 ${snapshot.dodgedCount}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CyberCyan,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        // Bottom decision reason pill
                        snapshot.tacticalDecision?.let { dec ->
                            Surface(
                                color = Color(0xCC0B111C),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(10.dp)
                            ) {
                                Text(
                                    text = dec.reason,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (dec.panicDodgeActive) ThreatCoral else CyberCyan,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        // Level-up modal inside arena when manual mode pauses
                        if (snapshot.isPausedForLevelUp && snapshot.levelUpOffers.isNotEmpty()) {
                            Surface(
                                color = Color(0xEB0B111D),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "LEVEL UP! AI 추천 최적 무기 선택",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = AmberAlert,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    snapshot.levelUpOffers.forEachIndexed { idx, offer ->
                                        Surface(
                                            onClick = { onChooseLevelUpOffer(offer) },
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (idx == 0) CyberCyan.copy(alpha = 0.18f) else SlateSurfaceHigh,
                                            border = BorderStroke(1.dp, if (idx == 0) CyberCyan else OutlineTactical),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 4.dp)
                                                .testTag("sim_levelup_card_$idx")
                                        ) {
                                            Column(modifier = Modifier.padding(10.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(
                                                        text = "${offer.name} Lv.${offer.nextLevel}",
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    Text(
                                                        text = "Q=${String.format("%.2f", offer.predictedQScore)}",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = TacticalLime
                                                    )
                                                }
                                                offer.synergyComboName?.let { combo ->
                                                    Text(
                                                        text = "시너지 발동: $combo",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = AmberAlert
                                                    )
                                                }
                                                Text(
                                                    text = offer.description,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Game Over overlay
                        if (snapshot.isGameOver) {
                            Surface(
                                color = Color(0xE0090D14),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "시뮬레이션 에피소드 종료",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = ThreatCoral
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "생존 ${String.format("%.1f", snapshot.elapsedSec)}초 · Wave ${snapshot.wave} · 점수 ${snapshot.score}",
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    Button(
                                        onClick = onStartOrPause,
                                        modifier = Modifier.testTag("sim_retry_button")
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text("다음 학습 에피소드 시작")
                                    }
                                }
                            }
                        }
                    }
                }

                // XP Progress Bar
                LinearProgressIndicator(
                    progress = { (snapshot.xp / snapshot.xpToNext.coerceAtLeast(1f)).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp),
                    color = TacticalLime,
                    trackColor = SlateSurfaceHigh
                )

                // Sim Controls & Speed Pills
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SlateSurface,
                    border = BorderStroke(1.dp, OutlineTactical)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onStartOrPause,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("sim_play_pause_btn"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (snapshot.isRunning) AmberAlert else CyberCyan,
                                    contentColor = Color(0xFF002026)
                                )
                            ) {
                                Icon(
                                    imageVector = if (snapshot.isRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = null
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (snapshot.isRunning) "일시정지" else "전투 시작")
                            }
                            OutlinedButton(
                                onClick = onReset,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("sim_reset_btn")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = "초기화")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = TacticalLime)
                                Text(
                                    text = if (snapshot.aiAutopilot) "AI 자율 회피·무기선택 ON" else "수동 드래그 테스트",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            Switch(
                                checked = snapshot.aiAutopilot,
                                onCheckedChange = onToggleAutopilot,
                                modifier = Modifier.testTag("sim_ai_switch")
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("배속:", style = MaterialTheme.typography.labelMedium)
                            listOf(1, 2, 4).forEach { sp ->
                                FilterChip(
                                    selected = snapshot.speedMultiplier == sp,
                                    onClick = { onSelectSpeed(sp) },
                                    label = { Text("${sp}x") }
                                )
                            }
                        }
                    }
                }

                // Turbo Self-Play Training Card
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SlateSurface,
                    border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.Bolt, contentDescription = null, tint = CyberCyan)
                            Text(
                                text = "고속 반복 자가 학습 (백그라운드 시뮬레이션)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = "가상 전투를 연속 실행하여 회피 가중치, 카이팅 거리, 무기 시너지 Q-점수를 스스로 개선하고 영구 저장합니다.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (turboState.isRunning) {
                            LinearProgressIndicator(
                                progress = {
                                    if (turboState.totalTargetEpisodes > 0) {
                                        turboState.completedEpisodes.toFloat() / turboState.totalTargetEpisodes
                                    } else 0f
                                },
                                modifier = Modifier.fillMaxWidth(),
                                color = CyberCyan
                            )
                            Text(
                                text = "자가 학습 진행 중: ${turboState.completedEpisodes} / ${turboState.totalTargetEpisodes} 에피소드",
                                style = MaterialTheme.typography.labelMedium,
                                color = CyberCyan
                            )
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onRunTurboTraining(5) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("turbo_train_5_btn"),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CyberCyan.copy(alpha = 0.2f),
                                        contentColor = CyberCyan
                                    )
                                ) {
                                    Text("5회 고속 학습")
                                }
                                Button(
                                    onClick = { onRunTurboTraining(15) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("turbo_train_15_btn")
                                ) {
                                    Text("15회 집중 학습")
                                }
                            }
                        }
                    }
                }

                // Equipped Weapons & Synergies Strip
                if (snapshot.equippedWeapons.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = SlateSurface,
                        border = BorderStroke(1.dp, OutlineTactical)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "장착 무기 & 활성 조합 시너지",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(snapshot.equippedWeapons, key = { it.name }) { w ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = SlateSurfaceHigh
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Text(
                                                text = "${w.name} Lv.${w.level}",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = CyberCyan
                                            )
                                            Text(
                                                text = "공격력 ${w.baseDamage.toInt()} · 탄수 ${w.spreadCount}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                            if (snapshot.activeSynergies.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    snapshot.activeSynergies.forEach { combo ->
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = AmberAlert.copy(alpha = 0.16f),
                                            border = BorderStroke(1.dp, AmberAlert.copy(alpha = 0.5f))
                                        ) {
                                            Text(
                                                text = "조합: $combo",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = AmberAlert,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
