<p align="center">
  <img src="src/main/resources/assets/autokill/icon.png" alt="Auto Kill - LeeJ" width="160" />
</p>

<h1 align="center">Auto Kill — Minecraft Fabric 1.21.11</h1>

<p align="center">
  <b>Create By LeeJ MineRapp</b><br/>
  Automatic Entity Pathfinding (Baritone / Built-in 3D A*) + KillAura + Criticals in an Insert-key GUI with 12 Languages.
</p>

---

## Features

- **Insert (`Ins`) Key Mod Menu**: Clean dark cyberpunk GUI with 4 tabs (**Entities**, **Pathfinding**, **KillAura**, **Criticals**) and an in-game HUD overlay.
- **Visual Entity Selector**: Pick any mob/entity directly from Minecraft's entity registry with search, category filters (`All`, `Hostile`, `Passive`, `Selected`), live nearby count, and quick-select buttons — no need to type `#follow entity ...` commands manually.
- **Smart Pathfinding**:
  - **Auto Mode**: Automatically hooks into **Baritone** (`baritone-meteor`) `IFollowProcess` when installed, and pauses Baritone cleanly during combat (`Pause on Combat`).
  - **Built-in 3D A\* Fallback**: Works 100% standalone even without Baritone installed.
- **Integrated KillAura**: Range, Walls Range (raycast), Rotation Modes (`Always`, `OnHit`, `None`, `Silent Rotation`), Sort Priority (`Lowest Dist`, `Highest Dist`, `Lowest HP`, `Highest HP`, `Closest Angle`), Max Targets, Smart Cooldown (1.9+) / Custom Delay, Auto Switch Weapon + Swap Back, Shield Mode (`Break`, `Ignore`, `None`), Ignore Tamed/Named/Babies, Pause on Use.
- **Integrated Criticals**: `Packet`, `UpdatedNCP`, `OldNCP`, `Jump`, and `MiniJump` modes.
- **12 Built-in Languages (Globe Icon Picker)**:
  - Default: **English**
  - Click the **Globe icon** in the top-right header of the menu to switch instantly between:
    `English`, `Tiếng Việt`, `中文 (简体)`, `Español`, `Français`, `Deutsch`, `日本語`, `한국어`, `Русский`, `Português`, `Bahasa Indonesia`, `ไทย`.

---

## Requirements

- **Minecraft**: `1.21.11`
- **Mod Loader**: [Fabric Loader](https://fabricmc.net/) `>= 0.18.2`
- **Required Dependency**: [Fabric API](https://modrinth.com/mod/fabric-api) for `1.21.11`
- **Optional (Recommended)**: `baritone-meteor` for `1.21.11` (for advanced terrain pathfinding)
- **Java**: `21+`

---

## Installation

1. Download `autokill-1.0.0.jar` from the [Releases](../../releases) page.
2. Place it into your `.minecraft/mods/` folder alongside Fabric API `1.21.11`.
3. Launch Minecraft `1.21.11` with Fabric.
4. Press **`Ins`** (`Insert`) in-game to open the **Auto Kill** menu.
5. Select your target entities in the **Entities** tab and click **`Auto Kill: OFF` → `ON`**.

---

## Building from Source

```bash
./gradlew build
```

The compiled mod JAR will be generated at `build/libs/autokill-1.0.0.jar`.

---

## Credits

- **Create By LeeJ MineRapp**
- License: MIT
