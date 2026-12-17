package com.ishii.geminireceiptscanner.widget

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.ishii.geminireceiptscanner.MainActivity
import com.ishii.geminireceiptscanner.R
import com.ishii.geminireceiptscanner.data.ReceiptHistoryStore

/**
 * Simple 1x1 (compact) and 2x1 (slim) home screen widget built with Jetpack Glance.
 * - Tap anywhere to directly open the in-app CameraX receipt capture screen.
 * - 1x1 shows the Gemini-kun mini icon and quick capture label.
 * - 2x1 additionally shows today's scanned receipt count ("今日 ◯枚").
 */
class ReceiptScannerWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(COMPACT_SIZE, SLIM_SIZE)
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val todayCount = ReceiptHistoryStore.readTodayCount(context)
        val openCameraAction = actionStartActivity(MainActivity.createOpenCameraIntent(context))

        provideContent {
            GlanceTheme {
                ReceiptScannerWidgetContent(
                    todayCount = todayCount,
                    onCaptureAction = openCameraAction
                )
            }
        }
    }

    companion object {
        private const val TAG = "ReceiptScannerWidget"
        val COMPACT_SIZE = DpSize(56.dp, 56.dp)
        val SLIM_SIZE = DpSize(120.dp, 56.dp)

        suspend fun updateAllWidgets(context: Context) {
            runCatching {
                ReceiptScannerWidget().updateAll(context.applicationContext)
            }.onFailure { ex ->
                Log.w(TAG, "Failed to update Glance widgets", ex)
            }
        }
    }
}

@Composable
private fun ReceiptScannerWidgetContent(
    todayCount: Int,
    onCaptureAction: Action
) {
    val size = LocalSize.current
    val isSlimOrWider = size.width >= 110.dp

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ImageProvider(R.drawable.widget_bg_amber))
            .cornerRadius(22.dp)
            .clickable(onCaptureAction)
            .padding(horizontal = if (isSlimOrWider) 10.dp else 4.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        if (isSlimOrWider) {
            Row(
                modifier = GlanceModifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    provider = ImageProvider(R.drawable.widget_mascot_mini),
                    contentDescription = "ジェミニくん",
                    contentScale = ContentScale.Fit,
                    modifier = GlanceModifier.size(40.dp)
                )
                Spacer(modifier = GlanceModifier.width(8.dp))
                Column(
                    modifier = GlanceModifier.defaultWeight(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "レシート撮影",
                        style = TextStyle(
                            color = ColorProvider(Color(0xFF451A03)),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                    Text(
                        text = "今日 ${todayCount}枚",
                        style = TextStyle(
                            color = ColorProvider(Color(0xFF78350F)),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        maxLines = 1
                    )
                }
                Spacer(modifier = GlanceModifier.width(6.dp))
                Box(
                    modifier = GlanceModifier
                        .size(30.dp)
                        .background(ImageProvider(R.drawable.widget_pill_white))
                        .cornerRadius(15.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_camera),
                        contentDescription = "カメラを起動",
                        modifier = GlanceModifier.size(18.dp)
                    )
                }
            }
        } else {
            Column(
                modifier = GlanceModifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    provider = ImageProvider(R.drawable.widget_mascot_mini),
                    contentDescription = "レシート撮影",
                    contentScale = ContentScale.Fit,
                    modifier = GlanceModifier.size(34.dp)
                )
                Text(
                    text = "撮影",
                    style = TextStyle(
                        color = ColorProvider(Color(0xFF451A03)),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }
        }
    }
}
