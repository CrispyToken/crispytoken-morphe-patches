package app.crispytoken.patches.redcon

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.patch
import app.crispytoken.patches.shared.Constants.COMPATIBILITY_REDCON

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
 * Neutralizes REDCON's anti-tamper install gate so a re-signed (sideloaded) build can launch.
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
 * collector unreachable, so both checks pass. `x` is read only on the installer path, which
 * `w = true` skips, so leaving it null is safe. On a legitimate Play Store install the effect is
 * identical (the real checks would pass anyway), so this is harmless there too.
 */
val disableInstallGatePatch = patch(
    name = "Disable install/signature gate (required for sideload)",
    description = "REDCON silently force-closes on launch unless the APK is signed with HEXAGE's " +
        "certificate AND installed from the Play Store (anti-tamper gate in mojo.Toolkit). " +
        "This stubs the installer/signature collector (c1/a.l) so the gate always passes and a " +
        "Morphe-signed build runs. Harmless on legitimate installs; keep it enabled for any " +
        "sideloaded build.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_REDCON)

    execute {
        // Force the gate's inputs to their "pass" values, then exit before the real collection.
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
}
