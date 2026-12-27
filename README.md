<div align="center">

<img src="docs/publishing/artwork/superb-warfare-boarding-icon-256.png" width="112" alt="Boarding" />

# Boarding 2.0 · 登乘演出

English | [简体中文](README_zh.md) | [Hangar guide in Chinese](docs/boarding-2.0.md)

</div>

Select a vehicle inside your own hangar, watch the crew prepare it, climb aboard and take control after taxiing out. Install Superb Warfare, Limitless Vehicle or both.

## Hangars and departures

- Preview a hangar kit before construction, or place a control center for a custom garage or dock. Hold a stick when opening the console, press B and mark opposite corners or pick a parked vehicle.
- Sneak and interact for 54 vehicle slots. Press B to manage routes and access, C to assemble a vehicle, or M for music, voice and language. Watch the crew fit the parts even after you close the console.
- Double-click or press Enter to choose a vehicle. Select your own vehicle, dispatch a convoy, or assign AI pilots to slots 02 through 04. Save from standby to park the selection. Uncrewed vehicles stop at their destination for other players.
- Press G to command the squad and J for the vehicle radio. Bind the **Squadron Entrance** (16-second cinematic intro with custom emblem, signature, callsign & local anthem) and **Cinematic Camera** (telephoto flyby passes, rigid airframe/chassis GoPro angles & tracking chase) in Controls. The radio reads your inventory records. The hangar has its own disc slot and keeps playing when you leave.
- Crew speech supports English, Chinese and Japanese. Optional integrations include Simple Voice Chat portraits, Net Music discs, LumenFX materials and Luoyu rain effects.

## Requirements

Use Forge 47.4.22+ on Minecraft 1.20.1 with Java 17, or NeoForge 21.1.248+ on Minecraft 1.21.1 with Java 21. Install [AnimCue](https://github.com/kltyton/AnimCue) 0.4.1, PAL More Rotation 1.3.0 and their matching animation libraries on both sides. Install the dependencies for your choice of Superb Warfare 0.8.9.2 or Limitless Vehicle 0.6.3. Back up the world and replace both earlier Boarding and standalone Sortie jars. Music is supplied locally.

## Superb Warfare boarding gallery

These clips show vehicle-specific animations from earlier versions.

| Pickup Door Boarding & Driving Pose | Pickup Dismount & Door Push-Shut |
| :---: | :---: |
| ![Pickup Boarding](docs/publishing/gifs/pickup-boarding.gif) | ![Pickup Dismount](docs/publishing/gifs/pickup-dismount.gif) |

| FH-77BW 4-Rung Steel Ladder | LAV-25 Double Rear Doors |
| :---: | :---: |
| ![FH-77BW Ladder](docs/publishing/gifs/fh77-ladder-boarding.gif) | ![LAV-25 Rear Doors](docs/publishing/gifs/lav25-rear-doors.gif) |

| Mi-28 Tire → Sponson → Side Door | J-16 LERX Climb & Canopy |
| :---: | :---: |
| ![Mi-28 Side Door](docs/publishing/gifs/mi28-side-door.gif) | ![J-16 Canopy](docs/publishing/gifs/j16-canopy-boarding.gif) |

| T-90A Main Battle Tank Turret Hatch | YX-100 Visual-Surface Tank Climb |
| :---: | :---: |
| ![T-90A Turret Hatch](docs/publishing/gifs/t90a-turret-hatch.gif) | ![YX-100 Turret Hatch](docs/publishing/gifs/yx100-turret-hatch.gif) |

| ZTZ-99A Sprint-Around & Commander Hatch | PLZ-05 Front Hull Driver Hatch |
| :---: | :---: |
| ![ZTZ-99A Commander Hatch](docs/publishing/gifs/ztz99a-turret-hatch.gif) | ![PLZ-05 Hull Hatch](docs/publishing/gifs/plz05-hull-hatch.gif) |

<p align="center">
  <img src="docs/publishing/screenshots/hud-skip-holding.png" width="76%" alt="Compact Bottom-Right Circular Hold-to-Skip HUD" />
  <br />
  <sub>Compact AAA-style bottom-right circular hold-to-skip ring and clockwise fill prompt displayed during playback</sub>
</p>

---

## Vehicle Coverage Highlights

- **Civilian & Heavy Trucks**: Sodayo Pickup series (`sodayo_pick_up*`), Heavy Truck (`truck`, stepping onto metal side footsteps with wide cab doors), and FH-77BW self-propelled howitzer (`fh_77bw`, routing around the hood, climbing its 4-rung steel cab ladder, and opening the front-hinged door).
- **IFVs & APCs**: Bradley (`bradley`, rear inset personnel door), LAV-25 & LAV-AD (`lav_25`, `lav_ad`, rear double doors with two-handed close), BMP-2 (`bmp_2`), and LAV-150 (`lav_150`).
- **Tanks & SPGs**: T-90A (`t_90a`), ZTZ-99A (`ztz_99a`), M1A2 (`m_1a_2`), YX-100 (`yx_100`), PLZ-05 (`plz_05`, hull driver hatch + turret hatches), and Prism Tank (`prism_tank`) with true-scale fender/track climbs, turret-cheek clearance, and animated hatches.
- **Helicopters & Aircraft**: Mi-28 (`mi_28`, stepping via the main landing-gear tire and sponson through the armored side cockpit door), J-16 (`j_16`), A-10A (`a_10a`), Ju 87 (`ju_87`), AH-6 (`ah_6`), and AC-130H (`ac_130h`).
- **Boats, Airships & Emplacements**: Kirov Airship (`kirov`, tall vertical ladder climb), Happiest Ghast (`happiest_ghast`), Speedboat (`speedboat`), Wheelchair (`wheel_chair`), and Artillery/Defense emplacements.

---

## Building from source

Run Gradle with JDK 25. Each target uses its own game toolchain.

```powershell
.\gradlew.bat -p targets/forge-1.20.1 build verifyDistribution
.\gradlew.bat -p targets/neoforge-1.21.1 build verifyDistribution
```

Local dependency overrides include `-PinteractiveAnimationJar`, `-PsuperbWarfareJar` and `-PpalMoreJar`. For development runs, use `-PwithLimitless=true` to include Limitless Vehicle and `-PwithoutSuperb=true` to omit Superb Warfare at runtime. Both upstream archives are compile and material-generation inputs.

## License

Source code is licensed under [LGPL-3.0-or-later](LICENSE). The installed vehicle mods supply the original models and textures.
