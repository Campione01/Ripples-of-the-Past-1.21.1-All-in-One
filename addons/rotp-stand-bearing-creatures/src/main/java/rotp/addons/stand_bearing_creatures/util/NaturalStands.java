package rotp.addons.stand_bearing_creatures.util;

import java.util.EnumSet;
import java.util.Set;

import javax.annotation.Nullable;

import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureTurnedEvent;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.stand.AppearedStands;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.config.MobPowerConfig;

/**
 * naturalStandsAppearOnce: a Stand that nature has given to a wild creature comes to no other one in that world. From the
 * draw on the Stand is taken, and it goes on the world's list ({@link AppearedStands}) once the creature has really
 * appeared: a player came near, fought or killed it, it turned into another kind, has a name or stays for good. Until
 * then nobody has met it: gone, or in a place nobody has loaded, it gives its Stand up, and one that comes back to find
 * it taken has none, as has one whose Stand somebody else gets meanwhile. Only a wild creature's own draw as it comes into
 * the world counts here, not what an arrow, a disc, a command or a spawn egg does. The Stand nobody has met yet stands in
 * the creature's own data. With the setting off nothing is written on the list, and who is unmet is told all the same:
 * the core keeps such a creature's Stand from nobody. Server thread.
 */
@EventBusSubscriber(modid = MobsWithPowersAddon.MOD_ID)
public final class NaturalStands {
    private static final double MET_WITHIN_BLOCKS = 20.0D;
    private static final int LOOK_EVERY_TICKS = 20;
    /** The Stand nature gave the creature and nobody has met; {@link #NONE} for one that waits for nothing. */
    static final String UNMET_TAG = AppearedStands.UNMET_KEY;
    // told apart from a creature without the tag: that one had its draw before this rule, or while it was off
    private static final String NONE = "";
    private static final Set<MobSpawnType> BY_HAND = EnumSet.of(MobSpawnType.SPAWN_EGG, MobSpawnType.DISPENSER,
            MobSpawnType.BUCKET, MobSpawnType.COMMAND);

    private NaturalStands() {}

    /**
     * Whether that creature's draw leaves the Stand out because it has appeared; a null recipient stands for any wild
     * creature. Nature goes by the setting here, an Arrow by the core's.
     */
    public static boolean isHeldBack(@Nullable MinecraftServer server, @Nullable LivingEntity recipient, ResourceLocation stand,
            MobStandSource source) {
        if (server != null && source == MobStandSource.ARROW) {
            return AppearedStands.isKeptFromArrows(server, stand);
        }
        return server != null && source == MobStandSource.SPAWN && (recipient == null || isWild(recipient))
                && (AppearedStands.isNeverAgain(server, stand) || isOn() && AppearedStands.isListed(server, stand)
                        || isOneAtATime() && AppearedStands.isPlaceTaken(server, stand));
    }

    private static boolean isOneAtATime() {
        return isOn() || StandUniquenessApi.creaturesCount();
    }

    private static boolean isWild(LivingEntity creature) {
        return !(creature instanceof Mob mob) || !BY_HAND.contains(mob.getSpawnType()) && !CreatureBonds.isBonded(mob);
    }

    private static boolean isOn() {
        return MobPowerConfig.NATURAL_STANDS_APPEAR_ONCE.get();
    }

    /** The creature has had its draw as it came into the world, or has brought its Stand along ({@code drawn} null). */
    public static void hadItsDraw(Mob mob, @Nullable ResourceLocation drawn) {
        boolean natural = drawn != null && isWild(mob);
        mob.getPersistentData().putString(UNMET_TAG, natural ? drawn.toString() : NONE);
        if (natural) {
            goesOnUnmet(mob, drawn);
        }
    }

    /** A creature that had its draw earlier is in the world again. */
    public static void cameBack(Mob mob) {
        if (!mob.getPersistentData().contains(UNMET_TAG)) {
            // its Stand counts from now on; nothing tells an arrow's from nature's any more
            hadItsDraw(mob, standOf(mob));
            return;
        }
        ResourceLocation unmet = unmetStand(mob);
        if (unmet != null && !unmet.equals(standOf(mob))) {
            // it was left without it while it was away
            mob.getPersistentData().putString(UNMET_TAG, NONE);
        }
        // while a rewind puts the world back, whoever has the Stand by now may be about to go: the next look will tell
        else if (unmet != null && !WorldHistory.isApplying(mob.getServer())) {
            goesOnUnmet(mob, unmet);
        }
    }

    /** Nobody has met it, so nobody misses its Stand if another one has it by now or it is not to come any more. */
    private static void goesOnUnmet(Mob mob, ResourceLocation stand) {
        MinecraftServer server = mob.getServer();
        if (AppearedStands.isNeverAgain(server, stand)
                || isOn() && AppearedStands.isListedForAnother(server, stand, mob.getUUID())
                || !AppearedStands.takePlace(mob, stand, () -> goesWithout(mob)) && isOneAtATime()) {
            goesWithout(mob);
        }
    }

    private static void goesWithout(Mob mob) {
        mob.getPersistentData().putString(UNMET_TAG, NONE);
        MobPowerUtil.removeStand(mob);
    }

    @Nullable
    private static ResourceLocation unmetStand(Mob mob) {
        String stand = mob.getPersistentData().getString(UNMET_TAG);
        return stand.isEmpty() || EntitySimulations.isSimulated(mob) ? null : ResourceLocation.tryParse(stand);
    }

    @Nullable
    static ResourceLocation standOf(Mob mob) {
        StandPower power = StandPower.get(mob);
        return power != null && power.hasPower() ? power.getStandInstance().map(StandInstance::getStandId).orElse(null) : null;
    }

    private static void hasAppeared(Mob mob) {
        ResourceLocation stand = unmetStand(mob);
        if (stand != null) {
            mob.getPersistentData().putString(UNMET_TAG, NONE);
            if (isOn()) {
                AppearedStands.hasAppeared(mob, stand);
            }
            AppearedStands.hasBeenMet(mob, stand);
        }
    }

    private static void isGone(Mob mob) {
        ResourceLocation stand = unmetStand(mob);
        if (stand != null) {
            AppearedStands.givePlaceBack(mob, stand);
        }
    }

    private static boolean isNearAPlayer(Mob mob) {
        return mob.level().hasNearbyAlivePlayer(mob.getX(), mob.getY(), mob.getZ(), MET_WITHIN_BLOCKS);
    }

    @SubscribeEvent
    public static void onTick(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof Mob mob && mob.tickCount % LOOK_EVERY_TICKS == 0 && !mob.level().isClientSide()) {
            ResourceLocation stand = unmetStand(mob);
            if (stand == null) {
                return;
            }
            // a Stand that has left its creature goes on elsewhere
            if (isNearAPlayer(mob) || mob.hasCustomName() || mob.isPersistenceRequired() || !stand.equals(standOf(mob))) {
                hasAppeared(mob);
            }
            else {
                // its chunk may have been out of sight and back without the creature joining anew
                goesOnUnmet(mob, stand);
            }
        }
    }

    @SubscribeEvent
    public static void onBlow(LivingDamageEvent.Post event) {
        fought(event.getEntity(), CreatureBonds.attackOrigin(event.getSource()));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onBlowTurnedAside(LivingIncomingDamageEvent event) {
        if (event.isCanceled()) {
            fought(event.getEntity(), CreatureBonds.attackOrigin(event.getSource()));
        }
    }

    private static void fought(LivingEntity struck, @Nullable LivingEntity by) {
        if (struck.level().isClientSide()) {
            return;
        }
        if (struck instanceof Mob mob && by instanceof Player) {
            hasAppeared(mob);
        }
        else if (by instanceof Mob mob && StandUtil.getStandUser(struck) instanceof Player) {
            hasAppeared(mob);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof Mob mob && mob.level() instanceof ServerLevel level) {
            if (MobStandHistory.playerKill(level, event.getSource()) || isNearAPlayer(mob)) {
                hasAppeared(mob);
            }
            else {
                isGone(mob);
            }
        }
    }

    @SubscribeEvent
    public static void onTurned(CreatureTurnedEvent event) {
        if (event.getFrom() instanceof Mob mob) {
            hasAppeared(mob);
        }
    }

    /**
     * However it goes: as its chunk is unloaded this comes while the game has not said yet that it is removed. One that
     * only changes the dimension is there again right after.
     */
    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel && event.getEntity() instanceof Mob mob) {
            isGone(mob);
        }
    }
}
