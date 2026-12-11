package rotp.addons.tusk;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.addons.tusk.entity.HoleBodyEntity;
import rotp.addons.tusk.entity.HoleRecallTransit;
import rotp.addons.tusk.entity.NailAirBladeEntity;
import rotp.addons.tusk.entity.NailEntity;
import rotp.addons.tusk.entity.NailHoleEntity;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.state.TuskState;
import rotp.core.api.stand.StandNullificationEvent;

@EventBusSubscriber(modid = TuskAddon.MOD_ID)
public final class TuskNullification {
    private TuskNullification() {}

    @SubscribeEvent
    public static void onNullification(StandNullificationEvent.Others event) {
        if (event.isTargetMode()) {
            endExternalEffects(event, event.getTarget());
            return;
        }
        var level = event.getLevel();
        var region = event.getRegion();
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, region, InfiniteSpinEffect::active)) {
            if (!InfiniteSpinEffect.appliedBy(victim, event.getCaster().getUUID())) {
                InfiniteSpinEffect.clear(victim);
            }
        }
        level.getEntitiesOfClass(NailEntity.class, region,
                nail -> nail.isInfiniteNail() && !event.isCaster(nail.getOwner())).forEach(Entity::discard);
        level.getEntitiesOfClass(NailHoleEntity.class, region,
                hole -> hole.isInfiniteHole() && !hole.ownedBy(event.getCaster())).forEach(Entity::discard);
        level.getEntitiesOfClass(TuskEntity.class, region,
                stand -> stand.isNailAssaultBusy() && !event.isCaster(stand.getUser())).forEach(TuskEntity::cancelNailAssault);
        Set<ServerPlayer> owners = new HashSet<>();
        for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, region,
                target -> !event.isCaster(target) && TuskAddon.isTuskUser(target))) {
            owners.add(player);
            TuskState state = TuskAddon.state(player);
            state.holeMark().clear(false);
            state.cancelTransient();
            state.sync();
        }
        if (owners.isEmpty()) {
            return;
        }
        level.getEntitiesOfClass(NailHoleEntity.class, region, hole -> owners.stream().anyMatch(hole::ownedBy))
                .forEach(Entity::discard);
        level.getEntitiesOfClass(HoleBodyEntity.class, region, body -> owners.contains(body.owner()))
                .forEach(Entity::discard);
        level.getEntitiesOfClass(NailAirBladeEntity.class, region, blade -> owners.contains(blade.getOwner()))
                .forEach(Entity::discard);
    }

    private static void endExternalEffects(StandNullificationEvent.Others event, LivingEntity target) {
        InfiniteSpinEffect.clearExternal(target, event::isProtectedOwner);
        HoleRecallTransit.cancelPendingExternal(target, event::isProtectedOwner);

        // Trackers can be far from their victim. Defer discards until after walking the loaded entities.
        List<TuskEntity> stands = new ArrayList<>();
        List<Entity> projectiles = new ArrayList<>();
        for (Entity entity : event.getLevel().getAllEntities()) {
            if (entity instanceof TuskEntity stand && stand.isNailAssaultBusy()
                    && stand.getUser() != null && !event.isCastersOwn(stand)) {
                stands.add(stand);
            } else if (entity instanceof NailEntity nail && nail.tracks(target)
                    && nail.getOwner() != null && !event.isCastersOwn(nail)) {
                projectiles.add(nail);
            } else if (entity instanceof NailHoleEntity hole && hole.tracks(target)
                    && !event.isProtectedOwner(hole.ownerId())) {
                projectiles.add(hole);
            }
        }
        stands.forEach(stand -> stand.cancelNailAssaultAgainst(target));
        projectiles.forEach(Entity::discard);

        for (ServerPlayer user : event.getLevel().players()) {
            if (!event.isProtectedOwner(user.getUUID()) && user.hasData(TuskAddon.TUSK_STATE)) {
                var mark = TuskAddon.state(user).holeMark();
                if (mark.target() == target) {
                    mark.clear(true);
                }
            }
        }
    }
}
