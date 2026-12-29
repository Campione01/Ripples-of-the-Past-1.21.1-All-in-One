package rotp.addons.d4c;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import rotp.addons.d4c.D4CCorpseRegistry.Entry;
import rotp.addons.d4c.D4CCorpseRegistry.HolderKind;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Parts pull toward each other (R773 corpse design, section 4): a holder of a part (carried, worn or absorbed) feels a
 * faint heartbeat, and reads on the action bar the direction and distance band of the nearest other known part when one
 * of the two has changed.
 * A non-Spin Right Eye holder also feels a directional pulse and gets a distance and height within 48 blocks,
 * extended like the distance bands by the heart and ears.
 */
final class D4CCorpseGuidance {
    private static final Map<UUID, Shown> SHOWN = new ConcurrentHashMap<>();
    private static final double RIGHT_EYE_RANGE = 48.0D;
    private static final int RIGHT_EYE_INTERVAL = 40;
    private static final int RIGHT_EYE_MAX_GAP = 100;

    record Pull(String direction, int band, double distance, BlockPos target, boolean detailed) {
        int distanceInBlocks() {
            return (int) Math.round(distance);
        }
    }

    private record Shown(String direction, int distance, int height, boolean detailed, long at) {}

    private D4CCorpseGuidance() {}

    static void tickPlayer(ServerPlayer player) {
        boolean rightEye = D4CCorpseEyes.hasRightEyeGuidance(player);
        int interval = Math.max(D4CCorpseEvents.SCAN_INTERVAL_TICKS, D4CConfig.guidanceIntervalTicks());
        if (rightEye) interval = Math.min(interval, RIGHT_EYE_INTERVAL);
        if (player.tickCount % interval != 0) {
            return;
        }
        update(player, rightEye);
    }

    /** Works the pull out and lets the player feel it if due; returns what was felt, or null. */
    @Nullable
    static Pull update(ServerPlayer player) {
        return update(player, D4CCorpseEyes.hasRightEyeGuidance(player));
    }

    @Nullable
    private static Pull update(ServerPlayer player, boolean rightEye) {
        if (!D4CCorpseRegistry.enforced(player.server) || !D4CCorpseFinderService.hasAnyPart(player)) {
            return null;
        }
        Pull pull = nearestPull(player, rightEye);
        if (pull == null) {
            return null;
        }
        long now = player.serverLevel().getGameTime();
        Shown last = SHOWN.get(player.getUUID());
        boolean detailed = pull.detailed();
        int distance = detailed ? pull.distanceInBlocks() : pull.band();
        int height = detailed ? pull.target().getY() - player.getBlockY() : 0;
        boolean changed = last == null || last.detailed() != detailed || !last.direction().equals(pull.direction())
                || last.distance() != distance || last.height() != height;
        long since = last == null ? Long.MAX_VALUE : now - last.at();
        int minGap = detailed ? Math.min(RIGHT_EYE_INTERVAL, D4CConfig.guidanceMinGapTicks())
                : D4CConfig.guidanceMinGapTicks();
        int maxGap = detailed ? Math.min(RIGHT_EYE_MAX_GAP, D4CConfig.guidanceMaxGapTicks())
                : D4CConfig.guidanceMaxGapTicks();
        if (!(changed && since >= minGap) && since < maxGap) {
            return null;
        }
        SHOWN.put(player.getUUID(), new Shown(pull.direction(), distance, height, detailed, now));
        if (changed || detailed) player.displayClientMessage(message(player, pull), true);
        player.playNotifySound(SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, detailed ? 0.6F : 0.3F, 1.0F);
        if (detailed) showDirection(player, pull.target());
        return pull;
    }

    static Component message(ServerPlayer player, Pull pull) {
        Component direction = Component.translatable("direction.rotp_d4c." + pull.direction());
        if (pull.detailed()) {
            int height = pull.target().getY() - player.getBlockY();
            String offset = height > 0 ? "+" + height : Integer.toString(height);
            return Component.translatable("message.rotp_d4c.corpse.guidance.right_eye",
                    direction, pull.distanceInBlocks(), offset);
        }
        return Component.translatable("message.rotp_d4c.corpse.guidance", direction,
                Component.translatable("message.rotp_d4c.corpse.band." + pull.band()));
    }

    private static void showDirection(ServerPlayer player, BlockPos target) {
        Vec3 origin = player.getEyePosition();
        Vec3 towards = Vec3.atCenterOf(target).subtract(origin).normalize();
        for (int point = 1; point <= 4; point++) {
            Vec3 cue = origin.add(towards.scale(point * 0.6D));
            player.serverLevel().sendParticles(player, D4CAddon.GOLD_LIGHT.get(), false,
                    cue.x, cue.y, cue.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
    }

    /** The nearest other known part in the player's dimension, his own parts aside. */
    @Nullable
    static Pull nearestPull(ServerPlayer player) {
        return nearestPull(player, D4CCorpseEyes.hasRightEyeGuidance(player));
    }

    @Nullable
    private static Pull nearestPull(ServerPlayer player, boolean rightEye) {
        D4CCorpseRegistry registry = D4CCorpseRegistry.get(player.server);
        BlockPos from = player.blockPosition();
        double best = Double.MAX_VALUE;
        BlockPos nearest = null;
        for (Entry where : registry.knownInstances()) {
            BlockPos at = where.pos();
            if (where.holderKind() == HolderKind.PLAYER && where.holder() != null) {
                if (where.holder().equals(player.getUUID())) {
                    continue;
                }
                ServerPlayer holder = player.server.getPlayerList().getPlayer(where.holder());
                if (holder != null) {
                    if (!holder.level().dimension().equals(player.level().dimension())) {
                        continue;
                    }
                    at = holder.blockPosition();
                }
                else if (!player.level().dimension().equals(where.dimension())) {
                    continue;
                }
            }
            else if (!player.level().dimension().equals(where.dimension())) {
                continue;
            }
            else if (where.holderKind() == HolderKind.NPC && !where.pendingConfirmation() && where.holder() != null
                    && player.serverLevel().getEntity(where.holder()) instanceof LivingEntity npc) {
                // Follow a loaded holder between registry updates. Unloaded holders keep their last known location.
                at = npc.blockPosition();
            }
            else if (rightEye && where.holderKind() == HolderKind.ITEM_ENTITY && where.holder() != null
                    && player.serverLevel().getEntity(where.holder()) instanceof ItemEntity drop) {
                at = drop.blockPosition();
            }
            double distance = Math.sqrt(from.distSqr(at));
            if (distance < best) {
                best = distance;
                nearest = at;
            }
        }
        if (nearest == null) {
            return null;
        }
        double factor = 1.0D;
        if (D4CCorpseService.holdsPart(player, D4CAddon.SAINT_CORPSE_HEART.get())) factor += 0.5D;
        if (D4CCorpseService.holdsPart(player, D4CAddon.SAINT_CORPSE_EARS.get())) factor += 0.5D;
        double perceived = best / factor;
        int band = perceived < 64.0D ? 0 : perceived < 256.0D ? 1 : perceived < 2048.0D ? 2 : 3;
        String direction = D4CCorpseFinderService.horizontalDirection(
                nearest.getX() - from.getX(), nearest.getZ() - from.getZ());
        return new Pull(direction, band, best, nearest, rightEye && perceived <= RIGHT_EYE_RANGE);
    }

    static void forget(UUID player) {
        SHOWN.remove(player);
    }

    static void clear() {
        SHOWN.clear();
    }
}
