# NeoForge recorder

Run `./gradlew -Perydon.frameRecorder=true frameRecorderTest verifyFrameRecorderIsolation`
to check this opt-in companion. The native standalone task is `frameRecorderJar`.
Use the same NeoForge and Forgified Fabric API versions as ERYDON.
GPU stage probes are specific to older shader builds. Use the ordinary
frame measurements on this target.

## Fabric reference

# Optional client frame recorder

This separate Fabric 1.21.1 companion records completed Minecraft frame intervals without administrator prompts. It is dormant until a local capture request is queued. It never moves the camera, changes settings/world data, takes focus, hides windows or closes Minecraft.

The hook is `MinecraftClient.render(boolean)` at return. Consecutive timestamps include buffer swaps, the frame limiter and intervening ticks/stalls. These are CPU wall-clock frame intervals, not GPU execution or monitor scanout times. VSync and the FPS cap are recorded as context; neither setting is changed or rejected.

## Build and install

Build only when a test artifact has been authorised:

```text
gradlew -Perydon.frameRecorder=true frameRecorderTest verifyFrameRecorderIsolation remapFrameRecorderJar
```

The installable output is `build/frame-recorder/erydon-frame-recorder-fabric-mc1.21.1-compat3-1.1.3.jar`. The adjacent `-dev.jar` is not an installable remapped artifact. Install the ordinary JAR in the selected closed client's `mods` folder, then start Minecraft normally. It has its own mod ID/version and can be removed independently. Its sources, resources and mixins are excluded from ordinary ERYDON builds, including when the opt-in tasks are present.

No service, scheduled task, driver, Java agent, launch argument or security change is required. Compilation/unit tests do not replace first-launch verification that the mixin loaded and a real game capture completed.

## Request protocol

The root is `<gameDir>/erydon-frame-recorder`. Place a UTF-8 JSON file in `requests/<id>.json` using an atomic publish/rename after writing it completely. Requests can be queued before the next launch. The optional `tools/frame_recorder.py` helper provides request/status/summary commands; use its `--help` for the current syntax.

```json
{"id":"overlay-baseline-01","warmupSeconds":5,"captureSeconds":60,"timeoutSeconds":300}
```

IDs are 1–48 ASCII letters/digits/underscores/hyphens, start with a letter/digit, and exclude Windows device names. The ID must match the filename. Unknown fields, output paths and commands are rejected. Bounds are warmup 2–60 seconds, capture 1–120 seconds, and timeout at least warmup + capture + 5 seconds and at most 600 seconds. Defaults are 5/60/300. Use a new ID for every run; existing results are never replaced.

## Optional GPU stage diagnostics

Use ordinary frame captures on Minecraft 1.21.1. The optional GPU stage hooks require specific Iris and Sodium versions from Minecraft 1.20.1. The recorder leaves them disabled on this target. Missing GPU results do not indicate zero rendering cost.

## Capture lifecycle

One request runs at a time. Output lives in `results/<id>/`: the original request, atomic `status.json`, runtime/configuration snapshots, file fingerprints and, only after successful validation, `frames.csv`. Status is `WAITING`, `CAPTURING`, `COMPLETE`, `INVALID` or `TIMED_OUT`. `CAPTURING` is published immediately before the first eligible sampling frame; its reason identifies this short armed interval. No status or heartbeat disk writes occur during timed sampling, so a capture's interval count updates when it finishes. `heartbeat.json` records the process ID and completed-frame hook count while idle/waiting; it intentionally stays unchanged during capture.

After initial world readiness, render-thread metadata is handed to the background worker for file hashing. Warmup starts only after hashing completes. The worker publishes the capture status before permitting the frame hook to start, so recorder IO never overlaps the timed sample. A newly accepted request has a total deadline, including startup, waiting and hashing; use 600 seconds when a slow client launch is expected.

## Acceptance guards and evidence

A capture needs a loaded world/player, window focus, no menu/overlay/pause, enabled world rendering, completed terrain rendering and an unchanged exact camera/entity/framebuffer throughout a continuous warmup. Once armed/capturing, any readiness/camera/world/resize interruption invalidates the entire run; it is not silently trimmed or resumed. Focus/menu/overlay transitions are also latched so a brief interruption between returned frames is rejected.

Use the vanilla terrain renderer for 1.21.1 captures. The recorder requires a stable terrain queue and cannot verify that condition with the current Sodium versions for this target. With Sodium installed, capture requests wait until they time out. Natural time/weather are recorded at each end; the recorder does not freeze them, and paired runs still need comparable scenes/lighting.

Initial/final configuration includes loaded mod IDs/versions, Java/heap/GPU context, runtime options, enabled resource packs, VSync/FPS cap, world identity and framebuffer size. The IO worker fingerprints installed mod JARs, options, the known renderer configuration files, enabled file-based resource packs, and the selected shader pack/options. Runtime/configuration changes invalidate results. In-memory dynamic behaviour of arbitrary third-party mods cannot be exhaustively frozen or observed; the recorder reports the conditions it actually checks.

Every positive frame interval is retained in a preallocated buffer, including long stalls and a final frame that crosses the requested duration. Buffer overflow, non-increasing timestamps and a request deadline invalidate the run rather than dropping samples. A deadline failure can occur without another frame returning. `frames.csv` uses `frame_index,frame_ms`; consumers must require `COMPLETE`, contiguous indices, matching counts and positive finite intervals. Average FPS is `1000 / mean(frame_ms)`, not the mean of per-frame reciprocals.

Version 1.1.2 retries a Windows atomic rename for up to 16 attempts (about 1.9 seconds of total backoff) when a reader temporarily holds the destination. The IO worker publishes the same already-written bytes and preserves the previous complete file until the rename succeeds. The worker fails closed on metadata/IO errors without crashing or exiting the client. A missing/stale status, dead process, unfinished request or non-COMPLETE state is never usable FPS evidence. Recording results are local diagnostics and must not be committed to the repository.
