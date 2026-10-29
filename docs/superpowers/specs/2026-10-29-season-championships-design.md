# Selected-season championships

Implement the supplied championship-first feature specification on personal RaceDash, starting at verified remote aff0bf1093594ffec950c4d2077478f01c972a7f. Keep all work isolated; preserve the dirty primary checkout.

Evolve the existing per-season archive with an additive championship object containing final-race standings snapshots, not summed results. Keep the existing race schema/importer compatible. Archive seasons stop at 2022; 2023+ standings use the shared OpenF1 client. One normalized SeasonChampionship model reaches Compose. Calendar and standings failures remain independent. Existing three-season archive caching stays bounded.

The compact champion summary leads, Drivers has primary typography and Constructors secondary typography. A hairline-separated standings section defaults to five Drivers, switches to Constructors, and expands in place. Calendar follows with compact progress. No new hero cards, palette, navigation, backend, or whole-app redesign. 1950–1957 explicitly say Constructors' Championship not contested / Introduced in 1958. Completed validated P1 gets World Champion; in-progress P1 is only a leader. Current completion uses trusted BFF race status, never device time.

Alternatives: giant champion cards would worsen existing card density; a separate standings screen would hide core information; a parallel database would duplicate the established source boundary. The supplied in-place editorial approach is the smallest complete fit.

Validate generator boundaries/references/final snapshots, deterministic regeneration, OpenF1 normalization and completion semantics, and focused Compose behavior/layout at handset/320dp and 1.5 font scale in all themes. Run unit/debug/release-R8/lint checks, independent scoped review, normal push, verify remote equality, then rebuild and inspect the signed debug APK from pushed HEAD. No Firebase production or BFF changes.
