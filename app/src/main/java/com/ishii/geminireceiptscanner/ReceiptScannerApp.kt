package com.ishii.geminireceiptscanner

import android.app.Application
import android.content.Context
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import com.ishii.geminireceiptscanner.data.ReceiptRepository

class ReceiptScannerApp : Application(), ImageLoaderFactory {

    lateinit var repository: ReceiptRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = ReceiptRepository(this)
        repository.imageProcessor.cleanupOrphanedCaptures()
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            .crossfade(false)
            .build()
    }

    companion object {
        fun getRepository(context: Context): ReceiptRepository {
            val app = context.applicationContext as? ReceiptScannerApp
            return app?.repository ?: ReceiptRepository(context.applicationContext)
        }
    }
}
