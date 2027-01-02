package rotp.addons.stand_bearing_creatures;

import rotp.core.api.RotpAddonApi;
import rotp.core.api.stand.AppearedStands;
import rotp.core.api.stand.StandDefaultRotationRules;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandVirusMobGivers;
import rotp.core.init.ModItems;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import rotp.addons.stand_bearing_creatures.config.MobPoolPreviewPayloads;
import rotp.addons.stand_bearing_creatures.config.MobPowerConfig;
import rotp.addons.stand_bearing_creatures.debug.DebugStandRegistry;
import rotp.addons.stand_bearing_creatures.entity.tactic.CrazyDiamondSupportBarrage;
import rotp.addons.stand_bearing_creatures.entity.tactic.FriendlySupportMeals;
import rotp.addons.stand_bearing_creatures.entity.tactic.MobStandAdapters;
import rotp.addons.stand_bearing_creatures.event.MobStandRotation;
import rotp.addons.stand_bearing_creatures.mechanics.virus.GenericMobStandGiver;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.addons.stand_bearing_creatures.util.MobStandHistory;

@Mod(MobsWithPowersAddon.MOD_ID)
public final class MobsWithPowersAddon {
    public static final String MOD_ID = "rotp_mwp";
    public static final int REQUIRED_CORE_ABI = 1;

    public MobsWithPowersAddon(
            IEventBus modBus,
            ModContainer modContainer) {
        requireCoreApi();
        DebugStandRegistry.register(modBus);
        CrazyDiamondSupportBarrage.register(modBus);
        modBus.addListener(FriendlySupportMeals::registerCooking);
        modBus.addListener(MobPoolPreviewPayloads::register);
        StandDefaultRotationRules.register(
                id("mob_stand_rotation"),
                MobStandRotation::rotate);
        StandVirusMobGivers.register(
                id("generic_mobs"),
                new GenericMobStandGiver());
        // Dispensers insert a core disc directly, without going through the Debug Stand's grant.
        StandPowerTransitions.registerMutationVeto(id("mob_stand_disc"), query ->
                ModItems.STAND_DISC.getId().equals(query.context().source())
                        && MobPowerUtil.isEligibleMob(query.target())
                        && !MobPowerUtil.allowsStand(query.target(), query.replacement().getStandId()));
        // Which kinds of creature may have a Stand counts for a turned one too, which Stands they roll does not.
        StandPowerTransitions.registerMutationVeto(id("turned_kinds"), query ->
                StandPowerTransitions.TURNING_SOURCE.equals(query.context().source())
                        && !MobPowerUtil.isEligibleMob(query.target()));
        modContainer.registerConfig(
                ModConfig.Type.COMMON,
                MobPowerConfig.SPEC);
        MobStandHistory.register();
        AppearedStands.looksAfterTheUnmet();
        // R773 STANDPOOL: mwp's own Stand tactics, for the add-ons that are loaded
        MobStandAdapters.registerInstalled();
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    private static void requireCoreApi() {
        if (!RotpAddonApi.supportsAbi(REQUIRED_CORE_ABI)
                || !RotpAddonApi.supportsFeature(
                        RotpAddonApi.FEATURE_STAND_POWER_TRANSITIONS_V1)
                || !RotpAddonApi.supportsFeature(
                        RotpAddonApi.FEATURE_STAND_RANDOM_WEIGHTS_V1)
                || !RotpAddonApi.supportsFeature(
                        RotpAddonApi
                                .FEATURE_ABILITY_SELECTION_VISUAL_POLICIES_V1)
                || !RotpAddonApi.supportsFeature(
                        RotpAddonApi.FEATURE_STAND_VIRUS_MOB_GIVERS_V1)
                || !RotpAddonApi.supportsFeature(
                        RotpAddonApi
                                .FEATURE_STAND_DEFAULT_ROTATION_RULES_V1)
                || !RotpAddonApi.supportsFeature(
                        RotpAddonApi.FEATURE_ABILITY_STAMINA_COST_V1)
                || !RotpAddonApi.supportsFeature(
                        RotpAddonApi.FEATURE_ABILITY_COOLDOWN_TECHNICAL_V1)
                || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_MOB_STAND_AI_V1)
                || !RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_SLOTS_V1)) {
            throw new IllegalStateException(
                    "RotP Stand-Bearing Creatures requires ROTP addon ABI 1 "
                            + "with public Stand transitions, random "
                            + "weights, Debug visual policies, "
                            + "Stand-virus mob givers, Stand default "
                            + "rotation rules, ability stamina costs, "
                            + "technical ability cooldowns, mob Stand AI, and Stand slots.");
        }
    }
}
