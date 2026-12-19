package com.example.calllogbackup

import android.Manifest
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

/** First-launch screen that explains the permissions before the system dialog appears. */
class RationaleActivity : AppCompatActivity() {

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                Prefs.setRationaleDone(this)
                finish()
            } else {
                findViewById<TextView>(R.id.tvDenied).visibility = View.VISIBLE
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_rationale)
        findViewById<android.view.View>(R.id.rootLayout).applySystemBarInsets()
        findViewById<Button>(R.id.btnContinue).setOnClickListener {
            // INTERNET is a normal permission granted at install time; only the call log needs a dialog.
            permissionLauncher.launch(Manifest.permission.READ_CALL_LOG)
        }
    }
}
