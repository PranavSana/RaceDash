package com.sana.racedash.widget

import androidx.glance.appwidget.GlanceAppWidget

class TeamSpotlightWidgetReceiver : CollectionWidgetReceiver(WidgetKind.FAVOURITE_TEAM) {
    override val glanceAppWidget: GlanceAppWidget = TeamSpotlightWidget()
}
