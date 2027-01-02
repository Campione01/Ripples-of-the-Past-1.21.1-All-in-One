package rotp.addons.ger;

import rotp.core.api.control.CreeperFuseSuppressionProviders;
import rotp.core.api.damage.DefencePiercing;
import rotp.core.api.damage.LimitBreakingHits;
import rotp.core.api.entity.LivingRevivalBlockers;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.api.power.OutsideForces;
import rotp.core.api.stand.ManualControlBlocker;
import rotp.core.api.stand.ManualControlBlockers;
import rotp.core.api.stand.StandSummonCommandBlocker;
import rotp.core.api.stand.StandSummonCommandBlockers;
import rotp.core.api.stand.WorldStateExemptions;
import rotp.core.api.stand.ZeroingAbilities;
import rotp.core.api.time.TimeEraseWitnesses;
import rotp.core.api.time.TimeEraseWitnesses.Question;
import rotp.core.api.timestop.TimeStopEntityMovementAuthorizers;
import rotp.addons.ger.damage.GerDamageTypes;
import rotp.addons.ger.damage.GerUnavoidableDamage;
import rotp.addons.ger.entity.GerStandEntity;
import rotp.addons.ger.evolution.GerEvolutionService;
import rotp.addons.ger.state.GerDisabledAttacks;
import rotp.addons.ger.state.GerInvasion;
import rotp.addons.ger.state.GerOutsideShelter;
import rotp.addons.ger.state.GerPowerReturn;
import rotp.addons.ger.state.GerRtzKingCrimson;
import rotp.addons.ger.state.GerRtzScaryMonsters;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.ability.condition.ConditionCheck;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;

public final class GoldExperienceRequiemModEvents {
    private GoldExperienceRequiemModEvents() {}

    public static void registerAttributes(
            EntityAttributeCreationEvent event) {
        event.put(
                GoldExperienceRequiemAddon.GER_STAND_ENTITY.get(),
                StandEntity.createAttributes().build());
    }

    public static void commonSetup(FMLCommonSetupEvent event) {
        AbilityRefusals.register(
                GoldExperienceRequiemAddon.id("disabler"),
                GoldExperienceRequiemGameEvents::refuseWhileDisabled);
        LivingRevivalBlockers.register(
                GoldExperienceRequiemAddon.id("death_loop"),
                GoldExperienceRequiemGameEvents::loopRefusesRescue);
        ResourceLocation evolution = GoldExperienceRequiemAddon.id("evolution");
        Component evolving = ConditionCheck.message("ger_evolving");
        AbilityRefusals.register(evolution, (ability, power, user) ->
                GerEvolutionService.evolving(user) ? ConditionCheck.createNegative(evolving) : null);
        ManualControlBlockers.register(evolution, ManualControlBlocker.withMessage(
                (user, stand) -> GerEvolutionService.evolving(user), evolving));
        StandSummonCommandBlockers.register(evolution, StandSummonCommandBlocker.withMessage(
                (user, power, summoning) -> GerEvolutionService.evolving(user), evolving));
        CreeperFuseSuppressionProviders.register(
                GoldExperienceRequiemAddon.id("disabler"),
                GerDisabledAttacks::suppressesFuse);
        // The owner, R773: the Stand is free of every stop, Over Heaven's too, and of the erase; its holder is held by
        // them like anyone and stays exempt only from the world rules that ask WorldStateExemptions.isExempt.
        WorldStateExemptions.register(
                GoldExperienceRequiemAddon.id("requiem_holder"),
                entity -> entity instanceof GerStandEntity
                        || entity instanceof LivingEntity living
                                && GoldExperienceRequiemAddon.isGerUser(living),
                entity -> entity instanceof GerStandEntity);
        TimeStopEntityMovementAuthorizers.register(
                GoldExperienceRequiemAddon.id("requiem_stand"),
                entity -> entity instanceof GerStandEntity);
        ZeroingAbilities.register(
                GoldExperienceRequiemAddon.GER_STAND.getId(),
                GoldExperienceRequiemAddon.GER_RETURN_TO_ZERO_NAME);
        // The owner, R773: a holder who has taken his Requiem into an erase within its four chunks sees the eraser,
        // keeps his place and acts in it; none of that is his without it.
        TimeEraseWitnesses.register(
                GoldExperienceRequiemAddon.id("requiem_holder"),
                (witness, eraser, question) ->
                        GerInvasion.invadesErase(witness, eraser),
                Question.SEES_ERASER,
                Question.KEEPS_PLACE,
                Question.ACTS_FREELY);
        // The owner, 2026-11-08: the holder's melee while Requiem is summoned is not avoided either.
        DefencePiercing.registerAttackerRule(
                GoldExperienceRequiemAddon.id("requiem_holder_melee"),
                GerUnavoidableDamage::holderMeleePierces);
        // Only Requiem's own types already recovered capped amounts on players and peaceful creatures.
        LimitBreakingHits.registerLegacyRecovery(source -> source.is(GerDamageTypes.REQUIEM));
        GerPowerReturn.register();
        OutsideForces.register(GoldExperienceRequiemAddon.id("requiem_holder"), new GerOutsideShelter());
        // King Crimson's Epitaph exemption and its answer to a creature's erase, when it is loaded.
        GerRtzKingCrimson.registerKingCrimsonHooks();
        GerRtzScaryMonsters.listen();
    }
}
