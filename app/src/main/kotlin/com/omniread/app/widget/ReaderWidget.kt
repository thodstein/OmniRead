package com.omniread.app.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider

/** Glance home-screen widget (feature #31): Editorial card that resumes the reader. */
class ReaderWidget : GlanceAppWidget() {
    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        provideContent { WidgetBody() }
    }
}

@Composable
private fun WidgetBody() {
    val paper = ColorProvider(Color(0xFFF7F3EA))
    val ink = ColorProvider(Color(0xFF1C1917))
    val accent = ColorProvider(Color(0xFF8C2F1B))
    val open =
        actionStartActivity(
            Intent(Intent.ACTION_MAIN).apply {
                setClassName("com.omniread.app", "com.omniread.app.MainActivity")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra("open_reader", true)
            },
        )
    Column(
        modifier =
            GlanceModifier
                .fillMaxSize()
                .background(paper)
                .padding(14.dp)
                .clickable(open),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("OMNIREAD", style = TextStyle(color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold))
        Spacer(GlanceModifier.height(4.dp))
        Text(
            "Продолжить чтение",
            style = TextStyle(color = ink, fontSize = 16.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold),
        )
        Spacer(GlanceModifier.height(4.dp))
        Text("Евгений Онегин · глава 1", style = TextStyle(color = ink, fontSize = 12.sp))
        Spacer(GlanceModifier.height(2.dp))
        Text("Нажмите, чтобы открыть читалку", style = TextStyle(color = ColorProvider(Color(0xFF6B625A)), fontSize = 10.sp))
    }
}

class ReaderWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ReaderWidget()
}
