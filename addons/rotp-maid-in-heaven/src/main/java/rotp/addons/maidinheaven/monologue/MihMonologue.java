package rotp.addons.maidinheaven.monologue;

import java.util.ArrayList;
import java.util.List;

import rotp.addons.maidinheaven.config.MihConfig;
import rotp.addons.maidinheaven.network.MihMonologuePayload;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The server side of the monologue: one small payload per extraction to its audience, the owner by default. Lines,
 * pacing and voice are all on each receiving client.
 */
public final class MihMonologue {
    private MihMonologue() {}

    public static void trigger(ServerPlayer owner, LivingEntity maid) {
        if (!MihConfig.monologueEnabled()) {
            return;
        }
        MihMonologuePayload payload = new MihMonologuePayload(maid.getId(), maid.getDisplayName());
        for (ServerPlayer player : audience(owner, maid)) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    public static List<ServerPlayer> audience(ServerPlayer owner, LivingEntity maid) {
        List<ServerPlayer> players = new ArrayList<>();
        players.add(owner);
        if (MihConfig.monologueAudience() == MihConfig.Audience.NEARBY && maid.level() instanceof ServerLevel level) {
            double radius = MihConfig.monologueRadius();
            for (ServerPlayer player : level.players()) {
                if (player != owner && player.distanceToSqr(maid) <= radius * radius) {
                    players.add(player);
                }
            }
        }
        return players;
    }
}
