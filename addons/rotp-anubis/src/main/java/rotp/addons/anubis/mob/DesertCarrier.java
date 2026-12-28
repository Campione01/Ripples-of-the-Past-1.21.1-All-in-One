package rotp.addons.anubis.mob;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Unit;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import org.slf4j.Logger;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.AnubisConfig;
import rotp.addons.anubis.api.Outcome;
import rotp.addons.anubis.dwelling.Dwellings;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.ground.GroundKeeper;
import rotp.addons.anubis.ledger.SpiritLedger;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.powersystem.standpower.StandUtil;

/**
 * The creature that brings the sword out of the desert: rarely, one at a time, and only while the spirit is still to be found.
 * Whoever fights it has found the spirit; if it goes before that, the spirit is nowhere again. Server thread only.
 */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID)
final class DesertCarrier {
    static final TagKey<EntityType<?>> OUT_OF_THE_DESERT = TagKey.create(Registries.ENTITY_TYPE, AnubisAddon.id("out_of_the_desert"));
    static final String STAND_BEARING_CREATURES = "rotp_mwp";
    /** That module leaves a creature alone that says it has had its chance of a Stand. */
    static final String HAD_ITS_CHANCE = STAND_BEARING_CREATURES + ":processed";
    private static final Logger LOGGER = LogUtils.getLogger();

    /** It is on its way into the level; the sword comes into its hand once it is there. */
    @Nullable
    private static Mob chosen;

    private DesertCarrier() {}

    /** Before Stand-Bearing Creatures gives out its Stands, which it does last. */
    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Mob mob)) {
            return;
        }
        if (event.loadedFromDisk()) {
            if (mob.hasData(MobSetup.UNMET)) {
                // Its chunk went before anybody had met it: it is gone, and the spirit may be with another one by now.
                event.setCanceled(true);
                mob.discard();
            }
        } else if (chosen == null && couldCarry(level, mob)
                && mob.getRandom().nextInt(AnubisConfig.settings().desertCreatureOneIn()) == 0) {
            mob.getPersistentData().putBoolean(HAD_ITS_CHANCE, true);
            chosen = mob;
        }
    }

    private static boolean couldCarry(ServerLevel level, Mob mob) {
        MobSpawnType how = mob.getSpawnType();
        return (how == MobSpawnType.NATURAL || how == MobSpawnType.PATROL) && mob.getType().is(OUT_OF_THE_DESERT)
                && AnubisConfig.settings().desertCreatureOneIn() > 0 && ModList.get().isLoaded(STAND_BEARING_CREATURES)
                && !mob.isBaby() && !mob.isPassenger() && !mob.isVehicle() && level.getDifficulty() != Difficulty.PEACEFUL
                && SpiritLedger.get(level.getServer()).mayAppear()
                && level.getBiome(mob.blockPosition()).is(Tags.Biomes.IS_DESERT) && level.canSeeSky(mob.blockPosition());
    }

    /** Between two ticks: the creature chosen in the last one gets its sword. */
    static void setOutChosen() {
        Mob mob = chosen;
        chosen = null;
        // Something may have kept it out of the level, or put it on a horse.
        if (mob != null && mob.isAlive() && !mob.isPassenger() && mob.level() instanceof ServerLevel level && level.getEntity(mob.getId()) == mob
                && SpiritLedger.get(level.getServer()).mayAppear()) {
            setOut(mob);
        }
    }

    /** It has the sword from now on, and with it the spirit is out there. Only while that {@link SpiritLedger#mayAppear}. */
    static void setOut(Mob mob) {
        mob.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        mob.setData(MobSetup.UNMET, Unit.INSTANCE);
        ItemStack sword = Dwellings.sendOut(mob);
        Outcome taken = Grips.takeUp(mob, InteractionHand.MAIN_HAND, sword, true);
        if (taken.done()) {
            Carriers.note(mob);
        } else {
            LOGGER.warn("{} did not take the sword out of the desert: {}", mob, taken);
            mob.removeData(MobSetup.UNMET);
            SpiritLedger.get(mob.getServer()).creatureGone(mob.getUUID());
        }
    }

    // -- Whether somebody has met it ---------------------------------------------------------------------------------------

    @SubscribeEvent
    static void onBlow(LivingDamageEvent.Post event) {
        LivingEntity struck = event.getEntity();
        boolean landed = event.getNewDamage() > 0 || event.getReduction(DamageContainer.Reduction.ABSORPTION) > 0;
        LivingEntity by = landed && !struck.level().isClientSide() ? CreatureBonds.attackOrigin(event.getSource()) : null;
        if (by instanceof Player && struck instanceof Mob mob) {
            met(mob);
        } else if (by instanceof Mob mob && StandUtil.getStandUser(struck) instanceof Player) {
            met(mob);
        }
    }

    /** The spirit may know them from before: then its blade meets their very first blow, and nothing more comes of that one. */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    static void onBlowTurnedAside(LivingIncomingDamageEvent event) {
        if (event.isCanceled() && event.getOriginalAmount() > 0 && event.getEntity() instanceof Mob mob
                && CreatureBonds.attackOrigin(event.getSource()) instanceof Player) {
            met(mob);
        }
    }

    /**
     * A player has fought it, or it is dead or has lost the sword: the spirit has been found for good. If it still has the sword, that
     * is where it was seen. Nothing for any other creature, and nothing twice.
     */
    static void met(Mob mob) {
        if (mob.hasData(MobSetup.UNMET)) {
            Dwellings.creatureMet(mob);
            mob.removeData(MobSetup.UNMET);
        }
    }

    /** It is in no level any more. Nothing when somebody had met it. */
    static void gone(Mob mob) {
        if (mob.hasData(MobSetup.UNMET)) {
            SpiritLedger.get(mob.getServer()).creatureGone(mob.getUUID());
            // Whoever turns time back may have taken it away and left its sword lying there.
            GroundKeeper.findOutAll();
        }
    }

    static boolean isUnmet(Entity being) {
        return being.hasData(MobSetup.UNMET);
    }

    static void forgetAll() {
        chosen = null;
    }
}
