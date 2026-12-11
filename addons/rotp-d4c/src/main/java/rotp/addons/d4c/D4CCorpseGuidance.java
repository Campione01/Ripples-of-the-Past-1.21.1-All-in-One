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

/**
 * Parts pull toward each other (R773 corpse design, section 4): a holder of a part (carried, worn or absorbed) feels on
 * the action bar the direction (8 ways) and a coarse distance band of the nearest other known part in his dimension,
 * with a faint heartbeat. No coordinates, no exact distance. Worked out every {@code guidanceIntervalTicks}, shown only
 * when the direction or band changed and at most every {@code guidanceMinGapTicks}, and at least every
 * {@code guidanceMaxGapTicks}. It needs the registry's places, so it runs while uniqueness is on.
 */
final class D4CCorpseGuidance {
    private static final Map<UUID, Shown> SHOWN = new ConcurrentHashMap<>();

    record Pull(String direction, int band, double distance) {}

    private record Shown(String direction, int band, long at) {}

    private D4CCorpseGuidance() {}

    static void tickPlayer(ServerPlayer player) {
        int interval = Math.max(D4CCorpseEvents.SCAN_INTERVAL_TICKS, D4CConfig.guidanceIntervalTicks());
        if (player.tickCount % interval != 0) {
            return;
        }
        update(player);
    }

    /** Works the pull out and shows it if due; returns what was shown, or null. */
    @Nullable
    static Pull update(ServerPlayer player) {
        if (!D4CCorpseRegistry.enforced(player.server) || !D4CCorpseFinderService.hasAnyPart(player)) {
            return null;
        }
        Pull pull = nearestPull(player);
        if (pull == null) {
            return null;
        }
        long now = player.serverLevel().getGameTime();
        Shown last = SHOWN.get(player.getUUID());
        boolean changed = last == null || !last.direction().equals(pull.direction()) || last.band() != pull.band();
        long since = last == null ? Long.MAX_VALUE : now - last.at();
        if (!(changed && since >= D4CConfig.guidanceMinGapTicks()) && since < D4CConfig.guidanceMaxGapTicks()) {
            return null;
        }
        SHOWN.put(player.getUUID(), new Shown(pull.direction(), pull.band(), now));
        player.displayClientMessage(Component.translatable("message.rotp_d4c.corpse.guidance",
                Component.translatable("direction.rotp_d4c." + pull.direction()),
                Component.translatable("message.rotp_d4c.corpse.band." + pull.band())), true);
        player.playNotifySound(SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 0.3F, 1.0F);
        return pull;
    }

    /** The nearest other known part in the player's dimension, his own parts aside. */
    @Nullable
    static Pull nearestPull(ServerPlayer player) {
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
            double distance = Math.sqrt(from.distSqr(at));
            if (distance < best) {
                best = distance;
                nearest = at;
            }
        }
        if (nearest == null) {
            return null;
        }
        int band = best < 64.0D ? 0 : best < 256.0D ? 1 : best < 2048.0D ? 2 : 3;
        String direction = D4CCorpseFinderService.horizontalDirection(
                nearest.getX() - from.getX(), nearest.getZ() - from.getZ());
        return new Pull(direction, band, best);
    }

    static void forget(UUID player) {
        SHOWN.remove(player);
    }

    static void clear() {
        SHOWN.clear();
    }
}
