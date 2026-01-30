/*
 * Nextcloud - Android Client
 *
 * SPDX-FileCopyrightText: 2026 Holesail Integration
 * SPDX-License-Identifier: AGPL-3.0-or-later OR GPL-2.0-only
 */
package com.owncloud.android.holesail

import android.accounts.AccountManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.owncloud.android.MainApp

/**
 * Starts Holesail P2P tunnels automatically when the device boots.
 * This ensures connections are ready before the user opens the app.
 */
class HolesailBootReceiver : BroadcastReceiver() {
    
    companion object {
        private const val TAG = "HolesailBootReceiver"
    }
    
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == "android.intent.action.QUICKBOOT_POWERON" ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            
            val pendingResult = goAsync()
            
            Thread {
                try {
                    val accountManager = AccountManager.get(context)
                    val accounts = accountManager.getAccountsByType(MainApp.getAccountType(context))
                    
                    for (account in accounts) {
                        if (HolesailAccountHelper.isHolesailAccount(context, account)) {
                            val holesailKey = HolesailAccountHelper.getHolesailKey(context, account)!!
                            val manager = HolesailManager.getInstance(context)
                            
                            when (val result = manager.startTunnel(holesailKey)) {
                                is HolesailManager.TunnelResult.Success -> {
                                    HolesailTunnelService.start(context, holesailKey)
                                }
                                is HolesailManager.TunnelResult.Error -> {
                                    Log.e(TAG, "Failed to start tunnel at boot: ${result.message}")
                                }
                            }
                            break // Only one tunnel needed
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error starting Holesail tunnel at boot", e)
                } finally {
                    pendingResult.finish()
                }
            }.start()
        }
    }
}
