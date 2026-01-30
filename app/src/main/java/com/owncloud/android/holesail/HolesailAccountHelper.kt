/*
 * Nextcloud - Android Client
 *
 * SPDX-FileCopyrightText: 2026 Holesail Integration
 * SPDX-License-Identifier: AGPL-3.0-or-later OR GPL-2.0-only
 */
package com.owncloud.android.holesail

import android.accounts.Account
import android.accounts.AccountManager
import android.content.Context
import android.util.Log
import com.owncloud.android.authentication.AuthenticatorActivity

/**
 * Manages Holesail connection state for Nextcloud accounts.
 * Checks if accounts use Holesail and ensures tunnels are active when needed.
 */
object HolesailAccountHelper {
    
    private const val TAG = "HolesailAccountHelper"
    
    /**
     * Checks if the given account uses a Holesail P2P connection
     */
    fun isHolesailAccount(context: Context, account: Account): Boolean {
        val accountManager = AccountManager.get(context)
        val holesailKey = accountManager.getUserData(account, AuthenticatorActivity.KEY_HOLESAIL_CONNECTION_KEY)
        return !holesailKey.isNullOrEmpty()
    }
    
    /**
     * Gets the Holesail connection key for an account, if it exists
     */
    fun getHolesailKey(context: Context, account: Account): String? {
        val accountManager = AccountManager.get(context)
        return accountManager.getUserData(account, AuthenticatorActivity.KEY_HOLESAIL_CONNECTION_KEY)
    }
    
    /**
     * Gets the stored base URL for an account
     */
    fun getStoredBaseUrl(context: Context, account: Account): String? {
        val accountManager = AccountManager.get(context)
        return accountManager.getUserData(account, "oc_base_url")
    }
    
    /**
     * Ensures that the Holesail tunnel is active for the given account.
     * If the account doesn't use Holesail, returns the stored base URL.
     * If the account uses Holesail but the tunnel isn't active, starts it.
     * 
     * @param context Android context
     * @param account The account to check
     * @return The effective URL to use for connections, or null if connection failed
     */
    fun ensureConnectionReady(context: Context, account: Account): String? {
        val holesailKey = getHolesailKey(context, account)
        
        if (holesailKey.isNullOrEmpty()) {
            // Not a Holesail account, return stored base URL
            return getStoredBaseUrl(context, account)
        }
        
        Log.d(TAG, "Ensuring Holesail tunnel is active for account: ${account.name}")
        
        // Check if tunnel is already active
        val manager = HolesailManager.getInstance(context)
        manager.getLocalUrl(holesailKey)?.let { url ->
            Log.d(TAG, "Tunnel already active at: $url")
            return url
        }
        
        // Need to start the tunnel
        return when (val result = manager.startTunnel(holesailKey)) {
            is HolesailManager.TunnelResult.Success -> {
                // Start foreground service to keep tunnel alive
                HolesailTunnelService.start(context, holesailKey)
                Log.d(TAG, "Tunnel started at: ${result.tunnelInfo.localUrl}")
                result.tunnelInfo.localUrl
            }
            is HolesailManager.TunnelResult.Error -> {
                Log.e(TAG, "Failed to start tunnel: ${result.message}")
                null
            }
        }
    }
    
    /**
     * Stops the Holesail tunnel for the given account
     */
    fun stopConnection(context: Context, account: Account) {
        val holesailKey = getHolesailKey(context, account) ?: return
        
        Log.d(TAG, "Stopping Holesail tunnel for account: ${account.name}")
        HolesailManager.getInstance(context).stopTunnel(holesailKey)
    }
    
    /**
     * Stores the Holesail key for an account
     */
    fun setHolesailKey(context: Context, account: Account, holesailKey: String?) {
        val accountManager = AccountManager.get(context)
        accountManager.setUserData(account, AuthenticatorActivity.KEY_HOLESAIL_CONNECTION_KEY, holesailKey)
    }
    
    /**
     * Checks if any tunnel is currently active
     */
    fun hasActiveTunnels(context: Context): Boolean {
        return HolesailManager.getInstance(context).getActiveTunnelCount() > 0
    }
}
