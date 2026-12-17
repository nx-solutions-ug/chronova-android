package com.chronova.app.ui

import android.graphics.Color
import com.github.mikephil.charting.charts.BarLineChartBase
import com.github.mikephil.charting.charts.Chart
import com.github.mikephil.charting.components.YAxis
import com.github.mikephil.charting.renderer.XAxisRenderer

// MPAndroidChart 4 changed several defaults. These helpers pin the 3.1.0 values so the charts keep their look.

/** Converts raw pixels to dp: 3.1.0 had some defaults in pixels, 4.x takes dp everywhere. */
fun Chart<*>.pxToDp(px: Float): Float = px / resources.displayMetrics.density

/** Default slice shift of a pie data set, 18 px. It also sets how much smaller than the view the pie is drawn. */
fun Chart<*>.legacySelectionShift(): Float = pxToDp(18f)

/** Orange text without an icon while a chart has no data. */
fun Chart<*>.useLegacyEmptyState() {
    noDataText = "No chart data available."
    noDataTextColor = Color.rgb(247, 189, 51)
    noDataTextSize = 12f
    noDataTextTypeface = null
    isNoDataIconEnabled = false
}

/** Hairline (1 px) grid and axis lines, and x labels that are not thinned out to their own width. */
fun BarLineChartBase<*>.useLegacyAxes() {
    val hairline = pxToDp(1f)
    listOf(xAxis, axisLeft, axisRight).forEach {
        it.gridLineWidth = hairline
        it.axisLineWidth = hairline
    }
    rendererXAxis = object : XAxisRenderer(viewPortHandler, xAxis, getTransformer(YAxis.AxisDependency.LEFT)) {
        override fun minimumInterval(range: Double): Double = 0.0
    }
}
