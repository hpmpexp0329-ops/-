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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.AgentBrainEntity
import com.example.data.local.TrainingEpisodeEntity
import com.example.data.local.WeaponStatEntity
import com.example.data.local.WeaponSynergyEntity
import com.example.ui.components.LearningCurveChart
import com.example.ui.theme.AmberAlert
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.OutlineTactical
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceHigh
import com.example.ui.theme.TacticalLime
import com.example.ui.theme.ThreatCoral

@Composable
fun ArmoryAndBrainScreen(
    brain: AgentBrainEntity,
    episodes: List<TrainingEpisodeEntity>,
    weapons: List<WeaponStatEntity>,
    synergies: List<WeaponSynergyEntity>,
    onUpdatePolicy: (Float, Float, Float, Float, Float) -> Unit,
    onAddCustomWeapon: (String, String, Float, Float, Int, Int, String) -> Unit,
    onAddWeaponSynergy: (String, String, String, String, Float) -> Unit,
    onExportJson: () -> Unit,
    onImportJson: () -> Unit,
    onResetBrain: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedSubTab by remember { mutableIntStateOf(0) } // 0: AI 두뇌, 1: 무기/조합 데이터
    var showAddWeaponDialog by remember { mutableStateOf(false) }
    var showAddSynergyDialog by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("학습 데이터 초기화") },
            text = { Text("누적된 AI 정책 가중치와 에피소드 학습 기록을 초기 상태로 되돌립니다.") },
            confirmButton = {
                Button(
                    onClick = {
                        onResetBrain()
                        showResetConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ThreatCoral)
                ) { Text("초기화") }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("취소") }
            }
        )
    }

    if (showAddWeaponDialog) {
        AddWeaponDialog(
            onDismiss = { showAddWeaponDialog = false },
            onAdd = { name, cat, dmg, rate, spread, pierce, tag ->
                onAddCustomWeapon(name, cat, dmg, rate, spread, pierce, tag)
                showAddWeaponDialog = false
            }
        )
    }

    if (showAddSynergyDialog && weapons.size >= 2) {
        AddSynergyDialog(
            weaponNames = weapons.map { it.name },
            onDismiss = { showAddSynergyDialog = false },
            onAdd = { a, b, combo, desc, mult ->
                onAddWeaponSynergy(a, b, combo, desc, mult)
                showAddSynergyDialog = false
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
                Text(
                    text = "자가 학습 두뇌 & 무기 조합 도감",
                    style = MaterialTheme.typography.headlineMedium
                )

                TabRow(
                    selectedTabIndex = selectedSubTab,
                    containerColor = SlateSurface,
                    contentColor = CyberCyan
                ) {
                    Tab(
                        selected = selectedSubTab == 0,
                        onClick = { selectedSubTab = 0 },
                        text = { Text("AI 정책·학습 추이") }
                    )
                    Tab(
                        selected = selectedSubTab == 1,
                        onClick = { selectedSubTab = 1 },
                        text = { Text("무기 스탯·시너지 (${weapons.size})") }
                    )
                }
            }
        }

        if (selectedSubTab == 0) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 720.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // KPI Summary
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BrainKpiTile("진화 세대", "Gen ${brain.generation}", CyberCyan, Modifier.weight(1f))
                        BrainKpiTile("누적 학습", "${brain.totalEpisodes}판", TacticalLime, Modifier.weight(1f))
                        BrainKpiTile("최고 생존", "${String.format("%.1f", brain.bestSurvivalSec)}s", AmberAlert, Modifier.weight(1f))
                        BrainKpiTile("평균 회피율", "${(brain.avgDodgeRate * 100).toInt()}%", CyberCyan, Modifier.weight(1f))
                    }

                    LearningCurveChart(episodes = episodes)

                    // Policy Weights
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = SlateSurface,
                        border = BorderStroke(1.dp, OutlineTactical)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "강화학습 전술 가중치 (실시간 Room 영구 저장)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "ε=${String.format("%.2f", brain.epsilon)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AmberAlert
                                )
                            }

                            PolicyWeightSlider(
                                label = "탄막 회피 가중치",
                                value = brain.dodgeWeight,
                                range = 0.8f..2.8f,
                                onChange = { v ->
                                    onUpdatePolicy(v, brain.kiteWeight, brain.aggroWeight, brain.lootWeight, brain.dashPanicTtc)
                                }
                            )
                            PolicyWeightSlider(
                                label = "적군 카이팅 거리 유지",
                                value = brain.kiteWeight,
                                range = 0.4f..2.0f,
                                onChange = { v ->
                                    onUpdatePolicy(brain.dodgeWeight, v, brain.aggroWeight, brain.lootWeight, brain.dashPanicTtc)
                                }
                            )
                            PolicyWeightSlider(
                                label = "사거리 진입/공격성",
                                value = brain.aggroWeight,
                                range = 0.2f..1.5f,
                                onChange = { v ->
                                    onUpdatePolicy(brain.dodgeWeight, brain.kiteWeight, v, brain.lootWeight, brain.dashPanicTtc)
                                }
                            )
                            PolicyWeightSlider(
                                label = "경험치 젬 수거 선호도",
                                value = brain.lootWeight,
                                range = 0.2f..1.5f,
                                onChange = { v ->
                                    onUpdatePolicy(brain.dodgeWeight, brain.kiteWeight, brain.aggroWeight, v, brain.dashPanicTtc)
                                }
                            )
                            PolicyWeightSlider(
                                label = "긴급 회피 임계 TTC (${String.format("%.2f", brain.dashPanicTtc)}초)",
                                value = brain.dashPanicTtc,
                                range = 0.25f..0.70f,
                                onChange = { v ->
                                    onUpdatePolicy(brain.dodgeWeight, brain.kiteWeight, brain.aggroWeight, brain.lootWeight, v)
                                }
                            )
                        }
                    }

                    // Backup Export / Import / Reset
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
                                text = "학습 데이터 백업 및 관리",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = onExportJson,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("export_brain_btn")
                                ) {
                                    Icon(Icons.Default.Upload, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("JSON 내보내기")
                                }
                                OutlinedButton(
                                    onClick = onImportJson,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("import_brain_btn")
                                ) {
                                    Icon(Icons.Default.Download, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("불러오기")
                                }
                            }
                            TextButton(
                                onClick = { showResetConfirm = true },
                                modifier = Modifier.align(Alignment.End)
                            ) {
                                Icon(Icons.Default.DeleteForever, contentDescription = null, tint = ThreatCoral)
                                Spacer(Modifier.width(4.dp))
                                Text("학습 기록 초기화", color = ThreatCoral)
                            }
                        }
                    }
                }
            }
        } else {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 720.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { showAddWeaponDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("add_custom_weapon_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("무기 데이터 추가")
                    }
                    OutlinedButton(
                        onClick = { showAddSynergyDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("add_synergy_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("조합 시너지 추가")
                    }
                }
            }

            items(weapons, key = { it.id }) { weapon ->
                val winRate = if (weapon.pickCount > 0) (weapon.winCount * 100f / weapon.pickCount) else 0f
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 720.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = SlateSurface,
                    border = BorderStroke(1.dp, OutlineTactical)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = weapon.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${weapon.category} · 태그 [${weapon.synergyTag}]",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = CyberCyan.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = "Q=${String.format("%.2f", weapon.learnedQValue)}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = CyberCyan,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        LinearProgressIndicator(
                            progress = { (weapon.learnedQValue / 2.5f).coerceIn(0.05f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp),
                            color = TacticalLime,
                            trackColor = SlateSurfaceHigh
                        )
                        Text(
                            text = "공격력 ${weapon.baseDamage.toInt()} · 연사 ${weapon.fireRate}/s · 탄수 ${weapon.spreadCount} · 관통 ${weapon.pierce} · 선택 ${weapon.pickCount}회 (승률 ${winRate.toInt()}%)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                Text(
                    text = "발견 및 등록된 무기 조합 시너지 (${synergies.size}개)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 720.dp)
                        .padding(top = 6.dp)
                )
            }

            items(synergies, key = { it.id }) { syn ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 720.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = SlateSurface,
                    border = BorderStroke(1.dp, AmberAlert.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = syn.comboName,
                                style = MaterialTheme.typography.titleMedium,
                                color = AmberAlert,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "x${String.format("%.2f", syn.bonusMultiplier)}",
                                style = MaterialTheme.typography.labelLarge,
                                color = TacticalLime
                            )
                        }
                        Text(
                            text = "${syn.weaponAName} + ${syn.weaponBName}",
                            style = MaterialTheme.typography.labelMedium,
                            color = CyberCyan
                        )
                        Text(
                            text = "${syn.bonusDescription} · 발동 ${syn.triggerCount}회",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BrainKpiTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = SlateSurface,
        border = BorderStroke(1.dp, OutlineTactical)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(3.dp))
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
private fun PolicyWeightSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = String.format("%.2f", value),
                style = MaterialTheme.typography.labelMedium,
                color = CyberCyan
            )
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun AddWeaponDialog(
    onDismiss: () -> Unit,
    onAdd: (String, String, Float, Float, Int, Int, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("에너지") }
    var dmg by remember { mutableFloatStateOf(28f) }
    var rate by remember { mutableFloatStateOf(2.0f) }
    var spread by remember { mutableIntStateOf(2) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("무기 데이터 추가") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("무기 이름") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("분류 (예: 관통, 유도, 범위)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("기본 공격력: ${dmg.toInt()}")
                Slider(value = dmg, onValueChange = { dmg = it }, valueRange = 8f..100f)
                Text("연사 속도: ${String.format("%.1f", rate)}/초")
                Slider(value = rate, onValueChange = { rate = it }, valueRange = 0.5f..5.0f)
                Text("동시 발사 탄수: $spread")
                Slider(value = spread.toFloat(), onValueChange = { spread = it.toInt() }, valueRange = 1f..6f)
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = { onAdd(name.trim(), category.trim(), dmg, rate, spread, 1, category.take(5)) }
            ) { Text("저장") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("취소") }
        }
    )
}

@Composable
private fun AddSynergyDialog(
    weaponNames: List<String>,
    onDismiss: () -> Unit,
    onAdd: (String, String, String, String, Float) -> Unit
) {
    var idxA by remember { mutableIntStateOf(0) }
    var idxB by remember { mutableIntStateOf(1.coerceAtMost(weaponNames.lastIndex)) }
    var comboName by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("무기 조합 시너지 등록") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("무기 A: ${weaponNames[idxA]}", modifier = Modifier.weight(1f))
                    TextButton(onClick = { idxA = (idxA + 1) % weaponNames.size }) { Text("변경") }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("무기 B: ${weaponNames[idxB]}", modifier = Modifier.weight(1f))
                    TextButton(onClick = { idxB = (idxB + 1) % weaponNames.size }) { Text("변경") }
                }
                OutlinedTextField(
                    value = comboName,
                    onValueChange = { comboName = it },
                    label = { Text("시너지 조합명") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("효과 설명") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = comboName.isNotBlank() && idxA != idxB,
                onClick = { onAdd(weaponNames[idxA], weaponNames[idxB], comboName.trim(), desc.trim(), 1.25f) }
            ) { Text("저장") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("취소") }
        }
    )
}
