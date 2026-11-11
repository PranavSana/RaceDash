package com.sana.racedash.widget

import androidx.glance.appwidget.GlanceAppWidget

class DriverSpotlightWidgetReceiver : CollectionWidgetReceiver(WidgetKind.FAVOURITE_DRIVER) {
    override val glanceAppWidget: GlanceAppWidget = DriverSpotlightWidget()
}
