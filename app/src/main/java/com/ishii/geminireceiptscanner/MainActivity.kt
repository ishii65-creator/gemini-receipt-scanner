package com.ishii.geminireceiptscanner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ishii.geminireceiptscanner.ui.ScannerAppScreen
import com.ishii.geminireceiptscanner.ui.ScannerViewModel
import com.ishii.geminireceiptscanner.ui.theme.GeminiReceiptScannerTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GeminiReceiptScannerTheme {
                val vm: ScannerViewModel = viewModel()
                ScannerAppScreen(viewModel = vm)
            }
        }
    }
}
