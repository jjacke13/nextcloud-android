/*
 * Nextcloud - Android Client
 *
 * SPDX-FileCopyrightText: 2026 Holesail Integration
 * SPDX-License-Identifier: AGPL-3.0-or-later OR GPL-2.0-only
 */
package com.owncloud.android.holesail

/**
 * Parses and validates Holesail P2P connection URLs (hs:// scheme).
 * URLs starting with hs://s000 are secure; hs://0000 are insecure.
 */
object HolesailUrlUtils {
    
    private const val HOLESAIL_SCHEME = "hs://"
    private const val SECURE_PREFIX = "s"
    private const val INSECURE_PREFIX = "0"
    
    /**
     * Data class representing a parsed Holesail URL
     */
    data class HolesailUrl(
        val fullKey: String,      // The complete hs:// URL
        val keyPart: String,      // Just the key portion without scheme
        val isSecure: Boolean     // Whether this is a secure (s000) connection
    )
    
    /**
     * Checks if a URL is a Holesail URL (starts with hs://)
     */
    fun isHolesailUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return url.trim().lowercase().startsWith(HOLESAIL_SCHEME)
    }
    
    /**
     * Parses a Holesail URL and returns its components
     * 
     * @param url The Holesail URL to parse (e.g., "hs://s000abc123...")
     * @return HolesailUrl object if valid, null otherwise
     */
    fun parseHolesailUrl(url: String?): HolesailUrl? {
        if (!isHolesailUrl(url)) return null
        
        val trimmedUrl = url!!.trim()
        val keyPart = trimmedUrl.substring(HOLESAIL_SCHEME.length)
        
        if (keyPart.isEmpty()) return null
        
        // Determine if secure based on first character
        // hs://s000... = secure
        // hs://0000... = insecure
        val isSecure = keyPart.startsWith(SECURE_PREFIX)
        
        return HolesailUrl(
            fullKey = trimmedUrl,
            keyPart = keyPart,
            isSecure = isSecure
        )
    }
    
    /**
     * Extracts just the key portion from a Holesail URL
     */
    fun extractKey(url: String?): String? {
        return parseHolesailUrl(url)?.keyPart
    }
    
    /**
     * Validates a Holesail URL format
     * 
     * @param url The URL to validate
     * @return true if the URL is a valid Holesail URL
     */
    fun isValidHolesailUrl(url: String?): Boolean {
        val parsed = parseHolesailUrl(url) ?: return false
        
        // Key should have minimum length (prefix + some key data)
        // Holesail keys are typically 64 hex characters plus the 4-char prefix
        return parsed.keyPart.length >= 8
    }
    
    /**
     * Creates a Holesail URL from a key
     * 
     * @param key The key portion (with or without hs:// prefix)
     * @return A properly formatted hs:// URL
     */
    fun createHolesailUrl(key: String): String {
        val trimmedKey = key.trim()
        return if (trimmedKey.lowercase().startsWith(HOLESAIL_SCHEME)) {
            trimmedKey
        } else {
            "$HOLESAIL_SCHEME$trimmedKey"
        }
    }
    
    /**
     * Gets a display-safe version of the Holesail URL (truncated for UI display)
     */
    fun getDisplayKey(url: String?, maxLength: Int = 20): String {
        val parsed = parseHolesailUrl(url) ?: return url ?: ""
        val key = parsed.keyPart
        
        return if (key.length <= maxLength) {
            "hs://${key}"
        } else {
            "hs://${key.take(maxLength)}..."
        }
    }
    
    /**
     * Determines if the connection should use secure mode
     */
    fun isSecureConnection(url: String?): Boolean {
        return parseHolesailUrl(url)?.isSecure ?: false
    }
}
