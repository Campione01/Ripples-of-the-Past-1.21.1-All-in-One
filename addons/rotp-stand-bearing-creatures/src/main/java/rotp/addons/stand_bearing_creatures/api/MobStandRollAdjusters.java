package rotp.addons.stand_bearing_creatures.api;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;

import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.LivingEntity;
import org.slf4j.Logger;
import rotp.addons.stand_bearing_creatures.config.MobPowerConfig;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.addons.stand_bearing_creatures.util.MobStandHistory;
import rotp.addons.stand_bearing_creatures.util.NaturalStands;

/**
 * Lets an add-on replace the Stand a creature rolled (spawn, Arrow, random command, Debug Stand), once per roll at the end
 * of MobPowerUtil.randomStand. Adjusters are asked in ascending order of their owner id, mod load order being no
 * contract; the first non-null answer is the answer. The answer still has to be enabled, not banned by the core's
 * bannedStands nor by blockedStandsForMobs, allowed for this recipient, free of the player-held rule for that roll's
 * source, and for a spawn one that nature has not given yet (NaturalStands); otherwise the normal roll stands. An
 * adjuster may give a Stand outside the tier table's pool on purpose (Maid in Heaven's Whitesnake). With no adjuster a
 * roll is what it was.
 */
public final class MobStandRollAdjusters {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Object LOCK = new Object();
    private static final Map<ResourceLocation, MobStandRollAdjuster> BY_OWNER = new LinkedHashMap<>();
    private static final Set<ResourceLocation> WARNED = new HashSet<>();
    private static volatile List<Map.Entry<ResourceLocation, MobStandRollAdjuster>> ordered = List.of();

    /** Registers, or replaces, the adjuster of this owner. */
    public static void register(ResourceLocation owner, MobStandRollAdjuster adjuster) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(adjuster, "adjuster");
        synchronized (LOCK) {
            BY_OWNER.put(owner, adjuster);
            rebuild();
        }
    }

    public static boolean unregister(ResourceLocation owner) {
        synchronized (LOCK) {
            boolean removed = BY_OWNER.remove(owner) != null;
            if (removed) {
                rebuild();
            }
            return removed;
        }
    }

    private static void rebuild() {
        List<Map.Entry<ResourceLocation, MobStandRollAdjuster>> sorted = new ArrayList<>();
        for (Map.Entry<ResourceLocation, MobStandRollAdjuster> entry : BY_OWNER.entrySet()) {
            sorted.add(Map.entry(entry.getKey(), entry.getValue()));
        }
        sorted.sort(Map.Entry.comparingByKey(Comparator.naturalOrder()));
        ordered = List.copyOf(sorted);
    }

    /** The rolled Stand after the adjusters. */
    @Nullable
    public static StandType adjust(LivingEntity mob, @Nullable StandType rolled, MobStandSource source) {
        if (rolled != null && (!MobPowerUtil.allowsStand(mob, rolled.getId())
                || MobStandHistory.multiplier(mob.getServer(), rolled.getId()) <= 0.0D)) {
            rolled = null;
        }
        List<Map.Entry<ResourceLocation, MobStandRollAdjuster>> adjusters = ordered;
        if (adjusters.isEmpty()) {
            return rolled;
        }
        MobStandRollQuery query = new MobStandRollQuery(mob, rolled, source, mob.getRandom());
        for (Map.Entry<ResourceLocation, MobStandRollAdjuster> adjuster : adjusters) {
            StandType answer;
            try {
                answer = adjuster.getValue().adjust(query);
            }
            catch (RuntimeException exception) {
                boolean first;
                synchronized (LOCK) {
                    first = WARNED.add(adjuster.getKey());
                }
                if (first) {
                    LOGGER.warn("Mob Stand roll adjuster {} failed and is skipped: {}", adjuster.getKey(),
                            exception.toString());
                }
                continue;
            }
            if (answer != null) {
                return answer == rolled || allowed(mob.getServer(), answer, source, mob) ? answer : rolled;
            }
        }
        return rolled;
    }

    /** Whether a creature may be given this Stand by an adjuster: the bans and the player-held rule. */
    public static boolean allowed(@Nullable MinecraftServer server, StandType stand, MobStandSource source) {
        return allowed(server, stand, source, null);
    }

    private static boolean allowed(@Nullable MinecraftServer server, StandType stand, MobStandSource source,
            @Nullable LivingEntity recipient) {
        return stand.isEnabled()
                && !StandUtil.isStandBanned(stand, false)
                && MobPowerUtil.allowsStand(recipient, stand.getId())
                && !MobPowerConfig.BLOCKED_STANDS_FOR_MOBS.get().contains(stand.getId().toString())
                && MobStandHistory.multiplier(server, stand.getId()) > 0.0D
                && !NaturalStands.isHeldBack(server, recipient, stand.getId(), source)
                && (server == null || StandUniquenessApi.canMobGain(server, stand.getId(), source));
    }

    private MobStandRollAdjusters() {}
}
