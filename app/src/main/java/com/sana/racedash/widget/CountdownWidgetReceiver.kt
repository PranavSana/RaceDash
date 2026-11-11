package com.sana.racedash.widget

import androidx.glance.appwidget.GlanceAppWidget

class CountdownWidgetReceiver : CollectionWidgetReceiver(WidgetKind.COUNTDOWN) {
    override val glanceAppWidget: GlanceAppWidget = CountdownWidget()
}
