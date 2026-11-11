package com.sana.racedash.widget

import androidx.glance.appwidget.GlanceAppWidget

class SeasonProgressWidgetReceiver : CollectionWidgetReceiver(WidgetKind.SEASON_PROGRESS) {
    override val glanceAppWidget: GlanceAppWidget = SeasonProgressWidget()
}
