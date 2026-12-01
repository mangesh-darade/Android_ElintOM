package com.elintpos.wrapper

import android.content.Intent
import android.os.Bundle
import android.text.InputFilter
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.google.android.material.button.MaterialButton
import androidx.lifecycle.lifecycleScope
import com.elintpos.wrapper.api.MerchantPairingApiService
import com.elintpos.wrapper.config.AppConfig
import com.elintpos.wrapper.utils.NetworkUtils
import com.elintpos.wrapper.utils.PreferencesManager
import kotlinx.coroutines.launch

/**
 * First-run (or re-pair) screen: enter Superadmin merchant Android code,
 * resolve merchants.url from Superadmin, then open MainActivity (POS login).
 *
 * UI matches "Connect your shop" — Android code field forces ALL CAPS; CONNECT button all caps.
 */
class MerchantCodeSetupActivity : ComponentActivity() {

    companion object {
        const val EXTRA_REPAIR = "extra_repair"
    }

    private lateinit var prefs: PreferencesManager
    private lateinit var pairingApi: MerchantPairingApiService

    private lateinit var merchantCodeEditText: EditText
    private lateinit var merchantCodeErrorText: TextView
    private lateinit var pairingHostEditText: EditText
    private lateinit var pairingHostErrorText: TextView
    private lateinit var appTypeSpinner: Spinner
    private lateinit var connectButton: MaterialButton
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView
    private lateinit var advancedToggle: TextView
    private lateinit var advancedContainer: View

    private val appTypeLabels = listOf("Attendance / POS (android_code)", "Order Taking (order_taking_code)")
    private val appTypeValues = listOf("attendance", "order_taking")

    private var isRepairMode = false
    private var advancedOpen = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_merchant_code_setup)

        prefs = PreferencesManager(this)
        pairingApi = MerchantPairingApiService()
        isRepairMode = intent.getBooleanExtra(EXTRA_REPAIR, false)

        merchantCodeEditText = findViewById(R.id.merchantCodeEditText)
        merchantCodeErrorText = findViewById(R.id.merchantCodeErrorText)
        pairingHostEditText = findViewById(R.id.pairingHostEditText)
        pairingHostErrorText = findViewById(R.id.pairingHostErrorText)
        appTypeSpinner = findViewById(R.id.appTypeSpinner)
        connectButton = findViewById(R.id.connectButton)
        progressBar = findViewById(R.id.progressBar)
        statusText = findViewById(R.id.statusText)
        advancedToggle = findViewById(R.id.advancedToggle)
        advancedContainer = findViewById(R.id.advancedContainer)

        // Force merchant / Android code to ALL CAPS while typing
        merchantCodeEditText.filters = arrayOf(
            InputFilter.AllCaps(),
            InputFilter.LengthFilter(64)
        )

        appTypeSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            appTypeLabels
        )
        val savedApp = prefs.pairingAppType
        appTypeSpinner.setSelection(if (savedApp == "order_taking") 1 else 0)

        // Always show production Superadmin (migrates old 10.0.2.2 prefs)
        pairingHostEditText.setText(prefs.resolvedPairingHostUrl())
        prefs.androidCode?.let { merchantCodeEditText.setText(it.uppercase()) }

        connectButton.text = "CONNECT"
        if (isRepairMode && prefs.hasMerchantConnection()) {
            statusText.text = "Current store: ${prefs.merchantName ?: prefs.merchantCode ?: prefs.selectedDomain}"
            statusText.setTextColor(0xFF1A5F66.toInt())
            statusText.visibility = View.VISIBLE
            connectButton.text = "RECONNECT"
        }

        advancedToggle.setOnClickListener {
            if (advancedOpen) {
                advancedOpen = false
                advancedContainer.visibility = View.GONE
                advancedToggle.text = "Advanced"
            } else {
                pairingHostEditText.setText(normalizePairingHost(pairingHostEditText.text.toString()))
                openAdvanced()
            }
        }

        merchantCodeEditText.addTextChangedListener(simpleWatcher {
            merchantCodeErrorText.visibility = View.GONE
        })
        pairingHostEditText.addTextChangedListener(simpleWatcher {
            pairingHostErrorText.visibility = View.GONE
        })

        // Keyboard Done / Enter → same as CONNECT (Superadmin URL → login)
        merchantCodeEditText.imeOptions = EditorInfo.IME_ACTION_DONE
        merchantCodeEditText.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                connectStore()
                true
            } else {
                false
            }
        }

        connectButton.setOnClickListener { connectStore() }
    }

    private fun simpleWatcher(onChange: () -> Unit) = object : android.text.TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: android.text.Editable?) {
            onChange()
        }
    }

    private fun connectStore() {
        if (!connectButton.isEnabled) return

        merchantCodeErrorText.visibility = View.GONE
        pairingHostErrorText.visibility = View.GONE
        statusText.visibility = View.GONE

        // Block double-tap immediately
        setLoading(true)

        // Allow Wi‑Fi / mobile / ethernet / any active network (local WAMP may lack "validated" internet)
        if (!NetworkUtils.isInternetAvailable(this) &&
            !NetworkUtils.isWifiConnected(this) &&
            !NetworkUtils.isMobileDataConnected(this) &&
            !NetworkUtils.hasActiveNetwork(this)
        ) {
            setLoading(false)
            showStatusError("No network connection. Connect to Wi‑Fi, ethernet, or mobile data.")
            return
        }

        val code = merchantCodeEditText.text.toString().trim().uppercase()
        merchantCodeEditText.setText(code)
        merchantCodeEditText.setSelection(code.length)

        if (code.length < 3) {
            setLoading(false)
            merchantCodeErrorText.text = "Android code is required"
            merchantCodeErrorText.visibility = View.VISIBLE
            merchantCodeEditText.requestFocus()
            return
        }
        if (!code.matches(Regex("^[A-Z0-9_-]{3,64}$"))) {
            setLoading(false)
            merchantCodeErrorText.text = "Invalid Android code format"
            merchantCodeErrorText.visibility = View.VISIBLE
            merchantCodeEditText.requestFocus()
            return
        }

        val hostRaw = normalizePairingHost(
            pairingHostEditText.text.toString().trim().ifBlank {
                AppConfig.Network.PAIRING_HOST_URL
            }
        )
        pairingHostEditText.setText(hostRaw)
        val host = MerchantPairingApiService.validatePairingHost(hostRaw)
        if (host == null) {
            setLoading(false)
            openAdvanced()
            pairingHostErrorText.text = "Invalid Superadmin URL. Use http:// or https://"
            pairingHostErrorText.visibility = View.VISIBLE
            pairingHostEditText.requestFocus()
            return
        }

        val appType = appTypeValues.getOrElse(appTypeSpinner.selectedItemPosition) { "attendance" }

        lifecycleScope.launch {
            when (val result = pairingApi.resolveMerchantUrl(code, appType, host)) {
                is MerchantPairingApiService.PairingResult.Success -> {
                    // One atomic prefs write after successful pairing
                    prefs.saveMerchantPairing(
                        storeUrl = result.info.url,
                        androidCodeValue = code,
                        merchantCodeValue = result.info.code,
                        merchantNameValue = result.info.name,
                        appType = result.info.app,
                        pairingHost = host
                    )
                    setLoading(false)
                    statusText.text = "Connected: ${result.info.name.ifBlank { result.info.code }}"
                    statusText.setTextColor(0xFF1A5F66.toInt())
                    statusText.visibility = View.VISIBLE
                    Toast.makeText(
                        this@MerchantCodeSetupActivity,
                        "Store connected",
                        Toast.LENGTH_SHORT
                    ).show()
                    navigateNext()
                }
                is MerchantPairingApiService.PairingResult.Error -> {
                    setLoading(false)
                    val msg = result.message
                    val looksLikeHost = msg.contains("Superadmin", ignoreCase = true) ||
                        msg.contains("pairing server", ignoreCase = true) ||
                        msg.contains("WAMP", ignoreCase = true) ||
                        msg.contains("Cannot connect", ignoreCase = true) ||
                        msg.contains("Cannot reach", ignoreCase = true) ||
                        msg.contains("timeout", ignoreCase = true)
                    if (looksLikeHost) {
                        openAdvanced()
                        val tip = if (hostRaw.contains("superadmin.elintom.us", ignoreCase = true)) {
                            "$msg\nCheck internet. Superadmin URL must be:\nhttps://superadmin.elintom.us/"
                        } else {
                            "$msg\nUse production Superadmin:\nhttps://superadmin.elintom.us/"
                        }
                        pairingHostErrorText.text = tip
                        pairingHostErrorText.visibility = View.VISIBLE
                        // Don't also put long host errors under Android code field
                        showStatusError(msg)
                    } else {
                        merchantCodeErrorText.text = msg
                        merchantCodeErrorText.visibility = View.VISIBLE
                        showStatusError(msg)
                    }
                }
            }
        }
    }

    private fun showStatusError(message: String) {
        statusText.text = message
        statusText.setTextColor(0xFFA94442.toInt())
        statusText.visibility = View.VISIBLE
    }

    private fun openAdvanced() {
        if (!advancedOpen) {
            advancedOpen = true
            advancedContainer.visibility = View.VISIBLE
            advancedToggle.text = "Hide advanced"
        }
        advancedContainer.post {
            var p: View? = advancedContainer
            while (p != null && p !is android.widget.ScrollView) {
                p = p.parent as? View
            }
            (p as? android.widget.ScrollView)?.fullScroll(View.FOCUS_DOWN)
        }
    }

    /**
     * Normalize host; blank / local WAMP leftovers → production Superadmin.
     */
    private fun normalizePairingHost(raw: String): String {
        var h = raw.trim()
        if (h.isBlank()) return AppConfig.Network.PAIRING_HOST_URL
        val lower = h.lowercase()
        if (lower.contains("10.0.2.2") ||
            lower.contains("127.0.0.1") ||
            lower.contains("localhost") ||
            lower.contains("eliteform") ||
            lower.contains("elintom_superadmin")
        ) {
            return AppConfig.Network.PAIRING_HOST_URL
        }
        if (!h.endsWith("/")) h = "$h/"
        return h
    }

    private fun setLoading(loading: Boolean) {
        progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        connectButton.isEnabled = !loading
        merchantCodeEditText.isEnabled = !loading
        pairingHostEditText.isEnabled = !loading
        appTypeSpinner.isEnabled = !loading
    }

    private fun navigateNext() {
        // After Superadmin returns merchants.url → open POS login in WebView immediately.
        // Printer setup stays available later from settings / PrinterSetup.
        val intent = Intent(this, MainActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }
}
