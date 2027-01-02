package rotp.addons.ger.state;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;

import rotp.addons.ger.network.GerRtzPayloads.GhostPose;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * What the shows of Return to Zero hold one body with, by the user of each. The zero is over when a hold begins: its goal is
 * where the body truly is, and it is only led there along the way it came. So whatever ends a hold puts the body at its goal
 * first, unless it has died, and the goal is saved with it.
 */
final class GerRtzHolds {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String GOAL = "ReturnToZeroGoal";
    private static final String LEVEL = "Level";
    private static final String X = "X";
    private static final String Y = "Y";
    private static final String Z = "Z";
    private static final String Y_ROT = "YRot";
    private static final String X_ROT = "XRot";

    /**
     * @param way empty for the Stand of somebody who is led: it is only kept from acting, and follows its user as ever. One
     *            pose for whoever stands at their goal
     */
    private record Hold(ResourceKey<Level> level, int lastsTicks, int ticksLeft, List<GhostPose> way, int walkTicks) {
        /** In the first tick of a hold one tick of the way is gone, and in its last the whole. */
        private int elapsedTicks() {
            return lastsTicks - ticksLeft + 1;
        }

        private boolean isWalking() {
            return way.size() > 1 && elapsedTicks() < walkTicks;
        }

        private Hold aTickLater() {
            return new Hold(level, lastsTicks, ticksLeft - 1, way, walkTicks);
        }

        private Hold standingAt(GhostPose goal) {
            return new Hold(level, lastsTicks, ticksLeft, List.of(goal), 0);
        }
    }

    private record Goal(ResourceKey<Level> level, GhostPose pose) {}

    /** The newest last: that one has the body. */
    private final Map<UUID, Hold> holds = new LinkedHashMap<>();
    /** Read from a save made while it was led: nothing leads it any more. */
    @Nullable private Goal unsettled;
    private boolean walks;
    private boolean noPhysicsBefore;

    boolean isEmpty() {
        return holds.isEmpty();
    }

    boolean isWalking() {
        Hold hold = newest();
        return hold != null && hold.isWalking();
    }

    /**
     * It moves nobody yet: whoever hears of the zero in this tick finds everybody where they truly are.
     *
     * @param body stands at its goal, where the rewind has put it
     * @param way  see {@link Hold}
     */
    void begin(UUID owner, LivingEntity body, int ticks, List<GhostPose> way, int walkTicks) {
        GhostPose goal = GhostPose.of(body);
        holds.remove(owner);
        // This rewind moved the body: an older hold that outlasts this one must not pull it back to where that one had it.
        holds.replaceAll((other, hold) -> hold.standingAt(goal));
        int lasts = Math.max(1, ticks);
        holds.put(owner, new Hold(body.level().dimension(), lasts, lasts, List.copyOf(way), walkTicks));
    }

    /** Puts the body where it is by now. */
    void enforce(LivingEntity body) {
        Hold hold = newest();
        if (hold == null || hold.way().isEmpty() || !isHere(body, hold.level())) {
            return;
        }
        // whoever rides has no way, and their place is their mount's
        if (!body.isPassenger()) {
            put(body, GhostPose.along(hold.way(), hold.walkTicks(), hold.elapsedTicks()));
        }
        walk(body, hold.isWalking());
        still(body);
    }

    /** Ends every hold where the body is: whoever is dead stays where they fell, and a level entered since is another place. */
    void letGo(LivingEntity body) {
        holds.clear();
        unsettled = null;
        walk(body, false);
    }

    /** Whether one of the holds began in another level than the body is in now. */
    boolean isElsewhere(LivingEntity body) {
        return holds.values().stream().anyMatch(hold -> !isHere(body, hold.level()));
    }

    void tick(LivingEntity body) {
        holds.replaceAll((owner, hold) -> hold.aTickLater());
        Set<UUID> over = new HashSet<>();
        holds.forEach((owner, hold) -> {
            if (hold.ticksLeft() <= 0) {
                over.add(owner);
            }
        });
        release(body, over::contains);
    }

    void release(LivingEntity body, Predicate<UUID> whose) {
        if (holds.isEmpty()) {
            return;
        }
        UUID newest = List.copyOf(holds.keySet()).getLast();
        Hold had = holds.get(newest);
        holds.keySet().removeIf(whose);
        if (holds.containsKey(newest)) {
            return;
        }
        walk(body, false);
        if (!had.way().isEmpty() && body.isAlive() && !body.isPassenger() && isHere(body, had.level())) {
            putAtGoal(body, had.way().getLast());
        }
    }

    /** After a load: the body goes where it truly was when it was saved. */
    void settle(LivingEntity body) {
        Goal goal = unsettled;
        unsettled = null;
        if (goal != null && holds.isEmpty() && body.isAlive() && isHere(body, goal.level())) {
            putAtGoal(body, goal.pose());
        }
    }

    boolean isUnsettled() {
        return unsettled != null;
    }

    void forget() {
        holds.clear();
        unsettled = null;
        walks = false;
    }

    void save(CompoundTag tag) {
        Hold hold = newest();
        Goal goal = hold != null && hold.way().size() > 1 ? new Goal(hold.level(), hold.way().getLast()) : unsettled;
        if (goal == null) {
            return;
        }
        CompoundTag saved = new CompoundTag();
        saved.putString(LEVEL, goal.level().location().toString());
        saved.putDouble(X, goal.pose().position().x);
        saved.putDouble(Y, goal.pose().position().y);
        saved.putDouble(Z, goal.pose().position().z);
        saved.putFloat(Y_ROT, goal.pose().yRot());
        saved.putFloat(X_ROT, goal.pose().xRot());
        tag.put(GOAL, saved);
    }

    void load(CompoundTag tag) {
        forget();
        if (!tag.contains(GOAL)) {
            return;
        }
        CompoundTag saved = tag.getCompound(GOAL);
        ResourceLocation level = ResourceLocation.tryParse(saved.getString(LEVEL));
        if (level == null) {
            LOGGER.warn("A body led back by Return to Zero was saved without the level of its goal, and stays where it is: {}", saved);
            return;
        }
        unsettled = new Goal(ResourceKey.create(Registries.DIMENSION, level), new GhostPose(
                new Vec3(saved.getDouble(X), saved.getDouble(Y), saved.getDouble(Z)),
                saved.getFloat(Y_ROT), saved.getFloat(X_ROT)));
    }

    @Nullable
    private Hold newest() {
        Hold newest = null;
        for (Hold hold : holds.values()) {
            newest = hold;
        }
        return newest;
    }

    private static boolean isHere(LivingEntity body, ResourceKey<Level> level) {
        return body.level().dimension().equals(level);
    }

    /** The way leads through what stands there again: walls do not stop it and nothing in them is touched. */
    private void walk(LivingEntity body, boolean walking) {
        if (walks == walking) {
            return;
        }
        walks = walking;
        if (walking) {
            noPhysicsBefore = body.noPhysics;
            body.noPhysics = true;
        }
        else {
            body.noPhysics = noPhysicsBefore;
        }
    }

    // A player's own client goes the same way by itself (GerRtzWalkClient): a position sent each tick would only pull at them.
    private static void put(LivingEntity body, GhostPose pose) {
        if (body instanceof ServerPlayer player) {
            player.setPos(pose.position());
            player.serverLevel().getChunkSource().move(player);
        }
        else {
            body.teleportTo(pose.position().x, pose.position().y, pose.position().z);
        }
        face(body, pose);
    }

    private static void putAtGoal(LivingEntity body, GhostPose goal) {
        // for a player this tells their client, which keeps its own view
        body.teleportTo(goal.position().x, goal.position().y, goal.position().z);
        if (!(body instanceof ServerPlayer)) {
            face(body, goal);
        }
        still(body);
    }

    private static void face(LivingEntity body, GhostPose pose) {
        body.setYRot(pose.yRot());
        body.setXRot(pose.xRot());
        body.setYHeadRot(pose.yRot());
        body.setYBodyRot(pose.yRot());
    }

    private static void still(LivingEntity body) {
        body.setDeltaMovement(Vec3.ZERO);
        body.hasImpulse = true;
        body.fallDistance = 0.0F;
    }
}
