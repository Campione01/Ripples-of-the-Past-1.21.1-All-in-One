package rotp.addons.stand_bearing_creatures.util;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import rotp.core.api.stand.StandArrowPoolOverrides;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import rotp.addons.stand_bearing_creatures.config.MobPowerConfig;
import rotp.addons.stand_bearing_creatures.util.MobStandTiers.Draft;
import rotp.addons.stand_bearing_creatures.util.MobStandTiers.Entry;

/**
 * A creature's Stand roll as a table (R775, the settings screen's chance table): every enabled Stand with what it weighs and
 * its share of the whole, or why it is left out. The weights are MobPowerUtil.randomStandWeight's, the roll's own, read with a
 * draft of the tier settings not saved yet; the Stands drawn from are MobPowerUtil.randomStandPool's. The reasons follow
 * that pool's filters in their order, this world's records (MobStandHistory.multiplier) last. Server side.
 */
public final class MobStandPoolPreview {
    /**
     * Why a Stand is not drawn, in the order the pool leaves Stands out. ON_DISC: a Stand disc in this world holds it and
     * the core's excludeDiscStands is on. DEFEATED: a player killed a creature holding it and killedStandWeightMultiplier
     * is 0. PLAYER_HELD: a player holds it and the core's uniqueness rule 1 keeps it from creatures (a spawn's roll).
     * APPEARED: nature has given it already and does not do so twice (NaturalStands), or a creature has it now.
     */
    public enum Reason {
        NOT_ALLOWED, PLAYERS_ONLY, BANNED, EVOLUTION_ONLY, ADDONS_OFF, BLOCKED, NO_WEIGHT, ON_DISC, DEFEATED, PLAYER_HELD,
        APPEARED;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * One Stand: its override or entry as the draft has it, what it has without an override, its weight in the roll (0 when
     * left out), the reason it is left out (null when drawn), and what this world's records multiply its weight by: 0 to 1,
     * 1 when they leave it alone or a reason before them leaves the Stand out.
     */
    public record Row(ResourceLocation id, Entry entry, Entry defaultEntry, double weight, @Nullable Reason reason,
            double factor) {}

    public record Pool(List<Row> rows, double total) {
        public Pool {
            rows = List.copyOf(rows);
        }

        /** The Stand's share of a creature's roll, 0 to 1. */
        public double chance(Row row) {
            return total > 0.0D ? row.weight() / total : 0.0D;
        }
    }

    private MobStandPoolPreview() {}

    /** The roll as the config has it now. */
    public static Pool now() {
        return build();
    }

    /** The roll with the tier settings of {@code draft}; the lists of Stands allowed and blocked are the config's. */
    public static Pool with(Draft draft) {
        return MobStandTiers.withDraft(draft, MobStandPoolPreview::build);
    }

    private static Pool build() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        List<Row> rows = new ArrayList<>();
        double total = 0.0D;
        for (StandType stand : StandType.getAllEnabledStands().sorted(Comparator.comparing(stand -> stand.getId().toString()))
                .toList()) {
            Reason reason = reason(server, stand);
            double weight = reason == null ? MobPowerUtil.randomStandWeight(stand) : 0.0D;
            double factor = reason == null || reason == Reason.ON_DISC || reason == Reason.DEFEATED
                    ? MobStandHistory.multiplier(server, stand.getId()) : 1.0D;
            total += weight;
            rows.add(new Row(stand.getId(), MobStandTiers.entryOf(stand), MobStandTiers.defaultEntryOf(stand), weight, reason,
                    factor));
        }
        return new Pool(rows, total);
    }

    /** The first of MobPowerUtil.randomStandPool's filters that leaves the Stand out, null when none does. */
    @Nullable
    public static Reason reason(StandType stand) {
        return reason(ServerLifecycleHooks.getCurrentServer(), stand);
    }

    @Nullable
    private static Reason reason(@Nullable MinecraftServer server, StandType stand) {
        ResourceLocation id = stand.getId();
        if (!MobPowerUtil.allowsStand(null, id)) {
            return MobPowerConfig.ALLOWED_STANDS_FOR_MOBS.get().contains(id.toString()) ? Reason.PLAYERS_ONLY : Reason.NOT_ALLOWED;
        }
        if (StandUtil.isStandBanned(stand, false)) {
            return Reason.BANNED;
        }
        if (StandArrowPoolOverrides.isExcluded(id)) {
            return Reason.EVOLUTION_ONLY;
        }
        if (!MobPowerConfig.USE_ADDON_STANDS.get() && !id.getNamespace().equals(JojoMod.MOD_ID)) {
            return Reason.ADDONS_OFF;
        }
        if (MobPowerConfig.BLOCKED_STANDS_FOR_MOBS.get().contains(id.toString())) {
            return Reason.BLOCKED;
        }
        if (!(MobStandTiers.weight(MobStandTiers.entryOf(stand)) > 0.0D)) {
            return Reason.NO_WEIGHT;
        }
        // this world's records come last, as MobStandTiers.weight multiplies by them last
        if (StandUniquenessApi.isOnExcludedDisc(server, id)) {
            return Reason.ON_DISC;
        }
        if (!(MobStandTiers.weight(stand) > 0.0D)) {
            return Reason.DEFEATED;
        }
        // the pool's last two filters (MobPowerUtil.randomStandPool), as a creature's spawn reads them
        boolean held = server != null && !StandUniquenessApi.canMobGain(server, id, MobStandSource.SPAWN);
        if (held && StandUniquenessApi.isHeldByAPlayer(server, id)) {
            return Reason.PLAYER_HELD;
        }
        return held || NaturalStands.isHeldBack(server, null, id, MobStandSource.SPAWN) ? Reason.APPEARED : null;
    }
}
