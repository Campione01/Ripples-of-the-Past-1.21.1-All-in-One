package rotp.addons.stand_bearing_creatures.event;

import java.util.Map;
import java.util.WeakHashMap;

import rotp.core.JojoModConfig;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.init.ModEntityTypes;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import com.mojang.logging.LogUtils;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.command.MobPowerCommands;
import rotp.addons.stand_bearing_creatures.config.MobPowerConfig;
import rotp.addons.stand_bearing_creatures.entity.goal.ManualHeldInput;
import rotp.addons.stand_bearing_creatures.entity.goal.PlayerPowerMobGoal;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;
import rotp.addons.stand_bearing_creatures.mechanics.combo.ComboManager;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.addons.stand_bearing_creatures.util.NaturalStands;
import org.slf4j.Logger;

@EventBusSubscriber(modid = MobsWithPowersAddon.MOD_ID)
public final class MobPowerEvents {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation BABY_DAMAGE_ID = MobsWithPowersAddon.id("baby_stand_damage");
    private static final ResourceLocation BABY_SPEED_ID = MobsWithPowersAddon.id("baby_stand_speed");
    // a dropped disc counts as put out once it is in the world: a later drops listener (a realm's rule, a grave) may still
    // take it out of the drops, and a record for a disc that never came would keep its Stand out for good
    private static final Map<ItemEntity, Mob> DISCS_ON_THE_WAY = new WeakHashMap<>();
    private static final ResourceLocation BABY_REACH_ID = MobsWithPowersAddon.id("baby_stand_reach");
    private static boolean warnedMissingAdvancement;

    @SubscribeEvent
    public static void onAddReloadListeners(
            AddReloadListenerEvent event) {
        event.addListener(ComboManager.standReloadListener());
        event.addListener(ComboManager.playerPowerReloadListener());
    }

    @SubscribeEvent
    public static void onRegisterCommands(
            RegisterCommandsEvent event) {
        MobPowerCommands.register(event);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onEntityJoin(
            EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        if (event.getEntity() instanceof ItemEntity item) {
            Mob dropper = DISCS_ON_THE_WAY.remove(item);
            if (dropper != null) {
                StandDiscItem.markPutOut(dropper, item.getItem());
            }
            return;
        }
        if (event.getEntity() instanceof StandEntity stand) {
            // Clear only our old height penalties if a restored Stand still carries them.
            removeLegacyBabyModifiers(stand);
            if (MobPowerUtil.isStandEntityPowerEligible(stand)) {
                MobPowerUtil.attachPowers((LivingEntity) stand);
            }
            return;
        }
        if (!MobPowerUtil.isEligibleMob(event.getEntity())) {
            return;
        }
        Mob mob = (Mob) event.getEntity();
        MobPowerUtil.attachPowers(mob);
        addPowerGoals(mob);

        if (mob.getType() == ModEntityTypes.RPS_KID.get()) {
            if (MobPowerUtil.boyIIManFree(mob)) {
                MobPowerUtil.grantStand(
                        mob,
                        rotp.core.init.power.ModStands
                                .BOY_II_MAN
                                .get(),
                        true);
            }
            mob.getPersistentData().putBoolean(
                    MobPowerUtil.PROCESSED_TAG,
                    true);
            return;
        }

        CompoundTag data = mob.getPersistentData();
        if (MobPowerUtil.isGoldExperienceCreated(mob)) {
            return;
        }
        if (data.getBoolean(MobPowerUtil.PROCESSED_TAG)) {
            NaturalStands.cameBack(mob);
            return;
        }
        if (MobPowerUtil.hasStand(mob)) {
            // It has brought one: a pig that is struck is its zombified piglin before that one is here.
            data.putBoolean(MobPowerUtil.PROCESSED_TAG, true);
            NaturalStands.hadItsDraw(mob, null);
            return;
        }
        if (!MobPowerUtil.advancementGateOpen(
                event.getLevel().getServer())) {
            if (!warnedMissingAdvancement
                    && event.getLevel().getServer()
                            .getAdvancements()
                            .get(ResourceLocation.fromNamespaceAndPath(
                                    "jojo_ripples",
                                    "jojo/summon_stand"))
                            == null) {
                warnedMissingAdvancement = true;
                LOGGER.warn(
                        "The jojo_ripples:jojo/summon_stand advancement "
                                + "does not exist; configured mob Stand "
                                + "spawn rolls remain gated.");
            }
            return;
        }

        double chance = MobPowerConfig.PERCENTAGE_CHANCE_TO_GETTING_A_STAND_FOR_MOB.getAsDouble();
        ResourceLocation drawn = null;
        if (mob.getRandom().nextDouble() < chance / 100.0D) {
            if (MobPowerUtil.convertBabyVillager(mob) == null
                    && !MobPowerUtil.keptFromBoyIIMan(mob)) {
                StandType stand = MobPowerUtil.randomStand(
                        mob, MobStandSource.SPAWN);
                if (MobPowerUtil.grantStand(mob, stand, false)) {
                    drawn = stand.getId();
                    StandPower power = StandPower.get(mob);
                    if (power != null) {
                        power.setResolveLevel(
                                mob.getRandom().nextInt(4));
                    }
                }
            }
        }
        data.putBoolean(MobPowerUtil.PROCESSED_TAG, true);
        NaturalStands.hadItsDraw(mob, drawn);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onEntityTickPost(
            EntityTickEvent.Post event) {
        if (event.getEntity() instanceof LivingEntity living
                && !living.level().isClientSide()) {
            ManualHeldInput.tick(living);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDeath(LivingDeathEvent event) {
        // The client runs die() for a mob too (entity event 3); cleanup is
        // server state, as in onEntityLeave.
        if (!event.getEntity().level().isClientSide()
                && event.getEntity() instanceof Mob mob
                && MobPowerUtil.isEligibleMob(mob)) {
            MobPowerUtil.cleanup(mob);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof Mob mob)
                || mob.level().isClientSide()
                || !MobPowerUtil.isEligibleMob(mob)
                || !MobPowerConfig.DROP_STAND_DISC_FROM_MOBS.get()) {
            return;
        }
        JojoModConfig.Common coreConfig =
                JojoModConfig.getCommonConfigInstance(false);
        if (coreConfig.keepStandOnDeath.get()
                || coreConfig.dropStandDisc.get()) {
            return;
        }
        StandPower power = StandPower.get(mob);
        if (power == null || !power.hasPower()) {
            return;
        }
        power.getStandInstance().ifPresent(stand -> {
            ItemEntity drop = new ItemEntity(
                    mob.level(),
                    mob.getX(),
                    mob.getY(),
                    mob.getZ(),
                    StandDiscItem.withStand(stand));
            DISCS_ON_THE_WAY.put(drop, mob);
            event.getDrops().add(drop);
        });
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        DISCS_ON_THE_WAY.values().removeIf(mob -> mob.getServer() == event.getServer());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onEntityLeave(
            EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide()
                && event.getEntity() instanceof Mob mob
                && MobPowerUtil.isEligibleMob(mob)) {
            MobPowerUtil.cleanup(mob);
        }
    }

    private static void addPowerGoals(Mob mob) {
        boolean hasStandGoal = mob.goalSelector
                .getAvailableGoals()
                .stream()
                .anyMatch(wrapped ->
                        wrapped.getGoal()
                                instanceof StandPowerMobGoal);
        if (!hasStandGoal) {
            mob.goalSelector.addGoal(
                    1,
                    new StandPowerMobGoal(mob));
        }
        boolean hasPlayerPowerGoal = mob.goalSelector
                .getAvailableGoals()
                .stream()
                .anyMatch(wrapped ->
                        wrapped.getGoal()
                                instanceof PlayerPowerMobGoal);
        if (!hasPlayerPowerGoal) {
            mob.goalSelector.addGoal(
                    1,
                    new PlayerPowerMobGoal(mob));
        }
        if (mob instanceof PathfinderMob pathfinder
                && !CreatureBonds.isBonded(mob)
                && mob.targetSelector
                        .getAvailableGoals()
                        .stream()
                        .noneMatch(wrapped ->
                                wrapped.getGoal()
                                        instanceof HurtByTargetGoal)) {
            mob.targetSelector.addGoal(
                    1,
                    new HurtByTargetGoal(pathfinder));
        }
    }

    private static void removeLegacyBabyModifiers(StandEntity stand) {
        removeModifier(
                stand.getAttribute(Attributes.ATTACK_DAMAGE),
                BABY_DAMAGE_ID);
        removeModifier(
                stand.getAttribute(Attributes.ATTACK_SPEED),
                BABY_SPEED_ID);
        removeModifier(
                stand.getAttribute(
                        Attributes.ENTITY_INTERACTION_RANGE),
                BABY_REACH_ID);
    }

    private static void removeModifier(
            AttributeInstance attribute,
            ResourceLocation id) {
        if (attribute != null && attribute.hasModifier(id)) {
            attribute.removeModifier(id);
        }
    }

    private MobPowerEvents() {}
}
