package rotp.addons.kingcrimson.epitaph.clip;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.stand.WorldEffects.Bounds;
import rotp.core.api.stand.WorldEffects.Effect;
import rotp.core.api.stand.WorldEffects.Magnitude;
import rotp.core.api.stand.WorldEffects.Type;
import rotp.core.api.time.LevelTimeRates;
import rotp.core.api.time.TimeImmunities;

public final class EpitaphClipSlowdown {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final List<Entry> ACTIVE = new ArrayList<>();
    private static MinecraftServer owner;
    private static UUID leaseId;
    // The configured 0.1 minimum factor at the normal 20 TPS baseline.
    private static final double MIN_TICK_RATE = 2.0D;
    private static float prior;
    private static float set;

    private record Entry(int session, UUID caster, ResourceKey<Level> level, long untilTick) {}

    private EpitaphClipSlowdown() {}

    public static void begin(MinecraftServer server, ServerLevel level, UUID caster, int session, int ticks) {
        double factor = KingCrimsonConfig.epitaphClipSlowFactor();
        if (!KingCrimsonConfig.epitaphClipSlowTime() || factor >= 1.0D || ticks <= 0 || accelerated(level)
                || hasSlowdownExemption(server)) {
            return;
        }
        if (owner != null && owner != server) {
            return;
        }
        var rate = server.tickRateManager();
        if (rate.isFrozen() || rate.isSprinting()) {
            return;
        }
        if (ACTIVE.isEmpty()) {
            if (rate.tickrate() != 20.0F) {
                return;
            }
            owner = server;
            leaseId = UUID.randomUUID();
            prior = rate.tickrate();
            set = prior * (float) factor;
            rate.setTickRate(set);
        } else if (rate.tickrate() != set) {
            return;
        }
        ACTIVE.add(new Entry(session, caster, level.dimension(), (long) server.getTickCount() + ticks));
    }

    public static void tick(MinecraftServer server) {
        if (owner != server) {
            return;
        }
        boolean yielding = server.tickRateManager().tickrate() != set || hasSlowdownExemption(server)
                || ACTIVE.stream().anyMatch(entry -> accelerated(server.getLevel(entry.level())));
        if (yielding) {
            clear(server);
            return;
        }
        ACTIVE.removeIf(entry -> currentCaster(server, entry) == null);
        restoreIfFinished();
    }

    private static boolean accelerated(ServerLevel level) {
        return level != null && LevelTimeRates.rate(LevelTimeRates.Channel.TIME, level) != 1.0F;
    }

    private static boolean hasSlowdownExemption(MinecraftServer server) {
        // The tick rate is server-wide, including players outside the caster's dimension.
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (TimeImmunities.exemptFromSlow(player)) {
                return true;
            }
            var power = StandSlots.basePower(player);
            var stand = power != null ? power.getSummonedStandEntity() : null;
            if (stand != null && stand.isAlive() && TimeImmunities.exemptFromSlow(stand)) {
                return true;
            }
        }
        return false;
    }

    private static @Nullable ServerPlayer currentCaster(MinecraftServer server, Entry entry) {
        ServerLevel level = server.getLevel(entry.level());
        if (server.getTickCount() < entry.untilTick() && level != null
                && level.getEntity(entry.caster()) instanceof ServerPlayer player
                && player.isAlive() && !player.hasDisconnected() && KingCrimsonAddon.isKingCrimsonUser(player)) {
            return player;
        }
        return null;
    }

    /** Each dimension sees the same lease because the tick clock is shared by the server. */
    public static void listWorldEffects(ServerLevel level, List<Effect> effects) {
        UUID id = leaseId;
        ServerPlayer caster = leaseCaster(level.getServer(), id);
        if (caster != null) {
            effects.add(new Effect("epitaph:" + id, caster, Type.SLOW_FIELD,
                    Component.translatable("rotp_kingcrimson.ability.kingcrimson_epitaph"),
                    new Magnitude(set, "tps"), new Bounds(MIN_TICK_RATE, prior),
                    by -> cancelWorldEffect(level, id, by),
                    (by, ticksPerSecond) -> alterWorldEffect(level, id, by, ticksPerSecond)));
        }
    }

    private static @Nullable ServerPlayer leaseCaster(MinecraftServer server, @Nullable UUID id) {
        if (owner != server || id == null || !id.equals(leaseId)) {
            return null;
        }
        var rate = server.tickRateManager();
        if (rate.tickrate() != set || rate.isFrozen() || rate.isSprinting()) {
            return null;
        }
        for (Entry entry : ACTIVE) {
            ServerPlayer caster = currentCaster(server, entry);
            if (caster != null) {
                return caster;
            }
        }
        return null;
    }

    private static boolean cancelWorldEffect(ServerLevel level, UUID id, LivingEntity by) {
        MinecraftServer server = level.getServer();
        if (by.level() != level || leaseCaster(server, id) == null) {
            return false;
        }
        clear(server);
        return true;
    }

    private static boolean alterWorldEffect(ServerLevel level, UUID id, LivingEntity by, double ticksPerSecond) {
        MinecraftServer server = level.getServer();
        if (by.level() != level || leaseCaster(server, id) == null
                || !(ticksPerSecond >= MIN_TICK_RATE && ticksPerSecond <= prior)) {
            return false;
        }
        float rate = (float) ticksPerSecond;
        if (rate == prior) {
            clear(server);
        } else {
            server.tickRateManager().setTickRate(rate);
            set = rate;
        }
        return true;
    }

    public static void endFor(int session) {
        ACTIVE.removeIf(entry -> entry.session() == session);
        restoreIfFinished();
    }

    public static void endFor(UUID caster) {
        ACTIVE.removeIf(entry -> entry.caster().equals(caster));
        restoreIfFinished();
    }

    public static void clear(MinecraftServer server) {
        if (owner == server) {
            ACTIVE.clear();
            restoreIfFinished();
        }
    }

    private static void restoreIfFinished() {
        if (owner == null || !ACTIVE.isEmpty()) {
            return;
        }
        var rate = owner.tickRateManager();
        if (rate.tickrate() == set) {
            rate.setTickRate(prior);
        } else {
            LOGGER.info("Epitaph left the operator's tick rate of {} in effect", rate.tickrate());
        }
        owner = null;
        leaseId = null;
    }

    public static boolean active() {
        return !ACTIVE.isEmpty();
    }

    public static float setRateForTests() {
        return set;
    }
}
