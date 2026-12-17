package com.ishii.geminireceiptscanner

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ishii.geminireceiptscanner.ui.ScannerAppScreen
import com.ishii.geminireceiptscanner.ui.ScannerViewModel
import com.ishii.geminireceiptscanner.ui.theme.GeminiReceiptScannerTheme

class MainActivity : ComponentActivity() {

    private var openCameraTrigger by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            consumeCameraIntent(intent)
        }
        enableEdgeToEdge()
        setContent {
            GeminiReceiptScannerTheme {
                val vm: ScannerViewModel = viewModel()
                ScannerAppScreen(
                    viewModel = vm,
                    openCameraTrigger = openCameraTrigger
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeCameraIntent(intent)
    }

    private fun consumeCameraIntent(intent: Intent?) {
        if (intent == null) return
        val shouldOpen = intent.action == ACTION_OPEN_CAMERA ||
            intent.getBooleanExtra(EXTRA_OPEN_CAMERA, false)
        if (shouldOpen) {
            openCameraTrigger += 1
            intent.removeExtra(EXTRA_OPEN_CAMERA)
            if (intent.action == ACTION_OPEN_CAMERA) {
                intent.action = Intent.ACTION_MAIN
            }
        }
    }

    companion object {
        const val ACTION_OPEN_CAMERA = "com.ishii.geminireceiptscanner.action.OPEN_CAMERA"
        const val EXTRA_OPEN_CAMERA = "extra_open_camera"

        fun createOpenCameraIntent(context: Context): Intent {
            return Intent(context, MainActivity::class.java).apply {
                action = ACTION_OPEN_CAMERA
                putExtra(EXTRA_OPEN_CAMERA, true)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        }
    }
}
