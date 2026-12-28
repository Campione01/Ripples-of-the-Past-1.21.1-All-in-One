package rotp.addons.twoh.time;

import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.TwohOperatorOverwrites;
import rotp.core.api.stand.StandSlots;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * What a Return to Zero can do to one writer of The World Over Heaven: whoever of the two has more parts of the Saint's
 * Corpse decides. Server thread only. A writer is named by his id, as every record of his does; he can be away or dead.
 */
public final class ZeroingContest {
    /** The writer's parts against those of Requiem's user. */
    public enum Standing {
        /** Nothing of the writer's can be zeroed. */
        MORE,
        /** Requiem's user can only defend himself: what has happened stays. */
        SAME,
        /** What has happened can be zeroed too. */
        LESS
    }

    private ZeroingContest() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player) remember(player);
        });
    }

    public static Standing of(MinecraftServer server, UUID writer, UUID requiem) {
        return compare(parts(server, writer, null), parts(server, requiem, null));
    }

    public static Standing of(UUID writer, LivingEntity requiem) {
        MinecraftServer server = requiem.getServer();
        return compare(parts(server, writer, null), parts(server, requiem.getUUID(), requiem));
    }

    /**
     * Whether his Return to Zero ends a mark of this writer, or something of his that has not happened yet. What the writer
     * did to himself with one hand he can take back with the other, whatever he holds.
     *
     * @param atHim whether it is on Requiem's user or his Stand, or on its way there; asked only if that decides
     */
    public static boolean mayStop(LivingEntity requiem, UUID writer, BooleanSupplier atHim) {
        if (writer.equals(requiem.getUUID())) return true;
        return switch (of(writer, requiem)) {
            case LESS -> true;
            case SAME -> atHim.getAsBoolean();
            case MORE -> false;
        };
    }

    /** Whether his Return to Zero undoes an overwrite of this writer that has happened. */
    public static boolean mayTakeBack(LivingEntity requiem, UUID writer) {
        return writer.equals(requiem.getUUID()) || of(writer, requiem) == Standing.LESS;
    }

    public static boolean isHimOrHisStand(LivingEntity requiem, @Nullable Entity body) {
        return body == requiem || body instanceof StandEntity stand && stand.getUser() == requiem;
    }

    /** Whether a skill comes to him or his Stand. */
    public static boolean reaches(LivingEntity requiem, Predicate<AABB> skill) {
        return skill.test(requiem.getBoundingBox()) || StandSlots.powers(requiem).stream().map(StandPower::getSummonedStandEntity)
                .anyMatch(stand -> stand != null && stand.isAlive() && skill.test(stand.getBoundingBox()));
    }

    /** Keeps the count of a player who is there, for the time he is not. */
    public static void remember(ServerPlayer player) {
        if (player.isAlive()) LastCorpseCounts.get(player.server).keep(player.getUUID(), CorpsePower.heldParts(player));
    }

    private static Standing compare(int writer, int requiem) {
        return writer > requiem ? Standing.MORE : writer < requiem ? Standing.LESS : Standing.SAME;
    }

    private static int parts(MinecraftServer server, UUID being, @Nullable LivingEntity present) {
        LivingEntity body = present != null ? present : server.getPlayerList().getPlayer(being);
        if (body == null && TwohOperatorOverwrites.loaded(server, being) instanceof LivingEntity living) body = living;
        // A new body holds parts only from its first count on.
        return body == null || !body.isAlive() || body instanceof ServerPlayer && !CorpsePower.isCounted(body)
                ? LastCorpseCounts.get(server).of(being) : CorpsePower.heldParts(body);
    }
}
