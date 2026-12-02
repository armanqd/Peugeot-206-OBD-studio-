package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.example.core.model.AdapterType
import com.example.core.model.AlertEvent
import com.example.core.model.AlertRule
import com.example.core.model.ManufacturerProfileRegistry
import com.example.core.model.TransportEndpoint
import com.example.core.model.VehicleProfile
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "vehicle_profiles")
data class VehicleProfileEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val make: String,
    val model: String,
    val modelYear: Int?,
    val engineCode: String,
    val engineConfirmed: Boolean,
    val transmissionCode: String,
    val transmissionConfirmed: Boolean,
    val ecuFamily: String,
    val ecuConfirmed: Boolean,
    val vin: String,
    val vinConfirmed: Boolean,
    val preferredProtocolCode: String,
    val manufacturerProfileId: String,
    val notes: String,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    fun toDomain() = VehicleProfile(
        id = id,
        displayName = displayName,
        make = make,
        model = model,
        modelYear = modelYear,
        engineCode = engineCode,
        engineConfirmed = engineConfirmed,
        transmissionCode = transmissionCode,
        transmissionConfirmed = transmissionConfirmed,
        ecuFamily = ecuFamily,
        ecuConfirmed = ecuConfirmed,
        vin = vin,
        vinConfirmed = vinConfirmed,
        preferredProtocolCode = preferredProtocolCode,
        manufacturerProfileId = manufacturerProfileId,
        notes = notes
    )

    companion object {
        fun fromDomain(v: VehicleProfile) = VehicleProfileEntity(
            id = v.id,
            displayName = v.displayName,
            make = v.make,
            model = v.model,
            modelYear = v.modelYear,
            engineCode = v.engineCode,
            engineConfirmed = v.engineConfirmed,
            transmissionCode = v.transmissionCode,
            transmissionConfirmed = v.transmissionConfirmed,
            ecuFamily = v.ecuFamily,
            ecuConfirmed = v.ecuConfirmed,
            vin = v.vin,
            vinConfirmed = v.vinConfirmed,
            preferredProtocolCode = v.preferredProtocolCode,
            manufacturerProfileId = v.manufacturerProfileId,
            notes = v.notes
        )
    }
}

@Entity(tableName = "saved_adapters")
data class SavedAdapterEntity(
    @PrimaryKey val id: String,
    val name: String,
    val customAlias: String?,
    val address: String,
    val adapterTypeName: String,
    val hostIp: String,
    val port: Int,
    val usbVendorId: Int?,
    val usbProductId: Int?,
    val lastConnectedMs: Long
) {
    fun toDomain() = TransportEndpoint(
        id = id,
        name = name,
        address = address,
        adapterType = AdapterType.entries.firstOrNull { it.name == adapterTypeName } ?: AdapterType.BLUETOOTH_CLASSIC,
        hostIp = hostIp,
        port = port,
        usbVendorId = usbVendorId,
        usbProductId = usbProductId,
        customAlias = customAlias
    )

    companion object {
        fun fromDomain(e: TransportEndpoint) = SavedAdapterEntity(
            id = e.id,
            name = e.name,
            customAlias = e.customAlias,
            address = e.address,
            adapterTypeName = e.adapterType.name,
            hostIp = e.hostIp,
            port = e.port,
            usbVendorId = e.usbVendorId,
            usbProductId = e.usbProductId,
            lastConnectedMs = System.currentTimeMillis()
        )
    }
}

@Entity(tableName = "diagnostic_sessions")
data class DiagnosticSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val startedAtMs: Long,
    val endedAtMs: Long?,
    val vehicleId: String,
    val vehicleSummary: String,
    val adapterName: String,
    val adapterType: String,
    val protocolUsed: String,
    val isDemoSession: Boolean,
    val selectedPidsCsv: String,
    val dtcSummary: String,
    val sampleCount: Int = 0,
    val averageIntervalMs: Long = 0L,
    val interruptionsCount: Int = 0,
    val notes: String = ""
)

@Entity(
    tableName = "session_samples",
    foreignKeys = [
        ForeignKey(
            entity = DiagnosticSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId"), Index("pidHex")]
)
data class SessionSampleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: Long,
    val timestampMs: Long,
    val pidHex: String,
    val pidName: String,
    val rawHex: String,
    val rawMetricValue: Double?,
    val unitMetric: String,
    val qualityState: String,
    val provenance: String,
    val sourceEcu: String
)

@Entity(tableName = "dtc_notes")
data class DtcNoteEntity(
    @PrimaryKey val code: String,
    val note: String,
    val updatedAtMs: Long
)

@Entity(tableName = "alert_rules")
data class AlertRuleEntity(
    @PrimaryKey val pidHex: String,
    val pidName: String,
    val enabled: Boolean,
    val thresholdMetric: Double,
    val isUpperBound: Boolean,
    val unitMetric: String
) {
    fun toDomain() = AlertRule(
        pidHex = pidHex,
        pidName = pidName,
        enabled = enabled,
        thresholdMetric = thresholdMetric,
        isUpperBound = isUpperBound,
        unitMetric = unitMetric
    )
}

@Entity(tableName = "alert_events")
data class AlertEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestampMs: Long,
    val pidHex: String,
    val pidName: String,
    val readingMetric: Double,
    val thresholdMetric: Double,
    val unitLabel: String,
    val acknowledged: Boolean
) {
    fun toDomain() = AlertEvent(
        id = id,
        timestampMs = timestampMs,
        pidHex = pidHex,
        pidName = pidName,
        readingMetric = readingMetric,
        thresholdMetric = thresholdMetric,
        unitLabel = unitLabel,
        acknowledged = acknowledged
    )
}

@Dao
interface VehicleProfileDao {
    @Query("SELECT * FROM vehicle_profiles ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<VehicleProfileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: VehicleProfileEntity)

    @Query("DELETE FROM vehicle_profiles WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface SavedAdapterDao {
    @Query("SELECT * FROM saved_adapters ORDER BY lastConnectedMs DESC")
    fun observeAll(): Flow<List<SavedAdapterEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(adapter: SavedAdapterEntity)

    @Query("DELETE FROM saved_adapters WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface SessionDao {
    @Query("SELECT * FROM diagnostic_sessions ORDER BY startedAtMs DESC")
    fun observeAllSessions(): Flow<List<DiagnosticSessionEntity>>

    @Query("SELECT * FROM diagnostic_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSessionById(sessionId: Long): DiagnosticSessionEntity?

    @Insert
    suspend fun insertSession(session: DiagnosticSessionEntity): Long

    @Query(
        "UPDATE diagnostic_sessions SET endedAtMs = :endedAtMs, sampleCount = :sampleCount, " +
            "averageIntervalMs = :avgIntervalMs, interruptionsCount = :interruptions, dtcSummary = :dtcSummary " +
            "WHERE id = :sessionId"
    )
    suspend fun updateSessionStats(
        sessionId: Long,
        endedAtMs: Long?,
        sampleCount: Int,
        avgIntervalMs: Long,
        interruptions: Int,
        dtcSummary: String
    )

    @Insert
    suspend fun insertSample(sample: SessionSampleEntity)

    @Query("SELECT * FROM session_samples WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    suspend fun getSamplesForSession(sessionId: Long): List<SessionSampleEntity>

    @Query("SELECT * FROM session_samples WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    fun observeSamplesForSession(sessionId: Long): Flow<List<SessionSampleEntity>>

    @Query("DELETE FROM diagnostic_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: Long)

    @Query("DELETE FROM diagnostic_sessions WHERE startedAtMs < :cutoffMs")
    suspend fun deleteSessionsOlderThan(cutoffMs: Long)
}

@Dao
interface DtcNoteDao {
    @Query("SELECT * FROM dtc_notes")
    fun observeAll(): Flow<List<DtcNoteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(note: DtcNoteEntity)
}

@Dao
interface AlertDao {
    @Query("SELECT * FROM alert_rules ORDER BY pidHex ASC")
    fun observeRules(): Flow<List<AlertRuleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRule(rule: AlertRuleEntity)

    @Query("SELECT * FROM alert_events ORDER BY timestampMs DESC LIMIT 100")
    fun observeEvents(): Flow<List<AlertEventEntity>>

    @Insert
    suspend fun insertEvent(event: AlertEventEntity)

    @Query("UPDATE alert_events SET acknowledged = 1 WHERE id = :id")
    suspend fun acknowledgeEvent(id: Long)

    @Query("DELETE FROM alert_events")
    suspend fun clearEvents()
}

object DefaultVehicleFactory {
    fun createInitialPeugeot206(): VehicleProfile = VehicleProfile(
        id = "peugeot_206_default",
        displayName = "Peugeot 206 (Primary)",
        make = "Peugeot",
        model = "206",
        modelYear = null,
        engineCode = "TU5JP4",
        engineConfirmed = false,
        transmissionCode = "AL4",
        transmissionConfirmed = false,
        ecuFamily = "Bosch ME7.4.5",
        ecuConfirmed = false,
        vin = "",
        vinConfirmed = false,
        preferredProtocolCode = "0",
        manufacturerProfileId = ManufacturerProfileRegistry.GENERIC_ONLY_ID,
        notes = "Confirm engine, transmission, and ECU family before selecting a Peugeot-specific profile."
    )
}
