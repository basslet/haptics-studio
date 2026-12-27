# Status

The documentation restructure is tracked in #5. Studio's pages are laid out (#38); the text of the Design & Integration subpages is written in #10.

The bird replaces the circle mark (#45): the README banner and the icons that keep their file names (#46); the iOS and Android apps have it as their icon. The icons that are left, such as the iPhone's dark and tinted ones and the Icon Composer icon for macOS 26, are #47.

Ready-to-install releases are a stream (#57). Milestone A is done: the release workflow, started by hand on `main`, builds the apps into a draft pre-release, and the first pre-release, `v2.5.0-beta.1` (#77), is published with the macOS app and the Windows installer unsigned and the Android APK signed with the project's key. Milestone B is next: signed and notarized macOS builds (#69), a signed Windows installer (#70), the iOS TestFlight link (#65) and the README's Download table (#68); Apple's enrolment (#58) gates the signed builds.

Meta's changes through 2026-11-25 are in (#94): the Quest dialog fix and the "Android PWLE" export behind the `pwle` flag. The Android app plays such envelopes on phones that take them (#125). The pinned Haptics SDK misaligns MP3 and Ogg Vorbis imports (debt row).

The mobile app stream (#97) turns the iOS and Android sample apps into one designed app that also works without the desktop: the clip drawn as a ring around the play button. Both apps are built on `integration/mobile-app`, as `docs/design/mobile-app.md` and `docs/design/mobile-app-plan.md` say. The first round on an iPhone 15, a Pixel 10 and a Pixel 9 is done; the results are on #108, and what the phones do with fast haptics and sound is in `docs/design/phone-haptics-findings.md`. The iPhone plays every fast hit, with haptics and sound together (#150, #151). An Android phone plays envelopes at the clip's own strength (#148) and, in a fast Scroll without envelopes, shortened hits (#149); neither has been felt in the app itself. In work: the rule for silences moves into the Haptics SDK (#147, basslet/haptics-sdk#50). Then the second round, the final review of the whole branch, and one pull request into `main`.

## Open Now That the Repository Is Public

- #25: harden companion device pairing.
- #54: maintainer guidelines and repository settings; Dependabot security updates stay off until the alerts are reviewed.

## Waiting on People

- #10: a confirmation the Studio guide waits on.
- #11: the name of the maintainer collective.
- #108: the phones for the second test round of the mobile app. The checklist is on the card.
- basslet/haptics-sdk#51: the merge of the rule for silences. Then Studio takes that SDK, and the Android app drops its own rule.
