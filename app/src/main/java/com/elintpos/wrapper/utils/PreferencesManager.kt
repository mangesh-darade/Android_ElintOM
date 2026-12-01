package com.elintpos.wrapper.utils

import android.content.Context
import android.content.SharedPreferences

/**
 * Centralized preferences manager for the application
 * 
 * Provides type-safe access to SharedPreferences and prevents
 * typos in preference keys.
 */
class PreferencesManager(private val context: Context) {
    
    private val prefs: SharedPreferences = context.getSharedPreferences(
        PREFS_NAME, 
        Context.MODE_PRIVATE
    )
    
    companion object {
        private const val PREFS_NAME = "settings"
        
        // Setup preferences
        private const val KEY_SETUP_COMPLETED = "is_setup_completed"
        private const val KEY_CUSTOMER_NAME = "customer_name"
        private const val KEY_MOBILE_NUMBER = "mobile_number"
        private const val KEY_SELECTED_DOMAIN = "selected_domain"
        private const val KEY_SELECTED_DOMAIN_NAME = "selected_domain_name"
        private const val KEY_FOOTER_TEXT = "footer_text"
        private const val KEY_PRINTER_CONFIGURED = "printer_configured"

        // Superadmin merchant pairing (android_code → merchants.url)
        private const val KEY_ANDROID_CODE = "android_code"
        private const val KEY_MERCHANT_CODE = "merchant_code"
        private const val KEY_MERCHANT_NAME = "merchant_name"
        private const val KEY_MERCHANT_PAIRED = "merchant_paired"
        private const val KEY_PAIRING_HOST_URL = "pairing_host_url"
        private const val KEY_PAIRING_APP_TYPE = "pairing_app_type"
        
        // Session preferences
        private const val KEY_IS_LOGGED_IN = "is_logged_in"
        private const val KEY_LAST_ACTIVITY_TIME = "last_activity_time"
        private const val KEY_SESSION_TIMEOUT_MS = "session_timeout_ms"
        
        // App behavior preferences
        private const val KEY_AUTO_START_ENABLED = "auto_start_enabled"
        private const val KEY_KIOSK_ENABLED = "kiosk_enabled"
        
        // URL preferences
        private const val KEY_APP_URL = "app_url"
        private const val KEY_SETTINGS_BACKUP_JSON = "settings_backup_json"
        
        // UI preferences
        private const val KEY_SHOW_PRINT_DIALOG = "show_print_dialog"
        private const val KEY_SETTINGS_BUTTON_X = "settings_button_x"
        private const val KEY_SETTINGS_BUTTON_Y = "settings_button_y"
        private const val KEY_ADMIN_PIN = "admin_pin"
        private const val KEY_PRINT_TOP_GAP = "print_top_gap_dots"
        private const val KEY_PRINT_BOTTOM_GAP = "print_bottom_gap_dots"
        private const val KEY_PRINT_CUT_MODE = "print_cut_mode"
        private const val KEY_PRINT_DENSITY = "print_density"
        const val DEFAULT_PRINT_TOP_GAP = 8
        const val DEFAULT_PRINT_BOTTOM_GAP = 20
        const val MAX_PRINT_TOP_GAP = 48
        const val MAX_PRINT_BOTTOM_GAP = 120
    }
    
    // Setup preferences
    var isSetupCompleted: Boolean
        get() = prefs.getBoolean(KEY_SETUP_COMPLETED, false)
        set(value) = prefs.edit().putBoolean(KEY_SETUP_COMPLETED, value).apply()
    
    var customerName: String?
        get() = prefs.getString(KEY_CUSTOMER_NAME, null)
        set(value) = prefs.edit().putString(KEY_CUSTOMER_NAME, value).apply()
    
    var mobileNumber: String?
        get() = prefs.getString(KEY_MOBILE_NUMBER, null)
        set(value) = prefs.edit().putString(KEY_MOBILE_NUMBER, value).apply()
    
    var selectedDomain: String?
        get() = prefs.getString(KEY_SELECTED_DOMAIN, null)
        set(value) = prefs.edit().putString(KEY_SELECTED_DOMAIN, value).apply()
    
    var selectedDomainName: String?
        get() = prefs.getString(KEY_SELECTED_DOMAIN_NAME, null)
        set(value) = prefs.edit().putString(KEY_SELECTED_DOMAIN_NAME, value).apply()
    
    var footerText: String?
        get() = prefs.getString(KEY_FOOTER_TEXT, null)
        set(value) = prefs.edit().putString(KEY_FOOTER_TEXT, value).apply()
    
    var isPrinterConfigured: Boolean
        get() = prefs.getBoolean(KEY_PRINTER_CONFIGURED, false)
        set(value) = prefs.edit().putBoolean(KEY_PRINTER_CONFIGURED, value).apply()

    /** Superadmin device pairing code (android_code / order_taking_code) */
    var androidCode: String?
        get() = prefs.getString(KEY_ANDROID_CODE, null)
        set(value) = prefs.edit().putString(KEY_ANDROID_CODE, value).apply()

    /** Merchant subdomain code returned by pairing API (merchants.code) */
    var merchantCode: String?
        get() = prefs.getString(KEY_MERCHANT_CODE, null)
        set(value) = prefs.edit().putString(KEY_MERCHANT_CODE, value).apply()

    /** Merchant display name from pairing API */
    var merchantName: String?
        get() = prefs.getString(KEY_MERCHANT_NAME, null)
        set(value) = prefs.edit().putString(KEY_MERCHANT_NAME, value).apply()

    var isMerchantPaired: Boolean
        get() = prefs.getBoolean(KEY_MERCHANT_PAIRED, false)
        set(value) = prefs.edit().putBoolean(KEY_MERCHANT_PAIRED, value).apply()

    /** Superadmin base URL override; blank → AppConfig.Network.PAIRING_HOST_URL */
    var pairingHostUrl: String?
        get() = prefs.getString(KEY_PAIRING_HOST_URL, null)
        set(value) = prefs.edit().putString(KEY_PAIRING_HOST_URL, value).apply()

    var pairingAppType: String
        get() = prefs.getString(KEY_PAIRING_APP_TYPE, com.elintpos.wrapper.config.AppConfig.Network.PAIRING_APP_TYPE)
            ?: com.elintpos.wrapper.config.AppConfig.Network.PAIRING_APP_TYPE
        set(value) = prefs.edit().putString(KEY_PAIRING_APP_TYPE, value).apply()

    /**
     * Superadmin host for pairing. Always prefers production
     * https://superadmin.elintom.us/ — clears stale local WAMP overrides (10.0.2.2 / eliteform).
     */
    fun resolvedPairingHostUrl(): String {
        val production = com.elintpos.wrapper.config.AppConfig.Network.PAIRING_HOST_URL
        val saved = pairingHostUrl?.trim().orEmpty()
        if (saved.isBlank()) {
            return production
        }
        val lower = saved.lowercase()
        val isStaleLocal = lower.contains("10.0.2.2") ||
            lower.contains("127.0.0.1") ||
            lower.contains("localhost") ||
            lower.contains("eliteform") ||
            lower.contains("elintom_superadmin")
        if (isStaleLocal) {
            pairingHostUrl = production
            return production
        }
        return if (saved.endsWith("/")) saved else "$saved/"
    }

    /**
     * Persist Superadmin pairing success in one atomic edit (host + store URL + codes).
     */
    fun saveMerchantPairing(
        storeUrl: String,
        androidCodeValue: String,
        merchantCodeValue: String,
        merchantNameValue: String,
        appType: String = com.elintpos.wrapper.config.AppConfig.Network.PAIRING_APP_TYPE,
        pairingHost: String? = null
    ) {
        val url = storeUrl.trim().let { if (it.endsWith("/")) it else "$it/" }
        val editor = prefs.edit()
            .putString(KEY_SELECTED_DOMAIN, url)
            .putString(KEY_SELECTED_DOMAIN_NAME, merchantNameValue)
            .putString(KEY_APP_URL, url)
            .putString(KEY_ANDROID_CODE, androidCodeValue.trim())
            .putString(KEY_MERCHANT_CODE, merchantCodeValue.trim())
            .putString(KEY_MERCHANT_NAME, merchantNameValue.trim())
            .putString(KEY_PAIRING_APP_TYPE, appType)
            .putBoolean(KEY_MERCHANT_PAIRED, true)
            .putBoolean(KEY_SETUP_COMPLETED, true)
        if (!pairingHost.isNullOrBlank()) {
            val host = pairingHost.trim().let { if (it.endsWith("/")) it else "$it/" }
            editor.putString(KEY_PAIRING_HOST_URL, host)
        }
        editor.apply()
    }

    /**
     * True only after real Superadmin pairing (android_code + store URL).
     * Legacy hardcoded selected_domain alone does NOT count — forces re-pair.
     */
    fun hasMerchantConnection(): Boolean {
        val domain = selectedDomain
        val code = androidCode
        if (domain.isNullOrBlank() || code.isNullOrBlank()) return false
        return domain.startsWith("http://") || domain.startsWith("https://")
    }

    /** Clear store pairing so Splash shows MerchantCodeSetup again. */
    fun clearMerchantPairing() {
        prefs.edit()
            .remove(KEY_SELECTED_DOMAIN)
            .remove(KEY_SELECTED_DOMAIN_NAME)
            .remove(KEY_APP_URL)
            .remove(KEY_ANDROID_CODE)
            .remove(KEY_MERCHANT_CODE)
            .remove(KEY_MERCHANT_NAME)
            .putBoolean(KEY_MERCHANT_PAIRED, false)
            .putBoolean(KEY_SETUP_COMPLETED, false)
            .apply()
    }
    
    // Session preferences
    var isLoggedIn: Boolean
        get() = prefs.getBoolean(KEY_IS_LOGGED_IN, false)
        set(value) = prefs.edit().putBoolean(KEY_IS_LOGGED_IN, value).apply()
    
    var lastActivityTime: Long
        get() = prefs.getLong(KEY_LAST_ACTIVITY_TIME, System.currentTimeMillis())
        set(value) = prefs.edit().putLong(KEY_LAST_ACTIVITY_TIME, value).apply()
    
    var sessionTimeoutMs: Long
        get() = prefs.getLong(KEY_SESSION_TIMEOUT_MS, com.elintpos.wrapper.config.AppConfig.Session.DEFAULT_TIMEOUT_MS)
        set(value) = prefs.edit().putLong(KEY_SESSION_TIMEOUT_MS, value).apply()
    
    // App behavior preferences
    var autoStartEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_START_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_START_ENABLED, value).apply()
    
    var kioskEnabled: Boolean
        get() = prefs.getBoolean(KEY_KIOSK_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_KIOSK_ENABLED, value).apply()
    
    // URL preferences
    var appUrl: String?
        get() = prefs.getString(KEY_APP_URL, null)
        set(value) = prefs.edit().putString(KEY_APP_URL, value).apply()
    
    var settingsBackupJson: String?
        get() = prefs.getString(KEY_SETTINGS_BACKUP_JSON, null)
        set(value) = prefs.edit().putString(KEY_SETTINGS_BACKUP_JSON, value).apply()
    
    // UI preferences
    var showPrintDialog: Boolean
        get() = prefs.getBoolean(KEY_SHOW_PRINT_DIALOG, false)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_PRINT_DIALOG, value).apply()
    
    var settingsButtonX: Float
        get() = prefs.getFloat(KEY_SETTINGS_BUTTON_X, -1f)
        set(value) = prefs.edit().putFloat(KEY_SETTINGS_BUTTON_X, value).apply()
    
    var settingsButtonY: Float
        get() = prefs.getFloat(KEY_SETTINGS_BUTTON_Y, -1f)
        set(value) = prefs.edit().putFloat(KEY_SETTINGS_BUTTON_Y, value).apply()
    
    /** Empty until set — do not ship a default guessable PIN. */
    var adminPin: String
        get() = prefs.getString(KEY_ADMIN_PIN, "") ?: ""
        set(value) = prefs.edit().putString(KEY_ADMIN_PIN, value).apply()

    fun hasAdminPin(): Boolean = adminPin.isNotBlank()

    var printTopGapDots: Int
        get() = prefs.getInt(KEY_PRINT_TOP_GAP, DEFAULT_PRINT_TOP_GAP).coerceIn(0, MAX_PRINT_TOP_GAP)
        set(value) = prefs.edit().putInt(KEY_PRINT_TOP_GAP, value.coerceIn(0, MAX_PRINT_TOP_GAP)).apply()

    var printBottomGapDots: Int
        get() = prefs.getInt(KEY_PRINT_BOTTOM_GAP, DEFAULT_PRINT_BOTTOM_GAP).coerceIn(0, MAX_PRINT_BOTTOM_GAP)
        set(value) = prefs.edit().putInt(KEY_PRINT_BOTTOM_GAP, value.coerceIn(0, MAX_PRINT_BOTTOM_GAP)).apply()

    var printCutMode: String
        get() = prefs.getString(KEY_PRINT_CUT_MODE, "full_cut") ?: "full_cut"
        set(value) = prefs.edit().putString(KEY_PRINT_CUT_MODE, value).apply()

    /** TecMI K8 print darkness, 1..4 (ICOD setPrintDensity). 0 = leave printer default. */
    var printDensity: Int
        get() = prefs.getInt(KEY_PRINT_DENSITY, 0).coerceIn(0, 4)
        set(value) = prefs.edit().putInt(KEY_PRINT_DENSITY, value.coerceIn(0, 4)).apply()
    
    /**
     * Clear all preferences (use with caution)
     */
    fun clearAll() {
        prefs.edit().clear().apply()
    }
    
    /**
     * Clear session-related preferences only
     */
    fun clearSession() {
        prefs.edit()
            .remove(KEY_IS_LOGGED_IN)
            .remove(KEY_LAST_ACTIVITY_TIME)
            .apply()
    }
    
    /**
     * Get the base URL from saved domain preference or use default
     */
    fun getBaseUrl(): String {
        val savedDomain = selectedDomain
        return if (!savedDomain.isNullOrBlank()) {
            if (savedDomain.startsWith("http://") || savedDomain.startsWith("https://")) {
                savedDomain.trimEnd('/') + "/"
            } else {
                "https://${savedDomain.trimEnd('/')}/"
            }
        } else {
            ""
        }
    }
    
    /**
     * Get the base domain (without scheme or path) from saved preference or use default
     */
    fun getBaseDomain(): String {
        val savedDomain = selectedDomain
        return if (!savedDomain.isNullOrBlank()) {
            try {
                val candidate = if (savedDomain.startsWith("http://") || savedDomain.startsWith("https://")) {
                    android.net.Uri.parse(savedDomain).host
                } else {
                    android.net.Uri.parse("https://$savedDomain").host
                }
                candidate ?: savedDomain.replace(Regex("^https?://"), "").split('/')[0].trimEnd('/')
            } catch (_: Exception) {
                savedDomain.replace(Regex("^https?://"), "").split('/')[0].trimEnd('/')
            }
        } else {
            ""
        }
    }
}

