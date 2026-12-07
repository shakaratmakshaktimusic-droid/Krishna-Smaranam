# Local AI Protection — Work Batch 01

Branch: `fix/unified-local-ai-protection`

## Ten completed engineering work items

1. Audited the current protection path from Accessibility observation through website, semantic, YouTube, visual and playback enforcement.
2. Mapped the independent decision engines and documented where their responsibilities overlap.
3. Verified the three-verdict visual contract: unavailable model/frame evidence is `UNCERTAIN`, not a fabricated `SAFE`.
4. Traced the static-frame `UNCERTAIN` path and found that image previews stopped being rechecked after two retries.
5. Traced the unavailable/blank image-preview path and found the same retry-exhaustion gap.
6. Added a single tested retry-cadence policy for uncertain visual previews.
7. Integrated continued reinspection into the static/unchanged-frame path.
8. Integrated continued reinspection into unavailable/blank image-preview handling.
9. Added saturating retry-attempt accounting so repeated uncertainty cannot overflow the counter or create a fast retry loop.
10. Added JVM regression tests for initial cadence, progressive-load cadence, steady-state cadence, negative inputs, retry-budget boundaries, positive bounded delay, and counter saturation.

## Exact behavior change

For an image preview that remains visually uncertain:
- first retry: 480 ms;
- second retry: 700 ms;
- later retries: every 2,500 ms while the same preview remains active.

The verdict remains `UNCERTAIN`; the retry policy never declares content safe. A changed content fingerprint or verified SAFE result resets the service's retry count through existing state handling.

## Validation state

- Source changes and tests committed on the feature branch.
- GitHub Actions Android CI is being used to compile and run the JVM test suite.
- This batch is not complete until CI passes.
- Device-level validation is still required for Accessibility timing, screenshot availability, Android OEM behavior, battery and UI responsiveness.

## Next batch

1. Fix any CI failures before adding more behavior.
2. Add structured, privacy-safe decision diagnostics (reason code, modality, model availability, event-to-decision latency).
3. Trace YouTube decision ordering and ensure channel policy cannot override unsafe per-video content.
4. Define shared evidence and verdict contracts for the unified local orchestrator.
5. Add deterministic YouTube state-transition and race regression tests.
6. Introduce the unified orchestrator in shadow mode before replacing any existing decision engine.
