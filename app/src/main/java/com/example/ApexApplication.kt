package com.example

import android.app.Application
import com.example.data.local.ApexDatabase
import com.example.data.repository.ApexRepository
import com.example.engine.learning.TacticalRLAgent
import com.example.engine.prediction.ProjectileTrackerAndPredictor
import com.example.engine.simulation.BattleSimulationEngine
import com.example.engine.vision.ScreenVisionAnalyzer
import com.example.service.LiveAutomationCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ApexApplication : Application() {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: ApexDatabase by lazy { ApexDatabase.getInstance(this) }
    val repository: ApexRepository by lazy { ApexRepository(database.apexDao()) }
    val visionAnalyzer: ScreenVisionAnalyzer by lazy { ScreenVisionAnalyzer() }
    val predictor: ProjectileTrackerAndPredictor by lazy { ProjectileTrackerAndPredictor() }
    val rlAgent: TacticalRLAgent by lazy { TacticalRLAgent(repository) }
    val simulationEngine: BattleSimulationEngine by lazy {
        BattleSimulationEngine(predictor, rlAgent)
    }
    val liveCoordinator: LiveAutomationCoordinator by lazy {
        LiveAutomationCoordinator(
            repository = repository,
            visionAnalyzer = visionAnalyzer,
            predictor = predictor,
            rlAgent = rlAgent,
            scope = applicationScope,
            context = this
        )
    }

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            repository.ensureSeeded()
        }
    }
}
