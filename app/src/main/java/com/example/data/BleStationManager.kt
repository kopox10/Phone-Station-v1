package com.example.data

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.ParcelUuid
import com.example.model.BleConnectionState
import com.example.model.ProtocolLogEntry
import com.example.model.ScannedBleDevice
import com.example.model.StationConnectionSnapshot
import com.example.protocol.StationProtocol
import com.example.util.DevicePermissions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

class BleStationManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(BluetoothManager::class.java)
    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private val serviceUuid: UUID = UUID.fromString(StationProtocol.SERVICE_UUID)
    private val characteristicUuid: UUID = UUID.fromString(StationProtocol.CHARACTERISTIC_UUID)
    private val commandCharacteristicUuid: UUID =
        UUID.fromString(StationProtocol.COMMAND_CHARACTERISTIC_UUID)
    private val cccdUuid: UUID = UUID.fromString(StationProtocol.CCCD_UUID)

    private val _snapshot = MutableStateFlow(
        StationConnectionSnapshot(
            isBluetoothEnabled = bluetoothAdapter?.isEnabled == true
        )
    )
    val snapshot: StateFlow<StationConnectionSnapshot> = _snapshot.asStateFlow()

    private val _commands = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val commands: SharedFlow<String> = _commands.asSharedFlow()

    private val logIdCounter = AtomicLong(1L)
    private val writeMutex = Mutex()

    private var activeGatt: BluetoothGatt? = null
    private var writableCharacteristic: BluetoothGattCharacteristic? = null
    private var currentScanner: BluetoothLeScanner? = null

    private var userInitiatedDisconnect = false
    private var autoReconnectEnabled = true
    private var autoConnectEnabled = true
    private var preferredDeviceAddress: String = ""
    private var preferredDeviceName: String = StationProtocol.TARGET_DEVICE_NAME

    private var scanStopJob: Job? = null
    private var reconnectJob: Job? = null
    private var mtuFallbackJob: Job? = null

    private var pendingWriteDeferred: CompletableDeferred<Int>? = null
    private var pendingDescriptorDeferred: CompletableDeferred<Int>? = null
    private var btReceiverRegistered = false

    private val deviceMap = LinkedHashMap<String, ScannedBleDevice>()

    private val bluetoothStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action != BluetoothAdapter.ACTION_STATE_CHANGED) return
            val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
            when (state) {
                BluetoothAdapter.STATE_ON -> {
                    _snapshot.update { it.copy(isBluetoothEnabled = true, lastError = null) }
                    addLog("SYS", "Bluetooth adapter enabled")
                    if (autoConnectEnabled || autoReconnectEnabled) {
                        scheduleReconnect(immediate = true)
                    }
                }
                BluetoothAdapter.STATE_OFF, BluetoothAdapter.STATE_TURNING_OFF -> {
                    _snapshot.update {
                        it.copy(
                            isBluetoothEnabled = false,
                            state = BleConnectionState.DISCONNECTED,
                            connectedDeviceName = "",
                            connectedDeviceAddress = "",
                            lastError = "Bluetooth is turned off",
                        )
                    }
                    cleanupGatt()
                    addLog("ERR", "Bluetooth adapter turned off")
                }
            }
        }
    }

    init {
        registerBluetoothReceiver()
    }

    private fun registerBluetoothReceiver() {
        if (btReceiverRegistered) return
        val filter = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(bluetoothStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(bluetoothStateReceiver, filter)
            }
            btReceiverRegistered = true
        } catch (_: Exception) {
        }
    }

    fun updatePreferences(
        autoConnect: Boolean,
        autoReconnect: Boolean,
        preferredAddress: String,
        preferredName: String,
    ) {
        autoConnectEnabled = autoConnect
        autoReconnectEnabled = autoReconnect
        preferredDeviceAddress = preferredAddress
        preferredDeviceName = preferredName.ifBlank { StationProtocol.TARGET_DEVICE_NAME }
    }

    fun setServiceRunning(running: Boolean) {
        _snapshot.update { it.copy(isServiceRunning = running) }
    }

    fun isConnected(): Boolean = _snapshot.value.state == BleConnectionState.CONNECTED

    @SuppressLint("MissingPermission")
    fun startScan(autoConnectOnMatch: Boolean = false, durationMs: Long = 12_000L) {
        val adapter = bluetoothAdapter
        if (adapter == null) {
            updateError("Bluetooth hardware not available on this device")
            return
        }
        if (!adapter.isEnabled) {
            _snapshot.update {
                it.copy(isBluetoothEnabled = false, lastError = "Bluetooth is turned off")
            }
            addLog("ERR", "Cannot scan: Bluetooth is disabled")
            return
        }
        if (!DevicePermissions.hasBleScanPermission(context)) {
            updateError("Missing Bluetooth scan permission")
            return
        }

        stopScan()
        deviceMap.clear()
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            updateError("BLE scanner unavailable")
            return
        }
        currentScanner = scanner
        autoConnectDuringScan = autoConnectOnMatch

        _snapshot.update {
            it.copy(
                state = if (isConnected()) it.state else BleConnectionState.SCANNING,
                isBluetoothEnabled = true,
                lastError = null,
                discoveredDevices = emptyList(),
            )
        }
        addLog("SYS", "BLE scan started (${durationMs / 1000}s)")

        val settings = ScanSettings.Builder()
            .setScanMode(
                if (autoConnectOnMatch) ScanSettings.SCAN_MODE_BALANCED
                else ScanSettings.SCAN_MODE_LOW_LATENCY
            )
            .build()

        try {
            scanner.startScan(null, settings, scanCallback)
        } catch (se: SecurityException) {
            updateError("Scan denied: ${se.message}")
            return
        } catch (e: Exception) {
            updateError("Scan failed: ${e.message}")
            return
        }

        scanStopJob = scope.launch {
            delay(durationMs)
            stopScan()
            if (_snapshot.value.state == BleConnectionState.SCANNING) {
                _snapshot.update { it.copy(state = BleConnectionState.DISCONNECTED) }
                if (autoConnectOnMatch && autoReconnectEnabled && !userInitiatedDisconnect) {
                    scheduleReconnect(immediate = false)
                }
            }
        }
    }

    private var autoConnectDuringScan = false

    @SuppressLint("MissingPermission")
    fun stopScan() {
        scanStopJob?.cancel()
        scanStopJob = null
        val scanner = currentScanner ?: return
        currentScanner = null
        if (!DevicePermissions.hasBleScanPermission(context)) return
        try {
            scanner.stopScan(scanCallback)
        } catch (_: Exception) {
        }
    }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val address = device.address ?: return

            val recordName = result.scanRecord?.deviceName
            val cachedName = if (DevicePermissions.hasBleConnectPermission(context)) {
                try {
                    device.name
                } catch (_: SecurityException) {
                    null
                }
            } else {
                null
            }
            val displayName = recordName?.takeIf { it.isNotBlank() }
                ?: cachedName?.takeIf { it.isNotBlank() }
                ?: "Unnamed BLE Device"

            val advertisedUuids = result.scanRecord?.serviceUuids.orEmpty()
            val matchesUuid = advertisedUuids.any { it == ParcelUuid(serviceUuid) }
            val matchesName = displayName.equals(StationProtocol.TARGET_DEVICE_NAME, ignoreCase = true) ||
                displayName.contains(StationProtocol.TARGET_DEVICE_NAME, ignoreCase = true)
            val matchesPreferred = preferredDeviceAddress.isNotBlank() &&
                address.equals(preferredDeviceAddress, ignoreCase = true)

            val scanned = ScannedBleDevice(
                name = displayName,
                address = address,
                rssi = result.rssi,
                matchesTargetName = matchesName,
                advertisesTargetService = matchesUuid,
                lastSeenMs = System.currentTimeMillis(),
            )
            synchronized(deviceMap) {
                deviceMap[address] = scanned
                val sorted = deviceMap.values.sortedWith(
                    compareByDescending<ScannedBleDevice> { it.advertisesTargetService }
                        .thenByDescending { it.matchesTargetName }
                        .thenByDescending { it.address == preferredDeviceAddress }
                        .thenByDescending { it.rssi }
                )
                _snapshot.update { it.copy(discoveredDevices = sorted) }
            }

            if (autoConnectDuringScan && !isConnected() &&
                (matchesPreferred || matchesUuid || matchesName)
            ) {
                addLog("SYS", "Target matched: $displayName ($address)")
                stopScan()
                connectToAddress(address, displayName)
            }
        }

        override fun onScanFailed(errorCode: Int) {
            updateError("BLE scan failed (code $errorCode)")
        }
    }

    @SuppressLint("MissingPermission")
    fun connectToAddress(address: String, displayName: String = preferredDeviceName) {
        val adapter = bluetoothAdapter ?: run {
            updateError("Bluetooth unavailable")
            return
        }
        if (!adapter.isEnabled) {
            _snapshot.update { it.copy(isBluetoothEnabled = false, lastError = "Bluetooth is off") }
            return
        }
        if (!DevicePermissions.hasBleConnectPermission(context)) {
            updateError("Missing Bluetooth connect permission")
            return
        }

        userInitiatedDisconnect = false
        reconnectJob?.cancel()
        stopScan()
        cleanupGatt()

        val device: BluetoothDevice = try {
            adapter.getRemoteDevice(address)
        } catch (e: IllegalArgumentException) {
            updateError("Invalid BLE address: $address")
            return
        }

        _snapshot.update {
            it.copy(
                state = BleConnectionState.CONNECTING,
                connectedDeviceName = displayName,
                connectedDeviceAddress = address,
                lastError = null,
            )
        }
        addLog("SYS", "Connecting to $displayName ($address)")

        activeGatt = try {
            device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } catch (se: SecurityException) {
            updateError("Connect denied: ${se.message}")
            null
        }
    }

    fun manualReconnect() {
        userInitiatedDisconnect = false
        reconnectJob?.cancel()
        _snapshot.update { it.copy(reconnectAttempt = 0, lastError = null) }

        if (preferredDeviceAddress.isNotBlank()) {
            connectToAddress(preferredDeviceAddress, preferredDeviceName)
        } else {
            startScan(autoConnectOnMatch = true, durationMs = 12_000L)
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        userInitiatedDisconnect = true
        reconnectJob?.cancel()
        stopScan()
        cleanupGatt()
        _snapshot.update {
            it.copy(
                state = BleConnectionState.DISCONNECTED,
                connectedDeviceName = "",
                connectedDeviceAddress = "",
                negotiatedMtu = StationProtocol.DEFAULT_MTU,
                rssi = null,
                reconnectAttempt = 0,
                lastError = null,
            )
        }
        addLog("SYS", "Disconnected by user")
    }

    @SuppressLint("MissingPermission")
    private fun cleanupGatt() {
        mtuFallbackJob?.cancel()
        mtuFallbackJob = null
        pendingWriteDeferred?.cancel()
        pendingWriteDeferred = null
        pendingDescriptorDeferred?.cancel()
        pendingDescriptorDeferred = null
        writableCharacteristic = null
        val gatt = activeGatt
        activeGatt = null
        if (gatt != null && DevicePermissions.hasBleConnectPermission(context)) {
            try {
                gatt.disconnect()
                gatt.close()
            } catch (_: Exception) {
            }
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                val devName = try {
                    gatt.device.name ?: preferredDeviceName
                } catch (_: SecurityException) {
                    preferredDeviceName
                }
                _snapshot.update {
                    it.copy(
                        state = BleConnectionState.DISCOVERING,
                        connectedDeviceName = devName,
                        connectedDeviceAddress = gatt.device.address,
                        reconnectAttempt = 0,
                        lastError = null,
                    )
                }
                addLog("SYS", "GATT connected. Requesting MTU ${StationProtocol.PREFERRED_MTU}...")
                try {
                    val requested = gatt.requestMtu(StationProtocol.PREFERRED_MTU)
                    if (!requested) {
                        gatt.discoverServices()
                    } else {
                        mtuFallbackJob?.cancel()
                        mtuFallbackJob = scope.launch {
                            delay(1500L)
                            if (activeGatt === gatt && _snapshot.value.state == BleConnectionState.DISCOVERING) {
                                addLog("SYS", "MTU callback timed out; discovering services")
                                try {
                                    gatt.discoverServices()
                                } catch (_: Exception) {
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    addLog("ERR", "MTU/discovery failed: ${e.message}")
                    try {
                        gatt.discoverServices()
                    } catch (_: Exception) {
                    }
                }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                val wasError = status != BluetoothGatt.GATT_SUCCESS
                cleanupGatt()
                _snapshot.update {
                    it.copy(
                        state = if (wasError && !userInitiatedDisconnect) {
                            BleConnectionState.ERROR
                        } else {
                            BleConnectionState.DISCONNECTED
                        },
                        negotiatedMtu = StationProtocol.DEFAULT_MTU,
                        rssi = null,
                        lastError = if (wasError && !userInitiatedDisconnect) {
                            "Link dropped (GATT status $status)"
                        } else {
                            null
                        },
                    )
                }
                addLog(
                    if (wasError) "ERR" else "SYS",
                    "Disconnected (status=$status)"
                )
                if (!userInitiatedDisconnect && autoReconnectEnabled) {
                    scheduleReconnect(immediate = false)
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            mtuFallbackJob?.cancel()
            mtuFallbackJob = null
            val effectiveMtu = if (status == BluetoothGatt.GATT_SUCCESS) mtu else StationProtocol.DEFAULT_MTU
            _snapshot.update { it.copy(negotiatedMtu = effectiveMtu) }
            addLog("SYS", "Negotiated MTU: $effectiveMtu bytes (status=$status)")
            try {
                gatt.discoverServices()
            } catch (e: Exception) {
                updateError("Service discovery failed: ${e.message}")
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                updateError("GATT service discovery failed ($status)")
                return
            }
            val service = gatt.getService(serviceUuid)
            if (service == null) {
                updateError("Service ${StationProtocol.SERVICE_UUID.take(8)}... not found on device")
                return
            }
            val characteristic = service.getCharacteristic(characteristicUuid)
            if (characteristic == null) {
                updateError("Characteristic ${StationProtocol.CHARACTERISTIC_UUID.take(8)}... not found")
                return
            }
            val props = characteristic.properties
            val canWrite = (props and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 ||
                (props and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
            if (!canWrite) {
                updateError("Phone Station characteristic is not writable")
                return
            }

            writableCharacteristic = characteristic
            val cmdChar = service.getCharacteristic(commandCharacteristicUuid)

            // Subscribe to optional bidirectional CMD channel BEFORE marking CONNECTED
            // so the very first telemetry sync never collides with writeDescriptor().
            scope.launch {
                if (cmdChar != null &&
                    (cmdChar.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
                ) {
                    writeMutex.withLock {
                        if (activeGatt === gatt) {
                            enableCommandNotificationsLocked(gatt, cmdChar)
                        }
                    }
                } else {
                    addLog("SYS", "CMD notify char not found (update ESP32 sketch for joystick toggle)")
                }

                if (activeGatt === gatt) {
                    _snapshot.update {
                        it.copy(
                            state = BleConnectionState.CONNECTED,
                            lastError = null,
                            reconnectAttempt = 0,
                        )
                    }
                    addLog("SYS", "Ready — Phone Station GATT characteristic bound")
                    try {
                        gatt.readRemoteRssi()
                    } catch (_: Exception) {
                    }
                }
            }
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
        ) {
            if (characteristic.uuid == commandCharacteristicUuid) {
                handleIncomingCommandBytes(characteristic.value)
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            if (characteristic.uuid == commandCharacteristicUuid) {
                handleIncomingCommandBytes(value)
            }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            pendingWriteDeferred?.complete(status)
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int,
        ) {
            pendingDescriptorDeferred?.complete(status)
        }

        override fun onReadRemoteRssi(gatt: BluetoothGatt, rssi: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                _snapshot.update { it.copy(rssi = rssi) }
            }
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private suspend fun enableCommandNotificationsLocked(
        gatt: BluetoothGatt,
        cmdChar: BluetoothGattCharacteristic,
    ) {
        try {
            val enabled = gatt.setCharacteristicNotification(cmdChar, true)
            if (!enabled) {
                addLog("ERR", "Could not enable local notifications for CMD char")
                return
            }
            val descriptor = cmdChar.getDescriptor(cccdUuid)
            if (descriptor != null) {
                val deferred = CompletableDeferred<Int>()
                pendingDescriptorDeferred = deferred
                val ok = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeDescriptor(
                        descriptor,
                        BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    ) == BluetoothStatusCodes.SUCCESS
                } else {
                    descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    gatt.writeDescriptor(descriptor)
                }
                if (ok) {
                    val status = withTimeoutOrNull(2_000L) { deferred.await() }
                    pendingDescriptorDeferred = null
                    addLog(
                        if (status == BluetoothGatt.GATT_SUCCESS) "SYS" else "ERR",
                        if (status == BluetoothGatt.GATT_SUCCESS) {
                            "Joystick command channel subscribed"
                        } else {
                            "CMD CCCD write status=${status ?: "TIMEOUT"}"
                        }
                    )
                } else {
                    pendingDescriptorDeferred = null
                    addLog("ERR", "CCCD write failed for CMD char")
                }
            } else {
                addLog("ERR", "CMD characteristic missing CCCD (0x2902) descriptor")
            }
        } catch (t: Throwable) {
            pendingDescriptorDeferred = null
            addLog("ERR", "CMD notification setup error: ${t.message}")
        }
    }

    private fun handleIncomingCommandBytes(bytes: ByteArray?) {
        if (bytes == null || bytes.isEmpty()) return
        val cmd = String(bytes, java.nio.charset.StandardCharsets.UTF_8).trim()
        if (cmd.isEmpty()) return
        addLog("RX", "Joystick command: $cmd", bytes.size)
        _commands.tryEmit(cmd)
    }

    private fun scheduleReconnect(immediate: Boolean) {
        if (userInitiatedDisconnect || !autoReconnectEnabled) return
        if (bluetoothAdapter?.isEnabled != true) return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            val nextAttempt = (_snapshot.value.reconnectAttempt + 1).coerceAtMost(99)
            _snapshot.update { it.copy(reconnectAttempt = nextAttempt) }

            val backoffMs = if (immediate) {
                500L
            } else {
                when (nextAttempt) {
                    1 -> 2_000L
                    2 -> 4_000L
                    3 -> 8_000L
                    4 -> 15_000L
                    else -> 30_000L
                }
            }
            addLog("SYS", "Auto-reconnect attempt #$nextAttempt in ${backoffMs / 1000.0}s")
            delay(backoffMs)
            if (userInitiatedDisconnect || !autoReconnectEnabled || isConnected()) return@launch
            if (preferredDeviceAddress.isNotBlank() && nextAttempt <= 2) {
                connectToAddress(preferredDeviceAddress, preferredDeviceName)
            } else {
                startScan(autoConnectOnMatch = true, durationMs = 10_000L)
            }
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun sendPayload(payload: String): Boolean = writeMutex.withLock {
        val gatt = activeGatt
        val characteristic = writableCharacteristic
        val framed = StationProtocol.wrapFrame(payload)
        val mtu = _snapshot.value.negotiatedMtu
        val chunks = StationProtocol.fragmentForMtu(framed, mtu)
        val totalBytes = chunks.sumOf { it.size }

        _snapshot.update {
            it.copy(
                lastRawPayload = payload,
                lastPayloadBytes = totalBytes,
                lastFragmentCount = chunks.size,
            )
        }

        if (gatt == null || characteristic == null || !isConnected()) {
            return@withLock false
        }
        if (!DevicePermissions.hasBleConnectPermission(context)) {
            updateError("Missing Bluetooth connect permission")
            return@withLock false
        }

        val writeType = if (
            (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0
        ) {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        }

        var allOk = true
        for ((index, chunk) in chunks.withIndex()) {
            val deferred = CompletableDeferred<Int>()
            pendingWriteDeferred = deferred

            val initiated = writeChunk(gatt, characteristic, chunk, writeType)
            if (!initiated) {
                allOk = false
                addLog("ERR", "Write rejected at chunk ${index + 1}/${chunks.size}")
                break
            }

            if (writeType == BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) {
                delay(25L)
                pendingWriteDeferred = null
            } else {
                val status = withTimeoutOrNull(4_000L) { deferred.await() }
                pendingWriteDeferred = null
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    allOk = false
                    addLog(
                        "ERR",
                        "Chunk ${index + 1}/${chunks.size} failed (status=${status ?: "TIMEOUT"})"
                    )
                    break
                }
            }
        }

        if (allOk) {
            _snapshot.update {
                it.copy(
                    lastSyncTimeMs = System.currentTimeMillis(),
                    txSuccessCount = it.txSuccessCount + 1,
                    lastError = null,
                )
            }
            addLog("TX", "Sent ${chunks.size} chunk(s) • MTU $mtu", totalBytes)
            try {
                gatt.readRemoteRssi()
            } catch (_: Exception) {
            }
        } else {
            _snapshot.update {
                it.copy(txFailureCount = it.txFailureCount + 1)
            }
        }
        return@withLock allOk
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun writeChunk(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        chunk: ByteArray,
        writeType: Int,
    ): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeCharacteristic(characteristic, chunk, writeType) ==
                    BluetoothStatusCodes.SUCCESS
            } else {
                characteristic.writeType = writeType
                characteristic.value = chunk
                gatt.writeCharacteristic(characteristic)
            }
        } catch (se: SecurityException) {
            updateError("Write denied: ${se.message}")
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun updateError(message: String) {
        _snapshot.update {
            it.copy(
                state = if (isConnected()) it.state else BleConnectionState.ERROR,
                lastError = message,
            )
        }
        addLog("ERR", message)
    }

    fun addLog(direction: String, summary: String, bytes: Int = 0) {
        val entry = ProtocolLogEntry(
            id = logIdCounter.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            direction = direction,
            summary = summary,
            bytes = bytes,
        )
        _snapshot.update { state ->
            state.copy(logs = (listOf(entry) + state.logs).take(60))
        }
    }

    fun clearLogs() {
        _snapshot.update { it.copy(logs = emptyList()) }
    }

    fun destroy() {
        stopScan()
        reconnectJob?.cancel()
        cleanupGatt()
        if (btReceiverRegistered) {
            try {
                context.unregisterReceiver(bluetoothStateReceiver)
            } catch (_: Exception) {
            }
            btReceiverRegistered = false
        }
    }
}
