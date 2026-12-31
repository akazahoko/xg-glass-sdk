# xg.glass Documentation

All repository-level documentation lives in `docs/`. Sample-specific guides and benchmark
results remain next to their sample/device code (see the notes at the end).

## Start Here

| Doc | What it covers |
|---|---|
| [`getting-started-android.md`](getting-started-android.md) | Minimal Android app against Maven artifacts |
| [`ai-assistant-guide.md`](ai-assistant-guide.md) | Full SDK/API reference and AI-coding-assistant guide |
| [`adding-a-device-adapter.md`](adding-a-device-adapter.md) | Porting guide for new glasses adapters |
| [`releasing.md`](releasing.md) | Versioning, Maven Central, PyPI, and Swift Package releases |
| [`../README.md`](../README.md) | Project overview, device matrix, and repository layout |

## Platform & Device Guides

| Doc | What it covers |
|---|---|
| [`ios-device-support.md`](ios-device-support.md) | iOS feasibility matrix and adapter policy |
| [`swift-package.md`](swift-package.md) | Swift Package setup and release packaging |
| [`rokid-real-glasses-e2e.md`](rokid-real-glasses-e2e.md) | Rokid physical-glasses end-to-end runbook |
| [`sdk-maintenance-2026-09.md`](sdk-maintenance-2026-09.md) | Vendor migrations, behavior corrections, release validation |

## Vision-Assist APIs & Blind Helper (FYP)

| Doc | What it covers |
|---|---|
| [`vision-assist-sdk-api.md`](vision-assist-sdk-api.md) | Shared vision-assist APIs in `kotlin/core` and `kotlin/core-android` (includes the 2027-01-01 shared helpers) |
| [`blind-helper-proposal.md`](blind-helper-proposal.md) | Blind Helper system proposal / design summary |
| [`blind-helper-progress.md`](blind-helper-progress.md) | Blind Helper status, benchmarks, proposal tracker, roadmap, milestones |

Sample-local material stays with the sample:

- `samples/blind-helper/TEAM_GUIDE.md`, `README.md`, `PROJECT_SUMMARY.md`, `docs/`
- `samples/blind-helper/benchmarks/README.md` and `benchmarks/results/`
- `devices/device-simulator/docs/ocr.md` and per-device `README.md` files

## Design Notes & Decision Records

| Doc | What it covers |
|---|---|
| [`app-size-spike.md`](app-size-spike.md) | Adapter size measurements and per-artifact opt-in decision |
| [`play-feature-delivery.md`](play-feature-delivery.md) | Advanced Play Feature Delivery layout for heavy adapters |
| [`kmp-migration-feasibility.md`](kmp-migration-feasibility.md) | Kotlin Multiplatform migration plan and risks |
| [`video-stream-spike.md`](video-stream-spike.md) | Video streaming API design and feasibility |

## Documentation Remarks

- `doc/proposal-system.md` and `samples/blind-helper/PROGRESS.md` were moved into this directory
  as `blind-helper-proposal.md` and `blind-helper-progress.md`; the old `doc/` directory is gone.
- `docs/publishing.md` was a three-line redirect to `releasing.md` and has been removed.
- `vision-assist-sdk-new-functions.md` was merged into section 11 of
  [`vision-assist-sdk-api.md`](vision-assist-sdk-api.md).
- Links elsewhere in the repo were updated to the new locations.
