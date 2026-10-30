# Career profiles and verified facts

Start: verified personal remote 90623816c688e76e294feee6d99fffea6381f1e0, clean existing isolated worktree. Implement the supplied feature specification; no main merge/force push, Firebase/Community/backend change, global search, sharing redesign or Astra audit.

## Decisions and interfaces

Extend the existing generator with two compact `historical/driver_careers.json` and `historical/constructor_careers.json` indexes. Keep existing 74 season assets compatible. Profiles use legacy driverRef/constructorRef IDs; modern newcomers use stable normalized-name IDs, with explicit alias tests and no driver-number identity or constructor-lineage merging. A small identity registry determines modern enrichment eligibility, not hand-maintained statistics.

Metric definitions: championship positions/points/titles use final standings; only completed P1 seasons are titles. Driver wins/podium finishes use official GP classification credits; constructor wins deduplicate a race shared by multiple result rows. Entries are distinct GP race IDs with a result record (including DNS/DNQ), never labeled starts. Qualifying P1 counts are shown only for complete qualifying coverage and explicitly called Qualifying P1, not asserted as penalty-adjusted FIA pole awards. Sprint wins excluded. Preserve exact decimal points and multiple constructors per driver-season. Pre-1958 constructor participation has no championship rank/title.

Generator schema: each index `{schemaVersion:1,firstSeason:1950,lastSeason:2022,profiles:{id:{id,name,code?,nationality?,seasons:[{year,position?,points?,wins,podiums?,qualifyingFirsts?,entries?,teams:[{id,name}],drivers:[{id,name}],completed:true,source:"legacy"}]}}}`. Driver seasons have teams; constructors have drivers. Summary is derived from compact seasons, never scanning all per-race assets in Android.

Android normalized model: ProfileIdentity(id,name,code?); CareerSeason(year,position?,points?,wins:Int?,podiums:Int?,qualifyingFirsts:Int?,entries:Int?,teams:List<ProfileIdentity>,drivers:List<ProfileIdentity>,completed:Boolean,source:String); ProfileKind DRIVER/CONSTRUCTOR; ProfileFact(id,title,text,detail?,sources:List<FactSource>); CareerProfile(kind,identity,seasons,facts,coverageLabel,complete,loading,message?,active). Root defines these types. ProfileRepository loads selected legacy records off-main, emits baseline promptly, then shared cached OpenF1 season aggregates progressively (2023..previous year) only when subject participated recently; active overlay uses existing BFF state. Never present a partial sum as a complete career total.

UI contract: new CareerProfileScreen(profile,onBack,onRetry,onDriver,onConstructor,imageUrls=emptyList,currentSummary:@Composable()->Unit={},currentDetails:@Composable()->Unit={}). Compact identity/summary → current summary when active → timeline → teams/drivers → Facts → current race/quali details. Top few seasons/facts expand in place; hairlines, wrapping, 48dp actions and existing themes. Existing current wrappers accept a CareerProfile and supply current content. Historical routes use canonical IDs; old code routes resolve through identity layer. Preserve back stack/season context.

Facts: a separate versioned bundled curated asset with canonical entity associations, dated verification sources and no Reddit identity/prose. Reddit rows are discovery-only; research ledger tracks accepted/rejected claims in original wording. Aim30–50 verified facts, prefer fewer to weak verification. Only authoritative/reputable sources; sources inspectable on expansion via ordinary safe HTTPS browser intent.

## Execution

1. TDD generator/index boundaries, exact representative seasons, multiple teams, missing codes, decimals and coverage. Regenerate deterministically; count/measure indexes.
2. TDD identity, parsers and profile repository (retired offline; progressive modern/current; error keeps baseline; cache reuse/no startup prefetch). Reuse shared HistoricalRepository/OpenF1Client, batch Race/Qualifying results by supported repeated session_key filters; no per-profile HTTP stack.
3. UI/UX Pro Max focused profile composition; retire hand-maintained career stats/essays and their callers. Wire current/historical canonical routes and clickable standings; targeted Compose/navigation/restoration tests.
4. Curate/verify Facts from Reddit candidates; validate references/URLs/duplicates/metadata; no runtime Reddit access.
5. Focused generator/JVM/Compose/theme/narrow/large-font checks and scoped independent review. Debug + release/R8/lint with `-x uploadCrashlyticsMappingFileRelease`, no deployment/certification.
6. Commit/push personal feat/race-ratings-community, verify local/remote equality, rebuild signed debug APK at pushed HEAD, inspect existing certificate/package/size/SHA256, replace Desktop test APK. Verify worktree clean and primary content/status untouched.
