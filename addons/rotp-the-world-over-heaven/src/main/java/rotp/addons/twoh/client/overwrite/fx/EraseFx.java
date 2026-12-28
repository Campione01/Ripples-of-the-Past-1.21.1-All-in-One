package rotp.addons.twoh.client.overwrite.fx;

import javax.annotation.Nullable;

import org.joml.Vector3f;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.FxClock;
import rotp.addons.twoh.client.canonfx.fog.ErosionWisp;
import rotp.addons.twoh.client.canonfx.refvideo.EraseTwirl;
import rotp.addons.twoh.client.canonfx.refvideo.RefTwirls;
import rotp.addons.twoh.client.overwrite.fx.AnnihilationScene.Picture;
import rotp.addons.twoh.fx.ErosionWispFxOptions;
import rotp.addons.twoh.net.AnnihilationPayload;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The reality twirl that takes a body away, in both FX modes, by the payload's kind (AnnihilationTimeline): a kill's
 * corpse in its natural colours where vanilla's death fall left it, then the twirl; an erased or executed body twirled
 * away in its living pose at once, an executed one's soul flying to the user as it goes. The screen pass twists the
 * frame round the body (RefTwirls). The copy here shrinks into the twirl's centre and twists itself while it shrinks,
 * and whenever the pass missed the frame (EraseTwirl.copyTwist).
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class EraseFx {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final AnnihilationScene<FrozenBody> SCENE = new AnnihilationScene<>(new AnnihilationScene.Copier<>() {
        @Override
        public FrozenBody copy(LivingEntity body, boolean keepPose, boolean last) {
            return EraseFx.copy(body, keepPose, last);
        }

        @Override
        public AABB bounds(FrozenBody copy) {
            return copy.bounds();
        }
    });

    private EraseFx() {}

    private static boolean ready(Minecraft mc) {
        if (mc.gameMode == null || mc.level == null || mc.player == null) {
            SCENE.clear();
            return false;
        }
        SCENE.enter(mc.level);
        return true;
    }

    /** Runs on the client thread before later death, equipment, removal or respawn packets can change the model. */
    public static void accept(AnnihilationPayload fx) {
        Minecraft mc = Minecraft.getInstance();
        if (!ready(mc)) return;
        Entity entity = mc.level.getEntity(fx.entityId());
        if (entity == null) {
            entity = mc.player.getId() == fx.entityId() ? mc.player : OwFx.departed(fx.entityId());
        }
        if (entity instanceof StandEntity) return;
        SCENE.start(mc.level, entity, fx, FxClock.ticks(mc.level));
    }

    @Nullable
    private static FrozenBody copy(LivingEntity body, boolean keepPose, boolean last) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getEntityRenderDispatcher().camera == null) return null;
        try {
            return FrozenBody.capture(mc.getEntityRenderDispatcher(), body,
                    mc.getTimer().getGameTimeDeltaPartialTick(false), keepPose);
        } catch (RuntimeException failure) {
            // A third-party renderer may depend on a prepared world pass. Give it one in-frame attempt.
            if (last) LOGGER.warn("Could not capture the annihilation model for {}", body.getType(), failure);
            return null;
        }
    }

    /** Only the exact client object handed off by the payload, including in the shadow pass. */
    public static boolean hides(Entity entity) {
        return SCENE.hides(entity);
    }

    public static boolean suppresses(LivingEntity body, byte event) {
        return SCENE.suppresses(body, event);
    }

    /** Restricted to the single synchronous renderer call, including the victim's own client. */
    public static boolean capturing(Entity entity) {
        return FrozenBody.capturing.refersTo(entity);
    }

    public static boolean capturingSpectator(Entity entity) {
        return FrozenBody.spectator && capturing(entity);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (!ready(mc)) return;
        for (Picture<FrozenBody> soul : SCENE.tick(mc.level, FxClock.ticks(mc.level))) {
            ErosionWisp.start(mc.level, soul.feet.x, soul.feet.y, soul.feet.z, new ErosionWispFxOptions(soul.killerId, false));
        }
    }

    /** Vanilla removes a killed body at the end of its fall: its copy is taken there. */
    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ClientLevel && event.getEntity() instanceof LivingEntity body
                && !SCENE.pictures.isEmpty()) {
            SCENE.left(body);
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || SCENE.pictures.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (!ready(mc) || ClientRenderCompatibility.isIrisShadowPass()) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = FxClock.now(mc.level, partial);
        Camera camera = event.getCamera();
        Vec3 eye = camera.getPosition();
        Vector3f right = new Vector3f(camera.getLeftVector()).negate();
        Vector3f up = new Vector3f(camera.getUpVector());
        for (Picture<FrozenBody> picture : SCENE.pictures) {
            if (picture.pending && picture.capturable) {
                LivingEntity body = body(mc, picture);
                if (body != null) SCENE.copyLate(picture, body);
            }
            double age = picture.age(now);
            if (picture.geometry == null || !AnnihilationTimeline.drawn(age)) continue;
            Vec3 relative = picture.feet.subtract(eye);
            // Do not put the inside of the local victim's head across the first-person camera.
            if (!camera.isDetached() && camera.getEntity() == mc.player && picture.matches(mc.player)
                    && relative.horizontalDistanceSqr() < 0.25D && Math.abs(relative.y) < 2.0D) continue;
            FrozenMesh.Twist twist = null;
            RefTwirls.Region region = picture.twirl == null ? null : RefTwirls.region(picture.twirl, now);
            if (region != null) {
                double[] axes = EraseTwirl.copyTwist(region.rx(), region.ry(), age, RefTwirls.meshTwist(picture.twirl));
                if (axes != null) twist = new FrozenMesh.Twist(axes[0], axes[1], region.strength(), right, up);
            }
            picture.geometry.draw(mc.renderBuffers().bufferSource(), relative, AnnihilationTimeline.scale(age),
                    picture.centre(now).subtract(eye), twist);
        }
    }

    /** The original for a late copy: still in the level, or just removed (a killed body's leave). */
    @Nullable
    private static LivingEntity body(Minecraft mc, Picture<FrozenBody> picture) {
        if (mc.level.getEntity(picture.entityId) instanceof LivingEntity body && picture.matches(body)) return body;
        LivingEntity departed = OwFx.departed(picture.entityId);
        return picture.matches(departed) ? departed : null;
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel level) SCENE.unload(level);
    }

    @SubscribeEvent
    public static void changeDimension(ClientPlayerNetworkEvent.Clone event) {
        if (event.getOldPlayer().level() != event.getNewPlayer().level()) SCENE.clear();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        SCENE.clear();
    }
}
