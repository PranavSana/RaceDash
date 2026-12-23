package com.sana.racedash.data

import java.util.Locale

/** Motorsport figures are written one way everywhere (1:23.456), and some are parsed again, so the phone's locale must not change them. */
internal fun String.fmt(vararg args: Any?): String = format(Locale.ROOT, *args)

/** 25.0 -> 25, 12.5 -> 12.5 */
internal fun recapNumber(value: Double): String = value.toBigDecimal().stripTrailingZeros().toPlainString()
