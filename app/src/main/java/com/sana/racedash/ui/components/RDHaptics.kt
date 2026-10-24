package com.sana.racedash.ui.components

import android.annotation.SuppressLint
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView

/**
 * RaceDash's haptic vocabulary, ~80% premium / 20% sporty: crisp, short, mechanical, deliberate.
 * Screens express intent; [rdHapticConstant] is the only place that knows about platform constants.
 */
enum class RDHaptic {
    /** Lightest. Discrete selection change: tabs, chips, segmented/theme controls. */
    Tick,
    /** Crisp press. Opening a meaningful destination or primary action. */
    Click,
    /** Binary control switched on / off, like a steering-wheel switch detent. */
    SnapOn, SnapOff,
    /** A meaningful action completed. Available to the system; nothing in the app completes one yet. */
    Confirm,
    /** A genuinely rejected or invalid user action. Not for loading, empty or missing data. */
    Reject;

    companion object {
        fun snap(on: Boolean) = if (on) SnapOn else SnapOff
    }
}

/**
 * Intent -> system-defined feedback constant, so the device (and the user's touch-feedback setting)
 * decides the actual waveform. Compose 1.7's HapticFeedbackType only has LongPress/TextHandleMove, so the
 * semantic platform constants are used directly, falling back on older Android versions.
 */
@SuppressLint("InlinedApi")
internal fun rdHapticConstant(event: RDHaptic, sdk: Int): Int = when (event) {
    RDHaptic.Tick -> if (sdk >= 34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK
    RDHaptic.Click -> HapticFeedbackConstants.VIRTUAL_KEY
    RDHaptic.SnapOn -> if (sdk >= 34) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.CONTEXT_CLICK
    RDHaptic.SnapOff -> if (sdk >= 34) HapticFeedbackConstants.TOGGLE_OFF else HapticFeedbackConstants.CONTEXT_CLICK
    RDHaptic.Confirm -> if (sdk >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK
    RDHaptic.Reject -> if (sdk >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
}

/** The in-app switch gates everything except the one confirmation that switches Haptics back on. */
internal fun shouldPerformHaptic(appEnabled: Boolean, ignoreAppSetting: Boolean) = ignoreAppSetting || appEnabled

/** Re-tapping the selected item changes nothing, so it stays silent. */
internal fun hapticForSelection(alreadySelected: Boolean): RDHaptic? = if (alreadySelected) null else RDHaptic.Tick

/**
 * Fires haptics from real user actions only. Respects the Android touch-feedback setting (no flags that
 * override it are ever passed) and the in-app Haptics switch.
 */
@Stable
class RDHaptics(private val view: View?, private val appEnabled: () -> Boolean) {
    /** [ignoreAppSetting] exists only so switching Haptics back ON can confirm itself. */
    fun perform(event: RDHaptic, ignoreAppSetting: Boolean = false) {
        val target = view ?: return
        if (!shouldPerformHaptic(appEnabled(), ignoreAppSetting)) return
        target.performHapticFeedback(rdHapticConstant(event, Build.VERSION.SDK_INT))
    }

    fun tick() = perform(RDHaptic.Tick)
    fun click() = perform(RDHaptic.Click)
    fun snap(on: Boolean, ignoreAppSetting: Boolean = false) = perform(RDHaptic.snap(on), ignoreAppSetting)
    fun confirm() = perform(RDHaptic.Confirm)
    fun reject() = perform(RDHaptic.Reject)
}

/** In-app Haptics switch, provided once at the app root. Absent (previews, tests) means silent. */
private val LocalRDHapticsEnabled = staticCompositionLocalOf<() -> Boolean> { { false } }

@Composable
fun ProvideRDHaptics(enabled: Boolean, content: @Composable () -> Unit) {
    val latest by rememberUpdatedState(enabled)
    val isEnabled = remember { { latest } }
    CompositionLocalProvider(LocalRDHapticsEnabled provides isEnabled, content = content)
}

/**
 * Bound to the view of the window it is called from, so sheets and dialogs (their own windows) fire
 * on their own view instead of the Activity's.
 */
@Composable
fun rememberRDHaptics(): RDHaptics {
    val view = LocalView.current
    val enabled = LocalRDHapticsEnabled.current
    return remember(view, enabled) { RDHaptics(view, enabled) }
}

/**
 * Wraps a click so ONE user action yields ONE haptic, fired in the event callback (never from recomposition).
 * Pass `event = null` to stay silent, e.g. when tapping an already-selected item.
 */
@Composable
fun rememberHapticClick(event: RDHaptic? = RDHaptic.Click, onClick: () -> Unit): () -> Unit {
    val haptics = rememberRDHaptics()
    val latest by rememberUpdatedState(onClick)
    return remember(haptics, event) { { event?.let(haptics::perform); latest() } }
}

/** Selection change: Tick, and nothing when [alreadySelected]. */
@Composable
fun rememberHapticSelect(alreadySelected: Boolean, onSelect: () -> Unit): () -> Unit =
    rememberHapticClick(hapticForSelection(alreadySelected), onSelect)
