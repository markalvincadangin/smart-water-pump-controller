#include "pump_app.h"

#include "../../state/state.h"
#include "../../safety/safety_pump.h"
#include "../../utils/time_utils.h"
#include "../../config/config.h"
#include "../../config/feature_config.h"
#include "../../cloud/cloud_manager.h"

/**
 * @brief Transitions the system into a safe error-fallback state.
 *
 * Stops the pump, cancels any active countdown, reverts the mode to MANUAL OFF,
 * and synchronizes the fallback state to the cloud.
 */
void PumpApp::enterErrorFallback() {
  setPump(false);
  if (isCountdownActive) {
    isCountdownActive = false;
    countdownEndMs = 0;
  }
  if (pumpMode != "MANUAL" || manualDesired) {
    pumpMode = "MANUAL";
    manualDesired = false;
    CloudManager::setErrorFallbackDesiredState();
  }
}

/**
 * @brief Executes the core pump control state machine.
 *
 * Evaluates safety gates in strict priority order, determines the active run
 * mode, and actuates the pump relay accordingly. Called once per loop iteration.
 */
void PumpApp::executeLogic() {
#if FEATURE_SENSOR_SERVICE
  // Suspend control decisions until the first valid level sample, UNLESS the sensor is bypassed.
  if (waterLevelPct < 0 && !cfgBypassLevelSensor) {
    return;
  }
#endif

  isManualRun = (pumpMode == "MANUAL");

  // Emergency stop latch: highest priority.
  if (emergencyStopLatched) {
    lastFaultCode    = "E_STOP";
    lastFaultMessage = "Emergency stop is latched. Reset stop to resume operation.";
    enterErrorFallback();
    return;
  }

  // Hard safety lockouts: evaluate decisions.
  SafetyStatus status = checkSafetyCutoff();
  
  // Handle warning for MANUAL mode if near threshold
  static bool manualRuntimeWarnLogged = false;
  if (!isRunning || pumpMode != "MANUAL") {
    manualRuntimeWarning = false;
    manualRuntimeWarnLogged = false;
  } else {
    manualRuntimeWarning = status.overflowNearThreshold;
    if (manualRuntimeWarning && !manualRuntimeWarnLogged) {
      manualRuntimeWarnLogged = true;
      LOG(APP_LOG_LEVEL_WARN, "SAFETY", "[WARN] Manual runtime reached 90%% of limit (%d min).", cfgMaxPumpRuntimeMin);
    }
  }

  if (status.decision == SafetyDecision::STOP_DRYRUN || isDryRunError) {
    lastFaultCode    = "DRY_RUN";
    lastFaultMessage = "Dry-run lockout: low flow while pump was running.";
    enterErrorFallback();
    return;
  }
  
  if (status.decision == SafetyDecision::STOP_OVERFLOW || isOverflowError) {
    lastFaultCode    = "MAX_RUNTIME";
    lastFaultMessage = "Maximum runtime protection: configured runtime limit exceeded.";
    enterErrorFallback();
    return;
  }

  // Sensor validity gate: use one freshness snapshot per loop.
  uint32_t nowMsPump = millis();
#if FEATURE_SENSOR_SERVICE
  const bool levelFreshOk = (levelLastUpdateMs > 0) &&
    (elapsedMillis32(nowMsPump, levelLastUpdateMs) <= LEVEL_STALE_TIMEOUT_MS);
  bool allowStartFromSensors = remoteSensorStable && levelFreshOk && !isLevelSensorError && !cfgBypassLevelSensor;
#endif

  // Expose cooldown mode while off-timer is active.
  if (!isRunning && pumpOffStartMs > 0 && elapsedMillis32(nowMsPump, pumpOffStartMs) < MIN_PUMP_OFF_TIME_MS) {
    offTimerActive = true;
    offTimerEndMs = pumpOffStartMs + MIN_PUMP_OFF_TIME_MS;
    uint32_t remainMs = (offTimerEndMs > nowMsPump) ? (uint32_t)(offTimerEndMs - nowMsPump) : 0;
    pumpCooldownRemainingSec = (int)(remainMs / 1000UL);
    runMode = (pumpMode == "MANUAL") ? "MANUAL_COOLDOWN" : (pumpMode == "COUNTDOWN" ? "COUNTDOWN" : "AUTO_COOLDOWN");
  } else {
    offTimerActive = false;
    offTimerEndMs = 0;
    pumpCooldownRemainingSec = 0;

    if (pumpMode == "MANUAL" && isRunning && manualDesired) {
      runMode = "MANUAL_ON";
    } else if (pumpMode == "MANUAL") {
      runMode = "MANUAL_OFF";
    } else if (pumpMode == "COUNTDOWN" && isCountdownActive) {
      runMode = "COUNTDOWN";
    } else if (pumpMode == "COUNTDOWN" && !isCountdownActive) {
      runMode = "COUNTDOWN";
    } else if (pumpMode == "AUTO" && isRunning) {
      runMode = "AUTO";
    } else if (pumpMode == "AUTO" && !isRunning) {
      runMode = "AUTO_STANDBY";
    } else {
      runMode = isRunning ? "AUTO" : "AUTO_STANDBY";
    }
  }

  if (pumpMode == "MANUAL" || pumpMode == "COUNTDOWN") {
    bool isIntentActive = (pumpMode == "MANUAL") ? manualDesired : isCountdownActive;
    
    if (!isIntentActive) {
      setPump(false);
      return;
    }

#if FEATURE_SENSOR_SERVICE
    // Common safety checks for MANUAL and COUNTDOWN when sensor service is enabled
    if (!cfgBypassLevelSensor && !allowStartFromSensors) {
      if (isRunning || pumpMode == "COUNTDOWN") {
        LOG_CLOUD(APP_LOG_LEVEL_ERROR, LogCategory::NETWORK, EventCode::EVT_RS485_TIMEOUT, "No fresh/stable level data. Pump stopped (failsafe).");
        lastFaultCode = (!remoteSensorStable || !levelFreshOk) ? "COMM_LOSS" : "STALE_LEVEL";
        lastFaultMessage = "No fresh/stable level data. Pump stopped (failsafe).";
      }
      enterErrorFallback();
      return;
    }

    if (isLevelSensorError && !cfgBypassLevelSensor) {
      if (isRunning || pumpMode == "COUNTDOWN") {
        LOG(APP_LOG_LEVEL_ERROR, pumpMode.c_str(), "Level sensor error — stopping (fail-safe).");
        lastFaultCode    = "LEVEL_SENSOR";
        lastFaultMessage = "Level sensor offline: pump stopped (fail-safe).";
      }
      enterErrorFallback();
      return;
    }

    if (!cfgBypassLevelSensor && waterLevelPct >= cfgPumpStopLevel) {
      LOG(APP_LOG_LEVEL_INFO, pumpMode.c_str(), "Tank full (%d%%). Stopping pump.", waterLevelPct);
      setPump(false);
      if (pumpMode == "COUNTDOWN") {
        isCountdownActive = false;
        countdownEndMs = 0;
      }
      return;
    }
#endif

    // Minimum off-time check
    if (!isRunning && pumpOffStartMs > 0 && elapsedMillis32(nowMsPump, pumpOffStartMs) < MIN_PUMP_OFF_TIME_MS) {
      return;
    }
    
    setPump(true);
    return;
  }

#if !FEATURE_AUTO_MODE || !FEATURE_SENSOR_SERVICE
  // Defense in depth: AUTO mode is disabled (or sensor service unavailable).
  if (isRunning) {
    setPump(false);
  }
  if (pumpMode != "MANUAL" || manualDesired) {
    pumpMode = "MANUAL";
    manualDesired = false;
    runMode = "MANUAL_OFF";
    CloudManager::setErrorFallbackDesiredState();
  }
  return;
#else
  if (isSleeping) {
    if (isRunning && waterLevelPct >= cfgPumpStopLevel) {
      LOG(APP_LOG_LEVEL_INFO, "AUTO", "Water at %d%%. Stopping pump.", waterLevelPct);
      setPump(false);
    }
    return;
  }

  if (cfgBypassLevelSensor) {
    return;
  }

  // HARD SAFETY: stale or unstable comm => pump OFF and block start.
  if (!allowStartFromSensors) {
    if (isRunning) {
      LOG_CLOUD(APP_LOG_LEVEL_ERROR, LogCategory::NETWORK, EventCode::EVT_RS485_TIMEOUT, "No fresh/stable level data - stopping pump (fail-safe).");
      lastFaultCode = (!remoteSensorStable || !levelFreshOk) ? "COMM_LOSS" : "STALE_LEVEL";
      lastFaultMessage = "No fresh/stable level data: controller stopped pump (failsafe).";
      setPump(false);
    }
    if (pumpMode != "MANUAL" || manualDesired) {
      pumpMode = "MANUAL";
      manualDesired = false;
      CloudManager::setErrorFallbackDesiredState();
    }
    return;
  }

  if (!isRunning && waterLevelPct <= cfgPumpStartLevel) {
    if (pumpOffStartMs > 0 && elapsedMillis32(nowMsPump, pumpOffStartMs) < MIN_PUMP_OFF_TIME_MS) {
      return;
    }
    LOG(APP_LOG_LEVEL_INFO, "AUTO", "Water at %d%%. Starting pump.", waterLevelPct);
    setPump(true);
  } else if (isRunning && waterLevelPct >= cfgPumpStopLevel) {
    LOG(APP_LOG_LEVEL_INFO, "AUTO", "Water at %d%%. Stopping pump.", waterLevelPct);
    setPump(false);
  }
#endif
}
