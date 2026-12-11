package rotp.addons.twoh.client.realm;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.ClientSkyRenderContext;
import rotp.core.api.client.render.ClientSkyRenderer;
import rotp.core.api.client.render.ClientSkyRendererQuery;
import rotp.core.client.cosmos.CosmosPackRoute;

/**
 * The realm's place in the core's sky registry, just under King Crimson's erase, Gold Experience Requiem's return and
 * Made in Heaven's cinematic (REALM-FX.md 6.1): with no shader pack it draws the realm's background as the sky; under a
 * pack it leaves the pack its sky and only notes that no stronger effect took this frame, which is when the void shell
 * may stand (a shell nearer than theirs would hide their cosmos).
 */
@OnlyIn(Dist.CLIENT)
final class HeavenSkyRenderer implements ClientSkyRenderer {
    static final HeavenSkyRenderer INSTANCE = new HeavenSkyRenderer();
    private static boolean reachedThisFrame;

    private HeavenSkyRenderer() {}

    static void beginFrame() {
        reachedThisFrame = false;
    }

    /** No stronger sky effect took the sky this frame. */
    static boolean reachedThisFrame() {
        return reachedThisFrame;
    }

    /** The provider, asked in priority order only after every stronger one declined. */
    @Nullable
    static ClientSkyRenderer provide(ClientSkyRendererQuery query) {
        ClientLevel level = query.level();
        if (!HeavenRealm.isRealm(level)) {
            return null;
        }
        reachedThisFrame = true;
        if (ClientRenderCompatibility.isIrisShadowPass() || HeavenRealmRoute.current() != CosmosPackRoute.NO_SHADERS
                || !HeavenRealmPaint.ready()) {
            return null;
        }
        return INSTANCE;
    }

    @Override
    public void render(ClientSkyRenderContext context) {
        HeavenRealmPaint.draw(context.level(), context.frustumMatrix(), context.projectionMatrix(),
                context.camera().getPosition(), context.partialTick(), HeavenRealmPaint.Mask.NONE);
    }

    @Override
    public boolean suppressVanillaClouds() {
        return true;
    }
}
