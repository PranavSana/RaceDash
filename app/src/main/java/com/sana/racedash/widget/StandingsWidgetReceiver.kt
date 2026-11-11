package com.sana.racedash.widget

import androidx.glance.appwidget.GlanceAppWidget

class StandingsWidgetReceiver : CollectionWidgetReceiver(WidgetKind.DRIVERS_STANDINGS) {
    override val glanceAppWidget: GlanceAppWidget = StandingsWidget()
}
