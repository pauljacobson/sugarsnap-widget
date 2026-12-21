package com.sugarsnap.widget.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.sugarsnap.widget.data.GlucoseFormatter
import com.sugarsnap.widget.data.GlucoseRange
import com.sugarsnap.widget.data.GlucoseSettings
import com.sugarsnap.widget.ui.MainActivity
import com.sugarsnap.widget.worker.GlucoseFetchWorker

object GlucoseKeys {
    val SGV = intPreferencesKey("sgv")
    val DIRECTION = stringPreferencesKey("direction")
    val TIMESTAMP = longPreferencesKey("timestamp")
    val LOW = intPreferencesKey("low")
    val HIGH = intPreferencesKey("high")
    val URGENT_HIGH = intPreferencesKey("urgent_high")
    val CONFIGURED = booleanPreferencesKey("configured")
}

class GlucoseWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Responsive(setOf(COMPACT_SIZE, MEDIUM_SIZE, LARGE_SIZE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val prefs = currentState<Preferences>()
            val sgv = prefs[GlucoseKeys.SGV] ?: 0
            val direction = prefs[GlucoseKeys.DIRECTION] ?: "NONE"
            val timestamp = prefs[GlucoseKeys.TIMESTAMP] ?: 0L
            val low = prefs[GlucoseKeys.LOW] ?: GlucoseSettings.DEFAULT_LOW
            val high = prefs[GlucoseKeys.HIGH] ?: GlucoseSettings.DEFAULT_HIGH
            val urgentHigh = prefs[GlucoseKeys.URGENT_HIGH] ?: GlucoseSettings.DEFAULT_URGENT_HIGH
            val isConfigured = prefs[GlucoseKeys.CONFIGURED] ?: (timestamp > 0L)

            val now = System.currentTimeMillis()
            val isStale = GlucoseFormatter.isStale(timestamp, now)
            val range = GlucoseFormatter.classifyReading(
                sgv = sgv,
                isStale = isStale,
                low = low,
                high = high,
                urgentHigh = urgentHigh
            )
            val ageText = if (!isConfigured && timestamp == 0L) {
                "Tap to set up"
            } else {
                GlucoseFormatter.formatAge(timestamp, now)
            }
            val spokenDescription = buildContentDescription(
                sgv = sgv,
                direction = direction,
                ageText = ageText,
                isConfigured = isConfigured,
                isStale = isStale
            )

            GlucoseContent(
                sgv = sgv,
                arrow = GlucoseFormatter.directionToArrow(direction),
                bgColor = colorForRange(range),
                ageText = ageText,
                isConfigured = isConfigured,
                spokenDescription = spokenDescription
            )
        }
    }

    @Composable
    private fun GlucoseContent(
        sgv: Int,
        arrow: String,
        bgColor: Color,
        ageText: String,
        isConfigured: Boolean,
        spokenDescription: String
    ) {
        val size = LocalSize.current
        val (sgvFont, arrowFont, ageFont) = when {
            size.width >= LARGE_SIZE.width && size.height >= LARGE_SIZE.height ->
                Triple(44.sp, 34.sp, 14.sp)
            size.width >= MEDIUM_SIZE.width && size.height >= MEDIUM_SIZE.height ->
                Triple(36.sp, 28.sp, 13.sp)
            else ->
                Triple(28.sp, 22.sp, 11.sp)
        }

        val clickAction = if (isConfigured) {
            actionRunCallback<RefreshAction>()
        } else {
            actionStartActivity<MainActivity>()
        }

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(ColorProvider(bgColor))
                .cornerRadius(16.dp)
                .clickable(clickAction)
                .semantics { contentDescription = spokenDescription }
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (sgv > 0) "$sgv" else "--",
                    style = TextStyle(
                        color = ColorProvider(Color.White),
                        fontSize = sgvFont,
                        fontWeight = FontWeight.Bold
                    )
                )
                Spacer(modifier = GlanceModifier.width(4.dp))
                Text(
                    text = arrow,
                    style = TextStyle(
                        color = ColorProvider(Color.White),
                        fontSize = arrowFont,
                        fontWeight = FontWeight.Medium
                    )
                )
            }
            Text(
                text = ageText,
                style = TextStyle(
                    color = ColorProvider(Color.White.copy(alpha = 0.85f)),
                    fontSize = ageFont
                )
            )
        }
    }

    private fun buildContentDescription(
        sgv: Int,
        direction: String,
        ageText: String,
        isConfigured: Boolean,
        isStale: Boolean
    ): String {
        if (!isConfigured && sgv <= 0) {
            return "SugarSnap blood glucose widget. Tap to set up Nightscout."
        }
        if (sgv <= 0) {
            return "No glucose reading yet. Tap to refresh."
        }
        val trend = GlucoseFormatter.directionLabel(direction)
        val stalePrefix = if (isStale) "Stale reading. " else ""
        return "${stalePrefix}Blood glucose $sgv, $trend, $ageText. Tap to refresh."
    }

    private fun colorForRange(range: GlucoseRange): Color = when (range) {
        GlucoseRange.STALE -> Color(0xFF546E7A)       // Muted gray-blue
        GlucoseRange.LOW -> Color(0xFFD32F2F)         // Red: Low
        GlucoseRange.IN_RANGE -> Color(0xFF2E7D32)    // Green: In range
        GlucoseRange.HIGH -> Color(0xFFF57C00)        // Amber: High
        GlucoseRange.URGENT_HIGH -> Color(0xFFC62828) // Dark red: Urgent high
    }

    companion object {
        private val COMPACT_SIZE = DpSize(110.dp, 50.dp)
        private val MEDIUM_SIZE = DpSize(180.dp, 90.dp)
        private val LARGE_SIZE = DpSize(240.dp, 130.dp)
    }
}

class GlucoseWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GlucoseWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        GlucoseFetchWorker.runNow(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        GlucoseFetchWorker.cancel(context)
    }
}
