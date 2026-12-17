package com.ishii.geminireceiptscanner

import android.app.Application
import android.content.Context
import com.ishii.geminireceiptscanner.data.ReceiptRepository

class ReceiptScannerApp : Application() {

    lateinit var repository: ReceiptRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = ReceiptRepository(this)
        repository.imageProcessor.cleanupOrphanedCaptures()
    }

    companion object {
        fun getRepository(context: Context): ReceiptRepository {
            val app = context.applicationContext as? ReceiptScannerApp
            return app?.repository ?: ReceiptRepository(context.applicationContext)
        }
    }
}
