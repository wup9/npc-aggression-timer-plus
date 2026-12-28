# NPC Aggression Timer Plus

An independent extension by **wup9** of [RuneLite’s NPC Aggression Timer](https://github.com/runelite/runelite/tree/e30376689bfe344d0cbc0e97cc1ba03a644f9de9/runelite-client/src/main/java/net/runelite/client/plugins/npcunaggroarea) by [Woox](https://github.com/wooxsolo), Adam and other RuneLite contributors.

For minimap-only boundaries, enable **Show minimap lines** and disable **Show area lines**.

Track NPC aggression with ground boundaries, optional minimap lines and the usual countdown. Enable **Show minimap lines** in the plugin settings. Leave **Hide when out of combat** off if you want the lines to stay visible between fights.

The plugin remembers both last-known boundaries per character. In the same world and at the same tile and plane, it restores known lines and, when **Restore timer after login** is enabled (the default), the remaining countdown; with that option off it restores lines only. It does not carry boundaries across a world hop or restore them at a different location. The lines are a client-side estimate, not a readout of server state.

Plus is enabled by default on first install. It conflicts with the built-in NPC Aggression Timer so both trackers do not run together. It uses a separate settings group and does not migrate or overwrite the built-in plugin's saved settings. It displays information only and does not generate gameplay input.

## Development

Use JDK 21 to build and run tests (the plugin targets Java 11 bytecode).

```sh
./gradlew clean build
./gradlew run
```

The development launcher uses a separate RuneLite home. It does not need your normal RuneLite profile.

Based on RuneLite's original NPC Aggression Timer, including work by Woox and the RuneLite contributors. The upstream base is RuneLite commit `e30376689bfe344d0cbc0e97cc1ba03a644f9de9`. The original copyright headers and BSD-2-Clause terms are retained. See [LICENSE](LICENSE) and [UPSTREAM-PLUGIN-NOTICE.txt](UPSTREAM-PLUGIN-NOTICE.txt).
