# Recomp tracker

A private Android app for the low-time recomp + hybrid plan. It shows today's to-do with technique cues, the next weights to load, swim and step goals, and progress toward 170 lb. A home-screen widget shows the to-do with daily and overall progress bars.

## What it does

- **Today:** the session for the day (Lift A/B alternating, swim, or rest) with exact weights, plate math and a 15-minute version. Week mode (green, yellow, red) changes what counts as done.
- **Session:** one exercise at a time, tap-to-log sets, rest timer, technique cues.
- **Progression:** phase 1 adds weight every session (squat +10 for 3 weeks then +5, deadlift +10 until the first miss then +5, bench and press +5 for 4 weeks then +2.5), missed twice drops 10%, phase 2 (month 4 on) is double progression 3 × 5–8, deload every 13th week. Jumps are rounded to the plates you own.
- **Restart protocol:** a gap of 2+ weeks offers a 10% drop, 4+ weeks a 20% drop.
- **Sync:** reads Android Health Connect only. Renpho Health writes weight and body fat, Zepp writes steps, sleep and swims, MyFitnessPal writes calories and protein. Nothing is written back and nothing leaves the phone.

## Install

Download the newest APK from [Releases](../../releases), open it on the phone and allow installing from that source. Later builds are signed with the same key, so they install over the old one and keep your data.

## Build

`./gradlew :app:assembleRelease` (needs the Android SDK). `CORE_ONLY=1 ./gradlew :core:test` runs the plan-engine tests without the SDK. GitHub Actions builds an APK on every push to `main`.
