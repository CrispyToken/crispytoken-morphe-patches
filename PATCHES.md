# Patches

> Generated from `patches-list.json` — **v1.0.0** (`main`) · **2 patches** across **1 app** · back to [README](README.md)

---

## REDCON (net.hexage.redcon)

**Supported versions:** `2.2.0`

| Patch | Details |
|---|---|
| **Disable install/signature gate (required for sideload)** | REDCON silently force-closes on launch unless the APK is signed with HEXAGE's certificate AND installed from the Play Store (anti-tamper gate in mojo.Toolkit). This stubs the installer/signature collector (c1/a.l) so the gate always passes and a Morphe-signed build runs. Harmless on legitimate installs; keep it enabled for any sideloaded build. |
| **Max premium (REDCON 1 + 2 + 3)** | Unlocks all three premium tiers: the full campaign, alternative fortress layouts, and every premium weapon and defense (SIRIUS, HYPERION, TARTARUS, Laser Defense, Nuclear Reactor, Tactical Nuke ICBM, Scrambler, Advanced Kinetic Shield). In-memory hook; does not modify the save file. |

---
