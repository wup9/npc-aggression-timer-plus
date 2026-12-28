# NPC Aggression Timer Plus Improvements Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make NPC Aggression Timer Plus comfortable for daily use by hiding the calibration prompt on demand, fixing active/notification state, restoring the countdown, and adding timer/visual controls without changing the ten-minute two-anchor model.

**Architecture:** Extend the existing plugin in place. Add config items to `NpcAggroAreaConfig`, keep tracking state in `NpcAggressionTimerPlusPlugin` (matching NPC set, snapshot V3, notification flags), and make each overlay read the new config. Keep the plugin identity, package and config group upstream-compatible.

**Tech Stack:** Java 11 target bytecode, RuneLite client API 1.13.10, Gradle 8.8 wrapper, JUnit 4.12, Mockito 5.23.0.

**Spec:** `docs/superpowers/specs/2026-12-28-npc-aggression-timer-plus-improvements-design.md`

## Global Constraints

- Java 11 bytecode (`options.release.set(11)`); build/tests use JDK 21 via `nix shell nixpkgs#jdk21 -c ./gradlew ...`.
- No network calls or gameplay input; Plugin Hub rules apply.
- Keep plugin package `com.wup9.npcaggressiontimerplus`, config group `npcAggressionTimerPlus`, display name `NPC Aggression Timer Plus`, and existing config keys/meanings.
- New config keys and defaults are exact:
  - `npcUnaggroShowCalibrationPrompt` boolean, default `true`
  - `npcUnaggroCalibrationMessage` boolean, default `true`
  - `npcUnaggroWarningSeconds` int, default `60`, `@Range(min = 0, max = 600)`
  - `npcAggroWarningColor` Color, `@Alpha`, default `new Color(0xFFFF5555)`
  - `npcUnaggroPreExpireSeconds` int, default `0`, `@Range(min = 0, max = 600)`
  - `npcUnaggroRestoreTimer` boolean, default `true`
  - `npcUnaggroLineWidth` int, default `1`, `@Range(min = 1, max = 5)`
  - `npcUnaggroShowAreaFill` boolean, default `false`
  - `npcUnaggroFillOpacity` int, default `20`, `@Range(min = 0, max = 100)`
  - `npcUnaggroMinimapLineWidth` int, default `2`, `@Range(min = 1, max = 5)`
  - `npcMinimapAggroColor` Color, `@Alpha`, default `new Color(0x64FFFF00, true)`
  - `npcMinimapUnaggroColor` Color, `@Alpha`, default `new Color(0xFFFF00)`
- `AggroSnapshot.KEY` remains `"boundarySnapshotV1"`. V3 format is
  `3,<world>,<remainingMillis>,<c1x>,<c1y>,<c1p>,<c2x>,<c2y>,<c2p>,<px>,<py>,<pp>` with `remainingMillis` `-1` or `0..600000`.
- Config/keys are additive; no migration or legacy code outside V1/V2 snapshot parsing.

## Review Focus

1. Hidden calibration prompt still calibrates normally and sends the live calibration chat message; snapshot restore never sends it.
2. Expiry notification fires at expiry even when no matching NPC is active and never twice; pre-expiry fires once per timer.
3. Corrupt/oversized snapshots, invalid remaining milliseconds, wrong world/tile/plane/instance reject safely; `0`/negative remaining restores lines only.
4. Name-filtered `active` turns on at matching NPC spawn and off at despawn; `Always active` stays on; scan rebuilds state from the world view.
5. Edge config values: warning threshold `0` disables warning colour; fill opacity `0`/`100` maps to alpha `0`/`255`; minimap colours stay separate from ground colours; fill is computed even when ground lines are off.

---

### Task 1: Calibration prompt, calibration message, dead-key cleanup

**Files:**
- Modify: `src/main/java/com/wup9/npcaggressiontimerplus/NpcAggroAreaConfig.java`
- Modify: `src/main/java/com/wup9/npcaggressiontimerplus/UncalibratedInfobox.java`
- Modify: `src/main/java/com/wup9/npcaggressiontimerplus/NpcAggressionTimerPlusPlugin.java`
- Create: `src/test/java/com/wup9/npcaggressiontimerplus/NpcAggroCalibrationTest.java`

**Interfaces:**
- `NpcAggroAreaConfig.showCalibrationPrompt(): boolean`
- `NpcAggroAreaConfig.calibrationMessage(): boolean`
- `boolean NpcAggressionTimerPlusPlugin.shouldDisplayCalibrationPrompt()` (package-private)
- `UncalibratedInfobox.render()` returns `plugin.shouldDisplayCalibrationPrompt()`

- [ ] **Step 1: Write failing tests** in `NpcAggroCalibrationTest` using a package-private mock fixture (reuse the `ClientFixture` pattern from `NpcAggroRelogTest`: mocked Client, Player, WorldView, ConfigManager, `NpcAggroAreaConfig`, Notifier, InfoBoxManager, ItemManager, SlayerPluginService; reflection injects plugin fields; `client.getGameState() = LOGGED_IN`, `client.getWorld() = 301`, `configManager.getRSProfileKey() = "p"`, `config.alwaysActive() = true`, `view.getBaseX()/getBaseY() = 3150`, player login `new WorldPoint(3226, 3225, 0)`).
  - `hidesCalibrationPromptWhenDisabledOrCalibrated`: `when(config.showCalibrationPrompt()).thenReturn(true)` and `safeCenters[1] == null` -> `assertTrue(plugin.shouldDisplayCalibrationPrompt())`; set `safeCenters[1] = new WorldPoint(3220, 3220, 0)` -> `assertFalse(...)`; reset null and stub `showCalibrationPrompt() = false` -> `assertFalse(...)`. Also assert `new UncalibratedInfobox(mock(BufferedImage.class), plugin).render()` equals the plugin method result.
  - `calibrationMessageFiresOnlyOnLiveCalibration`: with `calibrationMessage() = true`, call `tick()` once to record `lastPlayerLocation`, change player location to `new WorldPoint(3300, 3225, 0)` (distance > 40), `tick()`; `verify(client).addChatMessage(ChatMessageType.GAMEMESSAGE, "", "NPC Aggression Timer Plus: calibrated.", null)`. Repeat with `calibrationMessage() = false` and `verify(client, never()).addChatMessage(any(), anyString(), anyString(), any())`.
- [ ] **Step 2: Run** `nix shell nixpkgs#jdk21 -c ./gradlew test --tests '*NpcAggroCalibrationTest' --console=plain`. Expected: compilation/test failure because methods do not exist.
- [ ] **Step 3: Implement** the two config items at positions 10-11 with exact keys/defaults from Global Constraints. In `UncalibratedInfobox.render()` call `plugin.shouldDisplayCalibrationPrompt()`. Add plugin method returning `config.showCalibrationPrompt() && safeCenters[1] == null`. In the live teleport-calibration branch where `safeCenters[1] == null` becomes non-null, call `client.addChatMessage(ChatMessageType.GAMEMESSAGE, "", "NPC Aggression Timer Plus: calibrated.", null)` only when `config.calibrationMessage()`. Remove the `case "npcUnaggroCollisionDetection":` branch from `onConfigChanged`.
- [ ] **Step 4: Run** the same targeted test. Expected: `BUILD SUCCESSFUL`.
- [ ] **Step 5: Commit** `git add -- src/main/java/com/wup9/npcaggressiontimerplus/NpcAggroAreaConfig.java src/main/java/com/wup9/npcaggressiontimerplus/UncalibratedInfobox.java src/main/java/com/wup9/npcaggressiontimerplus/NpcAggressionTimerPlusPlugin.java src/test/java/com/wup9/npcaggressiontimerplus/NpcAggroCalibrationTest.java && git commit -m "feat: make calibration prompt optional and announce calibration" -- <same files>`.

### Task 2: Active NPC tracking

**Files:**
- Modify: `src/main/java/com/wup9/npcaggressiontimerplus/NpcAggressionTimerPlusPlugin.java`
- Create: `src/test/java/com/wup9/npcaggressiontimerplus/NpcAggroActiveTest.java`

**Interfaces:**
- Add `Set<NPC> matchingNpcs` (HashSet), `void refreshActive()`, `@Subscribe public void onNpcDespawned(NpcDespawned event)`, package-private `void scanNpcs()`.
- `active = config.alwaysActive() || !matchingNpcs.isEmpty()`.
- `onNpcSpawned` ignores events while `config.alwaysActive()`; otherwise adds matching NPCs; `onNpcDespawned` removes the NPC if present.
- `scanNpcs()` clears the set, repopulates it from `client.getTopLevelWorldView().npcs()` when `!config.alwaysActive()`, refreshes `active`, and calls `calculateLinesToDisplay()`.
- Every 50 `onGameTick` calls while `config.showOnSlayerTask()` is true, call `scanNpcs()`; reset the tick counter inside `scanNpcs()` and in `shutDown()`.

- [ ] **Step 1: Write failing tests** in `NpcAggroActiveTest`:
  - `spawnDespawnTogglesActiveForNameFilter`: config `alwaysActive=false`, `showOnSlayerTask=false`, plugin `npcNamePatterns=["goblin"]`; player combat level 100; matching NPC mock has `getTransformedComposition().getName()="Goblin"`, combat level 100. `onNpcSpawned(new NpcSpawned(npc))` -> `assertTrue(plugin.isActive())`; `onNpcDespawned(new NpcDespawned(npc))` -> `assertFalse(plugin.isActive())`; non-matching name "Rat" spawn -> stays false.
  - `alwaysActiveIgnoresDespawn`: stub `alwaysActive=true`; spawn non-matching or despawn -> `assertTrue(plugin.isActive())`.
  - `scanRebuildsFromWorldView`: mock `IndexedObjectSet<NPC>` whose `iterator()` returns a list iterator (`when(view.npcs()).thenReturn(set)`), call `plugin.scanNpcs()` with matching list -> active true; change iterator to empty list and call again -> active false.
  - `slayerRescanRunsEveryFiftyTicks`: `showOnSlayerTask=true`, `alwaysActive=false`; first 49 `tick()` calls with empty NPC set keep inactive; at tick 50 with matching NPC in the NPC iterator -> active true.
- [ ] **Step 2: Run** `nix shell nixpkgs#jdk21 -c ./gradlew test --tests '*NpcAggroActiveTest' --console=plain`. Expected: FAIL.
- [ ] **Step 3: Implement** the set, spawn/despawn handlers, rescan logic, and 50-tick counter. Make `scanNpcs()` package-private. Clear `matchingNpcs` in `shutDown()`.
- [ ] **Step 4: Run** targeted test; then `nix shell nixpkgs#jdk21 -c ./gradlew test --tests '*NpcAggroRelogTest' --console=plain` to confirm no regression. Expected: `BUILD SUCCESSFUL`.
- [ ] **Step 5: Commit** with pathspec: `feat: track active aggressive NPCs by spawn and despawn`.

### Task 3: Expiry/pre-expiry notifications and timer warning colour

**Files:**
- Modify: `src/main/java/com/wup9/npcaggressiontimerplus/NpcAggroAreaConfig.java`
- Modify: `src/main/java/com/wup9/npcaggressiontimerplus/NpcAggressionTimerPlusPlugin.java`
- Modify: `src/main/java/com/wup9/npcaggressiontimerplus/AggressionTimer.java`
- Create: `src/test/java/com/wup9/npcaggressiontimerplus/NpcAggroTimerTest.java`

**Interfaces:**
- Add config methods `preExpireSeconds()`, `warningSeconds()`, `warningColor()` with exact keys/defaults/annotations.
- Add `boolean preExpireNotified` reset in `removeTimer()` and `createTimer()`.
- Package-private `void createTimer(Duration duration)`; package-private `Color timerTextColor(Duration timeLeft)`.
- `AggressionTimer.getTextColor()` returns `plugin.timerTextColor(Duration.between(Instant.now(), getEndTime()))`.
- `onGameTick` expiry: `if (notifyOnce && endTime != null && !Instant.now().isBefore(endTime))` -> notify `"NPC aggression has expired!"`, set `notifyOnce=false`. Pre-expiry: after expiry check, `if (notifyOnce && endTime != null && !preExpireNotified && config.preExpireSeconds() > 0 && !Instant.now().isBefore(endTime.minusSeconds(config.preExpireSeconds())))` -> notify `"NPC aggression expires soon!"`, set `preExpireNotified=true`. Remove the `active &&` guard.
- `createTimer`: call `removeTimer()`, then if `duration.toMillis() <= 0` return without creating an infobox or arming notifications; otherwise set `endTime`, `notifyOnce=true`, `preExpireNotified=false`, add `AggressionTimer`.
- `timerTextColor(Duration)`: if `config.warningSeconds() > 0 && timeLeft.getSeconds() <= config.warningSeconds()` return `config.warningColor()`, else `Color.WHITE`.

- [ ] **Step 1: Write failing tests** in `NpcAggroTimerTest` using a mock fixture (mirror `ClientFixture`; configure `config.notifyExpire()` to a notification or mock `Notifier` verification):
  - `expiryFiresWhileInactiveAndOnce`: `alwaysActive=false`, `active=false`; set `endTime=Instant.now().minusSeconds(1)`, `notifyOnce=true`; `tick()` -> `verify(notifier, times(1)).notify(eq(config.notifyExpire()), eq("NPC aggression has expired!"))`; second `tick()` -> still `times(1)`.
  - `preExpiryFiresOnceWhenInsideThresholdAndExpiryLaterFiresToo`: `preExpireSeconds=60`, `endTime=Instant.now().plusSeconds(30)`, `notifyOnce=true`; tick -> pre-expiry call once; second tick -> still once; then set `endTime=Instant.now().minusSeconds(1)`, tick -> expiry call once in addition.
  - `warningColourUsesThresholdAndDisablesAtZero`: stub `warningSeconds=60`, `warningColor=new Color(0xFFFF5555)`, `warningColor` and assert `timerTextColor(Duration.ofSeconds(30))` is warning colour, `timerTextColor(Duration.ofSeconds(61))` is `Color.WHITE`, then `warningSeconds=0` -> `Color.WHITE` at 1 second.
  - `nonPositiveTimerCreatesNoInfoboxOrNotification`: `createTimer(Duration.ZERO)` -> no visible infobox, `plugin.getEndTime()==null`; tick -> `verifyNoInteractions(notifier)`.
- [ ] **Step 2: Run** `nix shell nixpkgs#jdk21 -c ./gradlew test --tests '*NpcAggroTimerTest' --console=plain`. Expected: FAIL.
- [ ] **Step 3: Implement** the config methods, notification flags/conditions, `createTimer` guard, `timerTextColor`, and `AggressionTimer` delegation.
- [ ] **Step 4: Run** targeted tests and the relog test. Expected: `BUILD SUCCESSFUL`.
- [ ] **Step 5: Commit** with pathspec: `feat: fix notification timing and add timer warning colour`.

### Task 4: Snapshot V3, restore countdown, save on shutdown

**Files:**
- Modify: `src/main/java/com/wup9/npcaggressiontimerplus/NpcAggroAreaConfig.java`
- Modify: `src/main/java/com/wup9/npcaggressiontimerplus/AggroSnapshot.java`
- Modify: `src/main/java/com/wup9/npcaggressiontimerplus/NpcAggressionTimerPlusPlugin.java`
- Modify: `src/test/java/com/wup9/npcaggressiontimerplus/AggroSnapshotTest.java`
- Modify: `src/test/java/com/wup9/npcaggressiontimerplus/NpcAggroRelogTest.java`

**Interfaces:**
- Add config `boolean restoreTimer()` (`npcUnaggroRestoreTimer`, default true).
- `AggroSnapshot(int world, int[] tiles, long remainingMillis)`; fields `world`, `tiles`, `remainingMillis`; `encode()` writes V3; `restore(...)` accepts V1 (13 fields), V2 (11 fields), V3 (12 fields); legacy V1/V2 produce `remainingMillis = -1`; V3 validates `remainingMillis` is `-1` or `0..600000`; reject other formats/lengths/instances/world/tile/plane mismatches as today.
- `saveSnapshot()` writes remaining `-1` when `endTime == null`, otherwise `min(600000, max(0, Duration.between(Instant.now(), endTime).toMillis()))`.
- `restoreSnapshot(WorldPoint)` after restoring centers sets `createTimer(Duration.ofMillis(restored.remainingMillis))` when `config.restoreTimer() && restored.remainingMillis > 0`; otherwise lines only. It never sends the calibration chat message.
- `shutDown()` calls `saveSnapshot()` before clearing state.

- [ ] **Step 1: Update/add failing tests.**
  - In `AggroSnapshotTest`, change all constructors to the 3-arg form (use `-1` where no timer matters), assert `encode()` starts with `3,301,` and round-trips `remainingMillis = 123456`; legacy V1 and V2 strings restore `remainingMillis == -1`; reject remaining `-2`, `600001`, non-numeric and an oversized value (`"x".repeat(300)`); keep corrupt/wrong-world/tile/plane/instance assertions.
  - In `NpcAggroRelogTest`, add `when(config.restoreTimer()).thenReturn(false);` to `ClientFixture` defaults so existing `assertLinesOnly` cases keep their meaning; update expected snapshot strings to V3 with the computed remaining. Add `restoresSavedCountdownWhenEnabled`: store a V3 string `"3,301,120000,3200,3200,0,3220,3220,0,3226,3225,0"`, fixture with `restoreTimer=true`, `calibrationMessage=true`; login -> `assertNotNull(plugin.getEndTime())`, one visible infobox (`AggressionTimer`), centers restored, and `verify(client, never()).addChatMessage(any(), anyString(), anyString(), any())`.
  - Add `shutdownSavesCurrentBoundary`: fixture logged in with centers set, `lastPlayerLocation`, `endTime` 2 minutes ahead; call `plugin.shutDown()`; storage contains a V3 snapshot with remaining in `0..120000`.
- [ ] **Step 2: Run** `nix shell nixpkgs#jdk21 -c ./gradlew test --tests '*AggroSnapshotTest' --tests '*NpcAggroRelogTest' --console=plain`. Expected: FAIL.
- [ ] **Step 3: Implement** Snapshot V3/parsing/validation, config `npcUnaggroRestoreTimer`, plugin save/restore remaining logic and `shutDown` save. Keep `KEY = "boundarySnapshotV1"`.
- [ ] **Step 4: Run** targeted tests. Expected: `BUILD SUCCESSFUL`.
- [ ] **Step 5: Commit** with pathspec: `feat: persist remaining aggression countdown in snapshot v3`.

### Task 5: Visual customisation

**Files:**
- Modify: `src/main/java/com/wup9/npcaggressiontimerplus/NpcAggroAreaConfig.java`
- Modify: `src/main/java/com/wup9/npcaggressiontimerplus/NpcAggressionTimerPlusPlugin.java`
- Modify: `src/main/java/com/wup9/npcaggressiontimerplus/NpcAggroAreaOverlay.java`
- Modify: `src/main/java/com/wup9/npcaggressiontimerplus/NpcAggroMinimapOverlay.java`
- Modify: `src/test/java/com/wup9/npcaggressiontimerplus/AggroMinimapProjectionTest.java`
- Create: `src/test/java/com/wup9/npcaggressiontimerplus/NpcAggroOverlayTest.java`

**Interfaces:**
- Config methods for line/fill/minimap items with exact keys/defaults/ranges from Global Constraints.
- Plugin `GeneralPath getAreaFill()`; `calculateLinesToDisplay()` is package-private and computes/logs state when any of `showAreaLines`, `showMinimapLines` or `showAreaFill` is enabled; clears `areaFill`, `linesToDisplay`, `minimapBoundary` when disabled. Fill geometry is clipped/transformed world-to-local like line geometry, not split into segments.
- Plugin `Color minimapBoundaryColor()` selects `config.minimapAggroColor()` while `endTime != null && Instant.now().isBefore(endTime)` (or when `minimapUnaggroColor()` is null), else `minimapUnaggroColor()`. Ground `boundaryColor()` keeps its existing behaviour.
- `NpcAggroAreaOverlay.withOpacity(Color color, int percent)` is package-private static returning `new Color(r, g, b, Math.round(percent * 255f / 100f))` or null for null colour. Overlay renders fill independently when `showAreaFill` and `getAreaFill()!=null`, uses `config.lineWidth()` for stroke, and draws lines only when `getLinesToDisplay()[plane] != null`.
- `NpcAggroMinimapOverlay.draw(Graphics2D, Client, Rectangle, Path2D, Color, float lineWidth)` uses the passed stroke width; render passes `plugin.minimapBoundaryColor()` and `config.minimapLineWidth()`.

- [ ] **Step 1: Write failing tests.**
  - In `NpcAggroOverlayTest`: `opacityReplacesAlpha` covers 20% -> alpha 51, 0 -> 0, 100 -> 255, null -> null using `new Color(0x10, 0x20, 0x30, 0xFF)`. `fillGeometryComputedWhenOnlyFillEnabled` sets calibrated centers in fixture, stubs `showAreaLines=false`, `showMinimapLines=false`, `showAreaFill=true`, `showMinimapLines=false`, active via `alwaysActive=true`; calls `plugin.scanNpcs()` (or `calculateLinesToDisplay()`); asserts `getAreaFill()!=null`, `getLinesToDisplay()[0]==null`, `getMinimapBoundary()==null`. Then `showAreaFill=false` and re-call -> all null. `separateMinimapColoursFollowTimerState` stubs ground and minimap colours, sets `endTime` future/past via reflection and asserts ground vs minimap selection independently.
  - Update `AggroMinimapProjectionTest` calls to the 6-arg `draw(..., 2f)` and add one call with `3f` verifying the same centre pixel is painted.
- [ ] **Step 2: Run** `nix shell nixpkgs#jdk21 -c ./gradlew test --tests '*NpcAggroOverlayTest' --tests '*AggroMinimapProjectionTest' --console=plain`. Expected: FAIL.
- [ ] **Step 3: Implement** config items, fill geometry/getter, colour selection, overlay fill/line width, minimap width/colour, and update test call sites.
- [ ] **Step 4: Run** targeted tests; then `nix shell nixpkgs#jdk21 -c ./gradlew test --console=plain`. Expected: `BUILD SUCCESSFUL`.
- [ ] **Step 5: Commit** with pathspec: `feat: add fill and line customisation options`.

### Task 6: Final verification and delivery

**Files:** none beyond verification/config fixes if a check fails.

- [ ] **Step 1:** Run `nix shell nixpkgs#jdk21 -c ./gradlew clean build --console=plain` from the repo root. Expected: `BUILD SUCCESSFUL` and all tests green.
- [ ] **Step 2:** Run `git diff --check` and `git status -sb`; confirm only intended files are changed and no whitespace errors.
- [ ] **Step 3:** Push `improvements` to `origin` (`git push origin improvements`) and open an upstream PR from `DataHoarder6:npc-aggression-timer-plus:improvements` to `wup9:npc-aggression-timer-plus:main` if `gh pr create` is permitted. Report the PR URL or the exact blocker.
- [ ] **Step 4:** Report verification evidence (test count/output, build result, commit hashes). Manual `./gradlew run` smoke test only where a display is available; on a headless host report it as unavailable rather than claiming a GUI check.
