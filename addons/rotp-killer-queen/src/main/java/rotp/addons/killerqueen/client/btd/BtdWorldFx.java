package rotp.addons.killerqueen.client.btd;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import rotp.core.api.client.render.EntityPostRenderContext;
import rotp.core.api.client.render.StandAuraFx;
import rotp.core.client.util.functions.ClientUtil;
import com.mojang.blaze3d.vertex.PoseStack;

import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.client.KillerQueenStandEntityRenderer;
import rotp.addons.killerqueen.entity.KillerQueenGuardEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * Bites the Dust's looks in the world on this client (DESIGN-btd.md 4.1, 4.3, 4.4, 3.10, 3.18): the tiny Killer Queen
 * leaping from the host to the one who set it off, and flying home to its user; method 2's press, its aura and sparks;
 * the fireballs; the ring where the guard comes out of the host or goes back in. Particles and models in the entity
 * pass only, so they look the same under any shader pack (4.7).
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = KillerQueenAddon.MOD_ID, value = Dist.CLIENT)
public final class BtdWorldFx {
    /** The press's rim on the user and his Stand (P2). */
    public static final int PRESS_AURA = 0xC040FF;
    private static final float TINY_SCALE = 0.12F;
    // G7: the lodge's 30 ticks in reverse, out of the host's body, before the leap
    private static final int TRIGGER_EMERGE_TICKS = rotp.addons.killerqueen.btd.BitesTheDustService.EMERGE_TICKS;
    private static final int MAX_BLAST_PARTICLE_PLACES = 48;
    private static final int MAX_BLAST_SOUNDS = 4;
    private static final DustParticleOptions VIOLET = new DustParticleOptions(new Vector3f(0.62F, 0.22F, 0.92F), 0.9F);
    private static final DustParticleOptions VIOLET_FLAME =
            new DustParticleOptions(new Vector3f(0.78F, 0.3F, 1.0F), 0.6F);
    private static final DustParticleOptions DARK_SMOKE =
            new DustParticleOptions(new Vector3f(0.22F, 0.05F, 0.3F), 2.5F);

    enum TinyKind {
        /** 4.3: out of the host's eye, then on an arc to the eye of the one who set it off. */
        TRIGGER,
        /** 3.10: from the host or a target back to the user. */
        RETURN
    }

    static final class TinyFlight {
        final TinyKind kind;
        final int fromId;
        final int toId;
        final long start;
        final int ticks;
        final String skinId;
        long drawnFrame = Long.MIN_VALUE;
        boolean brokeOut;

        TinyFlight(TinyKind kind, int fromId, int toId, long start, int ticks, String skinId) {
            this.kind = kind;
            this.fromId = fromId;
            this.toId = toId;
            this.start = start;
            this.ticks = ticks;
            this.skinId = skinId != null ? skinId : "";
        }
    }

    record Press(int standId, int userId, long start, int ticks, boolean previewBlast) {}

    private static final List<TinyFlight> TINY = new ArrayList<>();
    private static final List<Press> PRESSES = new ArrayList<>();
    private static final List<PreviewGuard> PREVIEW_GUARDS = new ArrayList<>();
    private static int nextPreviewId = -7730000;

    private BtdWorldFx() {}

    @SubscribeEvent
    static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) PREVIEW_GUARDS.removeIf(preview -> preview.guard().level() == event.getLevel());
    }

    // ---- the payloads, through the sink ----

    static void tinyFlight(TinyKind kind, int fromId, int toId, int ticks) {
        tinyFlight(kind, fromId, toId, ticks, "");
    }

    static void tinyFlight(TinyKind kind, int fromId, int toId, int ticks, String skinId) {
        if (ticks <= 0) {
            TINY.removeIf(flight -> flight.fromId == fromId && flight.kind == kind);
            return;
        }
        TINY.add(new TinyFlight(kind, fromId, toId, BtdLook.ticks(), ticks, skinId));
    }

    static void press(int standId, int userId, int ticks, boolean previewBlast) {
        PRESSES.removeIf(press -> press.userId() == userId);
        if (ticks > 0) {
            PRESSES.add(new Press(standId, userId, BtdLook.ticks(), ticks, previewBlast));
        }
    }

    /** The fireballs of 4.4 at each place; the boom at the nearest few, so a crowd does not deafen. */
    static void blast(List<Vec3> places, float scale, boolean fated) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || places.isEmpty()) {
            return;
        }
        Vec3 eye = minecraft.gameRenderer.getMainCamera().getPosition();
        List<Vec3> nearest = new ArrayList<>(places);
        nearest.sort(Comparator.comparingDouble(place -> place.distanceToSqr(eye)));
        float size = Mth.clamp(scale, 0.25F, 3.0F);
        for (int index = 0; index < nearest.size() && index < MAX_BLAST_PARTICLE_PLACES; index++) {
            fireball(level, nearest.get(index), size);
        }
        for (int index = 0; index < nearest.size() && index < MAX_BLAST_SOUNDS; index++) {
            Vec3 place = nearest.get(index);
            level.playLocalSound(place.x, place.y, place.z, KillerQueenAddon.KILLER_QUEEN_BOOM.get(),
                    SoundSource.PLAYERS, 3.0F, fated ? 0.9F : 1.0F, false);
        }
    }

    /** The guard steps out of the host or back in (3.18): a violet ring at the host's chest. */
    static void ring(int entityId) {
        ClientLevel level = Minecraft.getInstance().level;
        Entity at = level != null ? level.getEntity(entityId) : null;
        if (at != null) {
            ring(level, at);
        }
    }

    static void ring(ClientLevel level, Entity at) {
        double x = at.getX();
        double y = at.getY() + at.getBbHeight() * 0.6D;
        double z = at.getZ();
        double radius = Math.max(at.getBbWidth(), 0.5D) * 0.8D;
        for (int i = 0; i < 18; i++) {
            double angle = Math.PI * 2.0D * i / 18.0D;
            level.addParticle(VIOLET, x + Math.cos(angle) * radius, y, z + Math.sin(angle) * radius,
                    Math.cos(angle) * 0.02D, 0.0D, Math.sin(angle) * 0.02D);
        }
        puff(level, new Vec3(x, y, z), 6, VIOLET, 0.03D);
    }

    // ---- per client tick ----

    static void tick(ClientLevel level) {
        long now = BtdLook.ticks();
        TINY.removeIf(flight -> now - flight.start > flight.ticks);
        for (TinyFlight flight : TINY) {
            Vec3 at = tinyPosition(level, flight, BtdLook.now(0.0F) - flight.start, end -> 0.0F);
            if (at != null && level.random.nextInt(2) == 0) {
                level.addParticle(VIOLET_FLAME, at.x, at.y + 0.1D, at.z, 0.0D, 0.01D, 0.0D);
            }
            // where it breaks out of the host's body, as the lodge's dive left a ring going in
            if (flight.kind == TinyKind.TRIGGER && !flight.brokeOut && now - flight.start >= TRIGGER_EMERGE_TICKS * 2 / 3) {
                flight.brokeOut = true;
                Entity from = level.getEntity(flight.fromId);
                if (from != null) {
                    ring(level, from);
                    puff(level, from.getPosition(1.0F).add(0.0D, from.getBbHeight() * 0.6D, 0.0D), 8, DARK_SMOKE, 0.03D);
                }
            }
        }
        SCHEDULE.run(now);
        PRESSES.removeIf(press -> now - press.start() > press.ticks() + 2L);
        for (Press press : PRESSES) {
            pressTick(level, press, (int) (now - press.start()));
        }
        tickPreviewGuards(level, now);
    }

    /** Per frame, before the entities are drawn: the press's aura is a request the core takes once a frame. */
    static void beforeFrame(ClientLevel level) {
        for (Press press : PRESSES) {
            Entity user = level.getEntity(press.userId());
            Entity stand = level.getEntity(press.standId());
            if (user != null) {
                StandAuraFx.renderAura(user, PRESS_AURA);
            }
            if (stand != null) {
                StandAuraFx.renderAura(stand, PRESS_AURA);
            }
        }
    }

    static void reset() {
        TINY.clear();
        PRESSES.clear();
        PREVIEW_GUARDS.clear();
        SCHEDULE.clear();
    }

    // the preview's later steps, which the server would send at their ticks
    private static final BtdSchedule SCHEDULE = new BtdSchedule();

    static void after(int ticks, Runnable step) {
        SCHEDULE.after(BtdLook.ticks(), ticks, step);
    }

    private static void pressTick(ClientLevel level, Press press, int age) {
        Entity stand = level.getEntity(press.standId());
        if (stand == null) {
            return;
        }
        Vec3 fist = rightFist(stand);
        // 4.1's beats over 24 ticks: raised by 14, held, pressed at 20-22, sparks to 24
        if (age < 20 && level.random.nextInt(2) == 0) {
            level.addParticle(VIOLET, fist.x, fist.y, fist.z, 0.0D, 0.015D, 0.0D);
        }
        if (age == 20) {
            level.playLocalSound(fist.x, fist.y, fist.z, SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.PLAYERS,
                    1.0F, 1.6F, false);
        }
        if (age >= 22) {
            puff(level, fist, 6, VIOLET, 0.08D);
        }
        if (age == 22) {
            float yaw = stand.getYRot() * Mth.DEG_TO_RAD;
            for (int i = 0; i < 4; i++) {
                double angle = yaw + Math.PI / 4.0D + Math.PI / 2.0D * i;
                level.addParticle(ParticleTypes.END_ROD, fist.x, fist.y, fist.z,
                        Math.cos(angle) * 0.25D, 0.05D, Math.sin(angle) * 0.25D);
            }
        }
        if (press.previewBlast() && age == press.ticks()) {
            blast(List.of(fist), 1.0F, false);
        }
    }

    // The right fist of Killer Queen raised in front of its chest (btd_switch), from its position and body turn.
    private static Vec3 rightFist(Entity stand) {
        float yaw = (stand instanceof net.minecraft.world.entity.LivingEntity living ? living.yBodyRot
                : stand.getYRot()) * Mth.DEG_TO_RAD;
        double forwardX = -Mth.sin(yaw);
        double forwardZ = Mth.cos(yaw);
        double rightX = -Mth.cos(yaw);
        double rightZ = -Mth.sin(yaw);
        return stand.position().add(forwardX * 0.45D + rightX * 0.3D, stand.getBbHeight() * 0.72D,
                forwardZ * 0.45D + rightZ * 0.3D);
    }

    private static void fireball(ClientLevel level, Vec3 place, float size) {
        RandomSource random = level.random;
        double spread = 0.6D * size;
        // the huge explosion particle's size is 2 * (1 - xSpeed / 2) blocks
        double sizeArgument = Mth.clamp(2.0D - 2.0D * size, -4.0D, 1.5D);
        for (int i = 0; i < 3; i++) {
            level.addParticle(ParticleTypes.EXPLOSION, place.x + (random.nextDouble() - 0.5D) * spread,
                    place.y + (random.nextDouble() - 0.5D) * spread, place.z + (random.nextDouble() - 0.5D) * spread,
                    sizeArgument, 0.0D, 0.0D);
        }
        for (int i = 0; i < Math.round(12 * size); i++) {
            Vec3 out = randomDirection(random).scale(0.12D * size);
            level.addParticle(ParticleTypes.FLAME, place.x, place.y, place.z, out.x, out.y, out.z);
        }
        // violet-black smoke tendrils, thrown out and rising
        for (int i = 0; i < Math.round(16 * size); i++) {
            Vec3 out = randomDirection(random).scale(0.18D * size);
            level.addParticle(DARK_SMOKE, place.x, place.y, place.z, out.x, Math.abs(out.y) + 0.04D, out.z);
        }
        for (int i = 0; i < Math.round(6 * size); i++) {
            Vec3 out = randomDirection(random).scale(0.06D * size);
            level.addParticle(ParticleTypes.LARGE_SMOKE, place.x, place.y, place.z, out.x, out.y + 0.03D, out.z);
        }
    }

    private static void puff(ClientLevel level, Vec3 at, int count, DustParticleOptions dust, double speed) {
        for (int i = 0; i < count; i++) {
            Vec3 out = randomDirection(level.random).scale(speed);
            level.addParticle(dust, at.x, at.y, at.z, out.x, out.y, out.z);
        }
    }

    private static Vec3 randomDirection(RandomSource random) {
        double y = random.nextDouble() * 2.0D - 1.0D;
        double angle = random.nextDouble() * Math.PI * 2.0D;
        double r = Math.sqrt(1.0D - y * y);
        return new Vec3(Math.cos(angle) * r, y, Math.sin(angle) * r);
    }

    // ---- the tiny Killer Queen ----

    /**
     * Where the tiny Killer Queen is, or null if its ends are out of view or the flight is over.
     *
     * @param tickOf the partial tick by which each of its two ends stands where it is; stopped time may hold only one of them
     */
    @Nullable
    private static Vec3 tinyPosition(ClientLevel level, TinyFlight flight, float age, Function<Entity, Float> tickOf) {
        Entity from = level.getEntity(flight.fromId);
        Entity to = level.getEntity(flight.toId);
        if (from == null || to == null || age < 0.0F || age > flight.ticks) {
            return null;
        }
        float fromTick = tickOf.apply(from);
        float toTick = tickOf.apply(to);
        if (flight.kind == TinyKind.TRIGGER) {
            // G7: from inside the host's chest it works its way out toward the one who set it off (the body hides it
            // until it breaks through), slowly and then faster, then leaps into his eye
            Vec3 chest = from.getPosition(fromTick).add(0.0D, from.getBbHeight() * 0.6D, 0.0D);
            Vec3 toward = to.getEyePosition(toTick).subtract(chest).multiply(1.0D, 0.0D, 1.0D);
            if (toward.lengthSqr() < 1.0E-6D) {
                toward = from.getViewVector(fromTick).multiply(1.0D, 0.0D, 1.0D);
            }
            Vec3 out = chest.add(toward.lengthSqr() < 1.0E-6D ? Vec3.ZERO
                    : toward.normalize().scale(from.getBbWidth() * 0.5D + 0.25D));
            if (age < TRIGGER_EMERGE_TICKS) {
                float t = age / TRIGGER_EMERGE_TICKS;
                return chest.lerp(out, t * t);
            }
            float u = (age - TRIGGER_EMERGE_TICKS) / Math.max(flight.ticks - TRIGGER_EMERGE_TICKS, 1);
            return arc(out, to.getEyePosition(toTick), u, 0.8D);
        }
        Vec3 start = from.getPosition(fromTick).add(0.0D, from.getBbHeight() * 0.6D, 0.0D);
        Vec3 end = to.getPosition(toTick).add(0.0D, to.getBbHeight() * 0.6D, 0.0D);
        return arc(start, end, age / flight.ticks, 0.5D);
    }

    private static Vec3 arc(Vec3 from, Vec3 to, float u, double height) {
        float t = Mth.clamp(u, 0.0F, 1.0F);
        return from.lerp(to, t).add(0.0D, height * Math.sin(Math.PI * t), 0.0D);
    }

    private static float tinyGrowth(TinyFlight flight, float age) {
        if (flight.kind == TinyKind.TRIGGER) {
            // the lodge's last third in reverse: it grows from its smallest while still inside
            return Mth.clamp(age / (TRIGGER_EMERGE_TICKS * 2.0F / 3.0F), 0.15F, 1.0F);
        }
        return 1.0F - BtdScreen.ramp(age, flight.ticks - 3.0F, flight.ticks);
    }

    /**
     * After an entity is drawn (the core's post-render extension): a tiny Killer Queen whose flight starts or ends at
     * that entity is drawn once this frame, so it shows while either end is in view.
     */
    public static void afterEntityRender(EntityPostRenderContext context) {
        if (TINY.isEmpty()) {
            return;
        }
        Entity entity = context.entity();
        for (TinyFlight flight : TINY) {
            if (flight.drawnFrame == context.frameId()
                    || (entity.getId() != flight.fromId && entity.getId() != flight.toId)) {
                continue;
            }
            KillerQueenStandEntityRenderer renderer = KillerQueenStandEntityRenderer.latest();
            if (renderer == null || !(entity.level() instanceof ClientLevel level)) {
                return;
            }
            float partialTick = context.partialTick();
            float age = BtdLook.now(partialTick) - flight.start;
            Vec3 at = tinyPosition(level, flight, age, ClientUtil::partialTick);
            if (at == null) {
                continue;
            }
            Vec3 ahead = tinyPosition(level, flight, BtdLook.now(Math.min(partialTick + 0.5F, 1.0F)) - flight.start,
                    end -> Math.min(ClientUtil.partialTick(end) + 0.5F, 1.0F));
            Vec3 motion = ahead != null ? ahead.subtract(at) : Vec3.ZERO;
            float yaw = motion.horizontalDistanceSqr() > 1.0E-6D
                    ? (float) (Mth.atan2(motion.z, motion.x) * Mth.RAD_TO_DEG) - 90.0F
                    : entity.getYRot();
            Vec3 origin = entity.getPosition(partialTick);
            PoseStack pose = context.poseStack();
            pose.pushPose();
            // the tiny figure's feet sit a little below the point it flies along
            pose.translate(at.x - origin.x, at.y - origin.y - 0.12D, at.z - origin.z);
            renderer.renderOutOfLevel(KillerQueenStandEntityRenderer.skin(flight.skinId), "idle", age, 0.0F, 0.0F, yaw,
                    TINY_SCALE * tinyGrowth(flight, age), pose, context.buffer(), LightTexture.FULL_BRIGHT);
            pose.popPose();
            flight.drawnFrame = context.frameId();
        }
    }

    // ---- the preview guard (client only, for filming; DESIGN 3.18) ----

    record PreviewGuard(KillerQueenGuardEntity guard, long start) {}

    private static final byte[] PREVIEW_POSES = {
            KillerQueenGuardEntity.POSE_EMERGING, KillerQueenGuardEntity.POSE_IDLE, KillerQueenGuardEntity.POSE_BLOCK,
            KillerQueenGuardEntity.POSE_PUNCH, KillerQueenGuardEntity.POSE_PUNCH2, KillerQueenGuardEntity.POSE_BARRAGE,
            KillerQueenGuardEntity.POSE_HEAVY_PUNCH, KillerQueenGuardEntity.POSE_IDLE,
            KillerQueenGuardEntity.POSE_RETURNING};
    private static final int[] PREVIEW_TICKS = {6, 30, 30, 14, 14, 40, 30, 20, 6};

    /** A guard that exists on this client only, beside {@code host}, playing every pose once. */
    static boolean previewGuard(ClientLevel level, Entity host) {
        KillerQueenGuardEntity guard = KillerQueenAddon.GUARD_ENTITY.get().create(level);
        if (guard == null) {
            return false;
        }
        guard.setId(nextPreviewId--);
        Vec3 side = host.getLookAngle().multiply(1.0D, 0.0D, 1.0D).normalize().yRot((float) Math.PI / 2.0F);
        guard.moveTo(host.getX() + side.x, host.getY(), host.getZ() + side.z, host.getYRot(), 0.0F);
        guard.setYBodyRot(host.getYRot());
        guard.setYHeadRot(host.getYRot());
        if (host instanceof net.minecraft.world.entity.LivingEntity living) {
            guard.bind(living, null);
        }
        guard.setGuardPose(PREVIEW_POSES[0]);
        level.addEntity(guard);
        PREVIEW_GUARDS.add(new PreviewGuard(guard, BtdLook.ticks()));
        ring(level, host);
        return true;
    }

    private static void tickPreviewGuards(ClientLevel level, long now) {
        PREVIEW_GUARDS.removeIf(preview -> {
            long age = now - preview.start();
            for (int index = 0; index < PREVIEW_POSES.length; index++) {
                if (age < PREVIEW_TICKS[index]) {
                    preview.guard().setGuardPose(PREVIEW_POSES[index]);
                    return false;
                }
                age -= PREVIEW_TICKS[index];
            }
            level.removeEntity(preview.guard().getId(), Entity.RemovalReason.DISCARDED);
            return true;
        });
    }
}
