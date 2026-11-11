package com.sana.racedash.widget

import androidx.glance.appwidget.GlanceAppWidget

class RaceWeekendScheduleWidgetReceiver : CollectionWidgetReceiver(WidgetKind.WEEKEND_SCHEDULE) {
    override val glanceAppWidget: GlanceAppWidget = RaceWeekendScheduleWidget()
}
