package app.crispytoken.extension;

import o3.i1;
import o3.j1;
import o3.l1;
import o3.m1;
import o3.p1;
import o3.q1;

/**
 * In-game grant helpers invoked from bytecode that Morphe patches insert.
 *
 * These methods are called from raw smali (see RedconPatches.kt), so they must stay
 * public and their signatures must not change without updating the patch call sites.
 * The extension module is built with -dontobfuscate + keep-all (extensions/proguard-rules.pro),
 * so class and member names survive exactly as written here.
 */
public final class GameGrants {

    private GameGrants() {
    }

    /**
     * Marks every perk in the game's catalog as owned, saturating the perk
     * customization menu so the player can equip any of them (still 4 per fort).
     *
     * Perk ownership uses the same 6-bit arena bitfield as equipment ownership:
     * the perk catalog {@code o3/i1.d} holds one {@code o3/l1} entry per perk;
     * each entry gets a sequential slot index in {@code l1.f} during the data
     * load (o3/q1's final slot-allocation loop, after weapons/utilities/defenses/
     * forts); ownership is read with {@code c1/a.t(p1.m, 6, l1.f)} and written
     * with {@code c1/a.S(p1.m, 6, l1.f, value)} — owned means value > 0. This
     * mirrors exactly what the game itself does when a perk is earned (o3/b.r1
     * writes counts the same way) and what the owned-list UI reads (o3/b.R0
     * includes items whose count is > 0).
     *
     * Called every frame from the GameLoop.nextFrame pin, idempotently: the
     * value written is constant (1), so after the first successful pass the
     * arena stops changing and there is no save-dirty churn (same pattern as the
     * frozen-credits R pin). The per-frame retry also self-heals any state
     * reset. Safe to call before the game is ready — every guard below makes the
     * call a no-op until the state is initialized.
     *
     * In-memory only; the arena change persists through the game's own save
     * mechanism like any legitimately earned perk.
     */
    public static void grantAllPerks(o3.p1 player) {
        try {
            if (player == null) {
                return;
            }
            o3.q1 data = player.a;
            if (data == null) {
                return;
            }
            // q1.g (the o1 catalog) is assigned by the data loader immediately
            // AFTER the perk slot-allocation loop completes. While it is null,
            // l1.f values are still their default 0 — and bitfield slot 0
            // belongs to the first weapon's ownership count — so granting then
            // would corrupt weapon ownership. This gate makes that impossible.
            if (data.g == null) {
                return;
            }
            i1 catalog = data.f;
            if (catalog == null) {
                return;
            }
            l1[] perks = catalog.d;
            if (perks == null) {
                return;
            }
            int base = player.m;
            for (int i = 0; i < perks.length; i++) {
                l1 perk = perks[i];
                // perk.f > 0: a positive slot proves q1 assigned it (perks are
                // allocated after all other item types, so slot 0 is never a
                // perk). Unassigned entries still carry the default 0.
                if (perk != null && perk.f > 0) {
                    c1.a.S(base, 6, perk.f, 1);
                }
            }
        } catch (Throwable ignored) {
            // State not ready (or unexpected shape) — the caller retries next frame.
        }
    }

    // --------------------------------------------------------------------
    // KRANZ CANNON proof-of-concept — experimental item-pool injection.
    //
    // The boss-only KRANZ CANNON (room#master_x, GID 0x01E3 = graphics
    // object 483) exists ONLY in the fort-layout layer; it was never loaded
    // as a catalog item, so no ownership patch can grant it. This PoC
    // synthesizes an item record at the END of o3/q1's catalog assembly —
    // after every real slot has been allocated — so it takes the NEXT free
    // slot (204) without shifting a single existing slot (shifting would
    // corrupt every save's ownership counts).
    //
    // Arena budget (verified from m3/b region sizing): the ownership region
    // is ceil(g.length*6/32) ints; 204 items -> 39 ints = 1248 bits, slots
    // 0-203 use 1224, leaving 24 spare bits = 4 slots (204-207). The region
    // stays 39 ints up to 208 items; the 5th new item (209 total) would
    // overflow the 64-int arena, so injection refuses past 207.
    //
    // The item clones OMEGA (b=280, found via h[280]) for cost/cap behavior,
    // then overrides: b=283 (free base id; h[] has 410 entries, max in use
    // 402), g=483 (KRANZ graphics -> name + boss stats resolve from the
    // graphics object), c=0/d=0 (NO level/premium requirements — instantly
    // available), o=true (offensive-weapons list i1.b), f=slot.
    // --------------------------------------------------------------------

    private static int sKranzSlot = -1;

    /** Base id reserved for the injected Kranz item (free in 2.2.0; h[] max is 402). */
    private static final int KRANZ_B = 283;

    /** Graphics object of room#master_x (GID 0x01E3 = 483) — name + stats source. */
    private static final int KRANZ_G = 483;

    /** OMEGA Capital Destroyer's base id — the clone template. */
    private static final int OMEGA_B = 280;

    /**
     * Hard ceiling: with g.length items the ownership region is
     * ceil((g.length+1)*6/32) ints after appending one; past 207 total the
     * region would grow to 40 ints and overflow the 64-int arena budget
     * (18 scalars + 40 + j-region > 64). Refuse rather than risk corruption.
     */
    private static final int MAX_SAFE_LENGTH = 207;

    /**
     * Injects the synthetic KRANZ CANNON item into the catalog. Called at the
     * very end of o3/q1.readDatum (after all slot allocation and the h[]
     * registry fill), i.e. BEFORE the save-load arena sizing in m3/b reads
     * i1.g.length — so p1.l and the ownership region both account for the
     * extra item. Idempotent via the h[KRANZ_B] registry check (readDatum can
     * run twice at boot). Never throws — a failed injection just means no
     * Kranz item this session.
     */
    public static void injectItem(o3.q1 data) {
        try {
            if (data == null) {
                return;
            }
            i1 catalog = data.f;
            if (catalog == null) {
                return;
            }
            j1[] g = catalog.g;
            if (g == null) {
                return;
            }
            // Registry-first idempotency: if this catalog instance already has
            // the item (double load, or a rebuilt catalog), just re-sync the
            // slot static — never duplicate, never skip a fresh catalog.
            j1 existing = catalog.h[KRANZ_B];
            if (existing != null) {
                sKranzSlot = existing.f;
                // Re-assert i1.f = g.length: on a second readDatum pass the game
                // resets i1.f to the m1-region count (q1:542) before this hook
                // runs, and z0.i sizes its scratch buffer by i1.f (see below).
                catalog.f = catalog.g.length;
                return;
            }
            if (g.length > MAX_SAFE_LENGTH) {
                android.util.Log.w("KranzInject",
                    "refusing: catalog length " + g.length + " exceeds safe max " + MAX_SAFE_LENGTH);
                return;
            }

            // Clone template: OMEGA (cost/cap/premium-key behavior).
            m1 template = null;
            j1 omega = catalog.h[OMEGA_B];
            if (omega instanceof m1) {
                template = (m1) omega;
            }

            m1 item = new m1();
            item.b = KRANZ_B;
            item.g = (short) KRANZ_G;
            item.h = 0;
            item.e = KRANZ_G; // g | (h << 16), as i1.a() would set it
            item.c = 0;       // no level requirement
            item.d = 0;       // no premium requirement
            item.k = 0;       // no upgrade variants
            item.l = item;    // chain root = self
            item.m = null;
            item.n = null;
            item.o = true;    // offensive-weapons list (i1.b)
            if (template != null) {
                item.i = template.i; // cost behavior follows OMEGA
                item.j = template.j; // cap key
                item.q = template.q; // cap value (cap = q ^ j)
                item.p = template.p;
            } else {
                item.i = 0;
                item.j = 0;
                item.q = 1; // cap 1 fallback
                item.p = false;
            }

            int slot = g.length; // 204 on 2.2.0 — the next free slot
            item.f = slot;

            // Extend the master array g[] (204 -> 205).
            j1[] newG = new j1[g.length + 1];
            System.arraycopy(g, 0, newG, 0, g.length);
            newG[slot] = item;
            catalog.g = newG;

            // Join the offensive-weapons list i1.b (what R0/p1.g iterate).
            m1[] b = catalog.b;
            if (b != null) {
                m1[] newB = new m1[b.length + 1];
                System.arraycopy(b, 0, newB, 0, b.length);
                newB[b.length] = item;
                catalog.b = newB;
            }

            // Base-index registry + total slot count.
            catalog.h[KRANZ_B] = item;
            // i1.f MUST equal g.length — NOT the old m1-region count + 1.
            // o3/z0.i is the SOLE reader of i1.f: it sizes its equipment scratch
            // buffer byte[i1.f] and indexes it by item slot. The injected item
            // lives at slot g.length-1 (204), past the contiguous m1 region
            // (slots 0-75), so with i1.f=77 the buffer is byte[77] and z0.i
            // throws ArrayIndexOutOfBounds (length=77, index=204) whenever the
            // item is placed and a fort is set up — that aborts fort-screen init
            // and freezes the UI (device-verified). Sizing i1.f to the full
            // catalog makes z0.i cover every slot. Side-effect-free: nothing else
            // reads i1.f, and the arena ownership region is sized by g.length
            // (not i1.f). The game writes i1.f=76 at q1:542, BEFORE this hook
            // (the q1.g store, line 690), so this value sticks.
            catalog.f = catalog.g.length;

            sKranzSlot = slot;
            android.util.Log.i("KranzInject",
                "injected KRANZ CANNON b=" + KRANZ_B + " g=" + KRANZ_G + " slot=" + slot
                    + " cap=" + (item.q ^ item.j) + " name=" + safeName(item));
        } catch (Throwable t) {
            android.util.Log.e("KranzInject", "injection failed (game unaffected)", t);
        }
    }

    /**
     * Grants ownership of the injected Kranz item — GRANT-IF-ABSENT, every
     * frame: reads the live count via c1/a.t and writes 1 ONLY when it is 0.
     *
     * Why not the constant-write pin used for perks: nothing in the game ever
     * writes a perk count after the grant, so a constant write is invisible
     * there. Purchasable items are different — the buy flow increments the
     * count (o3/p1.a: count = d(item)+1, where d() = c1/a.t(p1.m,6,slot)) and
     * the upgrade flow (o3/b.r1) consumes one. A constant write would stomp
     * those every frame: the player pays credits, the count snaps back to 1,
     * and the purchase is silently stolen (device-verified: buy 2 → UI shows
     * 2 → next frame the pin forces 1 → any UI refresh reveals the theft).
     * Grant-if-absent keeps the initial grant, the self-heal, and the
     * save-reload behavior, and never fights a non-zero game-written count.
     *
     * Gated on the same ready signal (q1.g != null) so it can never write
     * before slot allocation completed. No-op until injectItem succeeded.
     */
    public static void grantKranz(o3.p1 player) {
        try {
            if (sKranzSlot < 0) {
                return;
            }
            if (player == null) {
                return;
            }
            o3.q1 data = player.a;
            if (data == null || data.g == null) {
                return;
            }
            int current = c1.a.t(player.m, 6, sKranzSlot);
            if (current == 0) {
                c1.a.S(player.m, 6, sKranzSlot, 1);
            }
        } catch (Throwable ignored) {
        }
    }

    private static String safeName(j1 it) {
        try {
            return it.getName();
        } catch (Throwable t) {
            return "<err:" + t.getClass().getSimpleName() + ">";
        }
    }
}