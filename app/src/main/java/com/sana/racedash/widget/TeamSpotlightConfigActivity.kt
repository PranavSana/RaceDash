package com.sana.racedash.widget

/** Retained so installed widgets can still launch their original configuration component. */
class TeamSpotlightConfigActivity : WidgetConfigActivity() {
    override val expectedKind = WidgetKind.FAVOURITE_TEAM
}
