# Widget data sources and limits

Reviewed 11 November 2026.

The F1 widgets reuse RaceDash's existing Firebase public season payload and parsers. They do not reconstruct championship standings from race results. A shared snapshot persists only public race, classification and selected-entity data. Source freshness uses the backend lastUpdated timestamp; unavailable timestamps remain unknown.

Driver Timeline reuses currentDriverProgression and its official post-race championship snapshots. Values are cumulative championship points. Missing round snapshots remain null and future rounds are distinct from completed rounds.

Champion choices come from the existing bundled historical/driver_careers.json asset, with the existing canonical profile IDs. Every card states Records through 2022; totals are limited to that archive coverage. Unknown poles remain unavailable. Active champions' later seasons are not silently added or estimated.

## F1 News

F1 News shows an unavailable state pending a feed that permits headline redistribution in RaceDash. The Formula 1 RSS terms limit redistribution to non-commercial use and restrict aggregation. [Formula 1 legal notices](https://www.formula1.com/en/information/legal-notices.7egvZU48hzrypubGBNcQKt)

## Graphics

The widgets distribute no newly downloaded photographs, team marks, illustrated helmets or reference-screen crops. Original geometric motifs and data charts provide the artwork. Existing in-app imagery is not redistributed into the widget collection without verified rights.

## Refresh

One shared 30-minute periodic WorkManager job refreshes the snapshot and rerenders all installed providers. A coalesced one-time request handles configuration/add/app-refresh. Android may defer work. Offline periodic runs rerender cached time states without retry storms. App-owned public data flow changes publish the same snapshot while widgets are present; theme changes rerender immediately. Countdown labels use coarse days and an exact local timestamp rather than stale minute digits.
