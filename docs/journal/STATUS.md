# Status

The documentation restructure is tracked in #5. Studio's pages are laid out (#38); the text of the Design & Integration subpages is written in #10.

The bird replaces the circle mark (#45): the README banner and the icons that keep their file names (#46); pointing the apps at the new icon files is #47.

Ready-to-install releases are a stream (#57). Milestone A is done: the release workflow, started by hand on `main`, builds the apps into a draft pre-release, and the first pre-release, `v2.5.0-beta.1` (#77), is published with the macOS app and the Windows installer unsigned and the Android APK signed with the project's key. Milestone B is next: signed and notarized macOS builds (#69), a signed Windows installer (#70), the iOS TestFlight link (#65) and the README's Download table (#68); Apple's enrolment (#58) gates the signed builds.

Meta's changes through 2026-11-25 are in (#94): the Quest dialog fix and the "Android PWLE" export behind the `pwle` flag. The Android app plays such envelopes on phones that take them (#125). The pinned Haptics SDK misaligns MP3 and Ogg Vorbis imports (debt row).

The mobile app stream (#97) turns the iOS and Android sample apps into one designed app that also works without the desktop. The direction (#98) and the mockups (#99) are approved: the clip drawn as a ring around the play button. The build follows `docs/design/mobile-app-plan.md`. The design note is `docs/design/mobile-app.md`.

## Open Now That the Repository Is Public

- #25: harden companion device pairing.
- #54: maintainer guidelines and repository settings; Dependabot security updates stay off until the alerts are reviewed.

## Waiting on People

- #10: a confirmation the Studio guide waits on.
- #11: the name of the maintainer collective.
