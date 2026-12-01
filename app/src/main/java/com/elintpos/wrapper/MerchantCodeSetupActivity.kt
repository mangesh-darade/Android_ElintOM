package com.elintpos.wrapper

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.elintpos.wrapper.api.MerchantPairingApiService
import com.elintpos.wrapper.config.AppConfig
import com.elintpos.wrapper.utils.NetworkUtils
import com.elintpos.wrapper.utils.PreferencesManager
import kotlinx.coroutines.launch

/**
 * First-run (or re-pair) screen: enter Superadmin merchant Android code,
 * resolve merchants.url, save, then continue to printer setup / MainActivity.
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
    private lateinit var connectButton: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView

    private val appTypeLabels = listOf("Attendance / POS (android_code)", "Order Taking (order_taking_code)")
    private val appTypeValues = listOf("attendance", "order_taking")

    private var isRepairMode = false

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

        appTypeSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            appTypeLabels
        )
        val savedApp = prefs.pairingAppType
        appTypeSpinner.setSelection(if (savedApp == "order_taking") 1 else 0)

        pairingHostEditText.setText(prefs.resolvedPairingHostUrl())
        prefs.androidCode?.let { merchantCodeEditText.setText(it) }

        if (isRepairMode && prefs.hasMerchantConnection()) {
            statusText.text = "Current store: ${prefs.merchantName ?: prefs.merchantCode ?: prefs.selectedDomain}"
            statusText.setTextColor(0xFF1A5F66.toInt())
            statusText.visibility = View.VISIBLE
            connectButton.text = "Reconnect Store"
        }

        merchantCodeEditText.addTextChangedListener(simpleWatcher {
            merchantCodeErrorText.visibility = View.GONE
        })
        pairingHostEditText.addTextChangedListener(simpleWatcher {
            pairingHostErrorText.visibility = View.GONE
        })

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
        merchantCodeErrorText.visibility = View.GONE
        pairingHostErrorText.visibility = View.GONE

        if (!NetworkUtils.isInternetAvailable(this)) {
            // VALIDATED can fail on local LAN without upstream internet — still allow WiFi/LAN
            if (!NetworkUtils.isWifiConnected(this) && !NetworkUtils.isMobileDataConnected(this)) {
                showError("No network connection. Connect to Wi‑Fi or mobile data.")
                return
            }
        }

        val code = merchantCodeEditText.text.toString().trim()
        if (code.length < 3) {
            merchantCodeErrorText.text = "Merchant code is required"
            merchantCodeErrorText.visibility = View.VISIBLE
            merchantCodeEditText.requestFocus()
            return
        }
        if (!code.matches(Regex("^[A-Za-z0-9_-]{3,64}$"))) {
            merchantCodeErrorText.text = "Invalid merchant code format"
            merchantCodeErrorText.visibility = View.VISIBLE
            merchantCodeEditText.requestFocus()
            return
        }

        val hostRaw = pairingHostEditText.text.toString().trim().ifBlank {
            AppConfig.Network.PAIRING_HOST_URL
        }
        val host = MerchantPairingApiService.validatePairingHost(hostRaw)
        if (host == null) {
            pairingHostErrorText.text = "Invalid Superadmin URL. Use http:// or https://"
            pairingHostErrorText.visibility = View.VISIBLE
            pairingHostEditText.requestFocus()
            return
        }

        val appType = appTypeValues.getOrElse(appTypeSpinner.selectedItemPosition) { "attendance" }

        prefs.pairingHostUrl = host
        prefs.pairingAppType = appType

        setLoading(true)
        statusText.visibility = View.GONE

        lifecycleScope.launch {
            when (val result = pairingApi.resolveMerchantUrl(code, appType, host)) {
                is MerchantPairingApiService.PairingResult.Success -> {
                    prefs.saveMerchantPairing(
                        storeUrl = result.info.url,
                        androidCodeValue = code,
                        merchantCodeValue = result.info.code,
                        merchantNameValue = result.info.name,
                        appType = result.info.app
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
                    showError(result.message)
                }
            }
        }
    }

    private fun showError(message: String) {
        merchantCodeErrorText.text = message
        merchantCodeErrorText.visibility = View.VISIBLE
        statusText.text = message
        statusText.setTextColor(0xFFA94442.toInt())
        statusText.visibility = View.VISIBLE
    }

    private fun setLoading(loading: Boolean) {
        progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        connectButton.isEnabled = !loading
        merchantCodeEditText.isEnabled = !loading
        pairingHostEditText.isEnabled = !loading
        appTypeSpinner.isEnabled = !loading
    }

    private fun navigateNext() {
        val intent = if (!prefs.isPrinterConfigured) {
            Intent(this, PrinterSetupActivity::class.java)
        } else {
            Intent(this, MainActivity::class.java)
        }
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }
}
