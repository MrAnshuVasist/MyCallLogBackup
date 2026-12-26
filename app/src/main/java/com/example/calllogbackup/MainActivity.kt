package com.example.calllogbackup

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.text.format.DateFormat
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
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
    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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

        bindFields()
        showFrequency()
        // Register the background job so backups run automatically (default: Daily).
        SyncWorker.schedule(this)

        rgFreq.setOnCheckedChangeListener { _, id ->
            val f = when (id) {
                R.id.rbHourly -> Frequency.HOURLY
                R.id.rbDaily -> Frequency.DAILY
                R.id.rb6h -> Frequency.EVERY_6H
                else -> Frequency.MANUAL
            }
            Prefs.setFrequency(this, f)
            SyncWorker.schedule(this)
        }

        btnSync.setOnClickListener { runSync() }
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
