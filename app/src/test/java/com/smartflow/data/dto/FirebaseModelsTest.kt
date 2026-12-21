package com.smartflow.data.dto

import com.google.firebase.database.PropertyName
import com.smartflow.domain.DeviceConfig
import com.smartflow.domain.OperatingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirebaseModelsTest {

    @Test
    fun deviceConfigMapsToDtoUsingCanonicalValues() {
        val domain = DeviceConfig(
            pumpStartLevelPct = 25,
            pumpStopLevelPct = 90,
            dryRunThresholdLpm = 1.5f,
            maxPumpRuntimeMin = 60
        )

        assertEquals(domain, domain.toDto().toDomain())
    }

    @Test
    fun deviceConfigDtoUsesCanonicalFirebaseFieldNames() {
        assertPropertyName(DeviceConfigDto::class.java, "getPumpStartLevelPct", "pump_start_level_pct")
        assertPropertyName(DeviceConfigDto::class.java, "setPumpStartLevelPct", "pump_start_level_pct", Int::class.java)
        assertPropertyName(DeviceConfigDto::class.java, "getPumpStopLevelPct", "pump_stop_level_pct")
        assertPropertyName(DeviceConfigDto::class.java, "setPumpStopLevelPct", "pump_stop_level_pct", Int::class.java)
        assertPropertyName(DeviceConfigDto::class.java, "getDryRunThresholdLpm", "dry_run_threshold_lpm")
        assertPropertyName(DeviceConfigDto::class.java, "setDryRunThresholdLpm", "dry_run_threshold_lpm", Float::class.java)
        assertPropertyName(DeviceConfigDto::class.java, "getMaxPumpRuntimeMin", "max_pump_runtime_min")
        assertPropertyName(DeviceConfigDto::class.java, "setMaxPumpRuntimeMin", "max_pump_runtime_min", Int::class.java)
    }

    @Test
    fun shadowReportedMapsLastFaultCodeToDomain() {
        val dto = ShadowReportedDto(
            runMode = "MANUAL_OFF",
            isRunning = false,
            isError = true,
            lastFaultMessage = "Maximum pump runtime exceeded.",
            lastFaultCode = "MAX_RUNTIME"
        )

        val domain = dto.toDomain()

        assertEquals("MAX_RUNTIME", domain.lastFaultCode)
        assertEquals(dto.lastFaultMessage, domain.lastFaultMessage)
        assertEquals(dto.runMode, domain.runMode)
    }

    @Test
    fun shadowReportedUsesCanonicalLastFaultCodeFieldName() {
        assertPropertyName(ShadowReportedDto::class.java, "getLastFaultCode", "last_fault_code")
        assertPropertyName(ShadowReportedDto::class.java, "setLastFaultCode", "last_fault_code", String::class.java)
    }

    @Test
    fun shadowDesiredDefaultsAreSafe() {
        val dto = ShadowDesiredDto()
        val domain = dto.toDomain()

        assertEquals(OperatingMode.MANUAL.name, dto.mode)
        assertFalse(dto.bypassLevelSensor)
        assertFalse(dto.bypassFlowSensor)
        assertEquals(OperatingMode.MANUAL.name, domain.mode)
        assertFalse(domain.bypassLevelSensor)
        assertFalse(domain.bypassFlowSensor)
    }

    @Test
    fun shadowDesiredRoundTripsAllContractFields() {
        val domain = com.smartflow.domain.ShadowDesired(
            mode = OperatingMode.COUNTDOWN.name,
            manualDesired = true,
            countdownStart = true,
            countdownDurationMin = 45,
            emergencyStop = false,
            resetStop = false,
            clearError = false,
            bypassLevelSensor = false,
            bypassFlowSensor = true,
            rebootDevice = false
        )

        assertEquals(domain, domain.toDto().toDomain())
    }

    @Test
    fun shadowReportedDtoRoundTripsAllContractFields() {
        val dto = ShadowReportedDto(
            runMode = "COUNTDOWN",
            isRunning = true,
            countdownRemainingSec = 90,
            isError = false,
            isOverflowError = false,
            emergencyStopLatched = false,
            lastFaultMessage = "",
            lastFaultCode = ""
        )

        val domain = dto.toDomain()

        assertEquals(dto.runMode, domain.runMode)
        assertEquals(dto.isRunning, domain.isRunning)
        assertEquals(dto.countdownRemainingSec, domain.countdownRemainingSec)
        assertEquals(dto.isError, domain.isError)
        assertEquals(dto.isOverflowError, domain.isOverflowError)
        assertEquals(dto.emergencyStopLatched, domain.emergencyStopLatched)
        assertEquals(dto.lastFaultMessage, domain.lastFaultMessage)
        assertEquals(dto.lastFaultCode, domain.lastFaultCode)
    }

    @Test
    fun deviceShadowDtoUsesSafeDefaults() {
        val dto = DeviceShadowDto()
        assertEquals(OperatingMode.MANUAL.name, dto.desired.mode)
        assertFalse(dto.desired.bypassLevelSensor)
        assertFalse(dto.desired.bypassFlowSensor)
        assertEquals("", dto.reported.lastFaultCode)
    }

    @Test
    fun shadowDesiredToUpdateMapUsesCanonicalKeys() {
        val desired = com.smartflow.domain.ShadowDesired(
            mode = OperatingMode.COUNTDOWN.name,
            manualDesired = false,
            countdownStart = true,
            countdownDurationMin = 15,
            emergencyStop = false,
            resetStop = false,
            clearError = false,
            bypassLevelSensor = false,
            bypassFlowSensor = false,
            rebootDevice = false
        )

        val updateMap = desired.toUpdateMap()
        assertEquals(OperatingMode.COUNTDOWN.name, updateMap["mode"])
        assertEquals(false, updateMap["manual_desired"])
        assertEquals(true, updateMap["countdown_start"])
        assertEquals(15, updateMap["countdown_duration_min"])
        assertEquals(false, updateMap["bypass_level_sensor"])
        assertEquals(false, updateMap["bypass_flow_sensor"])
        assertEquals(10, updateMap.size)
    }

    @Test
    fun shadowDesiredToUpdateMapOmitsNonPositiveCountdownDuration() {
        val desired = com.smartflow.domain.ShadowDesired(
            mode = OperatingMode.MANUAL.name,
            manualDesired = true,
            countdownDurationMin = 0,
            emergencyStop = true
        )

        val updateMap = desired.toUpdateMap()
        assertFalse(updateMap.containsKey("countdown_duration_min"))
        assertEquals(OperatingMode.MANUAL.name, updateMap["mode"])
        assertEquals(true, updateMap["manual_desired"])
        assertEquals(true, updateMap["emergency_stop"])
        assertEquals(9, updateMap.size)
    }

    @Test
    fun deviceConfigToUpdateMapUsesCanonicalKeys() {
        val config = DeviceConfig(
            pumpStartLevelPct = 25,
            pumpStopLevelPct = 90,
            dryRunThresholdLpm = 1.5f,
            maxPumpRuntimeMin = 60
        )

        val updateMap = config.toUpdateMap()
        assertEquals(25, updateMap["pump_start_level_pct"])
        assertEquals(90, updateMap["pump_stop_level_pct"])
        assertEquals(1.5f, updateMap["dry_run_threshold_lpm"])
        assertEquals(60, updateMap["max_pump_runtime_min"])
        assertEquals(4, updateMap.size)
    }

    private fun assertPropertyName(
        dtoClass: Class<*>,
        methodName: String,
        expected: String,
        vararg parameterTypes: Class<*>
    ) {
        val method = dtoClass.getDeclaredMethod(methodName, *parameterTypes)
        val annotation = method.getAnnotation(PropertyName::class.java)
        assertTrue("Missing @PropertyName on $methodName", annotation != null)
        assertEquals(expected, annotation?.value)
    }
}