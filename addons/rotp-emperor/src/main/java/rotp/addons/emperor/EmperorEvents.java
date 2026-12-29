package rotp.addons.emperor;

import java.util.ArrayList;
import java.util.List;

import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

import rotp.addons.emperor.entity.EmperorBulletEntity;
import rotp.addons.emperor.entity.EmperorStandEntity;
import rotp.addons.emperor.item.EmperorItem;
import rotp.addons.emperor.state.EmperorModeState;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber(modid = EmperorAddon.MOD_ID)
public final class EmperorEvents {
    private EmperorEvents() {}

    public static void registerAttributes(
            EntityAttributeCreationEvent event) {
        event.put(
                EmperorAddon.EMPEROR_STAND_ENTITY.get(),
                StandEntity.createAttributes().build());
    }

    @SubscribeEvent
    public static void onStandNullification(StandNullificationEvent.Others event) {
        List<EmperorBulletEntity> ending = new ArrayList<>();
        // The target may be in range while both Emperor and the shot are far away.
        for (Entity entity : event.getLevel().getAllEntities()) {
            if (entity.isRemoved()) {
                continue;
            }
            if (entity instanceof EmperorStandEntity stand && stand.hasTarget()) {
                LivingEntity user = stand.getUser();
                if (!event.isCaster(user)
                        && (event.isInRange(user) || event.isInRange(stand.getTargetEntity()))) {
                    stand.clearTarget();
                }
            } else if (entity instanceof EmperorBulletEntity bullet && bullet.hasGuidanceTarget()
                    && !event.isCastersOwn(bullet)) {
                LivingEntity shooter = StandNullificationEvent.standUserOf(bullet.getOwner());
                if (event.isInRange(shooter) || event.isInRange(bullet.getTargetEntity())) {
                    ending.add(bullet);
                }
            }
        }
        ending.forEach(Entity::discard);
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        EmperorItem.enforceOwnedGun(player);
        if (!player.level().isClientSide() && player.hasData(EmperorAddon.EMPEROR_MODE_STATE)) {
            EmperorAddon.modeState(player).flight().tick(player);
        }
    }

    @SubscribeEvent
    public static void onItemEntityJoin(
            EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide()
                && event.getEntity() instanceof ItemEntity itemEntity
                && itemEntity.getItem().is(
                        EmperorAddon.EMPEROR_ITEM.get())) {
            itemEntity.discard();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof Player player) {
            unsummonAndPurge(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerClone(PlayerEvent.Clone event) {
        Player player = event.getEntity();
        EmperorModeState state = EmperorAddon.modeState(player);
        state.copyFrom(EmperorAddon.modeState(event.getOriginal()));
        EmperorItem.purgeAll(event.getOriginal());
        EmperorItem.purgeAll(player);
        EmperorAddon.syncMode(player);
    }

    @SubscribeEvent
    public static void onPlayerLogin(
            PlayerEvent.PlayerLoggedInEvent event) {
        Player player = event.getEntity();
        EmperorItem.purgeAll(player);
        EmperorAddon.syncMode(player);
    }

    @SubscribeEvent
    public static void onPlayerRespawn(
            PlayerEvent.PlayerRespawnEvent event) {
        Player player = event.getEntity();
        EmperorItem.purgeAll(player);
        EmperorAddon.syncMode(player);
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(
            PlayerEvent.PlayerChangedDimensionEvent event) {
        Player player = event.getEntity();
        unsummonAndPurge(player);
        EmperorAddon.syncMode(player);
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            for (ServerPlayer player : level.players()) {
                if (player.hasData(EmperorAddon.EMPEROR_MODE_STATE)) {
                    EmperorAddon.modeState(player).flight().reset(player);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(
            PlayerEvent.PlayerLoggedOutEvent event) {
        unsummonAndPurge(event.getEntity());
    }

    private static void unsummonAndPurge(Player player) {
        if (player.level().isClientSide()) {
            return;
        }
        EmperorAddon.modeState(player).flight().reset(player);
        StandPower power = StandPower.get(player);
        if (power != null
                && power.getPowerType()
                        == EmperorAddon.THE_EMPEROR.get()) {
            EmperorAddon.THE_EMPEROR.get()
                    .forceUnsummon(player, power);
        } else {
            EmperorItem.purgeAll(player);
        }
        if (player instanceof ServerPlayer) {
            EmperorAddon.syncMode(player);
        }
    }
}
