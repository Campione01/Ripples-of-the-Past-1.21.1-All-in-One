package rotp.core.client.cosmos;

/** How a cosmos is drawn under what the player runs. Pure. */
public enum CosmosPackRoute {
    /** No shader pack: the sky renderer draws the cosmos. */
    NO_SHADERS,
    /** The pack declares the effect's marker in its id map and draws the cosmos itself on the shell's pixels. */
    DECLARED,
    /** Any other pack, the general route: the mod paints the cosmos over the pack's final image where the shell shows. */
    UNDECLARED;

    /**
     * Whether the world comes back from under the cosmos instead of all at once. A pack on the general route has adapted its
     * exposure to the dark and would show the returned world overexposed; a pack that declares the marker keeps its own end.
     */
    public boolean fadesTheReturn() {
        return this == UNDECLARED;
    }

    /** {@code declaredId} is what the pack's id map gives the marker's name, -1 or 0 when it is not there. */
    public static CosmosPackRoute choose(boolean packInUse, int declaredId, int markerId) {
        if (!packInUse) return NO_SHADERS;
        return declaredId == markerId ? DECLARED : UNDECLARED;
    }

    /** An effect without a marker of its own: only no shaders and the general route. */
    public static CosmosPackRoute general(boolean packInUse) {
        return packInUse ? UNDECLARED : NO_SHADERS;
    }
}
