package rotp.addons.twoh.client.realm;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.TwohUtilityAbilities.AscensionAbility;
import rotp.addons.twoh.client.overwrite.looks.LookRenderer;
import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityanim.pose.AnimFramePose.ModelPartFrame;
import rotp.core.client.entityanim.pose.AnimatedEntity;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;
import virtuoel.pehkui.util.ScaleUtils;

/**
 * The marks on the realm's glass that come from the world: contact shades under bodies, ripples of footsteps, arrivals and
 * the Stand's blinks, and the blinks' streaks (REALM-FX.md 4.3.7, 4.4). They are packed for the paint shader's data texture.
 */
@OnlyIn(Dist.CLIENT)
public final class HeavenFloorMarks {
    static final int KIND_FOOT = 1;
    static final int KIND_ARRIVAL = 2;
    static final int KIND_BLINK = 3;
    static final int KIND_MARK = 4;
    static final int MAX_RIPPLES = 24;
    static final int MAX_BODIES = 16;
    static final int MAX_STREAKS = 4;
    private static final float STEP_LENGTH = 1.4F;
    private static final float MARK_RANGE = 32.0F;
    private static final float STREAK_MIN = 6.0F;
    private static final float STREAK_TICKS = 6.0F;
    private static final float ARRIVAL_WINDOW_TICKS = 60.0F;
    /** The bone by which a clip carries the whole Stand. */
    private static final String STAND_ROOT = "body_rot";

    private record Ripple(double x, double z, double startTicks, int kind) {}

    private record Streak(Vec3 from, Vec3 to, long gameTime) {}

    private static final class Walker {
        double x;
        double z;
        float distance;
    }

    private static final List<Ripple> RIPPLES = new ArrayList<>();
    private static final List<Streak> STREAKS = new ArrayList<>();
    private static final Int2ObjectOpenHashMap<Walker> WALKERS = new Int2ObjectOpenHashMap<>();
    private static long firstRealmTick = Long.MIN_VALUE;
    @Nullable private static ClientLevel markedLevel;

    private HeavenFloorMarks() {}

    static void clear() {
        RIPPLES.clear();
        STREAKS.clear();
        WALKERS.clear();
        firstRealmTick = Long.MIN_VALUE;
        markedLevel = null;
    }

    /**
     * Marks belong to one level. Kept here rather than at the frame start: the arrivals join the new level before its first
     * frame, and their rings must survive it.
     */
    private static void sync(ClientLevel level) {
        if (level != markedLevel) {
            clear();
            markedLevel = level;
        }
    }

    /** Client tick in the realm: footsteps. */
    static void tick(ClientLevel level, Vec3 camera) {
        sync(level);
        if (firstRealmTick == Long.MIN_VALUE) firstRealmTick = level.getGameTime();
        AABB box = new AABB(camera, camera).inflate(MARK_RANGE);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> !e.isSpectator())) {
            Walker w = WALKERS.computeIfAbsent(e.getId(), id -> {
                Walker n = new Walker();
                n.x = e.getX();
                n.z = e.getZ();
                return n;
            });
            double dx = e.getX() - w.x;
            double dz = e.getZ() - w.z;
            w.x = e.getX();
            w.z = e.getZ();
            // a block takes no steps; what he goes as one is not made up for when he is himself again
            if (LookRenderer.isSeenAsThing(e)) {
                w.distance = 0;
                continue;
            }
            boolean grounded = e.getY() - HeavenRealm.FLOOR_TOP < 0.1;
            if (!grounded) continue;
            w.distance += (float) Math.sqrt(dx * dx + dz * dz);
            if (w.distance >= STEP_LENGTH && w.distance < STEP_LENGTH * 6) {
                w.distance -= STEP_LENGTH;
                add(new Ripple(e.getX(), e.getZ(), level.getGameTime(), KIND_FOOT));
            } else if (w.distance >= STEP_LENGTH * 6) {
                w.distance = 0;  // a teleport, not a walk
            }
        }
        long now = level.getGameTime();
        RIPPLES.removeIf(r -> now - r.startTicks() > 60);
        STREAKS.removeIf(s -> now - s.gameTime() > STREAK_TICKS + 1);
        if (WALKERS.size() > 256) WALKERS.clear();
    }

    /** An entity appeared in the realm: two arrival rings, but only around the session's start, not on chunk loads later. */
    static void onJoin(ClientLevel level, Entity entity) {
        if (!(entity instanceof LivingEntity)) return;
        sync(level);
        long now = level.getGameTime();
        if (firstRealmTick != Long.MIN_VALUE && now - firstRealmTick > ARRIVAL_WINDOW_TICKS) return;
        add(new Ripple(entity.getX(), entity.getZ(), now, KIND_ARRIVAL));
        add(new Ripple(entity.getX(), entity.getZ(), now + 8, KIND_ARRIVAL));
    }

    static void onBlink(Vec3 from, Vec3 to, int targetId, long gameTime) {
        add(new Ripple(to.x, to.z, gameTime, KIND_BLINK));
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level != null) {
            Entity target = mc.level.getEntity(targetId);
            if (target != null) add(new Ripple(target.getX(), target.getZ(), gameTime, KIND_MARK));
        }
        if (from.distanceTo(to) > STREAK_MIN) {
            // several blinks in one tick keep only the last streak
            STREAKS.removeIf(s -> s.gameTime() == gameTime);
            STREAKS.add(new Streak(from, to, gameTime));
            while (STREAKS.size() > MAX_STREAKS) STREAKS.remove(0);
        }
    }

    private static void add(Ripple r) {
        RIPPLES.add(r);
        while (RIPPLES.size() > 64) RIPPLES.remove(0);
    }

    /** Packs this frame's marks relative to {@code origin}; returns the counts {ripples, bodies, streaks}. */
    static int[] pack(ClientLevel level, Vec3 camera, Vec3 origin, float partial, float[] data) {
        sync(level);
        java.util.Arrays.fill(data, 0.0F);
        double now = level.getGameTime() + partial;
        List<Ripple> live = new ArrayList<>();
        for (Ripple r : RIPPLES) {
            double age = (now - r.startTicks()) / 20.0;
            if (age >= 0 && age <= life(r.kind())) live.add(r);
        }
        live.sort(Comparator.comparingDouble(r -> sq(r.x() - camera.x, r.z() - camera.z)));
        int nr = Math.min(MAX_RIPPLES, live.size());
        for (int i = 0; i < nr; i++) {
            Ripple r = live.get(i);
            put(data, i, (float) (r.x() - origin.x), (float) (r.z() - origin.z), (float) ((now - r.startTicks()) / 20.0), r.kind());
        }
        AABB box = new AABB(camera, camera).inflate(24.0);
        List<LivingEntity> bodies = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> !e.isSpectator() && !e.isInvisible() && e.getY() - HeavenRealm.FLOOR_TOP < 2.5
                        // real blocks have no shade
                        && !LookRenderer.isSeenAsThing(e));
        bodies.sort(Comparator.comparingDouble(e -> e.distanceToSqr(camera)));
        int nb = Math.min(MAX_BODIES, bodies.size());
        for (int i = 0; i < nb; i++) {
            LivingEntity e = bodies.get(i);
            float drawn = ClientUtil.partialTick(e);
            Vec3 p = e.getPosition(drawn).add(carriedInTheRite(e, drawn));
            put(data, 24 + i, (float) (p.x - origin.x), (float) (p.z - origin.z), Math.max(0.3F, e.getBbWidth() * 0.75F),
                    (float) Math.max(0.0, p.y - HeavenRealm.FLOOR_TOP));
        }
        int ns = 0;
        for (Streak s : STREAKS) {
            float age = (float) (now - s.gameTime());
            if (age < 0 || age > STREAK_TICKS || ns >= MAX_STREAKS) continue;
            put(data, 40 + ns, (float) (s.from().x - origin.x), (float) (s.from().z - origin.z),
                    (float) (s.to().x - origin.x), (float) (s.to().z - origin.z));
            put(data, 44 + ns, 0.85F * (1.0F - age / STREAK_TICKS), 0, 0, 0);
            ns++;
        }
        return new int[] {nr, nb, ns};
    }

    /**
     * In the rite of the Corpse the Stand's clip moves its model to the side and back while its body stays: how far, level,
     * in blocks, by the pose the model was last drawn in. Zero for everybody else and at every other time.
     */
    private static Vec3 carriedInTheRite(LivingEntity body, float partial) {
        EntityActionInstance action = body instanceof StandEntity stand ? stand.getCurStandAction() : null;
        if (action == null || !(action.ability instanceof AscensionAbility)) return Vec3.ZERO;
        AnimFramePose pose = ((AnimatedEntity) body).jojo_ripples$getModelPose(AnimatedEntity.PoseType.FINAL);
        ModelPartFrame root = pose == null ? null : pose.getIfPresent(STAND_ROOT);
        if (root == null) return Vec3.ZERO;
        StandSkin skin = StandSkinsLoader.getInstance().getSkin((StandEntity) body);
        double blocks = (skin == null ? 1.0F : skin.getModelScale()[0]) * body.getScale()
                * ScaleUtils.getModelWidthScale(body, partial) / 16.0;
        // the model's x is to its left, its z behind it
        return new Vec3(root.positionOffset.x * blocks, 0.0, -root.positionOffset.z * blocks)
                .yRot(-Mth.rotLerp(partial, body.yBodyRotO, body.yBodyRot) * Mth.DEG_TO_RAD);
    }

    private static double life(int kind) {
        return switch (kind) {
            case KIND_ARRIVAL -> 2.2;
            case KIND_BLINK -> 0.5;
            case KIND_MARK -> 0.3;
            default -> 0.9;
        };
    }

    private static double sq(double x, double z) {
        return x * x + z * z;
    }

    private static void put(float[] data, int texel, float a, float b, float c, float d) {
        int i = texel * 4;
        data[i] = a;
        data[i + 1] = b;
        data[i + 2] = c;
        data[i + 3] = d;
    }
}
