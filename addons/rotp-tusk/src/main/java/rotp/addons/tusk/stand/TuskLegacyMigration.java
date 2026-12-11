package rotp.addons.tusk.stand;

import java.util.Map;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.state.TuskState;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.type.StandTypePersistentData;

public final class TuskLegacyMigration {
    private static final Map<ResourceLocation, Integer> LEGACY_ACTS = Map.of(
            TuskAddon.id("tusk_act_2"), TuskAddon.ACT_2,
            TuskAddon.id("tusk_act_3"), TuskAddon.ACT_3,
            TuskAddon.id("tusk_act_4"), TuskAddon.ACT_4);

    private TuskLegacyMigration() {}

    public static boolean migrate(ServerPlayer player) {
        StandPower power = StandPower.get(player);
        StandInstance legacy = power != null ? power.getStandInstance().orElse(null) : null;
        if (legacy == null) {
            return false;
        }
        ResourceLocation legacyId = legacy.getStandId();
        Integer act = LEGACY_ACTS.get(legacyId);
        if (act == null) {
            return false;
        }

        TuskState state = TuskAddon.state(player);
        HolderLookup.Provider registries = player.registryAccess();
        StandTypePersistentData legacyData = power.getCurTypeData();
        // Power keeps unregistered type data as a tag and exposes it through serializeNBT.
        CompoundTag progression = legacyData != null
                ? legacyData.serializeNBT(registries)
                : power.serializeNBT(registries).getCompound("powersData").getCompound(legacyId.toString());
        int resolve = progression.contains("ResolveLevel", Tag.TAG_ANY_NUMERIC)
                ? progression.getInt("ResolveLevel") : power.getResolveLevel();

        StandInstance replacement = new StandInstance(TuskAddon.TUSK.get());
        for (StandPart part : StandPart.values()) {
            if (!legacy.hasPart(part)) {
                replacement.removePart(part);
            }
        }
        StandPowerTransitions.Result result = StandPowerTransitions.replace(
                power, legacyId, replacement,
                new StandPowerTransitions.TransitionContext(TuskAddon.id("legacy_migration"), player));
        if (!result.applied() || !TuskAddon.isTuskUser(player)) {
            return false;
        }

        StandTypePersistentData data = power.getCurTypeData();
        if (data != null) {
            if (!progression.isEmpty() && data.getResolveLevel() == 0
                    && data.serializeNBT(registries).getFloat("exp") == 0) {
                data.deserializeNBT(registries, progression);
                data.syncOnUpdate(player);
            } else {
                data.setResolveLevel(power, resolve);
            }
            StandStats.updateStandStatAttributes(power, player);
        }
        state.restoreActForMigration(act);
        state.sync();
        return true;
    }
}
