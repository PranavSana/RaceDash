package com.sana.racedash.ui.components

internal fun plural(number: Int, singular: String, plural: String = singular + "s"): String =
    "$number ${if (number == 1) singular else plural}"
