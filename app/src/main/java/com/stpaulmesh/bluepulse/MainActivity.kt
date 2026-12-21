/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stpaulmesh.bluepulse.data.ScanManager
import com.stpaulmesh.bluepulse.data.WifiScanner
import com.stpaulmesh.bluepulse.ui.BluePulseRoot
import com.stpaulmesh.bluepulse.ui.MainViewModel
import com.stpaulmesh.bluepulse.ui.SystemActions
import com.stpaulmesh.bluepulse.ui.theme.BluePulseTheme
import java.io.File

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private var pendingAction: (() -> Unit)? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val action = pendingAction
        pendingAction = null
        if (requiredPermissions().all(::isGranted)) {
            action?.invoke()
        } else {
            toast("Blue Pulse needs the Bluetooth permissions to scan. You can grant them in Settings › Apps › Blue Pulse.")
        }
    }

    private val wifiPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        WifiScanner.refresh()
        if (!isGranted(Manifest.permission.ACCESS_FINE_LOCATION)) {
            toast("Without Location, Android won't list Wi-Fi networks. You can allow it in Settings › Apps › Blue Pulse › Permissions.")
        } else if (!locationOn()) {
            openLocationSettings()
        }
    }

    private val enableBluetoothLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val action = pendingAction
        pendingAction = null
        if (ScanManager.bluetoothAdapter?.isEnabled == true) action?.invoke() else toast("Bluetooth is still off.")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
            val dynamicColor by viewModel.dynamicColor.collectAsStateWithLifecycle()
            BluePulseTheme(themeMode = themeMode, dynamicColor = dynamicColor) {
                BluePulseRoot(
                    viewModel = viewModel,
                    withBluetooth = ::withBluetooth,
                    onExportCsv = ::exportAndShare,
                    onOpenMap = ::openMap,
                    onMessage = ::toast,
                    system = SystemActions(
                        openWifiSettings = ::openWifiSettings,
                        openUrl = ::openUrl,
                        requestWifiAccess = ::requestWifiAccess,
                        openLocationSettings = ::openLocationSettings
                    )
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // The user may have just changed Location or permissions in Settings.
        WifiScanner.refresh()
    }

    private fun locationOn(): Boolean {
        val lm = getSystemService(LocationManager::class.java) ?: return true
        return LocationManagerCompat.isLocationEnabled(lm)
    }

    /** Android only lists nearby Wi-Fi networks to apps with Location access, and only while Location is on. */
    private fun requestWifiAccess() {
        if (!isGranted(Manifest.permission.ACCESS_FINE_LOCATION)) {
            wifiPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        } else if (!locationOn()) {
            openLocationSettings()
        } else {
            WifiScanner.refresh()
        }
    }

    private fun openLocationSettings() {
        runCatching { startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
            .onFailure { toast("Turn on Location in your phone's settings.") }
    }

    private fun openWifiSettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Intent(Settings.Panel.ACTION_WIFI)
        else Intent(Settings.ACTION_WIFI_SETTINGS)
        runCatching { startActivity(intent) }
            .onFailure { runCatching { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) } }
    }

    private fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { toast("No browser found. Your router's settings page is $url") }
    }

    private fun requiredPermissions(): List<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_ADVERTISE
            )
        } else {
            listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    private fun optionalPermissions(): List<String> = buildList {
        // Location lets Android report beacons and trackers it would otherwise hide.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun isGranted(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    /** Runs [action] once permissions are granted and Bluetooth is on, asking for whatever is missing. */
    private fun withBluetooth(action: () -> Unit) {
        val missing = requiredPermissions().filterNot(::isGranted)
        if (missing.isNotEmpty()) {
            pendingAction = { withBluetooth(action) }
            permissionLauncher.launch((missing + optionalPermissions().filterNot(::isGranted)).toTypedArray())
            return
        }
        val adapter = ScanManager.bluetoothAdapter
        if (adapter == null) {
            toast("This device has no Bluetooth radio.")
            return
        }
        if (!adapter.isEnabled) {
            pendingAction = action
            runCatching { enableBluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
                .onFailure { pendingAction = null; toast("Turn on Bluetooth, then try again.") }
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            val lm = getSystemService(LocationManager::class.java)
            if (lm != null && !LocationManagerCompat.isLocationEnabled(lm)) {
                toast("Turn on Location — Android 11 and older only return Bluetooth scan results when it's on.")
            }
        }
        action()
    }

    private fun exportAndShare() {
        val file: File = viewModel.exportCsv() ?: run {
            toast("Couldn't write the CSV file.")
            return
        }
        val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/csv")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, file.name)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(send, "Share scan log"))
    }

    private fun openMap(lat: Double, lon: Double, label: String) {
        val uri = Uri.parse("geo:$lat,$lon?q=$lat,$lon(${Uri.encode(label)})")
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
            .onFailure { toast("No maps app found. Location: $lat, $lon") }
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
}
