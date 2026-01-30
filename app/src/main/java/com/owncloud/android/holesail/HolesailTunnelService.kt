/*
 * Nextcloud - Android Client
 *
 * SPDX-FileCopyrightText: 2026 Holesail Integration
 * SPDX-License-Identifier: AGPL-3.0-or-later OR GPL-2.0-only
 */
package com.owncloud.android.holesail

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.owncloud.android.R
import com.owncloud.android.ui.activity.FileDisplayActivity

/**
 * Foreground service that keeps Holesail P2P tunnels alive.
 * Prevents Android from killing the tunnel process when the app is backgrounded.
 */
class HolesailTunnelService : Service() {
    
    companion object {
        private const val NOTIFICATION_CHANNEL_ID = "holesail_tunnel_channel"
        private const val NOTIFICATION_ID = 42001
        private const val ACTION_START = "com.owncloud.android.holesail.START"
        private const val ACTION_STOP = "com.owncloud.android.holesail.STOP"
        private const val EXTRA_HOLESAIL_KEY = "holesail_key"
        
        fun start(context: Context, holesailKey: String) {
            val intent = Intent(context, HolesailTunnelService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_HOLESAIL_KEY, holesailKey)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
        
        fun stop(context: Context) {
            context.startService(Intent(context, HolesailTunnelService::class.java).apply {
                action = ACTION_STOP
            })
        }
    }
    
    private val binder = LocalBinder()
    private var activeKeys = mutableSetOf<String>()
    
    inner class LocalBinder : Binder() {
        fun getService(): HolesailTunnelService = this@HolesailTunnelService
    }
    
    override fun onBind(intent: Intent?): IBinder = binder
    
    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }
    
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, createNotification())
        
        when (intent?.action) {
            ACTION_START -> intent.getStringExtra(EXTRA_HOLESAIL_KEY)?.let { activeKeys.add(it) }
            ACTION_STOP -> stopTunnelsAndService()
        }
        
        return START_STICKY
    }
    
    override fun onDestroy() {
        HolesailManager.getInstance(this).stopAllTunnels()
        super.onDestroy()
    }
    
    private fun stopTunnelsAndService() {
        HolesailManager.getInstance(this).stopAllTunnels()
        activeKeys.clear()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
    
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                getString(R.string.holesail_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.holesail_notification_channel_description)
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
    
    private fun createNotification(): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, FileDisplayActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, HolesailTunnelService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        
        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setContentTitle(getString(R.string.holesail_notification_title))
            .setContentText(getString(R.string.holesail_notification_text))
            .setSmallIcon(R.drawable.notification_icon)
            .setContentIntent(pendingIntent)
            .addAction(R.drawable.ic_close, getString(R.string.holesail_notification_disconnect), stopIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }
    
    fun getActiveTunnelCount(): Int = HolesailManager.getInstance(this).getActiveTunnelCount()
    
    fun isTunnelActive(key: String): Boolean = HolesailManager.getInstance(this).isTunnelActive(key)
}
