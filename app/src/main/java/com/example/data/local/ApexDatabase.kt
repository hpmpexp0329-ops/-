package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.model.ObjectRole

@Database(
    entities = [
        AgentBrainEntity::class,
        TrainingEpisodeEntity::class,
        WeaponStatEntity::class,
        WeaponSynergyEntity::class,
        CustomObjectProfileEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class ApexDatabase : RoomDatabase() {
    abstract fun apexDao(): ApexDao

    companion object {
        @Volatile
        private var INSTANCE: ApexDatabase? = null

        fun getInstance(context: Context): ApexDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ApexDatabase::class.java,
                    "apexpilot_db"
                ).build().also { INSTANCE = it }
            }
        }

        val defaultWeapons: List<WeaponStatEntity> = listOf(
            WeaponStatEntity(
                name = "플라즈마 캐논",
                category = "에너지 직사",
                baseDamage = 24f,
                fireRate = 2.4f,
                projectileSpeed = 0.85f,
                spreadCount = 1,
                pierce = 1,
                synergyTag = "PLASMA",
                avgDpsObserved = 57.6f,
                learnedQValue = 1.25f
            ),
            WeaponStatEntity(
                name = "크라이오 펄스",
                category = "빙결 제어",
                baseDamage = 15f,
                fireRate = 1.8f,
                projectileSpeed = 0.65f,
                spreadCount = 3,
                pierce = 2,
                synergyTag = "CRYO",
                avgDpsObserved = 48.0f,
                learnedQValue = 1.18f
            ),
            WeaponStatEntity(
                name = "유도 마이크로 미사일",
                category = "유도 폭발",
                baseDamage = 32f,
                fireRate = 1.3f,
                projectileSpeed = 0.72f,
                spreadCount = 2,
                pierce = 0,
                synergyTag = "MISSILE",
                avgDpsObserved = 68.0f,
                learnedQValue = 1.34f
            ),
            WeaponStatEntity(
                name = "초전도 레일건",
                category = "관통 저격",
                baseDamage = 62f,
                fireRate = 0.85f,
                projectileSpeed = 1.35f,
                spreadCount = 1,
                pierce = 5,
                synergyTag = "RAIL",
                avgDpsObserved = 79.0f,
                learnedQValue = 1.42f
            ),
            WeaponStatEntity(
                name = "회전 레이저 블레이드",
                category = "근접 방어",
                baseDamage = 18f,
                fireRate = 3.2f,
                projectileSpeed = 0.55f,
                spreadCount = 4,
                pierce = 3,
                synergyTag = "BLADE",
                avgDpsObserved = 64.0f,
                learnedQValue = 1.22f
            ),
            WeaponStatEntity(
                name = "체인 라이트닝",
                category = "연쇄 전격",
                baseDamage = 22f,
                fireRate = 2.1f,
                projectileSpeed = 1.05f,
                spreadCount = 2,
                pierce = 2,
                synergyTag = "ION",
                avgDpsObserved = 61.5f,
                learnedQValue = 1.28f
            ),
            WeaponStatEntity(
                name = "나노 지원 드론",
                category = "자율 포탑",
                baseDamage = 14f,
                fireRate = 3.8f,
                projectileSpeed = 0.90f,
                spreadCount = 2,
                pierce = 0,
                synergyTag = "DRONE",
                avgDpsObserved = 55.0f,
                learnedQValue = 1.15f
            ),
            WeaponStatEntity(
                name = "블랙홀 보이드 오브",
                category = "중력장",
                baseDamage = 38f,
                fireRate = 0.95f,
                projectileSpeed = 0.42f,
                spreadCount = 1,
                pierce = 6,
                synergyTag = "VOID",
                avgDpsObserved = 72.0f,
                learnedQValue = 1.31f
            )
        )

        val defaultSynergies: List<WeaponSynergyEntity> = listOf(
            WeaponSynergyEntity(
                weaponAName = "플라즈마 캐논",
                weaponBName = "크라이오 펄스",
                comboName = "열충격 과냉각 플라즈마",
                bonusDescription = "공격력 +25% 및 다중 확산 탄환 추가",
                bonusMultiplier = 1.25f
            ),
            WeaponSynergyEntity(
                weaponAName = "초전도 레일건",
                weaponBName = "체인 라이트닝",
                comboName = "이온 과부하 레일 매트릭스",
                bonusDescription = "연사 속도 +22% 및 관통력 +2",
                bonusMultiplier = 1.28f
            ),
            WeaponSynergyEntity(
                weaponAName = "유도 마이크로 미사일",
                weaponBName = "나노 지원 드론",
                comboName = "스마트 스웜 타격대",
                bonusDescription = "미사일 탄수 +1 및 유도 탄속 +20%",
                bonusMultiplier = 1.24f
            ),
            WeaponSynergyEntity(
                weaponAName = "블랙홀 보이드 오브",
                weaponBName = "회전 레이저 블레이드",
                comboName = "중력 궤도 절단기",
                bonusDescription = "근접 방어막 피해량 +30%",
                bonusMultiplier = 1.30f
            ),
            WeaponSynergyEntity(
                weaponAName = "플라즈마 캐논",
                weaponBName = "체인 라이트닝",
                comboName = "아크 플라즈마 폭풍",
                bonusDescription = "공격력 +18% 및 탄속 +15%",
                bonusMultiplier = 1.20f
            ),
            WeaponSynergyEntity(
                weaponAName = "초전도 레일건",
                weaponBName = "블랙홀 보이드 오브",
                comboName = "특이점 고에너지 빔",
                bonusDescription = "관통 피해량 +32%",
                bonusMultiplier = 1.32f
            )
        )

        val defaultObjectProfiles: List<CustomObjectProfileEntity> = listOf(
            CustomObjectProfileEntity(
                name = "플레이어 기체 (시안/블루)",
                roleName = ObjectRole.PLAYER.name,
                hueMin = 175f,
                hueMax = 215f,
                satMin = 0.45f,
                valMin = 0.50f,
                valMax = 1.0f,
                minRadiusPx = 6,
                maxRadiusPx = 38,
                previewColorHex = 0xFF00E5FF,
                enabled = true,
                isPreset = true
            ),
            CustomObjectProfileEntity(
                name = "적군 투사체 (레드/핑크)",
                roleName = ObjectRole.PROJECTILE.name,
                hueMin = 325f,
                hueMax = 22f, // wraps around 360->0
                satMin = 0.55f,
                valMin = 0.60f,
                valMax = 1.0f,
                minRadiusPx = 2,
                maxRadiusPx = 14,
                previewColorHex = 0xFFFF4D6D,
                enabled = true,
                isPreset = true
            ),
            CustomObjectProfileEntity(
                name = "적군 유닛 (오렌지/앰버)",
                roleName = ObjectRole.ENEMY.name,
                hueMin = 23f,
                hueMax = 52f,
                satMin = 0.50f,
                valMin = 0.45f,
                valMax = 1.0f,
                minRadiusPx = 7,
                maxRadiusPx = 45,
                previewColorHex = 0xFFFF9800,
                enabled = true,
                isPreset = true
            ),
            CustomObjectProfileEntity(
                name = "경험치 젬 (라임/그린)",
                roleName = ObjectRole.XP_LOOT.name,
                hueMin = 95f,
                hueMax = 155f,
                satMin = 0.45f,
                valMin = 0.45f,
                valMax = 1.0f,
                minRadiusPx = 2,
                maxRadiusPx = 14,
                previewColorHex = 0xFF4ADE80,
                enabled = true,
                isPreset = true
            )
        )
    }
}
