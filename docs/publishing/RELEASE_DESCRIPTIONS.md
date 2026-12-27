# Superb Warfare: Boarding 2.0 发布简介合集

本文件提供 **CurseForge（英文）**、**MCMOD / MC百科（中文）** 以及 **v2.0.0 双语版本更新日志** 的可直接发布文案。文中动图与截图均指向仓库 `main` 分支的公开原始链接。

---

## 1. CurseForge 英文简介（直接粘贴 Markdown）

```markdown
# Superb Warfare: Boarding 2.0

**Interactive vehicle hangars, live ground-crew assembly, AI squadrons, cinematic entrances, replay camera angles, and model-anchored boarding & dismounting animations — for [Superb Warfare](https://www.curseforge.com/minecraft/mc-mods/superb-warfare), [Limitless Vehicle](https://www.curseforge.com/minecraft/mc-mods/limitless-vehicle), or both.**

![Showcase Grid](https://raw.githubusercontent.com/kltyton/SuperbWarfare-Boarding/main/docs/publishing/screenshots/showcase-grid.png)

---

## What's New in 2.0

**Boarding 2.0** expands the original model-anchored boarding mod into a complete hangar-to-runway sortie experience—compatible with **Superb Warfare**, **Limitless Vehicle**, or both installed side by side in the same hangar.

### Interactive Hangars, Custom Garages & Docks
- **Prefab Hangar Kits & Free-Build Mode**: Preview and construct a full prefab hangar with animated ground crew and sliding telescopic doors, or place a **Control Center** inside any custom garage, airbase, or dock. Hold a stick and press **B** to use Quick Layout or mark custom hangar bounds, parking bays (`01–04`), taxi routes, access rules, and manual vehicle intake.
- **54-Slot Vehicle Storage & Live Turntable**: Sneak + Right-Click the Control Center to access a 54-slot vehicle inventory directly, or Right-Click to enter a live non-pausing cinematic hangar showcase where your ground crew inspects the selected vehicle and your pilot stands ready holding their flight helmet.
- **Live Ground-Crew Vehicle Assembly (`C`)**: Assemble vehicles directly from real datapack recipes—fast 10-second assembly for Superb Warfare vehicles and authentic multi-stage printing with cranes, wheel lifts, welding sparks, and transport carts for Limitless Vehicle recipes. Even after closing the menu, the crew continues assembling in the live world.

### Squadrons, AI Wingmen & Sortie Launch
- **Solo, Convoy & 4-Unit Squadron Dispatch**: Launch solo, dispatch up to 4 uncrewed vehicles for teammates, or assign **AI pilots/drivers (`02–04`)** with custom callsigns, skins (built-in or custom PNG), slim/wide body models, and helmets.
- **Personal Squadron Identity**: Customize your squadron name, signature, motto caption, badge (item or custom PNG in `config/sortie/emblems/`), and entrance anthem (local `.ogg` in `config/sortie/music/`).
- **Seamless Hangar-to-Runway Takeover**: Watch the doors slide open, run out to your vehicle, climb the boarding ladder or open the door, seal the canopy, and taxi out onto the apron before taking full manual control (press **Space**, **Esc**, or your Takeover key to assume control early).
- **Live Squad Commands (`]` / configurable)**: Toggle AI wingmen between **Assist & Follow** (escorts lead, protects the commander, assists against targets and nearby hostiles) and **Hold Position** (ground vehicles hold and cease fire; fixed-wing aircraft orbit overhead).

### Ace-Style Squadron Entrances & Cinematic Replay Camera
- **16-Second Squadron Entrance Cutscene** *(bind in Controls)*: Four dynamic camera archetypes with unbroken nose-orbit reveals, front-quarter formation sweeps, automatic forward obstacle lookahead for aircraft, box-free layered squadron emblem & motto stamp synced to your entrance music, and automatic engine-noise ducking so your music and radio stay crisp.
- **Cinematic Replay Camera** *(bind in Controls)*: Keep full manual control while the camera alternates between dynamic telephoto flyby passes, rigid airframe/chassis GoPro angles (canopy cheek, dorsal spine, belly/wheel skim, wingtip rear formation), and spring-damped telephoto tracking.

### Hangar Audio, Vehicle Radio & Optional Integrations
- **Hangar Music & Vehicle Radio (`[` / `J` / configurable)**: Built-in hangar disc slot (continues playing after leaving the console), radial in-vehicle radio wheel supporting inventory music discs and local `.ogg` tracks (`config/sortie/music/`), and **English / Chinese / Japanese** ground-crew & AI pilot voice lines.
- **Optional Integrations**:
  - **[Simple Voice Chat](https://www.curseforge.com/minecraft/mc-mods/simple-voice-chat)**: Radio HUD portraits when players speak, distance-based radio distortion & walkie-talkie filter (configurable in `config/sortie/settings.properties`), and optional in-vehicle radio broadcast.
  - **Net Music**: Play Net Music records in both the hangar console and vehicle radio.
  - **[LumenFX](https://www.curseforge.com/minecraft/mc-mods/lumenfx) & Luoyu**: Generated LabPBR vehicle surface maps (plus built-in optional rounded canopy resource pack for J-16, A-10A, and J-10C) and dynamic rain wetness/droplets.

> **Note on Music**: The public release JAR does not bundle copyrighted soundtracks. Place your own `.ogg` music files into `config/sortie/music/` (or pick them inside the Control Center menu) to use custom hangar BGM, radio tracks, and entrance anthems.

---

## Core Vehicle Boarding & Dismounting Animations

All original model-anchored boarding features remain intact and keep native vehicle controls untouched:

- **Fluid Gaits & Visual-Surface Routing**: Walks naturally up close and sprints from farther away, routing around hoods, wings, tracks, and turrets using each vehicle's true geometry and scale.
- **3-Tier Blocked-Entry Fallback (GTA-Style Slide-In)**: Switches automatically to an accessible opposite door and slides to your seat when blocked, or falls back cleanly to instant mounting if all entrances are obstructed.
- **Model-Anchored Doors, Ladders, Canopies & Hatches**: Interacts with real stock parts across pickups, heavy trucks, FH-77BW 4-rung steel ladders, Bradley/LAV/BMP rear doors, T-90A/ZTZ-99A/M1A2/YX-100/PLZ-05 turret & hull hatches, Mi-28 tire-to-sponson side doors, J-16/A-10A/Ju 87 LERX climbs & canopies, Kirov vertical ladders, boats, and emplacements.
- **Custom Seated Driving & Crew Poses**: Natural bent-knee postures tailored for steering wheels, aircraft flight sticks, tank/turret crews, open seats, fixed emplacements, and wheelchairs.
- **Physical Door & Hatch Closing**: Stationary dismounts step safely to the ground and push open doors/hatches shut; moving, airborne, and ejection exits stay instant.
- **Hold-to-Skip Circular HUD**: Compact AAA-style bottom-right progress ring—hold **Interact** or **Dismount** (~0.5 s) to skip anytime without accidental single-click triggers.

---

## In-Game Boarding Previews

| Pickup Boarding & Driving Pose | Pickup Dismount & Door Push-Shut |
| :---: | :---: |
| ![Pickup Boarding](https://raw.githubusercontent.com/kltyton/SuperbWarfare-Boarding/main/docs/publishing/gifs/pickup-boarding.gif) | ![Pickup Dismount](https://raw.githubusercontent.com/kltyton/SuperbWarfare-Boarding/main/docs/publishing/gifs/pickup-dismount.gif) |

| FH-77BW 4-Rung Steel Ladder | LAV-25 Rear Double Doors |
| :---: | :---: |
| ![FH-77BW Ladder](https://raw.githubusercontent.com/kltyton/SuperbWarfare-Boarding/main/docs/publishing/gifs/fh77-ladder-boarding.gif) | ![LAV-25 Rear Doors](https://raw.githubusercontent.com/kltyton/SuperbWarfare-Boarding/main/docs/publishing/gifs/lav25-rear-doors.gif) |

| Mi-28 Tire → Sponson → Side Door | J-16 LERX Climb & Canopy |
| :---: | :---: |
| ![Mi-28 Side Door](https://raw.githubusercontent.com/kltyton/SuperbWarfare-Boarding/main/docs/publishing/gifs/mi28-side-door.gif) | ![J-16 Canopy](https://raw.githubusercontent.com/kltyton/SuperbWarfare-Boarding/main/docs/publishing/gifs/j16-canopy-boarding.gif) |

| T-90A Turret Hatch | YX-100 Visual-Surface Climb |
| :---: | :---: |
| ![T-90A Turret Hatch](https://raw.githubusercontent.com/kltyton/SuperbWarfare-Boarding/main/docs/publishing/gifs/t90a-turret-hatch.gif) | ![YX-100 Turret Hatch](https://raw.githubusercontent.com/kltyton/SuperbWarfare-Boarding/main/docs/publishing/gifs/yx100-turret-hatch.gif) |

| ZTZ-99A Sprint & Commander Hatch | PLZ-05 Front Hull Hatch |
| :---: | :---: |
| ![ZTZ-99A Turret Hatch](https://raw.githubusercontent.com/kltyton/SuperbWarfare-Boarding/main/docs/publishing/gifs/ztz99a-turret-hatch.gif) | ![PLZ-05 Hull Hatch](https://raw.githubusercontent.com/kltyton/SuperbWarfare-Boarding/main/docs/publishing/gifs/plz05-hull-hatch.gif) |

![Hold-to-Skip Live HUD](https://raw.githubusercontent.com/kltyton/SuperbWarfare-Boarding/main/docs/publishing/screenshots/hud-skip-holding.png)

---

## Requirements & Upgrade Notes

Install the **same version** of Boarding 2.0 on both client and server. Back up your world before upgrading from `0.1.x` and remove any older Boarding `0.1.x` or standalone Sortie JARs.

- **NeoForge 1.21.1** (`21.1.248+`, Java 21):
  - **Required**: [**AnimCue**](https://www.curseforge.com/minecraft/mc-mods/animcue) (`0.4.1+`), [**PAL More Rotation**](https://www.curseforge.com/minecraft/mc-mods/player-animation-library-more-rotation) (`1.3.0+`) + Player Animation Library
  - **Vehicle Mod (install either or both)**: [**Superb Warfare**](https://www.curseforge.com/minecraft/mc-mods/superb-warfare) (`0.8.9.2+` + its dependencies) and/or [**Limitless Vehicle**](https://www.curseforge.com/minecraft/mc-mods/limitless-vehicle) (`0.6.3+` + its dependencies)
  - **Optional Integrations**: [**LumenFX**](https://www.curseforge.com/minecraft/mc-mods/lumenfx), [**Simple Voice Chat**](https://www.curseforge.com/minecraft/mc-mods/simple-voice-chat), Net Music, Luoyu
- **Forge 1.20.1** (`47.4.22+`, Java 17):
  - **Required**: [**AnimCue**](https://www.curseforge.com/minecraft/mc-mods/animcue) (`0.4.1+`), [**PAL More Rotation**](https://www.curseforge.com/minecraft/mc-mods/player-animation-library-more-rotation) (`1.3.0+`) + playerAnimator + bendy-lib
  - **Vehicle Mod (install either or both)**: [**Superb Warfare**](https://www.curseforge.com/minecraft/mc-mods/superb-warfare) (`0.8.9.2+` + its dependencies) and/or [**Limitless Vehicle**](https://www.curseforge.com/minecraft/mc-mods/limitless-vehicle) (`0.6.3+` + its dependencies)
  - **Optional Integrations**: [**LumenFX**](https://www.curseforge.com/minecraft/mc-mods/lumenfx), [**Simple Voice Chat**](https://www.curseforge.com/minecraft/mc-mods/simple-voice-chat), Net Music, Luoyu

---

## Links & License

- **Source Code & Documentation**: [GitHub — kltyton/SuperbWarfare-Boarding](https://github.com/kltyton/SuperbWarfare-Boarding) · [Detailed Guide (中文)](https://github.com/kltyton/SuperbWarfare-Boarding/blob/main/docs/boarding-2.0.md)
- **Required Runtime Libraries**: [AnimCue](https://www.curseforge.com/minecraft/mc-mods/animcue) · [PAL More Rotation](https://www.curseforge.com/minecraft/mc-mods/player-animation-library-more-rotation)
- **License**: GNU Lesser General Public License v3.0 or later (**LGPL-3.0-or-later**)
```

---

## 2. v2.0.0 双语版本更新日志（GitHub Release & CurseForge Changelog）

### English Changelog (`v2.0.0`)

**Superb Warfare: Boarding 2.0.0 — Hangars, Squadrons, Live Assembly, AC-Style Entrances & Cinematic Camera (Forge 1.20.1 & NeoForge 1.21.1)**

- **Interactive Hangars & Free-Build Mode**: Added prefab Hangar Kits (with live ground-crew construction and animated telescopic sliding doors) and standalone Control Centers (`54-slot` sneak-right-click vehicle storage, Quick Layout, custom bounds/bays/taxi routes, permissions, and manual/auto intake).
- **Dual Vehicle Ecosystem**: Supports **Superb Warfare (`0.8.9.2+`)**, **Limitless Vehicle (`0.6.3+`)**, or both in the same hangar.
- **Live Ground-Crew Vehicle Assembly (`C`)**: Real-time datapack recipe assembly directly inside the hangar (10-second fast assembly for Superb Warfare; multi-stage crane/wheel/welding assembly for Limitless Vehicle, continuing in-world even after closing the menu).
- **4-Unit Squadrons & AI Wingmen**: Assign AI pilots/drivers (`02–04`) with persistent callsigns, custom PNG/built-in skins, slim/wide models, helmets, multilingual crew/pilot voices (EN / ZH / JA), live `Assist & Follow` / `Hold Position` commands, and customizable squadron emblem, signature, motto, and entrance anthem.
- **Overhauled 16s Squadron Entrance Cutscene**: Four Ace-style camera archetypes with unbroken nose-orbit reveals, front-quarter formation sweeps, box-free layered emblem & motto timing (~11.1s stamp), upgraded forward obstacle climb-over lookahead for aircraft, and automatic engine-noise ducking (`BoardingSoundEngineMixin`).
- **Overhauled Cinematic Replay Camera**: Dynamic telephoto flyby passes, rigid airframe/chassis GoPro angles (canopy cheek, dorsal spine, belly/wheel skim, wingtip rear formation), and spring-damped telephoto tracking while keeping manual vehicle control.
- **Audio, Radio & Optional Integrations**: Hangar disc slot + radial in-vehicle radio wheel, Simple Voice Chat speaking HUD portraits with distance-based distortion & walkie-talkie filter, Net Music disc support, LumenFX LabPBR vehicle surfaces + optional rounded canopy pack (J-16 / A-10A / J-10C), and Luoyu rain wetness.
- **Upgrade Notes**: Requires **AnimCue `0.4.1+`** and **PAL More Rotation `1.3.0+`** (with matching player animation library). Back up your world and remove older `0.1.x` Boarding / standalone Sortie JARs before installing `2.0.0`. Local `.ogg` music tracks can be placed in `config/sortie/music/`.

### 中文更新日志 (`v2.0.0`)

**卓越前线：登乘演出 2.0.0 — 实景机库、AI 编队、地勤装配、小队入场与电影视角（Forge 1.20.1 & NeoForge 1.21.1）**

- **实景机库与自由建造**：新增预制机库套件（地勤现场施工与伸缩大门自动开合）与独立控制中心（潜行右键 54 格载具库、快速布局、自由划区/车位/滑行路线与权限管理）。
- **双载具生态兼容**：可单装或同时兼容 **卓越前线（`0.8.9.2+`）** 与 **永无止境载具（`0.6.3+`）**。
- **地勤现场装配（`C` 键）**：按真实配方现场装配载具（卓越前线 10 秒快速装配；永无止境多阶段吊装/轮组/焊接分步装配，关闭菜单后世界内继续施工）。
- **四人编队与 AI 僚机/僚车**：支持为 02–04 号位指派 AI 队员（呼号、皮肤/自定义 PNG、体型、头盔、中英日语音），支持小队标识（队标 PNG / 署名 / 铭文 / 自定义入场曲）及 `协助跟随 / 原地待命` 实时指令。
- **16 秒皇牌空战风格入场动画重制**：四套多风格机头环绕与前方编队拉镜、无灰底框分层阴影队标弹入（约 11.1 秒同步音乐爆发点）、增强型空中前向避障爬升逻辑，以及入场/电影视角引擎底噪自动压低混音。
- **电影视角重制**：新增动态长焦高速擦身（Replay Camera Pass）、机身/车身硬挂 GoPro 视角（座舱盖侧颊、机背前视、机腹/车轮低扫、翼尖回望编队）与长焦惯性跟拍，全程保留手动操控。
- **车载电台与可选联动**：机库独立唱片槽 + 车载轮盘电台，支持 Simple Voice Chat 右上角失真通话头像与对讲机音效、云音乐播放机唱片、LumenFX 载具 LabPBR 材质与内置圆弧舱盖资源包（J-16 / A-10A / J-10C）以及落雨雨痕联动。
- **升级说明**：需要 **合拍 AnimCue `0.4.1+`** 与 **PAL More Rotation `1.3.0+`** 及对应玩家动画前置。升级前请备份世界并移除旧版 0.1.x 登乘演出与独立出击包；自定义音乐请放入 `config/sortie/music/`（正式发行包不含版权原声）。
