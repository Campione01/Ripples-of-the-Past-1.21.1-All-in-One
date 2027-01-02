package rotp.addons.twoh.client.overwrite.fx;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.FxClock;
import rotp.addons.twoh.client.canonfx.bend.MarkShow;
import rotp.addons.twoh.client.canonfx.bend.PetalFx;
import rotp.addons.twoh.client.canonfx.fog.ErosionWisp;
import rotp.addons.twoh.client.canonfx.refvideo.EraseMotes;
import rotp.addons.twoh.client.overwrite.fx.AnnihilationScene.Picture;
import rotp.addons.twoh.fx.ErosionWispFxOptions;
import rotp.addons.twoh.net.AnnihilationPayload;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The bodies that are taken away, by the payload's kind (AnnihilationTimeline): a kill's corpse in its natural colours where
 * vanilla's death fall left it, then gone; an erased or executed body gone in its living pose at once, an executed one's soul
 * flying to the user as it goes. How a body goes is PetalFx's: the copy here is in the world, whole, until PetalFx has taken it
 * out of the picture, and shrinks to its middle by itself where that cannot be. A thing that is erased goes the same way.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class EraseFx {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final AnnihilationScene<FrozenBody> SCENE = new AnnihilationScene<>(EraseFx::copy);

    /** What is left of a body where it stood; only of one that draws something. */
    private record Copy(FrozenBody geometry, Vec3 feet) implements PetalFx.LastPicture {
        @Override
        public AABB bounds() {
            return geometry.bounds().move(feet);
        }

        @Override
        public Vec3 middle() {
            return geometry.middle().add(feet);
        }

        @Override
        public void draw(Vec3 camera, MultiBufferSource buffers) {
            draw(camera, buffers, 1F);
        }

        private void draw(Vec3 camera, MultiBufferSource buffers, float scale) {
            geometry.draw(buffers, feet.subtract(camera), scale, middle().subtract(camera));
        }
    }

    /** One that has begun to go. */
    private record Going(Copy copy, PetalFx.Erased bent, long end) {}

    private static final Map<Picture<FrozenBody>, Going> BODIES = new IdentityHashMap<>();
    private static final List<Going> THINGS = new ArrayList<>();

    private EraseFx() {}

    private static void clear() {
        SCENE.clear();
        BODIES.clear();
        THINGS.clear();
    }

    private static boolean ready(Minecraft mc) {
        if (mc.gameMode == null || mc.level == null || mc.player == null) {
            clear();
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

    /** A thing without a life is erased: the server takes it away in the same tick. It may have left already. */
    static void thing(Entity thing) {
        Minecraft mc = Minecraft.getInstance();
        if (!ready(mc)) return;
        FrozenBody geometry = copy(thing, false, true);
        if (geometry != null && geometry.middle() != null) {
            long now = FxClock.ticks(mc.level);
            Vec3 at = thing.getPosition(FxShapes.drawnTick(thing, 0F));
            THINGS.add(going(new Copy(geometry, at), thing.getId(), thing.getBbWidth(), thing.getBbHeight(), now));
        }
    }

    private static Going going(Copy copy, int id, float width, float height, long start) {
        return new Going(copy, PetalFx.erased(copy, id, MarkShow.bodySize(width, height), start), start + AnnihilationTimeline.VANISH);
    }

    @Nullable
    private static FrozenBody copy(Entity body, boolean keepPose, boolean last) {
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
        long now = FxClock.ticks(mc.level);
        for (Picture<FrozenBody> soul : SCENE.tick(mc.level, now)) {
            ErosionWisp.start(mc.level, soul.feet.x, soul.feet.y, soul.feet.z, new ErosionWispFxOptions(soul.killerId, false));
        }
        for (Picture<FrozenBody> picture : SCENE.pictures) {
            if (picture.start != AnnihilationScene.UNSET && !picture.leftMotes) {
                picture.leftMotes = true;
                EraseMotes.leave(picture.entityId, box(picture), picture.start);
            }
        }
        BODIES.values().removeIf(body -> now >= body.end());
        THINGS.removeIf(thing -> now >= thing.end());
    }

    /** Where the body is: its copy's extent as it lies, not far beyond its own box, or that box where there is no copy. */
    private static AABB box(Picture<FrozenBody> picture) {
        AABB own = AABB.ofSize(picture.feet.add(0.0, picture.height / 2, 0.0), picture.width, picture.height, picture.width);
        AABB drawn = picture.geometry == null ? null : picture.geometry.bounds();
        AABB limit = own.inflate(2.0);
        return drawn != null && drawn.move(picture.feet).intersects(limit) ? drawn.move(picture.feet).intersect(limit) : own;
    }

    /** Vanilla removes a killed body at the end of its fall: its copy is taken there. */
    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ClientLevel && event.getEntity() instanceof LivingEntity body
                && !SCENE.pictures.isEmpty()) {
            SCENE.left(body);
        }
    }

    /** AFTER_ENTITIES, before BendFx.queue: whatever begins to go is handed to PetalFx. {@code now}: with the partial tick. */
    public static void prepare(Camera camera, double now) {
        Minecraft mc = Minecraft.getInstance();
        if (SCENE.pictures.isEmpty() || !ready(mc)) return;
        for (Picture<FrozenBody> picture : SCENE.pictures) {
            if (picture.pending && picture.capturable) {
                LivingEntity body = body(mc, picture);
                if (body != null) SCENE.copyLate(picture, body);
            }
            double age = picture.age(now);
            if (age >= 0.0 && AnnihilationTimeline.drawn(age) && isDrawn(picture, camera) && !BODIES.containsKey(picture)) {
                BODIES.put(picture, going(new Copy(picture.geometry, picture.feet), picture.entityId, picture.width,
                        picture.height, picture.start));
            }
        }
    }

    /** AFTER_ENTITIES, after BendFx.queue: the copies that are still in the world. */
    public static void render(Camera camera, double now, MultiBufferSource buffers) {
        Vec3 eye = camera.getPosition();
        for (Picture<FrozenBody> picture : SCENE.pictures) {
            Going going = BODIES.get(picture);
            if (going != null) {
                draw(going, eye, now, buffers);
            } else if (picture.age(now) < 0.0 && isDrawn(picture, camera)) {
                new Copy(picture.geometry, picture.feet).draw(eye, buffers);
            }
        }
        for (Going thing : THINGS) {
            draw(thing, eye, now, buffers);
        }
    }

    private static void draw(Going going, Vec3 eye, double now, MultiBufferSource buffers) {
        if (going.bent().isInTheWorld()) {
            going.copy().draw(eye, buffers, going.bent().copySize(now));
        }
    }

    /** Not the inside of the local victim's own head across their first-person camera, nor a body that draws nothing. */
    private static boolean isDrawn(Picture<FrozenBody> picture, Camera camera) {
        if (picture.geometry == null || picture.geometry.middle() == null) return false;
        Vec3 relative = picture.feet.subtract(camera.getPosition());
        LocalPlayer viewer = Minecraft.getInstance().player;
        return camera.isDetached() || camera.getEntity() != viewer || !picture.matches(viewer)
                || relative.horizontalDistanceSqr() >= 0.25D || Math.abs(relative.y) >= 2.0D;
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
        if (event.getLevel() instanceof ClientLevel level) {
            SCENE.unload(level);
            BODIES.clear();
            THINGS.clear();
        }
    }

    @SubscribeEvent
    public static void changeDimension(ClientPlayerNetworkEvent.Clone event) {
        if (event.getOldPlayer().level() != event.getNewPlayer().level()) clear();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }
}
