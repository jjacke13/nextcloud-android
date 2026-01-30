/*
 * Nextcloud - Android Client
 *
 * SPDX-FileCopyrightText: 2026 Holesail Integration
 * SPDX-License-Identifier: AGPL-3.0-or-later OR GPL-2.0-only
 */
package com.owncloud.android.holesail

import android.content.Context
import android.util.Log
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.ServerSocket
import java.util.concurrent.ConcurrentHashMap

/**
 * Manages Holesail binary execution and P2P tunnel lifecycle.
 * Tunnels forward traffic to remote Nextcloud servers via encrypted P2P connections.
 */
class HolesailManager private constructor(private val context: Context) {
    
    companion object {
        private const val TAG = "HolesailManager"
        private const val LIBRARY_NAME = "libholesail.so"
        private const val TUNNEL_START_TIMEOUT_MS = 30000L
        private const val TUNNEL_CHECK_INTERVAL_MS = 500L
        
        /** Fixed port for all Holesail tunnels to ensure consistent reconnection. */
        const val HOLESAIL_PORT = 8088
        
        @Volatile
        private var instance: HolesailManager? = null
        
        fun getInstance(context: Context): HolesailManager {
            return instance ?: synchronized(this) {
                instance ?: HolesailManager(context.applicationContext).also { instance = it }
            }
        }
    }
    
    private val activeTunnels = ConcurrentHashMap<String, TunnelInfo>()
    private val binaryPath: String by lazy { findBinaryPath() }
    
    data class TunnelInfo(
        val holesailKey: String,
        val localPort: Int,
        val process: Process,
        val isSecure: Boolean
    ) {
        val localUrl: String get() = "http://127.0.0.1:$localPort"
    }
    
    sealed class TunnelResult {
        data class Success(val tunnelInfo: TunnelInfo) : TunnelResult()
        data class Error(val message: String, val exception: Exception? = null) : TunnelResult()
    }
    
    private fun findBinaryPath(): String {
        val binaryFile = File(context.applicationInfo.nativeLibraryDir, LIBRARY_NAME)
        if (binaryFile.exists()) {
            return binaryFile.absolutePath
        }
        throw HolesailException("Holesail binary not found at: ${binaryFile.absolutePath}")
    }
    
    private fun isPortAvailable(port: Int): Boolean {
        return try {
            ServerSocket(port).use { true }
        } catch (e: Exception) {
            false
        }
    }
    
    fun startTunnel(holesailKey: String): TunnelResult {
        // Return existing tunnel if active
        activeTunnels[holesailKey]?.let { existing ->
            if (isProcessAlive(existing.process)) {
                return TunnelResult.Success(existing)
            }
            activeTunnels.remove(holesailKey)
        }
        
        val parsedKey = HolesailUrlUtils.parseHolesailUrl(holesailKey)
            ?: return TunnelResult.Error("Invalid Holesail key format")
        
        val localPort = HOLESAIL_PORT
        
        // Check if port is already in use
        if (!isPortAvailable(localPort)) {
            try {
                java.net.Socket("127.0.0.1", localPort).use { }
                // Port is listening - tunnel may already be active
            } catch (e: Exception) {
                return TunnelResult.Error("Port $localPort is in use by another application")
            }
        }
        
        try {
            val command = listOf(
                binaryPath,
                parsedKey.fullKey,
                "--port", localPort.toString(),
                "--host", "127.0.0.1"
            )
            
            val processBuilder = ProcessBuilder(command)
                .directory(context.filesDir)
                .redirectErrorStream(true)
            
            processBuilder.environment().apply {
                put("HOME", context.filesDir.absolutePath)
                put("TMPDIR", context.cacheDir.absolutePath)
            }
            
            val process = processBuilder.start()
            Thread.sleep(1000)
            
            if (!isProcessAlive(process)) {
                val output = readProcessOutput(process)
                return TunnelResult.Error("Process exited immediately. Output: $output")
            }
            
            if (!waitForTunnelReady(localPort, process)) {
                process.destroyForcibly()
                return TunnelResult.Error("Tunnel failed to start within timeout")
            }
            
            val tunnelInfo = TunnelInfo(holesailKey, localPort, process, parsedKey.isSecure)
            activeTunnels[holesailKey] = tunnelInfo
            startProcessMonitor(holesailKey, process)
            
            return TunnelResult.Success(tunnelInfo)
            
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start tunnel", e)
            return TunnelResult.Error("Failed to start tunnel: ${e.message}", e)
        }
    }
    
    private fun waitForTunnelReady(port: Int, process: Process): Boolean {
        val startTime = System.currentTimeMillis()
        
        while (System.currentTimeMillis() - startTime < TUNNEL_START_TIMEOUT_MS) {
            if (!isProcessAlive(process)) return false
            
            try {
                java.net.Socket("127.0.0.1", port).use { return true }
            } catch (e: Exception) {
                Thread.sleep(TUNNEL_CHECK_INTERVAL_MS)
            }
        }
        return false
    }
    
    private fun readProcessOutput(process: Process): String {
        return try {
            BufferedReader(InputStreamReader(process.inputStream)).use { it.readText().take(500) }
        } catch (e: Exception) {
            ""
        }
    }
    
    private fun isProcessAlive(process: Process): Boolean {
        return try {
            process.exitValue()
            false
        } catch (e: IllegalThreadStateException) {
            true
        }
    }
    
    private fun startProcessMonitor(key: String, process: Process) {
        Thread {
            try {
                process.waitFor()
                activeTunnels.remove(key)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }.apply {
            isDaemon = true
            name = "HolesailMonitor"
            start()
        }
    }
    
    fun stopTunnel(holesailKey: String) {
        activeTunnels.remove(holesailKey)?.process?.destroyForcibly()
    }
    
    fun stopAllTunnels() {
        activeTunnels.keys.toList().forEach { stopTunnel(it) }
    }
    
    fun getTunnel(holesailKey: String): TunnelInfo? {
        return activeTunnels[holesailKey]?.takeIf { isProcessAlive(it.process) }
    }
    
    fun isTunnelActive(holesailKey: String): Boolean = getTunnel(holesailKey) != null
    
    fun getLocalUrl(holesailKey: String): String? = getTunnel(holesailKey)?.localUrl
    
    fun getActiveTunnelCount(): Int {
        activeTunnels.entries.removeIf { !isProcessAlive(it.value.process) }
        return activeTunnels.size
    }
}

class HolesailException(message: String, cause: Throwable? = null) : Exception(message, cause)
