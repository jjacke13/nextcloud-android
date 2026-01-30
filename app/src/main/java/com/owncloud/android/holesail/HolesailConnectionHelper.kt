/*
 * Nextcloud - Android Client
 *
 * SPDX-FileCopyrightText: 2026 Holesail Integration
 * SPDX-License-Identifier: AGPL-3.0-or-later OR GPL-2.0-only
 */
package com.owncloud.android.holesail

import android.content.Context
import android.util.Log

/**
 * Bridges Nextcloud authentication with Holesail tunnels.
 * Converts hs:// URLs to local tunnel URLs and manages tunnel lifecycle.
 */
object HolesailConnectionHelper {
    
    private const val TAG = "HolesailConnectionHelper"
    
    /**
     * Result of preparing a connection URL
     */
    sealed class ConnectionResult {
        /**
         * URL is ready to use (either direct HTTP/HTTPS or tunneled)
         */
        data class Ready(
            val effectiveUrl: String,           // The URL to actually connect to
            val originalHolesailKey: String?,   // The original hs:// key if this is a tunnel
            val isTunneled: Boolean             // Whether this is going through Holesail
        ) : ConnectionResult()
        
        /**
         * Connection preparation failed
         */
        data class Failed(
            val message: String,
            val exception: Exception? = null
        ) : ConnectionResult()
    }
    
    /**
     * Prepares a URL for connection. If it's a Holesail URL, starts the tunnel
     * and returns the local tunnel URL. Otherwise, returns the URL as-is.
     * 
     * @param context Android context
     * @param url The URL to prepare (can be http://, https://, or hs://)
     * @return ConnectionResult with the effective URL to use
     */
    fun prepareConnection(context: Context, url: String): ConnectionResult {
        val trimmedUrl = url.trim()
        
        // Check if this is a Holesail URL
        if (!HolesailUrlUtils.isHolesailUrl(trimmedUrl)) {
            // Regular URL, return as-is
            return ConnectionResult.Ready(
                effectiveUrl = trimmedUrl,
                originalHolesailKey = null,
                isTunneled = false
            )
        }
        
        // Validate the Holesail URL
        if (!HolesailUrlUtils.isValidHolesailUrl(trimmedUrl)) {
            return ConnectionResult.Failed("Invalid Holesail URL format")
        }
        
        Log.d(TAG, "Preparing Holesail connection for: ${HolesailUrlUtils.getDisplayKey(trimmedUrl)}")
        
        // Start the tunnel
        val manager = HolesailManager.getInstance(context)
        return when (val result = manager.startTunnel(trimmedUrl)) {
            is HolesailManager.TunnelResult.Success -> {
                Log.d(TAG, "Tunnel ready at: ${result.tunnelInfo.localUrl}")
                ConnectionResult.Ready(
                    effectiveUrl = result.tunnelInfo.localUrl,
                    originalHolesailKey = trimmedUrl,
                    isTunneled = true
                )
            }
            is HolesailManager.TunnelResult.Error -> {
                Log.e(TAG, "Failed to start tunnel: ${result.message}")
                ConnectionResult.Failed(
                    message = "Failed to establish Holesail connection: ${result.message}",
                    exception = result.exception
                )
            }
        }
    }
    
    /**
     * Checks if a tunnel is currently active for the given Holesail key
     */
    fun isTunnelActive(context: Context, holesailKey: String): Boolean {
        return HolesailManager.getInstance(context).isTunnelActive(holesailKey)
    }
    
    /**
     * Gets the local URL for an active tunnel
     */
    fun getActiveLocalUrl(context: Context, holesailKey: String): String? {
        return HolesailManager.getInstance(context).getLocalUrl(holesailKey)
    }
    
    /**
     * Stops a specific tunnel
     */
    fun stopTunnel(context: Context, holesailKey: String) {
        HolesailManager.getInstance(context).stopTunnel(holesailKey)
    }
    
    /**
     * Stops all active tunnels
     */
    fun stopAllTunnels(context: Context) {
        HolesailManager.getInstance(context).stopAllTunnels()
    }
    
    /**
     * Ensures a tunnel is active for a Holesail connection.
     * If the tunnel is already active, returns its URL.
     * If not, starts a new tunnel.
     * 
     * @param context Android context
     * @param holesailKey The hs:// connection key
     * @return The local URL to connect to, or null if tunnel couldn't be started
     */
    fun ensureTunnelActive(context: Context, holesailKey: String): String? {
        val manager = HolesailManager.getInstance(context)
        
        // Check if tunnel is already active
        manager.getLocalUrl(holesailKey)?.let { return it }
        
        // Start new tunnel
        return when (val result = manager.startTunnel(holesailKey)) {
            is HolesailManager.TunnelResult.Success -> result.tunnelInfo.localUrl
            is HolesailManager.TunnelResult.Error -> {
                Log.e(TAG, "Failed to ensure tunnel: ${result.message}")
                null
            }
        }
    }
}
