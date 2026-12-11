package rotp.addons.d4c.mummy;

/**
 * While a held or worn item renders (any ItemRenderer#render: held items, head items, banners, shields, tridents and
 * other special item renderers) or a worn head (SkullBlockRenderer#renderSkull), a vessel's draws keep their own
 * textures: equipment never dries. Nested calls count; the scope closes even when the item's renderer throws. Render
 * thread only; no client classes, so the GameTest server tests it.
 */
public final class D4CMummyEquipment {
    private static int depth;

    private D4CMummyEquipment() {}

    /** Runs an item's or a head's drawing inside the equipment scope. */
    public static void around(Runnable drawing) {
        depth++;
        try {
            drawing.run();
        }
        finally {
            depth = Math.max(0, depth - 1);
        }
    }

    public static boolean active() {
        return depth > 0;
    }

    /** Closes a scope left open (called between frames; a scope opened by around never stays open). */
    public static void reset() {
        depth = 0;
    }
}
