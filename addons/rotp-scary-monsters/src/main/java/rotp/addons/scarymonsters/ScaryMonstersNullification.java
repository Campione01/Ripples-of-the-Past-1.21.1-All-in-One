package rotp.addons.scarymonsters;

import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.object.SourcePose;
import rotp.addons.scarymonsters.state.ScaryInfectionData;
import rotp.core.api.creature.CreatureDisguise;
import rotp.core.api.stand.StandNullificationEvent;

@EventBusSubscriber(modid = ScaryMonstersAddon.MOD_ID)
public final class ScaryMonstersNullification {
    private ScaryMonstersNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        List<LivingEntity> targets = affectedBodies(event);
        for (LivingEntity target : targets) {
            endPendingInfection(event, target);
            if (target instanceof ServerPlayer player && event.isContact()) releaseCaptive(event, player);
            if (target == event.getTarget() || !event.isCastersOwn(target)) {
                ScaryMonstersService.endKnockdown(target);
                target.removeEffect(ScaryMonstersAddon.BLEEDING);
                // A freed target's forms and vision are its own.
                if (target != event.getTarget() && target instanceof ServerPlayer player) {
                    ScaryMonstersService.disableDinosaurForm(player, true);
                    ScaryMonstersService.disableDragonForm(player);
                    ScaryMonstersService.disableDynamicVision(player);
                }
            }
        }
        for (ScaryDinosaurEntity dinosaur : level.getEntitiesOfClass(ScaryDinosaurEntity.class, event.getRegion(),
                candidate -> candidate.isAlive() && event.isInRange(candidate) && !candidate.isPlayerControlled()
                        && (!event.sparesHelp() || candidate.getPossessedPlayerUuid() != null)
                        && !event.isCaster(candidate.getOwnerUuid()))) {
            CreatureDisguise.reveal(dinosaur);
            SourcePose.reveal(dinosaur);
            if (dinosaur.getOwnerUuid() != null && (dinosaur.getPossessedPlayerUuid() != null
                    || dinosaur.getSourceEntityNbt() != null || dinosaur.hasObjectSource())) {
                ServerPlayer captive = ScaryMonstersService.revertDinosaur(dinosaur);
                if (captive != null) event.protectLanding(captive);
            }
        }
        for (ItemEntity stone : level.getEntitiesOfClass(ItemEntity.class, event.getRegion(),
                item -> item.isAlive() && event.isInRange(item))) {
            ServerPlayer captive = ScaryMonstersService.releaseCamouflagedCaptive(stone, owner -> !event.isCaster(owner));
            if (captive != null) event.protectLanding(captive);
        }
        if (!event.isContact()) {
            for (LivingEntity target : targets) {
                if (target instanceof ServerPlayer player) releaseCaptive(event, player);
            }
        }
    }

    private static List<LivingEntity> affectedBodies(StandNullificationEvent.Others event) {
        if (event.isTargetMode()) return List.of(event.getTarget());
        if (event.isContact()) return event.getContactBodies();
        return event.getLevel().getEntitiesOfClass(LivingEntity.class, event.getRegion(),
                target -> target.isAlive() && event.isInRange(target));
    }

    private static void endPendingInfection(StandNullificationEvent.Others event, LivingEntity target) {
        var infection = ScaryInfectionData.get(event.getLevel()).get(target.getUUID());
        if (infection != null && !event.isCaster(infection.owner())) ScaryInfections.cancelTarget(target);
    }

    private static void releaseCaptive(StandNullificationEvent.Others event, ServerPlayer player) {
        var binding = ScaryPossessions.binding(player.server, player.getUUID());
        if (binding != null && !event.isCaster(binding.owner()) && ScaryPossessions.releaseAffected(player, binding)) {
            event.protectLanding(player);
        }
    }
}
