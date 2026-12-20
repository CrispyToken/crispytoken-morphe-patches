package app.crispytoken.patches.redcon

import app.crispytoken.patches.shared.Constants.COMPATIBILITY_REDCON
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.patch.intOption
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode

/**
 * Sets the three REDCON premium-tier bits (REDCON 1 + 2 + 3) in the player state.
 *
 * The premium word is `o3/p1.d`, an offset into the state arena (`c1/a.s`). The low three bits
 * encode owned premium tiers; `q3/b.E()` derives the current tier from `arena[d] & 7`, and every
 * content gate checks `(arena[d] & requiredMask) == requiredMask`. OR-ing `0b111` into `d` via the
 * checksum-safe `c1/a.K(II)V` therefore unlocks the whole campaign, alternative fortress layouts,
 * and all premium weapons/defenses — the same end state the original Luckypatcher save produced,
 * but achieved with an in-memory code hook that never touches the save file.
 *
 * Two hooks so the bits are set regardless of which path runs first:
 *  - `q3/b.E()`  — the tier getter, invoked during campaign/scene setup.
 *  - `o3/m1.e()` — the item availability gate, invoked when weapons/defenses/upgrades are checked.
 *
 * `c1/a.K` keeps the runtime state checksum (`c1/a.f446q`) consistent, and the game performs no
 * independent integrity verification, so the change is not detectable through normal play.
 */
val maxPremiumPatch = patch(
    name = "Max premium (REDCON 1 + 2 + 3)",
    description = "Unlocks all three premium tiers: the full campaign, alternative fortress " +
        "layouts, and every premium weapon and defense (SIRIUS, HYPERION, TARTARUS, Laser " +
        "Defense, Nuclear Reactor, Tactical Nuke ICBM, Scrambler, Advanced Kinetic Shield). " +
        "In-memory hook; does not modify the save file.",
    default = false,
) {
    compatibleWith(COMPATIBILITY_REDCON)

    execute {
        applyInstallGateBypass()

        // Hook 1: q3/b.E() — premium-tier getter, called during scene/campaign setup.
        // p0 = this (q3/b). Set arena[this.c0.d] |= 0b111 before the original body runs.
        PremiumTierFingerprint.method.addInstructions(
            0,
            """
                iget-object t0, p0, Lq3/b;->c0:Lo3/p1;
                iget t1, t0, Lo3/p1;->d:I
                const/16 t2, 0x7
                invoke-static { t1, t2 }, Lc1/a;->K(II)V
            """.trimIndent(),
        )

        // Hook 2: o3/m1.e(Lo3/p1;)Z — item availability gate.
        // p1 = the o3/p1 player state. Set arena[p1.d] |= 0b111 so the premium requirement passes.
        ItemAvailabilityFingerprint.method.addInstructions(
            0,
            """
                iget t0, p1, Lo3/p1;->d:I
                const/16 t1, 0x7
                invoke-static { t0, t1 }, Lc1/a;->K(II)V
            """.trimIndent(),
        )
    }
}

/**
 * Silently applies REDCON's anti-tamper install-gate bypass.
 *
 * Every patch in this repo calls this at the start of its `execute`, so a re-signed (sideloaded)
 * build always launches no matter which patches are selected — the bypass is no longer a
 * standalone option. (When several patches are enabled together the stub is inserted more than
 * once; that is harmless because its `return-void` makes every later copy unreachable.)
 *
 * `mojo/Toolkit.startDeferred()` enforces two checks before the game starts, both fed by the
 * collector `c1/a.l`:
 *  1. Signature: unless `c1/a.y` (hex MD5 of the APK signing cert) equals HEXAGE's
 *     `719ed6613f886cd052eb298dac3d80be`, it calls `Activity.finish()` — a silent instant close.
 *     Every Morphe build is re-signed, so this alone kills the app before any splash screen.
 *  2. Installer: unless `c1/a.w` is true or `c1/a.x` (installer package) starts with
 *     `com.android`/`com.google`, it shows "This app requires installation from Google Play."
 *     and force-closes on dismiss. This is what the APKMirror sideload hit.
 *
 * Stubbing `c1/a.l` to set `w = true` and `y = <HEXAGE md5>` then `return-void` makes the whole
 * collector unreachable, so both checks pass. On a legitimate Play Store install the effect is
 * identical (the real checks would pass anyway), so this is harmless there too.
 */
private fun applyInstallGateBypass() {
    // c1/a.w = true  -> installer check is skipped entirely.
    // c1/a.y = HEXAGE cert MD5 -> signature check passes.
    InstallerGateFingerprint.method.addInstructions(
        0,
        """
            const/4 t0, 0x1
            sput-boolean t0, Lc1/a;->w:Z
            const-string t0, "719ed6613f886cd052eb298dac3d80be"
            sput-object t0, Lc1/a;->y:Ljava/lang/String;
            return-void
        """.trimIndent(),
    )
}

/**
 * Freezes the player's credits — REDCON's actual "money" currency — at a configurable amount.
 *
 * Credits are stored in the state arena at the offset held in `o3/p1.f` (the value is
 * `c1/a.s(f)`, XOR-encrypted with `c1/a.p`). The game spends/earns credits through
 * `c1/a.b(f, ±delta)` and writes them with `c1/a.R(f, value)`, the checksum-consistent setter.
 *
 * The patch injects a pin at the top of the engine's per-frame driver `mojo/GameLoop.nextFrame(J)V`:
 * every frame it re-writes `arena[f] = <amount>` via the game's own state singleton `q3/b.j0.c0`,
 * so the balance can never fall. The pin is null-guarded — skipped until the campaign state exists
 * — so boot/menu frames are untouched. In-memory only; the save file is never modified.
 */
val frozenCreditsPatch = patch(
    name = "Frozen credits (infinite money)",
    description = "Pins your credit balance — REDCON's money currency — at the chosen amount " +
        "every frame, so it cannot drop no matter what you spend. In-memory hook; does not " +
        "modify the save file.",
    default = false,
) {
    compatibleWith(COMPATIBILITY_REDCON)

    val frozenAmount by intOption(
        key = "frozenCreditsAmount",
        default = 999999,
        title = "Frozen credit amount",
        description = "The credit balance to pin. It is re-written every frame, so your balance " +
            "stays at this value even after spending.",
    )

    execute {
        applyInstallGateBypass()

        val amount = (frozenAmount ?: 999999).coerceIn(0, Int.MAX_VALUE)
        GameLoopNextFrameFingerprint.method.addInstructions(
            0,
            """
                sget-object t0, Lq3/b;->j0:Lq3/b;
                if-eqz t0, :crispyFreezeCreditsSkip
                iget-object t0, t0, Lq3/b;->c0:Lo3/p1;
                if-eqz t0, :crispyFreezeCreditsSkip
                iget t0, t0, Lo3/p1;->f:I
                const t1, 0x${amount.toString(16)}
                invoke-static { t0, t1 }, Lc1/a;->R(II)V
                :crispyFreezeCreditsSkip
            """.trimIndent(),
        )
    }
}

/**
 * Pins the player's level to the game's maximum (60), unlocking every level-gated item and showing
 * level 60 in the HUD.
 *
 * REDCON tracks level in two places that must agree:
 *
 *  1. **Stored level** — `arena[o3/p1.h]`, written by the level-up routine `o3/p1.b(I)Z`. The
 *     equipment availability gate `o3/m1.e(Lo3/p1;)Z` reads this (`arena[level] >= requiredLevel`,
 *     plus the premium mask the Max premium patch covers), so pinning it unlocks every level-gated
 *     weapon/defense/upgrade.
 *  2. **Displayed level** — the HUD widgets `o3/m` and `q3/g` do *not* read `arena[h]`. Each keeps
 *     a local XP counter and derives the shown level with `o3/p1.f(I)I` — a scan of the threshold
 *     array `o3/q1.e` (an `int[61]`, levels 0–60) that caps at 60 — caching the result in its field
 *     `A`. Pinning `arena[h]` alone therefore left the on-screen level stuck at the real value (the
 *     original bug: the HUD kept showing 52 even though the gate was already satisfied).
 *
 * This patch therefore does three things:
 *  - stubs `o3/p1.f(I)I` to `return 60`, so every XP→level derivation — and thus both HUD widgets —
 *    reports the maximum;
 *  - re-writes `arena[h] = 60` every frame at the top of `mojo/GameLoop.nextFrame(J)V` through the
 *    state singleton `q3/b.j0.c0` (null-guarded), pinning the stored level the equipment gate reads;
 *    and
 *  - stubs the availability gate `o3/m1.e(Lo3/p1;)Z` to `return true`, so every weapon/defense/
 *    utility is offered in the equipment menus unconditionally. This removes the last timing
 *    dependency: the menus no longer wait on their own initialization catching the pinned state, nor
 *    on the one-time campaign-load grant (`q3/b.T`) having run.
 *
 * 60 is the hard maximum, so this is a fixed pin with no option. In-memory only; the save file is
 * never modified.
 */
val maxLevelPatch = patch(
    name = "Max level (unlock all equipment)",
    description = "Pins your player level to 60 — the game's maximum — shows level 60 in the HUD, " +
        "and makes every weapon, defense and upgrade available in the equipment menus right away. " +
        "Pair with Max premium for any remaining premium-gated content. In-memory hook; does not " +
        "modify the save file.",
    default = false,
) {
    compatibleWith(COMPATIBILITY_REDCON)

    execute {
        applyInstallGateBypass()

        // 1) Stub the XP→level derivation. f(I)I is a threshold-array scan capped at 60; forcing it
        //    to return 60 makes every derived level — including the cached display field A in the
        //    o3/m and q3/g HUD widgets — report the maximum. v0 is a declared local (.locals 3), so
        //    the early return is valid and the original body simply becomes unreachable.
        LevelFromXpFingerprint.method.addInstructions(
            0,
            """
                const/16 v0, 0x3c
                return v0
            """.trimIndent(),
        )

        // 2) Pin the stored level arena[h] = 60 every frame — this is what the equipment gate
        //    o3/m1.e actually reads. Null-guarded via q3/b.j0.c0 so boot/menu frames are skipped.
        GameLoopNextFrameFingerprint.method.addInstructions(
            0,
            """
                sget-object t0, Lq3/b;->j0:Lq3/b;
                if-eqz t0, :crispyPinLevelSkip
                iget-object t0, t0, Lq3/b;->c0:Lo3/p1;
                if-eqz t0, :crispyPinLevelSkip
                iget t0, t0, Lo3/p1;->h:I
                const/16 t1, 0x3c
                invoke-static { t0, t1 }, Lc1/a;->R(II)V
                :crispyPinLevelSkip
            """.trimIndent(),
        )

        // 3) Stub the equipment availability gate o3/m1.e(Lo3/p1;)Z to `return true`. This is the
        //    canonical "is this item available" check (arena[level] >= required && the premium mask
        //    matches). Forcing it true makes every weapon/defense/utility appear in the menus
        //    immediately, no matter when the menu initializes or whether the one-time campaign-load
        //    grant (q3/b.T) has run. v0 is a declared local (.locals 2).
        ItemAvailabilityFingerprint.method.addInstructions(
            0,
            """
                const/4 v0, 0x1
                return v0
            """.trimIndent(),
        )
    }
}

/**
 * Removes the per-item ownership cap so every weapon, defense and utility can be stocked far beyond
 * the game's normal limit.
 *
 * Each item's owned-count is a 6-bit field in the state arena (`arena[p1.m]`, bit position
 * `item.f * 6`, via `c1/a.t`/`c1/a.S`), so the absolute storage ceiling is 63 per item.
 *
 * Weapons/utilities (`o3/m1`) enforce their lower normal cap through the method
 * `o3/m1.c(p1)` = `min((level - requiredLevel) + 1, itemCap)`; the buy gate (`o3/n.D`) refuses
 * once total-owned (`o3/m1.d`) reaches it. Stubbing `o3/m1.c` to `return 63` lifts that ceiling
 * to the storage maximum.
 *
 * Defence turrets (`o3/n1`) are a separate class with no methods at all: their cap is computed
 * inline — the same formula — in the buy gate (`o3/q.D`) and the detail panel (`o3/s`) from the
 * item's data cap `n1.i ^ n1.j`. `o3/q1.readDatum` decodes that cap from the game data (4 for
 * every turret type) and stores it obfuscated with a random per-item key, so there is no method
 * to stub; instead the patch overwrites the decoded cap at its source — in `readDatum`, right
 * where the value is obfuscated — forcing `n1.i ^ n1.j = 63` for every turret. The purchase cost
 * (`n1.h ^ n1.j`) is a separate write and stays untouched.
 *
 * The buy gates then allow purchases until the 6-bit counter fills — and stops exactly there, so
 * the counter can never overflow/wrap. The item-detail panels and the campaign-load grant read the
 * same values, so the UI stays consistent (your real owned count vs. the raised max).
 *
 * In-memory only; the save file is never modified.
 */
val uncapEquipmentPatch = patch(
    name = "Unlimited equipment (uncap ownership)",
    description = "Removes the per-item ownership cap on every weapon, defense and utility, so you " +
        "can buy and install far more of each than the game normally allows — up to 63 per item, " +
        "the save-format maximum. In-memory hook; does not modify the save file.",
    default = false,
) {
    compatibleWith(COMPATIBILITY_REDCON)

    execute {
        applyInstallGateBypass()

        // 1) Weapons/utilities (o3/m1): stub the max-count method to 63 (the 6-bit storage
        //    maximum). v0 is the only declared local (.locals 1), so the early return is valid;
        //    the original min() body simply becomes unreachable.
        EquipmentMaxCountFingerprint.method.addInstructions(
            0,
            """
                const/16 v0, 0x3f
                return v0
            """.trimIndent(),
        )

        // 2) Defences (o3/n1) never pass through o3/m1.c: the buy gate (o3/q.D) and the detail
        //    panel (o3/s) compute the cap inline as
        //        min((level - requiredLevel) + 1, n1.i ^ n1.j)
        //    and o3/n1 has no methods to stub. readDatum decodes the data cap from the game data
        //    and stores it obfuscated with a random per-item key (n1.i = data ^ n1.j, where
        //    n1.j = c1/a.F()), so every consumer reads it back as the raw data value — 4 for all
        //    turret types. Overwrite the decoded value with 63 right where it lands in v7, between
        //    the `move-result` and the XOR with the key: n1.i becomes 63 ^ n1.j and every consumer
        //    computes a cap of 63. The cost (n1.h ^ n1.j) is a separate write, left untouched.
        val readDatum = ItemDataLoaderFingerprint.method
        val dataCapWrite = fieldAccess(
            definingClass = "Lo3/n1;",
            name = "i",
            type = "I",
            opcode = Opcode.IPUT,
        )
        // The write sequence is contiguous:
        //   invoke e0.e() / move-result v7 / iget v8, n1.j / xor v7, v8 / iput n1.i, v7
        // so the value register (v7) is fed two slots before the iput.
        val writeIndex = readDatum.instructions.indexOfFirst { dataCapWrite.matches(readDatum, it) }
        require(writeIndex >= 2) {
            "REDCON: data-cap write (iput Lo3/n1;->i:I) not found in o3/q1.readDatum"
        }
        readDatum.addInstruction(writeIndex - 2, "const/16 v7, 0x3f")
    }
}
