package rotp.addons.softandwet;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.softandwet.ability.BubbleVolleyAbility;
import rotp.addons.softandwet.encasement.Encasement;
import rotp.addons.softandwet.entity.CombatBubbleEntity;
import rotp.addons.softandwet.entity.GoBeyondEntity;
import rotp.addons.softandwet.entity.PlunderBubbleEntity;
import rotp.addons.softandwet.ladder.BubbleLadders;
import rotp.addons.softandwet.plunder.PlunderDirectEffects;
import rotp.addons.softandwet.plunder.PlunderEvents;
import rotp.addons.softandwet.plunder.PlunderedState;
import rotp.addons.softandwet.shooting.Shooting;
import rotp.addons.softandwet.shooting.ShootingPlace;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

@EventBusSubscriber(modid = SoftAndWetAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class SoftAndWetEvents {
    private SoftAndWetEvents() {}

    @SubscribeEvent
    public static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(SoftAndWetAddon.SOFT_AND_WET_ENTITY.get(), StandEntity.createAttributes().build());
    }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            PlunderEvents.registerPerception();
            Shooting.registerDamage();
            Encasement.register();
            BubbleLadders.register();
        });
    }

    @EventBusSubscriber(modid = SoftAndWetAddon.MOD_ID)
    public static final class Game {
        private Game() {}

        @SubscribeEvent
        public static void tick(EntityTickEvent.Post event) {
            if (!(event.getEntity() instanceof LivingEntity living)) {
                return;
            }
            if (living.hasData(SoftAndWetAddon.SHOOTING)) {
                if (living.level() instanceof ServerLevel) {
                    Shooting.tick(living);
                }
            }
            if (living instanceof StandEntity stand && stand.getType() == SoftAndWetAddon.SOFT_AND_WET_ENTITY.get()) {
                ShootingPlace.holdWhileShooting(stand);
            }
            if (living.isSprinting() && SoftAndWetAddon.hasSoftAndWet(living)) {
                var stand = StandPower.get(living).getSummonedStandEntity();
                var action = stand != null ? LivingComponentAction.getCurEntityAction(stand) : null;
                if (action != null && action.ability instanceof rotp.core.powersystem.ability.Ability ability
                        && "plunder_spread".equals(ability.name())) {
                    living.setSprinting(false);
                }
            }
        }

        @SubscribeEvent
        public static void login(PlayerEvent.PlayerLoggedInEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) {
                Shooting.sync(player);
                PlunderedState state = PlunderedState.get(player);
                if (!state.isEmpty()) {
                    SoftAndWetPayloads.sendPlundered(player, player, state);
                }
            }
        }

        @SubscribeEvent
        public static void track(PlayerEvent.StartTracking event) {
            if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof LivingEntity target) {
                PlunderedState state = PlunderedState.get(target);
                if (!state.isEmpty()) {
                    SoftAndWetPayloads.sendPlundered(player, target, state);
                }
                if (Shooting.isOn(target)) {
                    SoftAndWetPayloads.sendShootingPose(player, target, true);
                }
            }
        }

        @SubscribeEvent
        public static void changeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) {
                ServerLevel old = player.server.getLevel(event.getFrom());
                if (old != null) {
                    releaseOwnedIn(old, player.getUUID());
                }
                Shooting.close(player);
            }
        }

        public static void releaseOwnedIn(ServerLevel level, java.util.UUID owner) {
            BubbleVolleyAbility.owned(level, owner).forEach(PlunderBubbleEntity::pop);
            Shooting.bubbles(level, owner).forEach(CombatBubbleEntity::releaseInPlace);
            Shooting.goBeyondEntities(level, owner).forEach(GoBeyondEntity::discard);
            Encasement.popOwned(level, owner);
            BubbleLadders.clearOwned(level, owner);
        }

        @SubscribeEvent
        public static void nullify(StandNullificationEvent.Others event) {
            for (Entity entity : entities(event.getLevel())) {
                if (entity instanceof PlunderBubbleEntity bubble && !event.isCaster(bubble.ownerId())) {
                    var zone = bubble.getZone();
                    if (event.isInRange(bubble) || zone != null && event.isInRange(zone.center())) {
                        bubble.pop();
                    } else {
                        bubble.clearTargetWithin(event::isInRange);
                    }
                } else if (entity instanceof CombatBubbleEntity bubble && event.isInRange(bubble)
                        && !event.isCaster(bubble.ownerId())) {
                    bubble.releaseInPlace();
                } else if (entity instanceof GoBeyondEntity beyond && event.isInRange(beyond)
                        && !event.isCaster(beyond.ownerId())) {
                    beyond.discard();
                }
            }
            for (LivingEntity target : event.getLevel().getEntitiesOfClass(LivingEntity.class, event.getRegion())) {
                for (var entry : PlunderedState.get(target).entries()) {
                    if (!event.isCaster(entry.ownerId())) {
                        if (!(event.getLevel().getEntity(entry.bubbleId()) instanceof PlunderBubbleEntity bubble)
                                || !bubble.clearTargetWithin(event::isInRange)) {
                            PlunderDirectEffects.release(target, entry.kind(), entry.bubbleId());
                        }
                    }
                }
            }
            Encasement.onNullification(event);
            BubbleLadders.onNullification(event);
        }

        @SubscribeEvent
        public static void stop(ServerStoppingEvent event) {
            for (ServerLevel level : event.getServer().getAllLevels()) {
                for (Entity entity : entities(level)) {
                    switch (entity) {
                        case PlunderBubbleEntity bubble -> bubble.pop();
                        case CombatBubbleEntity bubble -> bubble.releaseInPlace();
                        case GoBeyondEntity beyond -> beyond.discard();
                        default -> { }
                    }
                }
            }
        }

        private static List<Entity> entities(ServerLevel level) {
            List<Entity> entities = new ArrayList<>();
            level.getAllEntities().forEach(entities::add);
            return entities;
        }
    }
}
