package com.smartflow.data.dto

import com.google.firebase.database.PropertyName
import com.smartflow.domain.*
import java.time.Instant

data class ShadowDesiredDto(
    @get:PropertyName("mode") @set:PropertyName("mode") var mode: String = OperatingMode.MANUAL.name,
    @get:PropertyName("manual_desired") @set:PropertyName("manual_desired") var manualDesired: Boolean = false,
    @get:PropertyName("countdown_start") @set:PropertyName("countdown_start") var countdownStart: Boolean = false,
    @get:PropertyName("countdown_duration_min") @set:PropertyName("countdown_duration_min") var countdownDurationMin: Int = 0,
    @get:PropertyName("emergency_stop") @set:PropertyName("emergency_stop") var emergencyStop: Boolean = false,
    @get:PropertyName("reset_stop") @set:PropertyName("reset_stop") var resetStop: Boolean = false,
    @get:PropertyName("clear_error") @set:PropertyName("clear_error") var clearError: Boolean = false,
    @get:PropertyName("bypass_level_sensor") @set:PropertyName("bypass_level_sensor") var bypassLevelSensor: Boolean = false,
    @get:PropertyName("bypass_flow_sensor") @set:PropertyName("bypass_flow_sensor") var bypassFlowSensor: Boolean = false,
    @get:PropertyName("reboot_device") @set:PropertyName("reboot_device") var rebootDevice: Boolean = false
) {
    fun toDomain() = ShadowDesired(
        mode = mode,
        manualDesired = manualDesired,
        countdownStart = countdownStart,
        countdownDurationMin = countdownDurationMin,
        emergencyStop = emergencyStop,
        resetStop = resetStop,
        clearError = clearError,
        bypassLevelSensor = bypassLevelSensor,
        bypassFlowSensor = bypassFlowSensor,
        rebootDevice = rebootDevice
    )
}

fun ShadowDesired.toDto() = ShadowDesiredDto(
    mode = mode,
    manualDesired = manualDesired,
    countdownStart = countdownStart,
    countdownDurationMin = countdownDurationMin,
    emergencyStop = emergencyStop,
    resetStop = resetStop,
    clearError = clearError,
    bypassLevelSensor = bypassLevelSensor,
    bypassFlowSensor = bypassFlowSensor,
    rebootDevice = rebootDevice
)

fun ShadowDesired.toUpdateMap(): Map<String, Any> = buildMap {
    put("mode", mode)
    put("manual_desired", manualDesired)
    put("countdown_start", countdownStart)
    if (countdownDurationMin > 0) {
        put("countdown_duration_min", countdownDurationMin)
    }
    put("emergency_stop", emergencyStop)
    put("reset_stop", resetStop)
    put("clear_error", clearError)
    put("bypass_level_sensor", bypassLevelSensor)
    put("bypass_flow_sensor", bypassFlowSensor)
    put("reboot_device", rebootDevice)
}

data class ShadowReportedDto(
    @get:PropertyName("run_mode") @set:PropertyName("run_mode") var runMode: String = "",
    @get:PropertyName("is_running") @set:PropertyName("is_running") var isRunning: Boolean = false,
    @get:PropertyName("countdown_remaining_sec") @set:PropertyName("countdown_remaining_sec") var countdownRemainingSec: Int = 0,
    @get:PropertyName("is_error") @set:PropertyName("is_error") var isError: Boolean = false,
    @get:PropertyName("is_overflow_error") @set:PropertyName("is_overflow_error") var isOverflowError: Boolean = false,
    @get:PropertyName("emergency_stop_latched") @set:PropertyName("emergency_stop_latched") var emergencyStopLatched: Boolean = false,
    @get:PropertyName("last_fault_message") @set:PropertyName("last_fault_message") var lastFaultMessage: String = "",
    @get:PropertyName("last_fault_code") @set:PropertyName("last_fault_code") var lastFaultCode: String = ""
) {
    fun toDomain() = ShadowReported(
        runMode = runMode,
        isRunning = isRunning,
        countdownRemainingSec = countdownRemainingSec,
        isError = isError,
        isOverflowError = isOverflowError,
        emergencyStopLatched = emergencyStopLatched,
        lastFaultMessage = lastFaultMessage,
        lastFaultCode = lastFaultCode
    )
}

data class DeviceShadowDto(
    val desired: ShadowDesiredDto = ShadowDesiredDto(),
    val reported: ShadowReportedDto = ShadowReportedDto()
) {
    fun toDomain() = DeviceShadow(
        desired = desired.toDomain(),
        reported = reported.toDomain()
    )
}

/**
 * Firebase RTDB representation of /devices/{deviceId}/settings.
 *
 * Keep Firebase field names in the DTO and expose contract-aligned names to
 * the Android domain layer.
 */
data class DeviceConfigDto(
    @get:PropertyName("pump_start_level_pct") @set:PropertyName("pump_start_level_pct")
    var pumpStartLevelPct: Int = 30,
    @get:PropertyName("pump_stop_level_pct") @set:PropertyName("pump_stop_level_pct")
    var pumpStopLevelPct: Int = 100,
    @get:PropertyName("dry_run_threshold_lpm") @set:PropertyName("dry_run_threshold_lpm")
    var dryRunThresholdLpm: Float = 1.0f,
    @get:PropertyName("max_pump_runtime_min") @set:PropertyName("max_pump_runtime_min")
    var maxPumpRuntimeMin: Int = 120
) {
    fun toDomain() = DeviceConfig(
        pumpStartLevelPct = pumpStartLevelPct,
        pumpStopLevelPct = pumpStopLevelPct,
        dryRunThresholdLpm = dryRunThresholdLpm,
        maxPumpRuntimeMin = maxPumpRuntimeMin
    )
}

fun DeviceConfig.toDto() = DeviceConfigDto(
    pumpStartLevelPct = pumpStartLevelPct,
    pumpStopLevelPct = pumpStopLevelPct,
    dryRunThresholdLpm = dryRunThresholdLpm,
    maxPumpRuntimeMin = maxPumpRuntimeMin
)

fun DeviceConfig.toUpdateMap(): Map<String, Any> = mapOf(
    "pump_start_level_pct" to pumpStartLevelPct,
    "pump_stop_level_pct" to pumpStopLevelPct,
    "dry_run_threshold_lpm" to dryRunThresholdLpm,
    "max_pump_runtime_min" to maxPumpRuntimeMin
)

data class TelemetryDto(
    @get:PropertyName("water_level_percent") @set:PropertyName("water_level_percent") var waterLevel: Int = 0,
    @get:PropertyName("flow_rate_lpm") @set:PropertyName("flow_rate_lpm") var flowRate: Float = 0f,
    @get:PropertyName("ultrasonic_last_good_cm") @set:PropertyName("ultrasonic_last_good_cm") var distanceCm: Float = 0f
) {
    fun toDomain(): Telemetry {
        val now = Instant.now()
        
        val mappedWaterLevel = if (waterLevel < 0 || waterLevel > 100 || waterLevel == 9999) {
            TelemetryValue.Unavailable
        } else {
            TelemetryValue.Available(waterLevel, now)
        }
        
        val mappedFlowRate = if (flowRate.isNaN() || flowRate < 0f) {
            TelemetryValue.Unavailable
        } else {
            TelemetryValue.Available(flowRate, now)
        }
        
        val mappedDistance = if (distanceCm.isNaN() || distanceCm < 0f || distanceCm > 1000f) {
            TelemetryValue.Unavailable
        } else {
            TelemetryValue.Available(distanceCm, now)
        }
        
        return Telemetry(
            waterLevel = mappedWaterLevel,
            flowRate = mappedFlowRate,
            distanceCm = mappedDistance
        )
    }
}

data class DeviceEventDto(
    // Notice we do NOT use PropertyName for id because Firebase keys are the IDs.
    // The previous implementation mapped timestamp, severity, etc.
    @get:PropertyName("timestamp") @set:PropertyName("timestamp") var timestamp: Long = 0L,
    @get:PropertyName("severity") @set:PropertyName("severity") var severity: String = "",
    @get:PropertyName("category") @set:PropertyName("category") var category: String = "",
    @get:PropertyName("code") @set:PropertyName("code") var code: String = "",
    @get:PropertyName("message") @set:PropertyName("message") var message: String = ""
) {
    fun toDomain(id: String): DeviceEvent {
        // Look up the definition in our central registry
        val definition = com.smartflow.domain.EventRegistry.getEventDefinition(code)

        val finalCategory = definition?.category ?: category
        val finalTitle = definition?.title ?: category
        val finalLogMessage = definition?.logMessage ?: message.replace(Regex("^\\[.*?\\]\\s*"), "")
        val finalNotificationMessage = definition?.notificationMessage ?: finalLogMessage

        return DeviceEvent(
            id = id,
            timestamp = timestamp,
            severity = severity,
            category = finalCategory,
            code = code,
            title = finalTitle,
            logMessage = finalLogMessage,
            notificationMessage = finalNotificationMessage,
            rawMessage = message
        )
    }
}

data class DeviceStatusDto(
    @get:PropertyName("lifecycle") @set:PropertyName("lifecycle") var lifecycle: String = "",
    @get:PropertyName("uptimeSeconds") @set:PropertyName("uptimeSeconds") var uptimeSeconds: Long = 0L
)
