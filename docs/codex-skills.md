# RaceDash Codex skills

Configured on 29 October 2026 for this personal RaceDash worktree only. Source revisions and selected directories are pinned in [`.agents/skill-sources.json`](../.agents/skill-sources.json). Downloaded packs live in **this repository's `.agents/skills/`**, which `.agents/.gitignore` excludes from commits. No third-party repository, CLI dependency tree, connector, or new global plugin is committed or installed globally.

Codex officially discovers repository skills from `.agents/skills` between the current working directory and repository root, including symlinked skill folders. It initially loads names/descriptions, then reads instructions only when relevant. See [OpenAI's local discovery documentation](https://learn.chatgpt.com/docs/build-skills). Start future RaceDash sessions in this worktree. Other RaceDash checkouts need their own local installation; unrelated repositories do not inherit these additions. If the selector has not refreshed, restart Codex or start a new turn. Existing global skills can still appear alongside these; Codex does not merge equal names.

## Sources and selection

| Source | Local installation | Use in RaceDash |
| --- | --- | --- |
| [Google Android `android/skills`](https://github.com/android/skills) | Official Codex Skill Installer, pinned GitHub paths, explicit `--dest "$PWD/.agents/skills"` | `jetpack-compose-performance`, `adaptive`, `testing-setup`, `android-profiler`, `r8-analyzer`, `anr-audit-and-fix`, `android-intent-security`, `android-permissions-security`, `edge-to-edge`, `play-policy-insights`, `agp-9-upgrade` |
| [Firebase `firebase/skills`](https://github.com/firebase/skills), now redirects to [`firebase/agent-skills`](https://github.com/firebase/agent-skills) | Same explicit repository-local destination; official README supports manual copying/Agent Skills CLI | `firebase-basics`, `firebase-auth-basics`, `firebase-firestore`, `firestore-rules-creation`, `firebase-security-rules-auditor`, `firebase-crashlytics` |
| [UI/UX Pro Max `nextlevelbuilder/ui-ux-pro-max-skill`](https://github.com/nextlevelbuilder/ui-ux-pro-max-skill) | Inspected canonical CLI template generator, `generatePlatformFiles(staging, 'codex')`, no global flag; copied only the generated `ui-ux-pro-max` directory into `.agents/skills` | Hierarchy, spacing, typography, accessibility, responsive layout, interaction, focused consistency/polish review |

The UI/UX CLI's current default also bundles six sibling packs (brand, design, design-system, banner-design, slides, ui-styling). Those were generated in temporary staging only and **not installed into RaceDash**. No global npm installation or shell startup change was needed. Python/Node already existed. The inspected template generator uses built-in Node modules and copies local assets; no credentials or remote installer script was executed.

Android's official pack focuses on specialized workflows, rather than duplicating every basic Compose recipe. Firebase's selected pack has no dedicated Cloud Functions, Cloud Scheduler, RTDB, index migration, or emulator-testing skill; use existing RaceDash backend/security docs, tests and current official Firebase documentation for those areas. Do not install unrelated AI, Hosting, Data Connect, billing, Wear, TV or XR skills to fill that gap.

## Priority and conflicts

1. Explicit user instructions.
2. Existing RaceDash architecture, privacy/security decisions and design language.
3. **Existing Superpowers** process rules: brainstorming, plans, TDD, debugging, implementation, verification and review.
4. Official Android/Firebase domain guidance.
5. UI/UX advisory recommendations.

Superpowers was already installed and discoverable in the existing Codex skill catalog. It was not reinstalled, copied, replaced or modified. These additions supply domain knowledge; they do not create another process framework.

RaceDash remains premium/editorial and F1-inspired: AMOLED/Grey/Light/System themes, red accent, thin hairlines, large editorial typography and compact intentional UI. UI/UX suggestions do not authorize a new generic Material/SaaS design system. Use RaceDash tokens and existing Android accessibility targets (48dp), not generic web pixel defaults. Generic recommendations to migrate navigation, add DI, upgrade AGP or introduce screenshot infrastructure are subordinate to the authorized task and existing architecture. A skill does not authorize a deployment, migration, production write or credential change.

## Activation

Select the smallest relevant skill set:

- Compose scrolling/recomposition: `jetpack-compose-performance`; resizing/state retention: `adaptive`.
- Existing test infrastructure changes: `testing-setup`; routine targeted tests retain RaceDash's existing JUnit/Compose runner.
- A measured ANR/profile/R8 problem: its specific Android skill. Do not run a profiling or release campaign on every UI edit.
- Intent/exported-component or permission work: the corresponding security skill.
- Insets/system bars: `edge-to-edge`; actual AGP migration: `agp-9-upgrade`; launch review: `play-policy-insights`.
- Firestore/schema/index or Auth changes: the corresponding Firebase skill. Rules changes/audits: rules creation/security auditor. Emulator checks follow RaceDash's existing trusted-write tests.
- UI polish: `ui-ux-pro-max`, with focused UX/Compose searches. Preserve the established RaceDash visual system; avoid generating a replacement palette or font system.

Load only the selected `SKILL.md`, then the references needed for the task. Do not force-load every installed skill or run sample features to prove discovery.

## Safe update/reinstallation

1. Read the canonical repositories' current README and installation source. Verify owner, URL, selected paths and Codex compatibility; review changes from the pinned revision.
2. Install into a temporary project directory first. Use an explicit destination for Android/Firebase with the official Codex `skill-installer/scripts/install-skill-from-github.py --repo OWNER/REPO --ref REVIEWED_SHA --path SELECTED_PATHS --dest STAGING/.agents/skills`. The standard installer rejects existing skill directories; never overwrite unrelated skills.
3. For UI/UX, inspect the canonical CLI's `src/utils/template.ts` and Codex platform template. Run its project-local generator in staging (or inspected `uipro init --ai codex`, without `--global`), then copy only the desired generated skill. Do not copy its six unrelated sibling packs.
4. Compare files, preserve licenses/resources, then replace only the selected project-local directories. Update the source pins in `.agents/skill-sources.json`. Do not modify global Codex/Git configuration, existing Superpowers or another checkout.
5. Verify `SKILL.md` front matter, referenced resources and read access under `.agents/skills`. Refresh the Codex catalog if needed. Commit only the pins, ignore rule and this usage documentation; keep downloaded packs ignored.

## Setup verification and safety

18 local skill directories were discovered by filesystem inspection and their name/description front matter read successfully. The existing Superpowers entry remained present in the active catalog. The generated UI/UX search tool was checked read-only. No sample feature or product-source change was made for setup. Global Codex configuration was checksum-verified unchanged. The old dirty primary checkout was untouched. No global Git configuration, shell startup file, billing, Auth, migration, Firebase production data or `racedash99` deployment was changed.

Existing global Android/Firebase plugins remain as they were; this installation adds no unavoidable global component. The separate unified discussion implementation continues under its previously authorized scope and checks; its product changes are not part of skill installation.
