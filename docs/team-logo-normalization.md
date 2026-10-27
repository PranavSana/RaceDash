# Teams logo optical normalization — 27 October 2026

Base: `242c0a791728aa5f52e31edb81cfd8918a693336`, branch
`feat/race-ratings-community`.

`TeamLogoPresentation` owns all 11 constructors' color/contrast assets, optical
scales and horizontal biases. `TeamLogo` aligns both its scaled child box and the
aspect-fitted artwork to the trailing edge. Centering either layer would shift
tall marks inward again. Every current bias is `1.0`; the tightly cropped assets
need no extra individual horizontal offsets.

The former 4dp inset is removed, using the existing 14dp list / 16dp hero outer
margins for edge clearance. List frames remain 72 × 48dp; detail frames remain
104 × 72dp. A shared scale works in both contexts, so separate list/detail
settings are unnecessary. Values never exceed the frame, and `ContentScale.Fit`
preserves aspect ratio. Points/wins, driver portraits, card dimensions, team
colors, standings and the rest of TeamsScreen are unchanged.

## Optical settings

The size changes below are calculated from the existing asset bounds and fit
geometry relative to the previous inset rendering; they are not visual-QA claims.

| Constructor | Scale | List artwork size change | Detail artwork size change |
|---|---:|---:|---:|
| Mercedes | 1.00 | +20.0% | +12.5% |
| Ferrari | 1.00 | +20.0% | +12.5% |
| Red Bull | 0.88 | −1.0% | −4.7% |
| McLaren | 0.88 | −1.0% | −4.7% |
| Racing Bulls | 0.75 | −10.0% | −15.6% |
| Alpine | 0.92 | +3.5% | −0.3% |
| Haas | 0.84 | +0.8% | −5.5% |
| Audi | 1.00 | +12.5% | +8.3% |
| Williams | 0.74 | −16.7% | −19.8% |
| Aston Martin | 1.00 | +12.5% | +8.3% |
| Cadillac | 1.00 | +12.5% | +8.3% |

Thin lockups and crests use the available space while the dense Racing Bulls and
Williams symbols are restrained. The same trailing anchor applies at every
scale. Mercedes retains positive black/teal artwork on Light and negative
white/teal artwork on dark surfaces; Aston Martin, Audi and Cadillac retain their
existing contrast variants. No tint, redraw, stretch or background was added.

## Assets and verification

All 15 bundled team-logo WebPs were decoded and their alpha-channel bounds
inspected. Every bounding box already spans the complete image, so no crops were
needed and no image asset was changed. Numerical fit checks confirmed that all
11 profiles preserve aspect ratio and stay within both frame sizes.

One targeted Gradle batch passed:

```sh
./gradlew testDebugUnitTest --tests com.sana.racedash.TeamLogoPresentationTest \
  --tests com.sana.racedash.ConstructorBrandTest assembleDebug \
  assembleDebugAndroidTest assembleRelease lintDebug \
  -x uploadCrashlyticsMappingFileRelease
```

Results: 11 unit tests passed; debug/test APK builds passed; release/R8 passed;
debug lint passed with zero errors and 74 existing warnings. One headless API 35
instrumentation case, `mercedesLightArtworkKeepsDarkInkAndPetronasTeal`, passed
without screenshot capture. The new unit coverage pins all 11 configurations,
safe scales/biases, asset variants and the common trailing anchor.

No visual QA, screenshots, backend/Firebase tests or deployments were performed.
The debug APK export is rebuilt after pushing the commit, then checked for
package name, debug signature, size and SHA-256 before replacing the Desktop APK.
