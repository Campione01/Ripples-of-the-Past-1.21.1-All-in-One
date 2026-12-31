package rotp.core.client.entityrender.stand.aura;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.StandAuraFx;
import rotp.core.client.shader.ModShaders;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.StandAuraSettings;
import rotp.core.mechanics.resolve.ResolveModeEffect;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

final class StandAuraRenderRequests {
    private static final FrameRequestQueue<Entity> REQUESTS =
            new FrameRequestQueue<>();

    private StandAuraRenderRequests() {}

    static void queue(Entity entity, Integer color, StandAuraFx.Style style, float strength) {
        REQUESTS.queue(entity, color, style, strength);
    }

    /**
     * Whether this draw is the world's own pass. A shader pack's shadow map also holds the viewer's own body and whoever
     * is behind the camera, and a screen its figures: an aura asked for there is searched for in the world, over the whole
     * screen when the body is the one the camera looks out of. Asked before {@link #decisionFor}, so that a request is
     * still there for the world's pass.
     */
    static boolean inTheWorldsPass() {
        ModShaders shaders = ModShaders.getInstance();
        return shaders != null && shaders.standTranslucencyFramebuffer != null
                && shaders.standTranslucencyFramebuffer.drawsLevel()
                && !ClientRenderCompatibility.isIrisShadowPass();
    }

    static Decision decisionFor(Entity entity) {
        return decisionFor(entity, true);
    }

    /** A Stand whose skin draws no aura gets none, whoever asked: the request is still consumed. */
    static Decision decisionFor(Entity entity, boolean skinDrawsAura) {
        return withSkinOptOut(rawDecisionFor(entity), skinDrawsAura);
    }

    static Decision withSkinOptOut(Decision decision, boolean skinDrawsAura) {
        return skinDrawsAura ? decision : new Decision(false, null, decision.style());
    }

    private static Decision rawDecisionFor(Entity entity) {
        FrameRequestQueue.Request request = REQUESTS.consume(entity);
        StandAuraSettings settings = settings();
        if (!settings.enabled) {
            return new Decision(false, null);
        }
        if (request != null) {
            return new Decision(true, request.color(), request.style(), request.strength());
        }

        // "Shown on" is of the aura that comes by itself: what an add-on asks for is there for its scene.
        if (!settings.target.includes(entity instanceof StandEntity)) {
            return new Decision(false, null);
        }
        LivingEntity owner = entity instanceof StandEntity stand
                ? stand.getUser()
                : entity instanceof LivingEntity living ? living : null;
        return new Decision(automaticFor(owner, settings), null);
    }

    private static boolean automaticFor(
            LivingEntity owner, StandAuraSettings settings) {
        if (owner == null) {
            return false;
        }
        StandPower power = StandPower.get(owner);
        return settings.automaticAura(
                ResolveModeEffect.getResolveEffectLvl(owner) >= 0,
                power != null && power.hasPower());
    }

    static void endFrame(long frameId) {
        REQUESTS.clear();
        StandAuraMist.endFrame();
        StandAuraMotion.endFrame();
    }

    static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        REQUESTS.clear();
        StandAuraMist.clear();
        StandAuraMotion.clear();
    }

    static int queuedForTest() {
        return REQUESTS.sizeForTest();
    }

    private static StandAuraSettings settings() {
        return ClientModSettings.getSettingsReadOnly().standAura;
    }

    /** {@code strength}: the share of the aura's usual opacity, 0 to 1. */
    record Decision(boolean render, Integer color, StandAuraFx.Style style, float strength) {
        Decision(boolean render, Integer color, StandAuraFx.Style style) {
            this(render, color, style, 1.0F);
        }

        Decision(boolean render, Integer color) {
            this(render, color, StandAuraFx.Style.NORMAL);
        }

        boolean mist() {
            return style == StandAuraFx.Style.MIST;
        }

        /** An add-on gave it a colour of its own: the player's look, colour and speed are of the ordinary aura and stay out. */
        boolean ofScene() {
            return color != null;
        }
    }
}
