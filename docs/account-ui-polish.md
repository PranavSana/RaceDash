# Account UI polish — 27 October 2026

Base: `af82c0dbb538ad5602128441b99fb2be78f3c42d`, branch
`feat/race-ratings-community`. Changes are confined to account presentation,
targeted UI tests, provider artwork/font assets and their documentation.

The sheet uses 16dp page margins, grouped 4/8/16dp spacing, the official Google G
and provider button treatment, a framed disabled/filled enabled email submit
button, equal secondary action boxes, a deliberate guest section and compact
legal/footer grouping. Action pairs measure their labels and stack when needed.
Existing validation, callbacks, Credential Manager, OAuth configuration, legal
routes, shared review/consent buttons, backend and navigation remain unchanged.
Asset provenance and the bundled font licence are documented in
[Google sign-in assets](assets/google-sign-in.md).

## Recorded verification

- `testDebugUnitTest`: 61 tests, zero failures.
- `assembleDebug`, `assembleDebugAndroidTest`, `assembleRelease` including R8:
  passed. Release Crashlytics mapping upload was explicitly excluded.
- `lintDebug`: passed, zero errors and 74 existing warnings. The font licence is
  packaged as an asset and was confirmed in both debug and release APKs.
- Account Compose instrumentation passed on API 35 at 411dp/1.0x in Light, Grey,
  AMOLED, System/light and System/dark; also at 320dp/1.5x in AMOLED.
  Coverage includes button roles/states, paired bounds, text fitting, guest/legal
  access, create/reset/username states, scrolling and text input. The final narrow
  pass also checks that the complete privacy note can be scrolled into view.
- Captures were inspected for alignment, enabled/disabled styling, Google mark,
  secondary boxes, legal/footer text and narrow fallback.
- Separate experimental native-IME checks passed at 411dp/1.0x in Light, Grey
  and AMOLED. At 320dp/1.5x the helper could not bring Sign in fully above the
  keyboard through accessibility scrolling. This native narrow check did not
  pass and remains a verification limitation; Compose narrow checks passed.
  The experimental native helper is not retained as a regression test.

Further testing was stopped at the user's request. No Firebase/backend resources
were deployed, no production authentication was exercised, and the old dirty
primary checkout was not modified. No claim is made that native narrow-keyboard
behavior is fully verified.
