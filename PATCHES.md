# Patches

> Generated from `patches-list.json` — **v1.5.0** (`main`) · **6 patches** across **1 app** · back to [README](README.md)

---

## REDCON (net.hexage.redcon)

**Supported versions:** `2.2.0`

| Patch | Details |
|---|---|
| **All perks unlocked (own every perk)** | Instantly marks every perk in the game as owned — the perk customization menu lists all of them for equipping (still up to 4 per fort). Unequipped perks do NOT have their effects active (use the Fort mod loader for that). Ownership persists in the normal save like any earned perk; removing this patch leaves the perks owned, which vanilla handles fine. In-memory hook; does not modify the save file. |
| **Fort mod loader (JSON mods)** | Loads JSON fortress mods from Android/media/net.hexage.redcon/mods/ — edit any vanilla fort or add new playable ones to the Layouts menu, using the same mod files as the Redcon-modloader project. Raises the grid limit to 64 cells and isolates your modded progress in a separate save file, so your original save stays pristine and removing this patch is always safe. Check mods/modloader.log. |
| **Frozen credits (infinite money)** | Pins your credit balance — REDCON's money currency — at the chosen amount every frame, so it cannot drop no matter what you spend. In-memory hook; does not modify the save file.<br><sub>Options: Frozen credit amount</sub> |
| **Max level (unlock all equipment)** | Pins your player level to 60 — the game's maximum — shows level 60 in the HUD, and makes every weapon, defense and upgrade available in the equipment menus right away. Pair with Max premium for any remaining premium-gated content. In-memory hook; does not modify the save file. |
| **Max premium (REDCON 1 + 2 + 3)** | Unlocks all three premium tiers: the full campaign, alternative fortress layouts, and every premium weapon and defense (SIRIUS, HYPERION, TARTARUS, Laser Defense, Nuclear Reactor, Tactical Nuke ICBM, Scrambler, Advanced Kinetic Shield). In-memory hook; does not modify the save file. |
| **Unlimited equipment (uncap ownership)** | Removes the per-item ownership cap on every weapon, defense and utility, so you can buy and install far more of each than the game normally allows — up to 63 per item, the save-format maximum. In-memory hook; does not modify the save file. |

---
