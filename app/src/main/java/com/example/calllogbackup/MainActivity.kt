package com.example.calllogbackup

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.format.DateFormat
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.card.MaterialCardView
import java.util.Date
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var etEmail: EditText
    private lateinit var etSender: EditText
    private lateinit var etAppPassword: EditText
    private lateinit var tvSenderNote: TextView
    private lateinit var tvStatus: TextView
    private lateinit var tvEmpty: TextView
    private lateinit var llLogs: LinearLayout
    private lateinit var btnSync: Button
    private lateinit var rgFreq: RadioGroup
    private lateinit var cardBattery: MaterialCardView
    private lateinit var tvBattery: TextView
    private lateinit var btnBattery: Button
    private val io = Executors.newSingleThreadExecutor()

    private var uiReady = false
    private var crashShown = false

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            buildUi()
        } catch (t: Throwable) {
            showStartupError(t)
        }
    }

    private fun buildUi() {
        // If the previous run crashed, show the saved trace instead of the normal UI.
        val crashFile = java.io.File(filesDir, App.CRASH_FILE)
        if (crashFile.exists()) {
            val trace = runCatching { crashFile.readText() }.getOrDefault("(could not read crash log)")
            runCatching { crashFile.delete() }
            crashShown = true
            showStartupError(RuntimeException("Previous run crashed:\n$trace"))
            return
        }

        setContentView(R.layout.activity_main)

        findViewById<View>(R.id.rootLayout).applySystemBarInsets()

        etEmail = findViewById(R.id.etEmail)
        etSender = findViewById(R.id.etSender)
        etAppPassword = findViewById(R.id.etAppPassword)
        tvSenderNote = findViewById(R.id.tvSenderNote)
        tvStatus = findViewById(R.id.tvStatus)
        tvEmpty = findViewById(R.id.tvEmpty)
        llLogs = findViewById(R.id.llLogs)
        btnSync = findViewById(R.id.btnSync)
        rgFreq = findViewById(R.id.rgFreq)
        cardBattery = findViewById(R.id.cardBattery)
        tvBattery = findViewById(R.id.tvBattery)
        btnBattery = findViewById(R.id.btnBattery)

        bindFields()
        showFrequency()
        // These must never take the app down, so failures are logged, not thrown.
        runCatching { SyncWorker.schedule(this) }
        runCatching { requestNotificationPermission() }

        btnBattery.setOnClickListener { requestIgnoreBatteryOptimizations() }

        rgFreq.setOnCheckedChangeListener { _, id ->
            val f = when (id) {
                R.id.rbHourly -> Frequency.HOURLY
                R.id.rbDaily -> Frequency.DAILY
                R.id.rb6h -> Frequency.EVERY_6H
                else -> Frequency.MANUAL
            }
            Prefs.setFrequency(this, f)
            runCatching { SyncWorker.schedule(this) }
        }

        btnSync.setOnClickListener { runSync() }
        findViewById<Button>(R.id.btnOpenAppPw).setOnClickListener { openAppPasswordPage() }
        findViewById<Button>(R.id.btnPastePw).setOnClickListener { pasteAppPassword() }
        uiReady = true
    }

    /** If startup fails, show the error on screen instead of crashing, so it can be reported. */
    private fun showStartupError(t: Throwable) {
        val trace = android.util.Log.getStackTraceString(t)
        val tv = TextView(this).apply {
            text = "Startup error — please screenshot this:\n\n$trace"
            setTextIsSelectable(true)
            setPadding(40, 80, 40, 40)
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundColor(0xFF101418.toInt())
            textSize = 12f
        }
        val scroll = android.widget.ScrollView(this).apply { addView(tv) }
        setContentView(scroll)
    }

    private fun openAppPasswordPage() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://myaccount.google.com/apppasswords"))
        runCatching { startActivity(intent) }
            .onFailure { Toast.makeText(this, "No browser found", Toast.LENGTH_SHORT).show() }
    }

    private fun pasteAppPassword() {
        val clip = (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
            .primaryClip
        val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()?.trim()
        if (text.isNullOrBlank()) {
            Toast.makeText(this, R.string.pw_clip_empty, Toast.LENGTH_SHORT).show()
            return
        }
        etAppPassword.setText(text)
        Prefs.setAppPassword(this, text)
        Toast.makeText(this, R.string.pw_pasted, Toast.LENGTH_SHORT).show()
    }

    override fun onStart() {
        super.onStart()
        // Show the rationale screen until the call log permission has been granted once.
        if (!crashShown && !hasCallLogPermission() && !isFinishing) {
            startActivity(Intent(this, RationaleActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        if (!uiReady) return
        runCatching { refreshLogs() }
        runCatching { updateBatteryCard() }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    private fun updateBatteryCard() {
        if (isIgnoringBatteryOptimizations()) {
            tvBattery.text = getString(R.string.battery_ok)
            btnBattery.visibility = View.GONE
        } else {
            tvBattery.text = getString(R.string.battery_help)
            btnBattery.visibility = View.VISIBLE
        }
    }

    private fun requestIgnoreBatteryOptimizations() {
        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                .setData(Uri.parse("package:$packageName"))
            startActivity(intent)
        } catch (e: Exception) {
            // Some OEMs lack this screen; fall back to the general battery settings.
            runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
    }

    override fun onPause() {
        super.onPause()
        saveFields()
    }

    private fun bindFields() {
        etEmail.setText(SmtpConfig.resolve(this).destination)

        if (SmtpConfig.senderBakedIn()) {
            // Credentials ship with the build; show them read-only for transparency.
            etSender.setText(BuildConfig.SENDER_EMAIL)
            etAppPassword.setText("••••••••••••")
            etSender.isEnabled = false
            etAppPassword.isEnabled = false
            findViewById<View>(R.id.llAppPwActions).visibility = View.GONE
            tvSenderNote.text = getString(R.string.sender_note_configured)
        } else {
            etSender.setText(Prefs.getSenderEmail(this))
            etAppPassword.setText(Prefs.getAppPassword(this))
            tvSenderNote.text = getString(R.string.sender_note_howto)
        }
    }

    private fun saveFields() {
        Prefs.setEmail(this, etEmail.text.toString())
        if (!SmtpConfig.senderBakedIn()) {
            Prefs.setSenderEmail(this, etSender.text.toString())
            Prefs.setAppPassword(this, etAppPassword.text.toString())
        }
    }

    private fun hasCallLogPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG) ==
            PackageManager.PERMISSION_GRANTED

    private fun showFrequency() {
        rgFreq.check(
            when (Prefs.getFrequency(this)) {
                Frequency.HOURLY -> R.id.rbHourly
                Frequency.DAILY -> R.id.rbDaily
                Frequency.EVERY_6H -> R.id.rb6h
                Frequency.MANUAL -> R.id.rbManual
            }
        )
    }

    private fun runSync() {
        saveFields()
        val email = etEmail.text.toString().trim()
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            Toast.makeText(this, "Enter a valid destination email", Toast.LENGTH_SHORT).show()
            return
        }

        btnSync.isEnabled = false
        tvStatus.text = getString(R.string.status_syncing)

        io.execute {
            val outcome = SyncRunner.run(this)
            runOnUiThread {
                btnSync.isEnabled = true
                tvStatus.text = when (outcome) {
                    is SyncOutcome.Success -> when (outcome.count) {
                        0 -> getString(R.string.sync_no_new_entries)
                        else -> getString(R.string.sync_complete, outcome.count)
                    }
                    is SyncOutcome.Failure -> getString(R.string.sync_failed, outcome.message)
                }
                refreshLogs()
            }
        }
    }

    private fun refreshLogs() {
        val logs = Prefs.getLogs(this)
        llLogs.removeAllViews()
        val inflater = layoutInflater
        logs.forEach { entry ->
            val row = inflater.inflate(R.layout.item_log, llLogs, false)
            val time = DateFormat.format("dd MMM yyyy, HH:mm", Date(entry.timestamp))
            row.findViewById<TextView>(R.id.tvLogTitle).text =
                if (entry.success) getString(R.string.log_success, entry.count)
                else getString(R.string.log_failed)
            row.findViewById<TextView>(R.id.tvLogTitle).setTextColor(
                ContextCompat.getColor(this, if (entry.success) R.color.success else R.color.danger)
            )
            row.findViewById<TextView>(R.id.tvLogTime).text = time
            val detail = row.findViewById<TextView>(R.id.tvLogDetail)
            if (entry.message.isBlank() || entry.message == "OK") {
                detail.visibility = View.GONE
            } else {
                detail.visibility = View.VISIBLE
                detail.text = entry.message
            }
            llLogs.addView(row)
        }
        tvEmpty.visibility = if (logs.isEmpty()) View.VISIBLE else View.GONE
    }
}
