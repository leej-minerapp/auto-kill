<p align="center">
  <img src="src/main/resources/assets/autokill/icon.png" alt="Auto Kill - LeeJ" width="160" />
</p>

<h1 align="center">Auto Kill — Minecraft Fabric 1.21.11</h1>

<p align="center">
  <b>Create By LeeJ MineRapp</b><br/>
  Standalone Entity Pathfinding (Baritone / Built-in 3D A* Free-Camera) + KillAura + No-Jump Criticals in a Sodium-Inspired 2-Pane GUI with 12 Languages.
</p>

---

## Features

- **Sodium-Inspired 2-Pane Translucent GUI (`Ins` Key)**:
  - Compact left navigation sidebar + scrollable single-column right settings pane with unified flat translucent rows.
  - Gray/Green sliding pill toggle switches, mint-cyan sliders & mode selectors, and per-setting Reset-to-Default icon buttons.
  - Clickable & draggable scrollbar across all scrollable lists.
- **Quick Toggle Keybind (Keyboard + Mouse 3/4/5+)**:
  - Meteor-style bind box in the top bar (default `None`) with one-click reset.
  - Supports **any keyboard key** as well as **Mouse 3 (Middle Click), Mouse 4, and Mouse 5+** side buttons to toggle Auto Kill ON/OFF directly in-game without opening the menu.
- **Visual Entity Selector**:
  - Search and pick any living entity directly from Minecraft's entity registry with category filters (`All`, `Hostile`, `Passive`, `Selected`), live nearby counters, context-aware **Select All**, and **Clear**.
- **100% Free-Camera Pathfinding & Omni-Sprint**:
  - **Auto Mode**: Automatically hooks into **Baritone** (`baritone-meteor`) `IFollowProcess` when installed, pausing cleanly during combat (`Pause on Combat`).
  - **Built-in Standalone 3D A\***: Works 100% standalone without Baritone or Meteor Client — uses 4-way W/A/S/D movement with omni-sprint so your camera stays 360° free at all times.
- **Integrated KillAura**:
  - Range, Walls Range (raycast), Silent Rotation (`None`, `OnHit`, `Always` — never locks client camera), Sort Priority, Max Targets, Smart Cooldown (1.9+) / Custom Delay, Auto Switch Weapon (prioritizes highest `ATTACK_DAMAGE`) + Swap Back, Shield Mode (`Break`, `Ignore`, `None`), Ignore Tamed/Named/Babies, Pause on Use.
- **Integrated Criticals**:
  - `Packet`, `UpdatedNCP`, `OldNCP` (no-jump packet crits with automatic sprint pause/restore), `Jump`, and `MiniJump`.
- **12 Built-in Languages (Globe Picker)**:
  - Default: **English**
  - Click the **Globe language button** at the bottom of the sidebar to switch instantly between:
    `English`, `Tiếng Việt`, `中文 (简体)`, `Español`, `Français`, `Deutsch`, `日本語`, `한국어`, `Русский`, `Português`, `Bahasa Indonesia`, `ไทย`.

---

## Requirements

- **Minecraft**: `1.21.11`
- **Mod Loader**: [Fabric Loader](https://fabricmc.net/) `>= 0.18.2`
- **Required Dependency**: [Fabric API](https://modrinth.com/mod/fabric-api) for `1.21.11`
- **Optional**: `baritone-meteor` for `1.21.11` (for advanced Baritone terrain pathfinding)
- **Java**: `21+`

---

## Installation

1. Download the latest `autokill-*.jar` from the [Releases](../../releases) page.
2. Place it into your `.minecraft/mods/` folder alongside Fabric API `1.21.11`.
3. Launch Minecraft `1.21.11` with Fabric.
4. Press **`Ins`** (`Insert`) in-game to open the **Auto Kill** menu.
5. Select your target entities in **Entities**, optionally assign a quick-toggle key/mouse button, and click **`Auto Kill: OFF` → `ON`**.

---

## Building from Source

```bash
./gradlew build
```

The compiled mod JAR will be generated in `build/libs/`.

---

## Credits

- **Create By LeeJ MineRapp**
- License: MIT
