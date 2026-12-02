package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.core.model.AlertEvent
import com.example.core.model.AlertRule
import com.example.core.model.TransportEndpoint
import com.example.core.model.VehicleProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

@Database(
    entities = [
        VehicleProfileEntity::class,
        SavedAdapterEntity::class,
        DiagnosticSessionEntity::class,
        SessionSampleEntity::class,
        DtcNoteEntity::class,
        AlertRuleEntity::class,
        AlertEventEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun vehicleProfileDao(): VehicleProfileDao
    abstract fun savedAdapterDao(): SavedAdapterDao
    abstract fun sessionDao(): SessionDao
    abstract fun dtcNoteDao(): DtcNoteDao
    abstract fun alertDao(): AlertDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "peugeot206_obd_studio.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

class DiagnosticsRepository(private val db: AppDatabase) {

    val vehicleProfiles: Flow<List<VehicleProfile>> =
        db.vehicleProfileDao().observeAll().map { list -> list.map { it.toDomain() } }

    val savedAdapters: Flow<List<TransportEndpoint>> =
        db.savedAdapterDao().observeAll().map { list -> list.map { it.toDomain() } }

    val sessions: Flow<List<DiagnosticSessionEntity>> =
        db.sessionDao().observeAllSessions()

    val dtcNotes: Flow<Map<String, String>> =
        db.dtcNoteDao().observeAll().map { list -> list.associate { it.code to it.note } }

    val alertRules: Flow<List<AlertRule>> =
        db.alertDao().observeRules().map { list -> list.map { it.toDomain() } }

    val alertEvents: Flow<List<AlertEvent>> =
        db.alertDao().observeEvents().map { list -> list.map { it.toDomain() } }

    suspend fun ensureDefaultsSeeded() {
        val currentVehicles = db.vehicleProfileDao().observeAll().first()
        if (currentVehicles.isEmpty()) {
            db.vehicleProfileDao().upsert(
                VehicleProfileEntity.fromDomain(DefaultVehicleFactory.createInitialPeugeot206())
            )
        }
        val currentRules = db.alertDao().observeRules().first()
        if (currentRules.isEmpty()) {
            // User must explicitly enable each alert; defaults start disabled!
            db.alertDao().upsertRule(
                AlertRuleEntity("05", "Engine Coolant Temperature", enabled = false, thresholdMetric = 105.0, isUpperBound = true, unitMetric = "°C")
            )
            db.alertDao().upsertRule(
                AlertRuleEntity("0C", "Engine RPM", enabled = false, thresholdMetric = 6000.0, isUpperBound = true, unitMetric = "rpm")
            )
            db.alertDao().upsertRule(
                AlertRuleEntity("42", "Control Module Voltage", enabled = false, thresholdMetric = 11.8, isUpperBound = false, unitMetric = "V")
            )
        }
    }

    suspend fun saveVehicleProfile(profile: VehicleProfile) {
        db.vehicleProfileDao().upsert(VehicleProfileEntity.fromDomain(profile))
    }

    suspend fun deleteVehicleProfile(id: String) {
        db.vehicleProfileDao().deleteById(id)
    }

    suspend fun saveAdapter(endpoint: TransportEndpoint) {
        db.savedAdapterDao().upsert(SavedAdapterEntity.fromDomain(endpoint))
    }

    suspend fun deleteAdapter(id: String) {
        db.savedAdapterDao().deleteById(id)
    }

    suspend fun startSession(session: DiagnosticSessionEntity): Long =
        db.sessionDao().insertSession(session)

    suspend fun finishOrUpdateSession(
        sessionId: Long,
        endedAtMs: Long?,
        sampleCount: Int,
        avgIntervalMs: Long,
        interruptions: Int,
        dtcSummary: String
    ) {
        db.sessionDao().updateSessionStats(
            sessionId = sessionId,
            endedAtMs = endedAtMs,
            sampleCount = sampleCount,
            avgIntervalMs = avgIntervalMs,
            interruptions = interruptions,
            dtcSummary = dtcSummary
        )
    }

    suspend fun recordSample(sample: SessionSampleEntity) {
        db.sessionDao().insertSample(sample)
    }

    suspend fun getSessionById(sessionId: Long): DiagnosticSessionEntity? =
        db.sessionDao().getSessionById(sessionId)

    suspend fun getSamplesForSession(sessionId: Long): List<SessionSampleEntity> =
        db.sessionDao().getSamplesForSession(sessionId)

    fun observeSamplesForSession(sessionId: Long): Flow<List<SessionSampleEntity>> =
        db.sessionDao().observeSamplesForSession(sessionId)

    suspend fun deleteSession(sessionId: Long) {
        db.sessionDao().deleteSession(sessionId)
    }

    suspend fun applyRetentionPolicy(retentionDays: Int) {
        if (retentionDays <= 0) return
        val cutoff = System.currentTimeMillis() - retentionDays * 86_400_000L
        db.sessionDao().deleteSessionsOlderThan(cutoff)
    }

    suspend fun saveDtcNote(code: String, note: String) {
        db.dtcNoteDao().upsert(DtcNoteEntity(code.uppercase(), note, System.currentTimeMillis()))
    }

    suspend fun saveAlertRule(rule: AlertRule) {
        db.alertDao().upsertRule(
            AlertRuleEntity(
                pidHex = rule.pidHex,
                pidName = rule.pidName,
                enabled = rule.enabled,
                thresholdMetric = rule.thresholdMetric,
                isUpperBound = rule.isUpperBound,
                unitMetric = rule.unitMetric
            )
        )
    }

    suspend fun logAlertEvent(event: AlertEvent) {
        db.alertDao().insertEvent(
            AlertEventEntity(
                timestampMs = event.timestampMs,
                pidHex = event.pidHex,
                pidName = event.pidName,
                readingMetric = event.readingMetric,
                thresholdMetric = event.thresholdMetric,
                unitLabel = event.unitLabel,
                acknowledged = event.acknowledged
            )
        )
    }

    suspend fun acknowledgeAlert(id: Long) {
        db.alertDao().acknowledgeEvent(id)
    }

    suspend fun clearAlertHistory() {
        db.alertDao().clearEvents()
    }
}
