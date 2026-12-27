package com.example.obdapp

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.bluetooth.BluetoothManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.example.obdapp.ui.*

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) pickDevice()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    Surface(Modifier.fillMaxSize()) {
                        var open by rememberSaveable { mutableStateOf<String?>(null) }
                        Surface(Modifier.safeDrawingPadding()) {
                            val id = open
                            if (id == null) DashboardScreen(vm, ::onConnect) { open = it }
                            else {
                                BackHandler { open = null }
                                GroupHistoryScreen(vm, id) { open = null }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun onConnect() {
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) permission.launch(Manifest.permission.BLUETOOTH_CONNECT)
        else pickDevice()
    }

    @SuppressLint("MissingPermission")
    private fun pickDevice() {
        val adapter = getSystemService(BluetoothManager::class.java).adapter
        val devices = if (adapter?.isEnabled == true) adapter.bondedDevices.toList() else emptyList()
        if (devices.isEmpty()) {
            Toast.makeText(this, "شغّل البلوتوث واقرن القطعة من إعدادات الجوال", Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this).setTitle("اختر القطعة")
            .setItems(devices.map { it.name ?: it.address }.toTypedArray()) { _, i -> vm.connect(devices[i]) }
            .show()
    }
}
