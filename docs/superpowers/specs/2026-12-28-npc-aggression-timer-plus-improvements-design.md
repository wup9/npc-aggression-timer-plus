# NPC Aggression Timer Plus improvements

## Intent

Make the Plugin Hub fork comfortable for daily AFK/Slayer use: let the player
hide the uncalibrated `?` prompt on demand, fix state and notification defects
in the current fork, and add practical timer and visual customisation without
changing the underlying ten-minute, two-anchor aggression model.

## Goals

- Add **Show calibration prompt** so the `?` infobox can be hidden while the
  plugin stays enabled and still calibrates normally.
- Fix the sticky `active` flag so name-based activation turns off when matching
  NPCs are no longer present.
- Fire the expiry notification at expiry, once, even when no matching NPC is
  currently active.
- Save the known boundary when the plugin shuts down or is disabled, and offer
  an option to restore the remaining countdown on relogin.
- Add configurable timer warning colour/threshold, optional pre-expiry
  notification, and an optional calibration-complete game message.
- Add visual controls: ground line width, optional ground area fill, minimap
  line width and separate minimap colours (with alpha via RuneLite's colour
  picker).
- Remove dead config handling (`npcUnaggroCollisionDetection`).
- Cover the new behaviour with unit tests.

## Non-goals

- No reading of server state, no gameplay input, no change to the ten-tile /
  ten-minute estimation model.
- No multi-location history: one snapshot per character profile, matching the
  existing design.
- No separate plugin identity or new config group; this fork stays compatible
  with `wup9/npc-aggression-timer-plus` so the changes can be offered upstream.

## Constraints

- Java 11 bytecode, RuneLite plugin hub conventions, no network calls or input
  automation.
- Existing config keys and their meanings stay intact; new keys are additive.
- Existing tests must pass; new tests use JUnit 4 and Mockito like the current
  suite.

## Approaches

1. **Extend the fork in place and keep upstream compatibility (chosen).**
   Append config items, keep the plugin descriptor, package and config group,
   add tests, then offer the branch to `wup9` as a PR. Trade-off: shared
   identity with upstream, but no permanent divergence and the my-runelite ADR
   prefers general fixes upstream.
2. **Vendor a private replacement into my-runelite.** Only worth doing if
   upstream rejects or stalls; otherwise it adds provenance/update overhead.
   Rejected as the default.
3. **Publish a separate Plugin Hub plugin.** Duplicates config/code and forces
   users to migrate; rejected.

## Design

### Calibration prompt

Add `npcUnaggroShowCalibrationPrompt` ("Show calibration prompt", default true).
`UncalibratedInfobox.render()` calls a plugin method that returns
`config.npcUnaggroShowCalibrationPrompt() && safeCenters[1] == null`. Hiding the
prompt never changes calibration logic.

Add `npcUnaggroCalibrationMessage` ("Calibration chat message", default true).
When `safeCenters[1]` transitions from null to non-null through live
calibration (the teleport/distance calibration path), send one game chat
message: `NPC Aggression Timer Plus: calibrated.` A snapshot restore on login
does not send this message.

### Active NPC tracking

Replace the sticky boolean updates with a `Set<NPC>` of matching NPCs:

- `scanNpcs()` rebuilds the set from the top-level world view and recalculates
  `active = config.alwaysActive() || !matchingNpcs.isEmpty()`.
- `onNpcSpawned` adds a matching NPC; `onNpcDespawned` removes it. Both
  recalculate `active` and refresh overlays when it changes.
- A lightweight rescan runs every 50 game ticks while `showOnSlayerTask` is on,
  so Slayer task changes and player combat-level changes are picked up without
  per-tick full scans.
- Existing config-change rescans stay.

### Notifications

- Expiry check becomes `notifyOnce && endTime != null && now.isAfter(endTime)`
  (no `active` guard), so the notification fires at expiry and never late.
- `createTimer` sets `notifyOnce = false` when duration is non-positive.
- Add `npcUnaggroPreExpireSeconds` ("Warn before expiry (seconds)", default 0,
  range 0-600; 0 disables). It sends one notification through the existing
  `notifyExpire` notification setting when the timer reaches at or below the
  threshold (`now >= endTime - N`). Track it with a separate
  `preExpireNotified` flag reset whenever a timer is created or removed. A
  timer created or restored already inside the threshold fires on its next
  tick; there is no crossing-edge requirement.

### Snapshot persistence

- Extend `AggroSnapshot` to format V3 while still reading legacy V1/V2:
  `3,<world>,<remainingMillis>,<c1x>,<c1y>,<c1p>,<c2x>,<c2y>,<c2p>,<px>,<py>,<pp>`.
  `remainingMillis` is `-1` when no countdown was running, otherwise
  `max(0, msUntilExpiry)`; validate it as `-1` or `0..600000`.
- Add `npcUnaggroRestoreTimer` ("Restore timer after login", default true). On
  a valid restore, recreate the countdown with the saved remaining duration
  when positive and the option is on; otherwise restore lines only as today.
- Save the snapshot in `shutDown()` before clearing state, in addition to the
  existing game-state transitions.

### Timer display

- Add `npcUnaggroWarningSeconds` ("Warning threshold (seconds)", default 60,
  range 0-600; 0 disables) and `npcAggroWarningColor` (`@Alpha`, default bright
  red). `AggressionTimer.getTextColor()` uses the warning colour when remaining
  time is at or below the threshold, otherwise white.

### Visual customisation

- Add `npcUnaggroLineWidth` (default 1, range 1-5) used by the ground overlay.
- Add `npcUnaggroShowAreaFill` (default false) and `npcUnaggroFillOpacity`
  (default 20, range 0-100) for a translucent fill of the safe area on the
  ground overlay. The fill renders independently of **Show area lines**;
  geometry is calculated when any of ground lines, minimap lines or fill is
  enabled. Fill colour uses the active aggressive/unaggressive boundary
  colour's RGB with `npcUnaggroFillOpacity` replacing the alpha channel
  (`round(opacity * 255 / 100)`).
- Add `npcUnaggroMinimapLineWidth` (default 2, range 1-5), plus
  `npcMinimapAggroColor` and `npcMinimapUnaggroColor` (`@Alpha`, defaults
  matching the ground colours). Minimap colours follow the same
  aggressive/unaggressive state switch as the ground lines; alpha supplies
  opacity.
- Minimap rendering stays independent of ground lines.

### Cleanup

Remove the nonexistent `npcUnaggroCollisionDetection` case from
`onConfigChanged`.

## Verification

- Unit tests for: calibration prompt visibility and config toggle; active
  toggling on spawn/despawn and scan rebuild; expiry notification while
  inactive and single-fire; pre-expiry notification; V3 snapshot round-trip,
  V1/V2 legacy restore, validation, and shutdown save; timer warning colour
  choice; minimap/ground width config paths where practical.
- `./gradlew clean build` passes (JDK 21 is required by the fork's README; if
  the host lacks a JDK in PATH, use the existing Nix/Gradle tooling or report
  the missing toolchain rather than changing the build).
- Manual smoke check via the fork's `./gradlew run` dev launcher where the
  local environment permits it.

## Delivery

Commit on the fork's `improvements` branch, push to `DataHoarder6`'s fork, and
open an upstream PR to `wup9/npc-aggression-timer-plus` after verification.
