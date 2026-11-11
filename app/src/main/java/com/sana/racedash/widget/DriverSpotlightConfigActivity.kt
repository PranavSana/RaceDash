package com.sana.racedash.widget

/** Retained so installed widgets can still launch their original configuration component. */
class DriverSpotlightConfigActivity : WidgetConfigActivity() {
    override val expectedKind = WidgetKind.FAVOURITE_DRIVER
}
