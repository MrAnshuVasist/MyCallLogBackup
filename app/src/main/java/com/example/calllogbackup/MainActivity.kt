package com.example.calllogbackup

import android.Manifest
import android.accounts.AccountManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.text.format.DateFormat
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.gms.common.AccountPicker
import java.util.Date
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var etEmail: EditText
    private lateinit var tvAccount: TextView
    private lateinit var tvStatus: TextView
    private lateinit var tvEmpty: TextView
    private lateinit var lvLogs: ListView
    private lateinit var btnSync: Button
    private lateinit var rgFreq: RadioGroup
    private val io = Executors.newSingleThreadExecutor()

    private val pickAccount =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            val name = res.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
            if (res.resultCode == RESULT_OK && name != null) {
                Prefs.setAccount(this, name)
                showAccount()
                // Fetch a token now so Google's consent screen appears here, not in the background.
                runSync(consentOnly = true)
            }
        }

    private val consentLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            tvStatus.text = "Google access updated. Try the action again."
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        findViewById<View>(R.id.rootLayout).applySystemBarInsets()

        etEmail = findViewById(R.id.etEmail)
        tvAccount = findViewById(R.id.tvAccount)
        tvStatus = findViewById(R.id.tvStatus)
        tvEmpty = findViewById(R.id.tvEmpty)
        lvLogs = findViewById(R.id.lvLogs)
        btnSync = findViewById(R.id.btnSync)
        rgFreq = findViewById(R.id.rgFreq)
        updateLauncherButton()

        etEmail.setText(Prefs.getEmail(this))
        showAccount()
        showFrequency()

        findViewById<Button>(R.id.btnAccount).setOnClickListener {
            val intent = AccountPicker.newChooseAccountIntent(
                AccountPicker.AccountChooserOptions.Builder()
                    .setAllowableAccountsTypes(listOf("com.google"))
                    .build()
            )
            pickAccount.launch(intent)
        }

        rgFreq.setOnCheckedChangeListener { _, id ->
            val f = when (id) {
                R.id.rbDaily -> Frequency.DAILY
                R.id.rb6h -> Frequency.EVERY_6H
                else -> Frequency.MANUAL
            }
            Prefs.setFrequency(this, f)
            SyncWorker.schedule(this)
        }

        btnSync.setOnClickListener { runSync(consentOnly = false) }
        findViewById<Button>(R.id.btnClearSent).setOnClickListener {
            confirmClearAppEmails()
        }
        findViewById<Button>(R.id.btnHideApp).setOnClickListener {
            toggleLauncherIcon()
        }
    }

    override fun onStart() {
        super.onStart()
        // Show the rationale screen until the call log permission has been granted once.
        if (!hasCallLogPermission() && !isFinishing) {
            startActivity(Intent(this, RationaleActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        refreshLogs()
    }

    override fun onPause() {
        super.onPause()
        Prefs.setEmail(this, etEmail.text.toString())
    }

    private fun hasCallLogPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG) ==
            PackageManager.PERMISSION_GRANTED

    private fun showAccount() {
        val a = Prefs.getAccount(this)
        tvAccount.text = if (a.isBlank()) getString(R.string.account_none) else a
    }

    private fun showFrequency() {
        rgFreq.check(
            when (Prefs.getFrequency(this)) {
                Frequency.DAILY -> R.id.rbDaily
                Frequency.EVERY_6H -> R.id.rb6h
                Frequency.MANUAL -> R.id.rbManual
            }
        )
    }

    private fun runSync(consentOnly: Boolean) {
        val email = etEmail.text.toString().trim()
        if (!consentOnly) {
            if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                Toast.makeText(this, "Enter a valid destination email", Toast.LENGTH_SHORT).show()
                return
            }
            Prefs.setEmail(this, email)
        }
        btnSync.isEnabled = false
        tvStatus.text = if (consentOnly) "Checking Google access..." else "Syncing..."

        io.execute {
            if (consentOnly) {
                // Only request a token; do not send mail.
                val account = Prefs.getAccount(this)
                var msg: String
                var consent: Intent? = null
                try {
                    GmailSender.getToken(this, account)
                    msg = "Google access OK"
                } catch (e: com.google.android.gms.auth.UserRecoverableAuthException) {
                    consent = e.intent
                    msg = "Approve access in the Google screen"
                } catch (e: Exception) {
                    return@execute runOnUiThread {
                        btnSync.isEnabled = true
                        tvStatus.text = "Google access failed: ${e.message}"
                    }
                }
                runOnUiThread {
                    btnSync.isEnabled = true
                    tvStatus.text = msg
                    consent?.let { consentLauncher.launch(it) }
                }
                return@execute
            }

            val outcome = SyncRunner.run(this)
            runOnUiThread {
                btnSync.isEnabled = true
                when (outcome) {
                    is SyncOutcome.Success -> tvStatus.text = when {
                        outcome.cleanupWarning != null ->
                            getString(R.string.sync_cleanup_warning, outcome.cleanupWarning)
                        outcome.count == 0 -> getString(R.string.sync_no_new_entries)
                        else -> getString(R.string.sync_complete, outcome.count)
                    }
                    is SyncOutcome.Failure -> tvStatus.text = "Failed: ${outcome.message}"
                    is SyncOutcome.NeedsConsent -> {
                        tvStatus.text = "Approve Google access, then tap Sync Now again"
                        outcome.intent?.let { consentLauncher.launch(it) }
                    }
                }
                refreshLogs()
            }
        }
    }

    private fun confirmClearAppEmails() {
        val account = Prefs.getAccount(this)
        if (account.isBlank()) {
            Toast.makeText(this, "Choose a Google account first", Toast.LENGTH_SHORT).show()
            return
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.clear_sent_confirm_title)
            .setMessage(R.string.clear_sent_confirm_message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.clear_sent_confirm_button) { _, _ ->
                clearAppEmails(account)
            }
            .show()
    }

    private fun clearAppEmails(account: String) {
        val btnClearSent = findViewById<Button>(R.id.btnClearSent)
        btnClearSent.isEnabled = false
        tvStatus.text = getString(R.string.clear_sent_in_progress)
        io.execute {
            try {
                val count = GmailSender.trashAppSentMessages(this, account)
                runOnUiThread {
                    btnClearSent.isEnabled = true
                    tvStatus.text = getString(R.string.clear_sent_complete, count)
                }
            } catch (e: com.google.android.gms.auth.UserRecoverableAuthException) {
                runOnUiThread {
                    btnClearSent.isEnabled = true
                    tvStatus.text = getString(R.string.clear_sent_access_needed)
                    e.intent?.let { consentLauncher.launch(it) }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    btnClearSent.isEnabled = true
                    tvStatus.text = getString(R.string.clear_sent_failed, e.message ?: e.javaClass.simpleName)
                }
            }
        }
    }

    private fun launcherComponent() = ComponentName(packageName, "$packageName.AppLauncher")

    private fun launcherIconIsHidden() =
        packageManager.getComponentEnabledSetting(launcherComponent()) ==
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED

    private fun updateLauncherButton() {
        findViewById<Button>(R.id.btnHideApp).setText(
            if (launcherIconIsHidden()) R.string.btn_show_app_icon else R.string.btn_hide_app_icon
        )
    }

    private fun toggleLauncherIcon() {
        val component = launcherComponent()
        if (launcherIconIsHidden()) {
            packageManager.setComponentEnabledSetting(
                component,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            updateLauncherButton()
            Toast.makeText(this, R.string.app_icon_visible, Toast.LENGTH_SHORT).show()
            return
        }

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.hide_app_confirm_title)
            .setMessage(R.string.hide_app_confirm_message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.hide_app_confirm_button) { _, _ ->
                packageManager.setComponentEnabledSetting(
                    component,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
                Toast.makeText(this, R.string.app_icon_hidden, Toast.LENGTH_LONG).show()
                finish()
            }
            .show()
    }

    private fun refreshLogs() {
        val logs = Prefs.getLogs(this)
        val rows = logs.map {
            val time = DateFormat.format("dd MMM yyyy, HH:mm", Date(it.timestamp))
            val result = if (it.success) "Success" else "Failed"
            val detail = if (it.message == "OK") "" else "\n${it.message}"
            "$time - ${it.count} entries - $result$detail"
        }
        lvLogs.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, rows)
        tvEmpty.visibility = if (rows.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
    }
}
