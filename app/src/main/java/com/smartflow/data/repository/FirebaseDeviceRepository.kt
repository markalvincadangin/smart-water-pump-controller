package com.smartflow.data.repository

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import com.smartflow.domain.ConnectionState
import com.smartflow.domain.DeviceConfig
import com.smartflow.domain.DeviceShadow
import com.smartflow.domain.Telemetry
import com.smartflow.data.AccountSession
import com.smartflow.data.DurableAccountState
import com.smartflow.data.dto.DeviceEventDto
import com.smartflow.data.dto.DeviceShadowDto
import com.smartflow.data.dto.DeviceConfigDto
import com.smartflow.data.dto.TelemetryDto
import com.smartflow.data.dto.toUpdateMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import com.smartflow.data.dto.DeviceStatusDto

interface DeviceRepository {
    val telemetryFlow: StateFlow<Telemetry>
    val shadowFlow: StateFlow<DeviceShadow>
    val configFlow: StateFlow<DeviceConfig>
    val connectionFlow: StateFlow<ConnectionState>
    val eventsFlow: StateFlow<List<com.smartflow.domain.DeviceEvent>>

    suspend fun initializeAuth()
    fun updateDesiredState(desired: com.smartflow.domain.ShadowDesired)
    fun updateConfig(config: DeviceConfig)
    fun cleanup() {}
}

class FirebaseDeviceRepository(
    private val deviceId: String
) : DeviceRepository {

    private val database = FirebaseDatabase.getInstance()
    private val auth = FirebaseAuth.getInstance()
    private val deviceRef = database.getReference("devices").child(deviceId)
    private val eventsQuery = deviceRef.child("events").orderByKey().limitToLast(20)

    private val repositoryScope = CoroutineScope(Dispatchers.Default)
    private var lastHeartbeatTimeMs: Long = 0L
    private var lastObservedUptimeSeconds: Long? = null
    private var isAppConnectedToFirebase: Boolean = false
    private var lastLifecycle: String = "OFFLINE"

    private var connectedListener: ValueEventListener? = null
    private var telemetryListener: ValueEventListener? = null
    private var shadowListener: ValueEventListener? = null
    private var settingsListener: ValueEventListener? = null
    private var eventsListener: ValueEventListener? = null
    private var statusListener: ValueEventListener? = null
    @Volatile
    private var isObserving = false
    @Volatile
    private var isDisposed = false

    private val _telemetryFlow = MutableStateFlow(Telemetry())
    override val telemetryFlow = _telemetryFlow.asStateFlow()

    private val _shadowFlow = MutableStateFlow(DeviceShadow())
    override val shadowFlow = _shadowFlow.asStateFlow()

    private val _configFlow = MutableStateFlow(DeviceConfig())
    override val configFlow = _configFlow.asStateFlow()

    private val _connectionFlow = MutableStateFlow(ConnectionState.CONNECTING)
    override val connectionFlow = _connectionFlow.asStateFlow()

    private var hasCompletedInitialCheck = false

    private val _eventsFlow = MutableStateFlow<List<com.smartflow.domain.DeviceEvent>>(emptyList())
    override val eventsFlow = _eventsFlow.asStateFlow()

    init {
        // Automatically check durable account eligibility and start observing
        repositoryScope.launch {
            try {
                if (AccountSession.refreshDurableState(auth) == DurableAccountState.ELIGIBLE) {
                    startObserving()
                } else {
                    _connectionFlow.value = ConnectionState.DISCONNECTED
                }
            } catch (e: Exception) {
                Log.e("FirebaseDeviceRepository", "Auth check failed in init", e)
                _connectionFlow.value = ConnectionState.DISCONNECTED
            }
        }

        // Timeout for initial liveness check (20s allows at least one 15s firmware heartbeat)
        repositoryScope.launch {
            delay(INITIAL_LIVENESS_GRACE_MS)
            if (!hasCompletedInitialCheck) {
                hasCompletedInitialCheck = true
                if (_connectionFlow.value == ConnectionState.CONNECTING) {
                    _connectionFlow.value = ConnectionState.DISCONNECTED
                }
            }
        }

        // Track Firebase connected state (.info/connected)
        val connListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                isAppConnectedToFirebase = snapshot.getValue(Boolean::class.java) ?: false
                if (!isAppConnectedToFirebase) {
                    if (hasCompletedInitialCheck) {
                        _connectionFlow.value = ConnectionState.DISCONNECTED
                    }
                } else if (hasFreshHeartbeat() && lastLifecycle.equals("ONLINE", ignoreCase = true)) {
                    hasCompletedInitialCheck = true
                    _connectionFlow.value = ConnectionState.CONNECTED
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        connectedListener = connListener
        database.getReference(".info/connected").addValueEventListener(connListener)

        repositoryScope.launch {
            while (true) {
                delay(2000)
                if (isAppConnectedToFirebase) {
                    // Firmware pushes status every 15s. Allow 60s before considering it offline.
                    if (!hasFreshHeartbeat()) {
                        if (hasCompletedInitialCheck) {
                            _connectionFlow.value = ConnectionState.DISCONNECTED
                        }
                    } else if (lastLifecycle.equals("ONLINE", ignoreCase = true)) {
                        hasCompletedInitialCheck = true
                        _connectionFlow.value = ConnectionState.CONNECTED
                    }
                }
            }
        }
    }

    override suspend fun initializeAuth() {
        try {
            // Already initialized to CONNECTING in Flow
            if (AccountSession.refreshDurableState(auth) != DurableAccountState.ELIGIBLE) {
                Log.w("FirebaseDeviceRepository", "A durable account is required before device access")
                _connectionFlow.value = ConnectionState.DISCONNECTED
                return
            }
            startObserving()
        } catch (e: Exception) {
            Log.e("FirebaseDeviceRepository", "Auth failed", e)
            _connectionFlow.value = ConnectionState.DISCONNECTED
        }
    }

    private fun hasFreshHeartbeat(): Boolean {
        return lastHeartbeatTimeMs > 0L && (System.currentTimeMillis() - lastHeartbeatTimeMs) <= HEARTBEAT_TIMEOUT_MS
    }

    private fun startObserving() {
        if (isDisposed || isObserving) return
        isObserving = true

        val tListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val t = snapshot.getValue(TelemetryDto::class.java)
                if (t != null) {
                    _telemetryFlow.value = t.toDomain()
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        telemetryListener = tListener
        deviceRef.child("telemetry").addValueEventListener(tListener)

        val sListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val s = snapshot.getValue(DeviceShadowDto::class.java)
                if (s != null) {
                    _shadowFlow.value = s.toDomain()
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        shadowListener = sListener
        deviceRef.child("shadow").addValueEventListener(sListener)

        val cListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val c = snapshot.getValue(DeviceConfigDto::class.java)
                if (c != null) {
                    _configFlow.value = c.toDomain()
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        settingsListener = cListener
        deviceRef.child("settings").addValueEventListener(cListener)

        val eListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val eventsList = mutableListOf<com.smartflow.domain.DeviceEvent>()
                for (child in snapshot.children) {
                    val event = child.getValue(DeviceEventDto::class.java)
                    if (event != null && child.key != null) {
                        eventsList.add(event.toDomain(child.key!!))
                    }
                }
                // Reverse the list to show newest first
                _eventsFlow.value = eventsList.reversed()
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        eventsListener = eListener
        eventsQuery.addValueEventListener(eListener)

        val stListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val s = snapshot.getValue(DeviceStatusDto::class.java)
                if (s == null || !s.lifecycle.equals("ONLINE", ignoreCase = true)) {
                    hasCompletedInitialCheck = true
                    lastObservedUptimeSeconds = s?.uptimeSeconds
                    lastLifecycle = s?.lifecycle ?: "OFFLINE"
                    if (isAppConnectedToFirebase) {
                        _connectionFlow.value = ConnectionState.DISCONNECTED
                    }
                    return
                }

                lastLifecycle = "ONLINE"
                val previousUptime = lastObservedUptimeSeconds
                if (previousUptime == null) {
                    // Initial snapshot may be stale from an ungraceful power loss;
                    // record the baseline uptime and wait for a live heartbeat tick.
                    lastObservedUptimeSeconds = s.uptimeSeconds
                } else if (s.uptimeSeconds != previousUptime) {
                    lastObservedUptimeSeconds = s.uptimeSeconds
                    lastHeartbeatTimeMs = System.currentTimeMillis()
                    hasCompletedInitialCheck = true
                    // Refresh freshness timestamp on available telemetry when live heartbeat ticks
                    // (telemetry is delta-gated on firmware, so idle values remain valid without new writes).
                    val currentTelemetry = _telemetryFlow.value
                    val nowInstant = java.time.Instant.now()
                    val refreshedLevel = when (val wl = currentTelemetry.waterLevel) {
                        is com.smartflow.domain.TelemetryValue.Available -> wl.copy(timestamp = nowInstant)
                        else -> wl
                    }
                    val refreshedFlow = when (val fr = currentTelemetry.flowRate) {
                        is com.smartflow.domain.TelemetryValue.Available -> fr.copy(timestamp = nowInstant)
                        else -> fr
                    }
                    _telemetryFlow.value = currentTelemetry.copy(
                        waterLevel = refreshedLevel,
                        flowRate = refreshedFlow
                    )
                    if (isAppConnectedToFirebase) {
                        _connectionFlow.value = ConnectionState.CONNECTED
                    }
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        statusListener = stListener
        deviceRef.child("status").addValueEventListener(stListener)
    }

    override fun cleanup() {
        isDisposed = true
        isObserving = false
        connectedListener?.let { database.getReference(".info/connected").removeEventListener(it) }
        telemetryListener?.let { deviceRef.child("telemetry").removeEventListener(it) }
        shadowListener?.let { deviceRef.child("shadow").removeEventListener(it) }
        settingsListener?.let { deviceRef.child("settings").removeEventListener(it) }
        eventsListener?.let { eventsQuery.removeEventListener(it) }
        statusListener?.let { deviceRef.child("status").removeEventListener(it) }
        connectedListener = null
        telemetryListener = null
        shadowListener = null
        settingsListener = null
        eventsListener = null
        statusListener = null
        repositoryScope.cancel()
    }

    override fun updateDesiredState(desired: com.smartflow.domain.ShadowDesired) {
        if (_connectionFlow.value == ConnectionState.CONNECTED) {
            deviceRef.child("shadow/desired").updateChildren(desired.toUpdateMap())
        }
    }

    override fun updateConfig(config: DeviceConfig) {
        if (_connectionFlow.value == ConnectionState.CONNECTED) {
            deviceRef.child("settings").updateChildren(config.toUpdateMap())
        }
    }

    companion object {
        private const val INITIAL_LIVENESS_GRACE_MS = 20_000L
        private const val HEARTBEAT_TIMEOUT_MS = 60_000L
    }

}
