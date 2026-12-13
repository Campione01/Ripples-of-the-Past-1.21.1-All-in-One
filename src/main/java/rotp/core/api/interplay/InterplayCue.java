package rotp.core.api.interplay;

import java.util.HashSet;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Received on the client game bus. Only participating players get a discovery flag. */
public final class InterplayCue extends Event {
    private final InterplayCuePayload cue;
    InterplayCue(InterplayCuePayload cue) { this.cue = cue; }
    public InterplayCuePayload payload() { return cue; }

    public static boolean markSeen(ServerPlayer player, ResourceLocation rule) {
        var seen = player.getData(ModDataAttachmentTypes.INTERPLAY_SEEN);
        if (seen.contains(rule.toString())) return false;
        seen.putBoolean(rule.toString(), true);
        return true;
    }

    private static void addPlayer(HashSet<ServerPlayer> players, Entity entity) {
        if (entity instanceof Projectile projectile) entity = projectile.getOwner();
        if (entity instanceof StandEntity stand) entity = stand.getUser();
        if (entity instanceof ServerPlayer player) players.add(player);
    }

    public static void send(ResourceLocation rule, Entity subject, Entity... participants) {
        if (subject.level().isClientSide()) return;
        var players = new HashSet<ServerPlayer>();
        addPlayer(players, subject);
        for (Entity entity : participants) addPlayer(players, entity);
        for (ServerPlayer player : players) {
            PacketDistributor.sendToPlayer(player, new InterplayCuePayload(rule, subject.getId(),
                    subject.blockPosition(), markSeen(player, rule)));
        }
    }
}
