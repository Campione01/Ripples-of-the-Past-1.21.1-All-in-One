package rotp.addons.twoh.client.canonfx.real;

import java.util.List;

import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxDraw;

/**
 * One effect's realistic version (CANON-FX.md 12.4, 12.8). The effect's timing, size and state stay in its classic class
 * (which it reads, never changes); this draws it the realistic way. While {@link #ready()} is false the classic picture
 * is drawn even with the setting on, so an effect can be finished on its own. Every method runs on the render thread.
 */
@OnlyIn(Dist.CLIENT)
public interface RealFxItem {
    /** Which effect this is. */
    RealFx.Item item();

    /** The realistic picture exists: until then the classic one is drawn. */
    boolean ready();

    /** Something to draw now (cheap: asked every frame). */
    boolean active();

    /** The effect's own programs (under shaders/realfx/), built with the shared ones at each resource reload. */
    default List<RealFxShaders.Spec> programs() {
        return List.of();
    }

    /** Each client tick while the game runs (not paused). */
    default void tick(ClientLevel level) {}

    /**
     * World geometry at AFTER_PARTICLES (debris and the like): drawn with the frame's buffers, so a shader pack lights
     * and fogs it. {@code now}: the canon FX clock with the partial tick.
     */
    default void world(FxDraw.Ctx ctx, ClientLevel level, float now, float partial) {}

    /** Whether {@link #opaque} has something to draw in this frame: only then is the GL state asked for and saved for it. */
    default boolean drawsOpaque() {
        return false;
    }

    /**
     * AFTER_BLOCK_ENTITIES, with the frame's framebuffer and depth bound and the GL state saved around it: world geometry
     * drawn with raw GL and the depth test (a rift's opening with no shader pack). Called before depth copy A is taken,
     * so what it writes to the depth is in it. Never make a GL object here (the frame's middle). Only while
     * {@link #drawsOpaque}.
     */
    default void opaque(RealFxView view, ClientLevel level, float now) {}

    /**
     * AFTER_BLOCK_ENTITIES, before {@link #opaque}: solid things of the world's own kind (a block's model), into the
     * frame's buffers, so that a shader pack takes them for a part of the scene and both depth copies hold them.
     */
    default void solids(FxDraw.Ctx ctx, ClientLevel level, float partial) {}

    /** The frame's lines, sprites, distortion, marks, lights and own passes (after the pack's final image). */
    default void collect(RealFxFrame frame) {}

    /**
     * The player's own hands are drawn, the last of the world's picture: passes over them alone ({@link RealFx#overHands}) or
     * over the whole frame ({@link RealFx#overFrame}). After {@link #collect}, in the same frame.
     */
    default void hands() {}

    /** The world was left (logout, another dimension): forget everything. */
    default void clear() {}

    /** Logout: GL objects of its own go (render thread). */
    default void close() {}
}
