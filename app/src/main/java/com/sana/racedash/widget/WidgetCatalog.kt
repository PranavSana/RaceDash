package com.sana.racedash.widget

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey

enum class WidgetSelection { DRIVER, TEAM, RACE, CHAMPION }

/** Picker entries are stable provider components; the six shipped identities are retained. */
enum class WidgetKind(
    val key: String,
    val title: String,
    val spanX: Int,
    val spanY: Int,
    val providerName: String,
    val resourceName: String,
    val description: String,
    val selection: WidgetSelection? = null
) {
    TEAM_MINI("team_mini", "Favourite Team Mini", 2, 1, "FavouriteTeamMiniWidgetReceiver", "team_mini_widget_info", "Your selected constructor, rank and season drivers", WidgetSelection.TEAM),
    WCC_COMPACT("wcc_compact", "WCC Standings", 2, 2, "WccStandingsWidgetReceiver", "wcc_compact_widget_info", "Compact official Constructors Championship standings"),
    WDC_COMPACT("wdc_compact", "WDC Standings", 2, 2, "WdcStandingsWidgetReceiver", "wdc_compact_widget_info", "Compact official Drivers Championship standings"),
    NEXT_RACE("next_race", "Next Race", 4, 1, "NextRaceWidgetReceiver", "next_race_widget_info", "Next Grand Prix and session start in your local time"),
    LAST_SESSION("last_session", "Last Session", 4, 2, "LastSessionWidgetReceiver", "last_session_widget_info", "Latest completed session and published classification"),
    CHAMPION("champion", "Champion", 4, 2, "ChampionWidgetReceiver", "champion_widget_info", "Choose a World Champion and explore recorded career highlights", WidgetSelection.CHAMPION),
    COUNTDOWN("countdown", "Race Countdown", 4, 2, "CountdownWidgetReceiver", "countdown_widget_info", "Choose an upcoming Grand Prix or follow the next race", WidgetSelection.RACE),
    DRIVER_TIMELINE("driver_timeline", "Driver Timeline", 4, 2, "DriverTimelineWidgetReceiver", "driver_timeline_widget_info", "Your selected driver's official championship point snapshots", WidgetSelection.DRIVER),
    DRIVERS_STANDINGS("drivers_standings", "Drivers Standings", 4, 2, "StandingsWidgetReceiver", "standings_widget_info", "Official Drivers Championship leaderboard with team context"),
    FAVOURITE_DRIVER("favourite_driver", "Favourite Driver", 4, 2, "DriverSpotlightWidgetReceiver", "driver_spotlight_widget_info", "Your selected driver's published season position, points and wins", WidgetSelection.DRIVER),
    FAVOURITE_TEAM("favourite_team", "Favourite Team", 4, 2, "TeamSpotlightWidgetReceiver", "team_spotlight_widget_info", "Your selected constructor's published season position, points and wins", WidgetSelection.TEAM),
    NEWS("news", "F1 News", 4, 2, "NewsWidgetReceiver", "news_widget_info", "F1 news feed availability"),
    WEEKEND_SCHEDULE("weekend_schedule", "F1 Weekend Schedule", 4, 2, "RaceWeekendScheduleWidgetReceiver", "race_weekend_schedule_widget_info", "Upcoming Grand Prix weekend sessions in your local time"),
    SEASON_PROGRESS("season_progress", "Season Progress", 4, 2, "SeasonProgressWidgetReceiver", "season_progress_widget_info", "Completed Grand Prix rounds against the valid championship calendar"),
    TEAMS_STANDINGS("teams_standings", "Teams Standings", 4, 2, "TeamsStandingsWidgetReceiver", "teams_standings_widget_info", "Official Constructors Championship leaderboard"),
    LAST_RACE_PODIUM("last_race_podium", "Last Race Podium", 4, 2, "LastRacePodiumWidgetReceiver", "last_race_podium_widget_info", "Top three of the latest completed Grand Prix, by classified position"),
    LAST_RACE_TOP_RESULTS("last_race_top_results", "Last Race Top Results", 4, 2, "LastRaceTopResultsWidgetReceiver", "last_race_top_results_widget_info", "Leading finishers of the latest completed Grand Prix")
}

val SELECTED_ENTITY_KEY = stringPreferencesKey("selected_entity")
val SELECTED_DRIVER_CODE_KEY = stringPreferencesKey("selected_driver_code")
val SELECTED_TEAM_ID_KEY = stringPreferencesKey("selected_team_id")

/** Old installed selections remain usable until their next explicit configuration. */
fun selectionForWidget(preferences: Preferences, kind: WidgetKind): String? =
    preferences[SELECTED_ENTITY_KEY]?.takeIf { it.isNotBlank() } ?: when (kind.selection) {
        WidgetSelection.DRIVER -> preferences[SELECTED_DRIVER_CODE_KEY]
        WidgetSelection.TEAM -> preferences[SELECTED_TEAM_ID_KEY]
        else -> null
    }
