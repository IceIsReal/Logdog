package com.skypan.logdog.data

import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.*
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

@SuppressLint("MissingPermission", "StaticFieldLeak")
object BluetoothController {
    private const val TAG = "BluetoothController"
    private val SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private val CCCD_UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    private var classicSocket: BluetoothSocket? = null
    private var bleGatt: BluetoothGatt? = null
    private var writeCharacteristic: BluetoothGattCharacteristic? = null
    private var readJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val _connectionState = MutableStateFlow(false)
    val connectionState = _connectionState.asStateFlow()

    private var bondReceiver: BroadcastReceiver? = null
    private var bondContext: Context? = null
    private var currentBaudRate: String = "9600"

    fun connect(context: Context, device: BluetoothDevice, baudRate: String = "9600", onResult: (Boolean) -> Unit) {
        disconnect()
        currentBaudRate = baudRate
        if (device.type == BluetoothDevice.DEVICE_TYPE_LE) {
            connectBle(context, device, onResult)
        } else {
            connectClassicWithPairing(context, device, onResult)
        }
    }

    private fun connectClassicWithPairing(context: Context, device: BluetoothDevice, onResult: (Boolean) -> Unit) {
        scope.launch {
            if (device.bondState != BluetoothDevice.BOND_BONDED) {
                val paired = pairDevice(context, device)
                if (!paired) {
                    withContext(Dispatchers.Main) { onResult(false) }
                    return@launch
                }
            }
            connectClassic(device, onResult)
        }
    }

    private suspend fun pairDevice(context: Context, device: BluetoothDevice): Boolean = suspendCoroutine { continuation ->
        if (device.bondState == BluetoothDevice.BOND_BONDED) {
            continuation.resume(true)
            return@suspendCoroutine
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == BluetoothDevice.ACTION_BOND_STATE_CHANGED) {
                    val bondedDevice = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                    if (bondedDevice?.address == device.address) {
                        val bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR)
                        if (bondState == BluetoothDevice.BOND_BONDED) {
                            context.unregisterReceiver(this)
                            bondReceiver = null
                            bondContext = null
                            continuation.resume(true)
                        } else if (bondState == BluetoothDevice.BOND_NONE) {
                            context.unregisterReceiver(this)
                            bondReceiver = null
                            bondContext = null
                            continuation.resume(false)
                        }
                    }
                }
            }
        }

        bondContext = context
        bondReceiver = receiver
        context.registerReceiver(receiver, IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED))

        val success = try {
            device.createBond()
        } catch (e: Exception) {
            false
        }

        if (!success) {
            context.unregisterReceiver(receiver)
            bondReceiver = null
            bondContext = null
            continuation.resume(false)
        } else {
            scope.launch {
                delay(30000)
                if (bondReceiver != null) {
                    bondContext?.unregisterReceiver(bondReceiver)
                    bondReceiver = null
                    bondContext = null
                    continuation.resume(false)
                }
            }
        }
    }

    private fun connectClassic(device: BluetoothDevice, onResult: (Boolean) -> Unit) {
        scope.launch {
            try {
                classicSocket = device.createRfcommSocketToServiceRecord(SPP_UUID)
                classicSocket?.connect()
                _connectionState.value = true
                startClassicReading()
                withContext(Dispatchers.Main) { onResult(true) }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) { onResult(false) }
            }
        }
    }

    private fun connectBle(context: Context, device: BluetoothDevice, onResult: (Boolean) -> Unit) {
        bleGatt = device.connectGatt(context, false, object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                when (newState) {
                    BluetoothProfile.STATE_CONNECTED -> {
                        Log.d(TAG, "BLE connected, discovering services...")
                        gatt.discoverServices()
                    }
                    BluetoothProfile.STATE_DISCONNECTED -> {
                        Log.d(TAG, "BLE disconnected")
                        _connectionState.value = false
                    }
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    var targetChar: BluetoothGattCharacteristic? = null
                    writeCharacteristic = null

                    // 1. 优先寻找标准透传服务 (兼容市面上绝大多数串口模块，如VG6328A, HC-08等)
                    for (service in gatt.services) {
                        val uuidStr = service.uuid.toString().lowercase(Locale.ROOT)
                        if (uuidStr.contains("ffe0") || uuidStr.contains("ffe5") || uuidStr.contains("fff0")) {
                            for (char in service.characteristics) {
                                val props = char.properties
                                // 找接收通道
                                if ((props and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0 ||
                                    (props and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0) {
                                    if (targetChar == null) targetChar = char
                                }
                                // 找发送通道
                                if ((props and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 ||
                                    (props and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
                                    if (writeCharacteristic == null) writeCharacteristic = char
                                }
                            }
                        }
                    }

                    // 2. 如果以上常见服务都没命中，执行全局暴力搜索（备用方案）
                    if (targetChar == null || writeCharacteristic == null) {
                        for (service in gatt.services) {
                            for (char in service.characteristics) {
                                val props = char.properties
                                if (targetChar == null && ((props and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0 ||
                                            (props and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0)) {
                                    targetChar = char
                                }
                                if (writeCharacteristic == null && ((props and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 ||
                                            (props and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0)) {
                                    writeCharacteristic = char
                                }
                            }
                        }
                    }

                    if (targetChar != null) {
                        val isNotify = (targetChar.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
                        val success = gatt.setCharacteristicNotification(targetChar, true)

                        if (success) {
                            val descriptor = targetChar.getDescriptor(CCCD_UUID)
                            if (descriptor != null) {
                                descriptor.value = if (isNotify) BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE else BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                                gatt.writeDescriptor(descriptor)
                                _connectionState.value = true
                                onResult(true)
                            } else {
                                Log.w(TAG, "CCCD descriptor not found!")
                                _connectionState.value = true
                                onResult(false)
                            }
                        } else {
                            Log.w(TAG, "setCharacteristicNotification failed")
                            _connectionState.value = true
                            onResult(false)
                        }
                    } else {
                        Log.e(TAG, "No Notify/Indicate characteristic found!")
                        _connectionState.value = true
                        onResult(false)
                    }
                } else {
                    Log.e(TAG, "Service discovery failed, status: $status")
                    onResult(false)
                }
            }

            override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
                Log.d(TAG, "onDescriptorWrite: ${descriptor.uuid}, status: $status")
            }

            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
                handleData(characteristic.uuid, value)
            }

            @Deprecated("Deprecated in Java")
            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                characteristic.value?.let { value -> handleData(characteristic.uuid, value) }
            }

            private fun handleData(uuid: UUID, value: ByteArray) {
                LogProcessor.onBytesReceived(value, value.size)
            }
        })
    }

    private fun startClassicReading() {
        readJob = scope.launch {
            val input = classicSocket?.inputStream
            val buffer = ByteArray(2048)
            while (isActive && classicSocket?.isConnected == true) {
                try {
                    val len = input?.read(buffer) ?: -1
                    if (len > 0) LogProcessor.onBytesReceived(buffer, len)
                } catch (e: Exception) { break }
            }
            _connectionState.value = false
        }
    }

    fun sendData(data: ByteArray): Boolean {
        if (classicSocket != null && classicSocket?.isConnected == true) {
            return try {
                classicSocket?.outputStream?.write(data)
                true
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        }

        if (bleGatt != null && writeCharacteristic != null) {
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val writeType = if ((writeCharacteristic!!.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
                        BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                    } else {
                        BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    }
                    bleGatt?.writeCharacteristic(writeCharacteristic!!, data, writeType) == BluetoothStatusCodes.SUCCESS
                } else {
                    writeCharacteristic?.value = data
                    bleGatt?.writeCharacteristic(writeCharacteristic) ?: false
                }
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        }
        return false
    }

    fun disconnect() {
        readJob?.cancel()
        classicSocket?.close()
        bleGatt?.disconnect()
        bleGatt?.close()
        classicSocket = null
        bleGatt = null
        writeCharacteristic = null
        _connectionState.value = false
        bondReceiver?.let {
            bondContext?.unregisterReceiver(it)
            bondReceiver = null
            bondContext = null
        }
    }

    fun getCurrentBaudRate(): String = currentBaudRate
}