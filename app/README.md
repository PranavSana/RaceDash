# MASTER SYSTEM CONTEXT: RaceDash - 2026 F1 Android App

You are an expert Android Jetpack Compose (Material 3) and Python Cloud Backend
developer assisting in building "RaceDash". Read this entire document before
writing any code or suggestions.

---

## 1. VISION & CORE PHILOSOPHY
- App Name: RaceDash
- Package: com.sana.racedash
- Target: Bridging casual "Drive to Survive" fans and hardcore statisticians
- Monetization: 100% Free. No ads, no subscriptions, no locked features
- Primary Selling Points: Premium reactive UI, post-race telemetry, driver
  profiles, head-to-head comparison, race timeline, homescreen widgets
- Data Source: Strictly keyless, open-source REST from api.openf1.org
- Season: 2026 Formula 1 (22 races — Bahrain key=1282 and Saudi key=1283
  were cancelled mid-season)
- Live/Real-time data: NOT supported. OpenF1 real-time requires a paid
  subscription. All data is post-session historical only.

---

## 2. AI INTERACTION PROTOCOL (CRITICAL)
I use Android Studio's integrated Gemini AI (Codex) to write and inject code
into my project. Gemini/Codex has full workspace awareness and edits Kotlin
files directly. bff_updater.py is edited manually in VSCode on my Mac.

Your role is ARCHITECT. When adding features or fixing bugs:
1. Discuss the logic and architecture
2. Generate a Zero-Shot Prompt for Android Studio Gemini/Codex (for Kotlin)
   OR give complete copy-paste Python code (for bff_updater.py)

Gemini Prompt Requirements:
- Must command Gemini to use workspace awareness to find relevant files
- Must include exact Jetpack Compose logic, constraints, and data models
- Must explicitly say: "Use your IDE integration to directly apply these
  changes to my files, ensuring all imports are correct and avoiding any
  nested scrolling crashes"
- Must be completely unambiguous

For bff_updater.py: Always give the COMPLETE file, never partial diffs.
For Kotlin files: Always give complete Gemini prompts, never partial diffs.

---

## 3. BACKEND ARCHITECTURE (Python Cloud Engine)

### 3.1 Repo: RaceDash-BFF
```
/RaceDash-BFF
  ├── .github/workflows/f1_pipeline.yml   # GitHub Actions — runs every 30 min
  ├── .gitignore                          # Ignores __pycache__ + firebase keys
  ├── bff_updater.py                      # Master Python engine
  └── firebase-adminsdk.json              # NEVER commit — GitHub Secret
```

### 3.2 Tech Stack
- Python 3.10, requests, firebase_admin
- Hosting: GitHub Actions ubuntu-latest
- Cron: `*/30 * * * *` (every 30 minutes)
- firebase-adminsdk.json injected via GitHub Secrets at runtime
- GitHub Actions workflow has push + workflow_dispatch triggers to prevent
  GitHub from suspending the scheduled workflow due to inactivity

### 3.3 GitHub Actions Workflow (f1_pipeline.yml)
```yaml
name: F1 Data Pipeline

on:
  schedule:
    - cron: '*/30 * * * *'   # Every 30 minutes
  workflow_dispatch:           # Manual trigger from GitHub Actions UI
  push:
    branches: [ main ]         # Runs on every push — keeps workflow active

jobs:
  update-f1-data:
    runs-on: ubuntu-latest
    timeout-minutes: 15
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-python@v5
        with:
          python-version: '3.10'
      - uses: actions/cache@v4
        with:
          path: ~/.cache/pip
          key: ${{ runner.os }}-pip-requests-firebase
      - run: pip install requests firebase-admin
      - run: echo '${{ secrets.FIREBASE_ADMINSDK_JSON }}' > firebase-adminsdk.json
      - id: pipeline
        run: python3 bff_updater.py
        continue-on-error: true
      - if: always()
        run: rm -f firebase-adminsdk.json
```

### 3.4 Firebase Config
- Project ID: racedash99
- Database URL: https://racedash99-default-rtdb.asia-southeast1.firebasedatabase.app/
- Root node: /season_2026/live_data
- Uses db.reference().update() — NEVER .set() to protect existing data

### 3.5 OpenF1 API Endpoints Used
- https://api.openf1.org/v1/meetings?year=2026
- https://api.openf1.org/v1/sessions?year=2026
- https://api.openf1.org/v1/sessions?session_name=Race&year=2026
- https://api.openf1.org/v1/session_result?session_key={key}
- https://api.openf1.org/v1/championship_drivers?session_key={key}
- https://api.openf1.org/v1/championship_teams?session_key={key}
- https://api.openf1.org/v1/drivers?session_key={key}
- https://api.openf1.org/v1/drivers?meeting_key={key}   ← more resilient fallback
- https://api.openf1.org/v1/stints?session_key={key}
- https://api.openf1.org/v1/pit?session_key={key}
- https://api.openf1.org/v1/laps?session_key={key}

CRITICAL: OpenF1 blocks ALL API access during live sessions with:
{"detail": "Live F1 session in progress. Global API access is restricted..."}
The BFF detects this and calls sys.exit(0) — clean exit, Firebase untouched.

### 3.6 BFF Logic & Critical Edge Cases Solved
1.  Live Session Lock — detects error dict response, sys.exit(0) cleanly
2.  Cancelled Races — filters is_cancelled=true meetings before all fetches
3.  Testing Sessions — filters "Testing" from meeting names
4.  Null Position Bug — session_result returns None position; skipped
5.  Qualifying Duration Array — OpenF1 returns [Q1,Q2,Q3] array; handled
6.  Rate Limiting — 0.4s sleep before EVERY API call in get_with_retry()
7.  Retry Logic — get_with_retry(url, timeout=30, retries=3) on all calls;
    laps endpoint uses timeout=45
8.  Database Protection — .update() never .set()
9.  Round Numbering — completed sessions filtered to exclude cancelled keys
10. Driver Profile Fallback (3-level):
    a. Try /drivers?session_key={race_session_key}
    b. Try /drivers?meeting_key={meeting_key} (broader, more resilient)
    c. Try each other session in same meeting by session_key
    NEVER crosses meeting boundaries.
11. Race Results Fallback — if session_result empty for primary key, tries
    every session with "Race" in name within same meeting
12. Telemetry Fallback — pit/laps try all session keys within same meeting
    only (strictly never crosses to other meetings)
13. Field-Level Merge (CRITICAL — replaced completeness score system):
    For every result field and every telemetry subfield independently:
    - New value wins if it has entries (len > 0)
    - Existing Firebase value kept if new fetch returned empty
    This means every 30-min run fills in any missing piece without ever
    deleting data that was already good. No round is ever skipped.
14. Driver Profiles Cached — best_profiles accumulated during results loop
    and reused for season driverProfiles node; no extra API calls needed
15. Firebase Read Normalisation — handles None, list, and dict returns from
    Firebase (Firebase converts string keys to int indices in some cases)

### 3.7 Field-Level Merge Logic (merge_round_data)
```python
RESULT_FIELDS    = ["raceResults", "qualiResults", "sprintResults", "sprintQualiResults"]
TELEMETRY_FIELDS = ["stints", "pitStops", "fastestLaps"]

def merge_round_data(new_round, existing_round):
    merged = {}
    for field in RESULT_FIELDS:
        merged[field] = new_round.get(field) or existing_round.get(field)
    new_telem = new_round.get("telemetry", {})
    existing_telem = existing_round.get("telemetry", {})
    merged_telem = {}
    for subfield in TELEMETRY_FIELDS:
        val = new_telem.get(subfield) or existing_telem.get(subfield)
        if val:
            merged_telem[subfield] = val
    if merged_telem:
        merged["telemetry"] = merged_telem
    return {k: v for k, v in merged.items() if v}
```

### 3.8 Season Driver Profiles Node
Written to /season_2026/live_data/driverProfiles keyed by name_acronym (e.g. "NOR").
Each entry: driverNumber, firstName, lastName, fullName, teamName, teamColour, headshotUrl.
Source: OpenF1 /drivers endpoint. Updated every run from cached_profiles.
This means Android app never needs to hardcode headshot URLs or team colours.

### 3.9 2026 Calendar (22 races, cancelled excluded)
Round 1:  Australia    (meeting_key=1279) — NOT sprint
Round 2:  China        (meeting_key=1280) — SPRINT
Round 3:  Japan        (meeting_key=1281) — NOT sprint
Round 4:  Miami        (meeting_key=1284) — SPRINT
Round 5:  Canada       (meeting_key=1285) — SPRINT
Round 6:  Monaco       (meeting_key=1286)
Round 7:  Barcelona    (meeting_key=1287)
Round 8:  Austria      (meeting_key=1288)
Round 9:  Britain      (meeting_key=1289) — SPRINT
Round 10: Belgium      (meeting_key=1290)
Round 11: Hungary      (meeting_key=1291)
Round 12: Netherlands  (meeting_key=1292) — SPRINT
Round 13: Italy        (meeting_key=1293)
Round 14: Spain/Madrid (meeting_key=1294)
Round 15: Azerbaijan   (meeting_key=1295)
Round 16: Singapore    (meeting_key=1296) — SPRINT
Round 17: United States(meeting_key=1297)
Round 18: Mexico       (meeting_key=1298)
Round 19: Brazil       (meeting_key=1299)
Round 20: Las Vegas    (meeting_key=1300)
Round 21: Qatar        (meeting_key=1301)
Round 22: Abu Dhabi    (meeting_key=1302)

Sprint weekend meeting keys: {1280, 1284, 1285, 1289, 1292, 1296}
Cancelled meeting keys: {1282, 1283}

### 3.10 Previous Winners Map (2025 results)
```python
PREVIOUS_WINNERS = {
    1:  ("George Russell",  2025),   # Australia
    2:  ("Oscar Piastri",   2025),   # China
    3:  ("Max Verstappen",  2025),   # Japan
    4:  ("Lando Norris",    2025),   # Miami
    5:  ("Max Verstappen",  2025),   # Canada
    6:  ("Charles Leclerc", 2025),   # Monaco
    7:  ("Lando Norris",    2025),   # Barcelona
    8:  ("George Russell",  2025),   # Austria
    9:  ("Lando Norris",    2025),   # Britain
    10: ("George Russell",  2025),   # Belgium
    11: ("Oscar Piastri",   2025),   # Hungary
    12: ("Charles Leclerc", 2025),   # Netherlands
    13: ("Oscar Piastri",   2025),   # Italy
    14: ("Lando Norris",    2025),   # Spain (Madrid)
    15: ("Oscar Piastri",   2025),   # Azerbaijan
    16: ("Lando Norris",    2025),   # Singapore
    17: ("Carlos Sainz",    2025),   # United States
    18: ("Carlos Sainz",    2025),   # Mexico
    19: ("Max Verstappen",  2025),   # Brazil
    20: ("Carlos Sainz",    2025),   # Las Vegas
    21: ("Max Verstappen",  2025),   # Qatar
    22: ("Lando Norris",    2025),   # Abu Dhabi
}
```

---

## 4. FIREBASE DATABASE STRUCTURE
Root: /season_2026/live_data

```json
{
  "lastUpdated": "2026-05-24T14:00:00",

  "calendar": [
    {
      "round": 1,
      "raceName": "Australian Grand Prix",
      "circuitName": "Melbourne",
      "location": "Melbourne",
      "countryName": "Australia",
      "date": "2026-03-13T...",
      "dateEnd": "2026-03-16T...",
      "status": "COMPLETED",
      "flagEmoji": "🇦🇺",
      "isSprintWeekend": false,
      "meetingKey": 1279,
      "previousWinner": "George Russell",
      "previousWinnerYear": 2025,
      "sessions": [
        {
          "name": "Practice 1",
          "dateTime": "2026-03-13T...",
          "dateEnd": "2026-03-13T...",
          "status": "COMPLETED",
          "sessionKey": 11230
        }
      ]
    }
  ],

  "driverStandings": [
    {
      "position": 1, "points": 106.0, "wins": 0,
      "driverId": "12", "firstName": "Kimi", "lastName": "Antonelli",
      "code": "ANT", "constructorId": "mercedes",
      "constructorName": "Mercedes"
    }
  ],

  "constructorStandings": [
    {
      "position": 1, "points": 194.0, "wins": 0,
      "constructorId": "mercedes", "name": "Mercedes", "nationality": ""
    }
  ],

  "driverProfiles": {
    "NOR": {
      "driverNumber": "4",
      "firstName": "Lando",
      "lastName": "Norris",
      "fullName": "Lando NORRIS",
      "teamName": "McLaren",
      "teamColour": "FF8000",
      "headshotUrl": "https://www.formula1.com/..."
    }
  },

  "resultsByRound": {
    "1": {
      "raceResults": [
        {
          "position": 1, "driverNumber": "63", "driverCode": "RUS",
          "driverName": "George RUSSELL", "team": "Mercedes",
          "time": "WINNER", "dnf": false, "laps": 58
        }
      ],
      "qualiResults": [
        {
          "position": 1, "driverCode": "ANT", "driverName": "Kimi ANTONELLI",
          "team": "Mercedes", "q1": "1:16.123", "q2": "1:15.987",
          "q3": "1:15.734"
        }
      ],
      "sprintResults": [],
      "sprintQualiResults": [],
      "telemetry": {
        "stints": [
          {
            "driverCode": "RUS", "driverName": "George RUSSELL",
            "team": "Mercedes", "compound": "SOFT",
            "lapStart": 1, "lapEnd": 25, "tyreAge": 0,
            "stintNumber": 1, "driverNumber": "63"
          }
        ],
        "pitStops": [
          {
            "driverCode": "RUS", "driverName": "George RUSSELL",
            "team": "Mercedes", "lap": 25, "stopDuration": 2.345,
            "laneDuration": 22.1, "driverNumber": "63"
          }
        ],
        "fastestLaps": [
          {
            "rank": 1, "driverCode": "ANT", "driverName": "Kimi ANTONELLI",
            "team": "Mercedes", "lapTime": "1:15.734", "lapNumber": 52,
            "sector1": "0:25.295", "sector2": "0:28.532",
            "sector3": "0:41.448", "speedTrap": 306
          }
        ]
      }
    }
  }
}
```

---

## 5. ANDROID APP ARCHITECTURE

### 5.1 Tech Stack
- Language: Kotlin
- UI: Jetpack Compose + Material 3
- Architecture: MVVM + StateFlow + Coroutines
- Firebase: Firebase Realtime Database (collectAsStateWithLifecycle)
- Firebase Offline: FirebaseDatabase.getInstance().setPersistenceEnabled(true)
  called in MainActivity before setContent — app works fully offline
- Image Loading: Coil (io.coil-kt:coil-compose:2.6.0) with diskCachePolicy
- Background Work: WorkManager (androidx.work:work-runtime-ktx:2.9.0)
- Navigation: Jetpack Navigation Compose
- Notification Prefs: DataStore Preferences (androidx.datastore:datastore-preferences:1.0.0)

### 5.2 File Structure
```
com.sana.racedash/
├── MainActivity.kt              # NavHost, App composable, all routes,
│                                  ProfileScreen (Settings)
├── DashboardViewModel.kt        # All StateFlows, settings state,
│                                  enrichedRaces, resultsByRound,
│                                  circuit details map, theme color,
│                                  notification prefs via DataStore
├── NextRaceScreen.kt            # DashboardScreen, F1RacePager, RaceCard
│                                  with countdown, SeasonProgressBar,
│                                  ChampionshipBattleCard, DriverStandingCard,
│                                  CountdownUnit, LiveBadge, shared models
│                                  (Race, Session, SessionStatus, Countdown)
├── RaceDetailScreen.kt          # RaceDetailScreen (Schedule/Telemetry/Timeline),
│                                  SessionRow, SprintWeekendBanner,
│                                  AboutRaceCard, PreviousWinnerCard,
│                                  TrackFactsCard, RaceResultRow,
│                                  QualiResultRow, FastestLapCard,
│                                  TyreStrategyChart, PitStopCard,
│                                  TelemetrySectionHeader, calculateF1Points,
│                                  calculateSprintPoints, compoundColor,
│                                  compoundInitial, getTeamColor
├── SessionResultScreen.kt       # Full-screen session results page,
│                                  SessionEmptyState
├── DriverProfileScreen.kt       # NEW: Per-driver profile screen
│                                  Header card with team colour tint,
│                                  Season stats row, Race-by-race results,
│                                  Qualifying section
├── HeadToHeadScreen.kt          # NEW: Driver vs driver comparison
│                                  Dropdowns, stat rows, round table
├── DriversScreen.kt             # DriversScreen, DriverDetailScreen,
│                                  Driver data class, get2026Drivers(),
│                                  CareerStatItem, DriverRacePoints
├── TeamsScreen.kt               # TeamsScreen, TeamDetailScreen,
│                                  Team data class, get2026Teams(),
│                                  TeamRacePoints, calculateF1PointsForPosition
├── NotificationWorker.kt        # WorkManager CoroutineWorker
├── NotificationScheduler.kt     # Schedules 1hr-before notifications,
│                                  accepts NotificationPrefs to filter
│                                  which session types get notified
├── NotificationPreferences.kt   # NEW: DataStore wrapper for per-session-type
│                                  notification toggles
└── data/
    ├── FirebaseRepository.kt    # All Firebase flows:
    │                              getCalendarFlow(), getStandingsFlow(),
    │                              getConstructorStandingsFlow(),
    │                              getResultsByRoundFlow(),
    │                              getLastUpdatedFlow(),
    │                              getDriverProfilesFlow()
    │                              Data classes: DriverStanding,
    │                              ConstructorStanding, RaceResult,
    │                              QualiResult, RoundResults,
    │                              StintData, PitStopData,
    │                              FastestLapData, TelemetryData,
    │                              DriverProfile
    └── ErgastRepository.kt      # Legacy — data class definitions only,
                                   no live API calls

ui/theme/
├── Color.kt                     # DarkBackground, DarkSurface, AccentRed,
│                                  TextPrimary, getTeamColorById()
├── Theme.kt                     # RaceDashTheme with animateColorAsState(500ms)
└── Type.kt                      # Typography
```

### 5.3 Navigation Routes (MainActivity.kt)
```
"dashboard"                              → DashboardScreen
"race_detail/{raceId}"                   → RaceDetailScreen
"session_result/{raceId}/{sessionName}"  → SessionResultScreen
"driver_detail/{driverCode}"             → DriverProfileScreen  ← UPDATED
"team_detail/{teamId}"                   → TeamDetailScreen
"head_to_head"                           → HeadToHeadScreen     ← NEW
```

### 5.4 Bottom Navigation Tabs
HOME (DashboardScreen) | DRIVERS (DriversScreen) | TEAMS (TeamsScreen)
| SETTINGS (ProfileScreen)

### 5.5 DashboardViewModel StateFlows
```kotlin
// Theme
_activeThemeColor: MutableStateFlow<Color>    // Default: 0xFFE10600 (F1 Red)
activeThemeColor: StateFlow<Color>

// Settings
_spoilerFreeMode: MutableStateFlow<Boolean>   // Masks names/points in standings
_useLocalTime: MutableStateFlow<Boolean>      // Session time display
_accentLocked: MutableStateFlow<Boolean>      // Prevents theme colour changes
_isRefreshing: MutableStateFlow<Boolean>      // Pull-to-refresh state

// Notification prefs (via DataStore)
notificationPrefs: StateFlow<NotificationPrefs>
// NotificationPrefs: notifyRace, notifyQualifying, notifySprint,
//                    notifySprintQualifying (all Boolean)

// Data
raceEvents: StateFlow<List<RaceEvent>>        // From Firebase calendar
enrichedRaces: StateFlow<List<Race>>          // Firebase + circuit details merged
driverStandings: StateFlow<List<DashboardStanding>>
constructorStandings: StateFlow<List<ConstructorStanding>>
resultsByRound: StateFlow<Map<Int, RoundResults>>
lastUpdated: StateFlow<String>

// Functions
updateThemeColor(constructorId)
updateThemeColorIfUnlocked(constructorId)     // Respects accent lock
resetThemeColor()
toggleSpoilerFree()
toggleLocalTime()
toggleAccentLock()
refresh()                                     // 1200ms visual delay
enrichRaceWithCircuitDetails(race)
setNotifyRace(Boolean)
setNotifyQualifying(Boolean)
setNotifySprint(Boolean)
setNotifySprintQualifying(Boolean)
```

### 5.6 Circuit Details Map (hardcoded in DashboardViewModel)
```kotlin
private val circuitDetails = mapOf(
    1  to Triple(58, 5.278, 1996),   // Australia
    2  to Triple(56, 5.451, 2004),   // China
    3  to Triple(53, 5.807, 1987),   // Japan
    4  to Triple(57, 5.412, 2022),   // Miami
    5  to Triple(70, 4.361, 1978),   // Canada
    6  to Triple(78, 3.337, 1929),   // Monaco
    7  to Triple(66, 4.657, 1991),   // Barcelona
    8  to Triple(71, 4.318, 1970),   // Austria
    9  to Triple(52, 5.891, 1950),   // United Kingdom
    10 to Triple(44, 7.004, 1925),   // Belgium
    11 to Triple(70, 4.381, 1986),   // Hungary
    12 to Triple(72, 4.259, 1985),   // Netherlands
    13 to Triple(53, 5.793, 1950),   // Italy
    14 to Triple(53, 5.079, 2026),   // Spain (Madrid — new circuit)
    15 to Triple(51, 6.003, 2021),   // Azerbaijan
    16 to Triple(61, 5.063, 2008),   // Singapore
    17 to Triple(56, 5.513, 2012),   // United States
    18 to Triple(71, 4.304, 2015),   // Mexico
    19 to Triple(71, 4.309, 2019),   // Brazil
    20 to Triple(50, 6.120, 2023),   // Las Vegas
    21 to Triple(57, 5.380, 2021),   // Qatar
    22 to Triple(58, 5.281, 2009)    // Abu Dhabi
)
```

### 5.7 Team Color Registry (Color.kt — getTeamColorById)
```kotlin
"mclaren"         -> Color(0xFFFF8000)
"red_bull_racing" -> Color(0xFF3671C6)
"ferrari"         -> Color(0xFFE80020)
"mercedes"        -> Color(0xFF27F4D2)
"aston_martin"    -> Color(0xFF229971)
"alpine"          -> Color(0xFFFF87BC)
"haas"            -> Color(0xFFB6BABD)
"rb"              -> Color(0xFF6692FF)
"williams"        -> Color(0xFF64C4FF)
"kick_sauber"     -> Color(0xFF52E252)
"audi"            -> Color(0xFF999999)   ← added
"cadillac"        -> Color(0xFFFFFFFF)   ← added
default           -> Color(0xFFE10600)
```

### 5.8 mapConstructorId (DashboardViewModel)
```kotlin
private fun mapConstructorId(team: String): String {
    return when {
        team.contains("McLaren", ignoreCase = true)      -> "mclaren"
        team.contains("Red Bull", ignoreCase = true)     -> "red_bull_racing"
        team.contains("Ferrari", ignoreCase = true)      -> "ferrari"
        team.contains("Mercedes", ignoreCase = true)     -> "mercedes"
        team.contains("Aston Martin", ignoreCase = true) -> "aston_martin"
        team.contains("Alpine", ignoreCase = true)       -> "alpine"
        team.contains("Haas", ignoreCase = true)         -> "haas"
        team.contains("Racing Bulls", ignoreCase = true) -> "rb"
        team.contains("Williams", ignoreCase = true)     -> "williams"
        team.contains("Audi", ignoreCase = true)         -> "audi"
        team.contains("Cadillac", ignoreCase = true)     -> "cadillac"
        else -> team.lowercase().replace(" ", "_")
    }
}
```

### 5.9 Compound Color Registry (RaceDetailScreen.kt)
```kotlin
"SOFT"         -> Color(0xFFE8002D)
"MEDIUM"       -> Color(0xFFFFD514)
"HARD"         -> Color(0xFFF0F0F0)
"INTERMEDIATE" -> Color(0xFF43B02A)
"WET"          -> Color(0xFF0067FF)
else           -> Color(0xFF888888)
```

### 5.10 F1 Points System
Race: P1=25, P2=18, P3=15, P4=12, P5=10, P6=8, P7=6, P8=4, P9=2, P10=1
+1 bonus point for fastest lap if driver finishes in top 10
Fastest lap shown in purple Color(0xFFAB20FD) with ⚡ icon

Sprint: P1=8, P2=7, P3=6, P4=5, P5=4, P6=3, P7=2, P8=1

---

## 6. KEY SCREENS & UX FLOWS

### 6.1 Dashboard (NextRaceScreen.kt — DashboardScreen)
- F1RacePager: HorizontalPager showing all 22 races
  - Upcoming: live countdown (DAYS/HRS/MIN) updating every second
  - Completed: "FINISHED" badge
  - Auto-scrolls to first SCHEDULED race on load
- SeasonProgressBar: "2026 SEASON — Round X of 22"
- ChampionshipBattleCard: P1 vs P2, point gap, spoiler-free aware
- Driver Standings: TOP 3 with team color accent bars
- Pull-to-refresh: PullToRefreshBox (1200ms visual delay)
- Spoiler-Free Mode: masks driver last names and points when active

### 6.2 Race Detail (RaceDetailScreen.kt)
Three-button toggle: "Schedule" | "Telemetry" | "Timeline"

SCHEDULE VIEW:
- Session rows with icons, time, status badges
- Practice rows: greyed out, NOT tappable
- Race/Qualifying/Sprint/SprintQualifying: tappable → SessionResultScreen
- NEXT badge only if race.status != COMPLETED
- Below sessions: Circuit Info, Previous Winner, Circuit Facts

TELEMETRY VIEW (completed races only):
- ⚡ FASTEST LAPS: ranked cards, sector times, speed trap, purple P1
- 🏎 TYRE STRATEGY: bar chart per driver, compound colours, stint lengths
- 🔧 PIT STOPS: sorted by lap, gold ⚡ <2.0s, green ✓ <2.5s
- "PROCESSING" badge if telemetry empty on completed race

TIMELINE VIEW (NEW):
- Stint chart: horizontal bars per driver, compound colour coded
- Compound letter (S/M/H/I/W) shown if bar wide enough
- Drivers sorted by final race position
- Pit stop events list below chart, sorted by lap

### 6.3 Session Result (SessionResultScreen.kt)
- Race: RaceResultRow with F1 points + fastest lap purple trophy
- Qualifying: QualiResultRow with Q1/Q2/Q3 times
- Sprint: RaceResultRow with sprint points
- Sprint Qualifying: QualiResultRow

### 6.4 Driver Profile (DriverProfileScreen.kt) — NEW
- Header card: team colour tint (15% alpha), large driver code (48sp),
  full name, team name, championship position badge, points
- Season stats row: Races, Best Finish, Points
- Race-by-race: round, flag, race name, finishing position (coloured),
  gap/time string
- Qualifying: Q1/Q2/Q3 per round
- Position colours: gold P1, silver P2, bronze P3, accent P4-10, grey else
- Route: "driver_detail/{driverCode}"

### 6.5 Head-to-Head (HeadToHeadScreen.kt) — NEW
- Two ExposedDropdownMenuBox selectors from driverStandings
- VS divider row with both codes in team colours
- Stat comparison rows (winner side highlighted in accent):
  Championship Position, Points, Races, Wins, Podiums, Best Finish,
  Avg Finish, Qualifying H2H (e.g. "8 - 4")
- Round-by-round table: flag, race name, both positions colour-coded
- Route: "head_to_head"
- Entry: "Compare Drivers" button at top of DriversScreen

### 6.6 Drivers Screen (DriversScreen.kt)
- All 20 drivers grouped by team
- "Compare Drivers" button → HeadToHeadScreen
- Tap driver → DriverProfileScreen (via "driver_detail/{driverCode}")
- spoilerFreeMode collected and passed; masks driver names when active

### 6.7 Teams Screen (TeamsScreen.kt)
- 10 teams sorted by constructor standing
- TeamDetailScreen: colour accent, constructor standing, both drivers with
  position badges, points per race from Firebase, team bio

### 6.8 Settings Screen (ProfileScreen in MainActivity.kt)
DATA section:
- Last Synced: relative timestamp ("5 minutes ago", "Just now") green dot
- Data Source: "OpenF1 API → Firebase Realtime DB"

EXPERIENCE section:
- Spoiler-Free Mode: masks driver names/points in standings
- Session Times toggle
- Notifications section: 4 per-type toggles (Race, Qualifying, Sprint,
  Sprint Qualifying) each with subtitle "1 hour before..."
  Backed by DataStore, reschedules WorkManager on change

THEME section:
- Accent Color preview swatch
- Lock Accent Color toggle
- Reset to F1 Red button

ABOUT section:
- Version: 1.0.0 (Beta)
- Data Source: openf1.org

Footer: "RaceDash BETA — Free forever · No ads · No subscriptions"

---

## 7. DYNAMIC THEMING ENGINE
- Tapping driver card → updateThemeColorIfUnlocked(constructorId)
- If accentLocked = false → updates _activeThemeColor
- animateColorAsState(tween(500ms)) in Theme.kt
- RaceDashTheme copies colorScheme with animated primary/secondary/tertiary

---

## 8. NOTIFICATION SYSTEM
- NotificationWorker.kt: CoroutineWorker, builds and fires notification
- NotificationScheduler.kt: OneTimeWorkRequest per session, 1hr before
- NotificationPreferences.kt: DataStore Preferences, 4 Boolean keys:
  NOTIFY_RACE (default true), NOTIFY_QUALIFYING (default true),
  NOTIFY_SPRINT (default false), NOTIFY_SPRINT_QUALIFYING (default false)
- scheduleForCalendar(context, races, prefs) — only schedules enabled types
- Tag: "racedash_session" — cancel/reschedule all in one call
- Channel ID: "racedash_sessions"
- Android 13+: POST_NOTIFICATIONS runtime permission on first launch
- Reschedules when enrichedRaces updates or prefs change

---

## 9. 2026 DRIVER ROSTER (get2026Drivers())
Mercedes:      RUS (George Russell #63),    ANT (Kimi Antonelli #12)
Ferrari:       LEC (Charles Leclerc #16),   HAM (Lewis Hamilton #44)
McLaren:       NOR (Lando Norris #4),       PIA (Oscar Piastri #81)
Red Bull:      VER (Max Verstappen #1),     HAD (Isack Hadjar #6)
Alpine:        GAS (Pierre Gasly #10),      COL (Franco Colapinto #43)
Haas:          OCO (Esteban Ocon #31),      BEA (Oliver Bearman #87)
Racing Bulls:  LAW (Liam Lawson #30),       LIN (Arvid Lindblad #5)
Williams:      SAI (Carlos Sainz #55),      ALB (Alexander Albon #23)
Audi:          HUL (Nico Hulkenberg #27),   BOR (Gabriel Bortoleto #11)
Cadillac:      PER (Sergio Perez #11),      BOT (Valtteri Bottas #77)
Aston Martin:  ALO (Fernando Alonso #14),   STR (Lance Stroll #18)

---

## 10. 2026 TEAM ROSTER (get2026Teams())
mclaren, mercedes, ferrari, red_bull_racing, alpine, haas, rb,
williams, audi, cadillac, aston_martin

Audi replaced Sauber/Kick Sauber for 2026.
Cadillac is the new 11th team for 2026.

---

## 11. OPTIMISATIONS APPLIED

### 11.1 Firebase Offline Persistence
```kotlin
// MainActivity.kt — before setContent{}
FirebaseDatabase.getInstance().setPersistenceEnabled(true)
```
App loads instantly from disk cache on relaunch. Works fully offline.

### 11.2 Coil Disk Cache
All AsyncImage calls use diskCachePolicy(CachePolicy.ENABLED).
Driver headshots don't re-fetch on every launch.

### 11.3 Rate Limiting Guard
0.4s sleep before every OpenF1 API call via OPENF1_REQUEST_DELAY constant.
Prevents the intermittent empty-response failures caused by hammering the API.

### 11.4 Spoiler-Free Mode Wired Up
Collected in DashboardScreen and DriversScreen.
Masks driver last names → "??????" and points → "— PTS" when active.

### 11.5 Audi + Cadillac Colors Fixed
Both added to getTeamColorById() and mapConstructorId(). Previously
fell through to default F1 Red.

---

## 12. ROADMAP — REMAINING FEATURES

DONE:
✅ Firebase data pipeline (calendar, standings, results, telemetry)
✅ GitHub Actions (every 30 min, push trigger, workflow_dispatch)
✅ Race detail: schedule + telemetry toggle
✅ Session result full-screen navigation
✅ Sprint weekend detection + sprint result tabs
✅ Tyre strategy visualization
✅ Pit stop tracker
✅ Fastest lap trophy + bonus point
✅ Race replay timeline (stint chart + pit stops)
✅ Dynamic theme engine (constructor colours, 500ms animation)
✅ Dashboard: countdown, season progress, championship battle, top 3
✅ Driver profile screen (DriverProfileScreen.kt)
✅ Head-to-head comparison (HeadToHeadScreen.kt)
✅ Driver detail: headshots, career stats
✅ Team detail: both drivers, Firebase standings
✅ Settings: spoiler-free, accent lock, last synced
✅ Pull-to-refresh
✅ Local notifications (WorkManager) with per-type DataStore prefs
✅ 2026 driver/team roster (Audi, Cadillac, all new drivers)
✅ Firebase offline persistence
✅ Season driverProfiles node (headshot URLs + team colours from OpenF1)
✅ Field-level merge BFF (no data ever lost on partial API response)

NOT YET BUILT:
🔲 Homescreen Widgets — Countdown + Standings (Glance API)
🔲 Drive to Survive Onboarding (team picker quiz, first launch)
🔲 Predictive Gaming (podium picker, local scoring)
🔲 Skeleton/shimmer loading states
🔲 Sealed Result<T> for Firebase error states
🔲 CircuitRepository (move circuitDetails out of ViewModel)

---

## 13. KNOWN ISSUES & NOTES
- OpenF1 /drivers endpoint occasionally returns empty for specific session
  keys due to post-race indexing lag. BFF now falls back to meeting_key
  query and cached_profiles so this no longer blocks any data
- Driver headshots for new 2026 drivers (Hadjar, Colapinto, Lindblad,
  Bortoleto) may return empty from F1 official URLs — fallback to code badge.
  The driverProfiles Firebase node will auto-populate once OpenF1 has them.
- Canada GP (round 5) telemetry (pit stops + fastest laps) was unavailable
  on OpenF1 for several days post-race. Field-level merge preserves whatever
  data exists and fills in gaps on subsequent runs automatically.
- bff_updater.py and firebase-adminsdk.json are in SEPARATE repo (RaceDash-BFF)
  on Mac — Gemini/Codex AI does NOT have access to these files.
- All Kotlin files are in main Android Studio project — Gemini/Codex has
  full access.
- If GitHub Actions workflow shows as disabled: go to repo → Actions →
  Enable workflow. Make a dummy commit to reset inactivity timer.
- DriverProfileScreen: Points stat icon should be Icons.Filled.EmojiEvents
  not Icons.Filled.Schedule — fix manually if Codex generated wrong icon.
