# RaceDash launch checklist

Updated 2026-12-23. The app builds, is tested and runs as a shrunk release. **It is not live yet**: the steps below need the owner's accounts, identity or decisions.

Status: DONE has evidence, OWNER needs the owner, VERIFY must be checked on the Play-delivered build.

## Do these in order

| # | status | step | how |
|---|---|---|---|
| 1 | OWNER | Legal identity | Fill the five placeholders in `app/src/main/assets/legal/config.json`: legal name, support email, jurisdiction, public privacy URL, public account-deletion URL. The app shows these pages, so do it before building |
| 2 | OWNER | Publish the legal pages | `python3 tools/generate_legal_site.py --release` refuses to run while placeholders remain. Then deploy Hosting and open both URLs signed out |
| 3 | OWNER | Upload key | Create it, back it up, copy `keystore.properties.example` to `keystore.properties` (gitignored) |
| 4 | OWNER | Build | `./gradlew :app:bundleRelease`. Raise `versionCode` for every upload |
| 5 | OWNER | Price | **Set the price before any release, including tests.** Once an app has been offered free it [can't be changed to paid](https://support.google.com/googleplay/android-developer/answer/6334373) without a new package name. Paid apps need a payments profile. Give testers promo codes |
| 6 | OWNER | Play App Signing | Add the Play app-signing SHA-1 and SHA-256 to the Firebase Android app, or Google sign-in and App Check will fail on installs from Play. Download the refreshed `google-services.json` |
| 7 | OWNER | Backend | Deploy indexes, functions, then rules in the order in [community-expansion-rollout.md](community-expansion-rollout.md). Confirm production RTDB rules are read only for clients |
| 8 | OWNER | Moderation | Name who reviews reports and give them access. See [community-moderation-runbook.md](community-moderation-runbook.md) |
| 9 | OWNER | Play forms | Data safety ([draft](data-and-play-safety.md)), content rating (has user content), target audience, ads: none, app access login for reviewers |
| 10 | OWNER | Store listing | Text and graphics are ready in [store/](store/listing.md) |
| 11 | VERIFY | Internal testing build | Install from Play and check the list below |
| 12 | OWNER | Closed test, then staged rollout | Personal developer accounts created after 13 Nov 2023 need 12 testers opted in for 14 days in a row before Google allows a public release |

## Check on the internal testing build

- Google and email sign-in, then posting a rating, a review and a comment
- Reporting, blocking and deleting an account end to end
- Reminders arrive, and nothing breaks when notification permission is refused
- Widgets add, refresh and survive a restart
- Share cards open in a few receiving apps
- TalkBack through Home, a race page, Replay and Lap duel
- Crashlytics receives a test crash with readable line numbers

## Third-party material

106 rows are tracked in [third-party-materials.csv](third-party-materials.csv). As recorded on 2026-11-02, 68 need permission (driver, car and circuit images, team logos), 29 are unknown and 1 is non-commercial only (Jolpica). None of this has been cleared since. The owner has decided to launch with the current artwork and data. Store screenshots show the same material.

## Not included

No ads, subscriptions, in-app purchases or paid tier. Every feature ships in the one app.
