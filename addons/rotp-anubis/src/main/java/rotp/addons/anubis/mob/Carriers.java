package rotp.addons.anubis.mob;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import net.neoforged.neoforge.event.entity.living.MobDespawnEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.Dwelling;
import rotp.addons.anubis.api.SwordIdentity;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.dwelling.Dwellings;
import rotp.addons.anubis.flight.FlyingBlade;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.host.Hosts;
import rotp.addons.anubis.ledger.Sighting;
import rotp.addons.anubis.ledger.SpiritLedger;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.stand.StandNullificationEvent;

/**
 * Every creature that has the spirit's sword in its hand, however it came there. It has the blade out, always: in its scabbard the
 * sword has nobody. One the spirit takes is its own until they part; over any other it has no power. The sword is never lost with its
 * carrier: it stays with them as long as they live, and leaves them when they do not. Server thread only.
 */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID)
final class Carriers {
    /** Out of a hand that lets go of it the blade whirls so fast. */
    private static final double WHIRLS_UP_BLOCKS_PER_TICK = 0.25;
    private static final double WHIRLS_ASIDE_BLOCKS_PER_TICK = 0.08;

    /** By identity: when time is turned back, another creature with the same id takes the place of one. */
    private static final Set<Mob> CARRYING = Collections.newSetFromMap(new IdentityHashMap<>());
    /** Into whose hand it has come lately. Seen to between two ticks, when every grip has lived through the last one. */
    private static final Set<Mob> TO_SETTLE = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final List<Mob> LEFT = new ArrayList<>();

    private Carriers() {}

    /** It has the sword in its hand, drawn from now on; what else comes of it is found out before the next tick. */
    static void note(Mob mob) {
        bare(mob);
        CARRYING.add(mob);
        TO_SETTLE.add(mob);
    }

    private static void bare(Mob mob) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack sword = mob.getItemInHand(hand);
            if (Dwelling.of(sword) != null) {
                Hosts.kindOf(sword).setBare(sword, true);
            }
        }
    }

    private static boolean carries(Mob mob) {
        return Grips.handWithSpirit(mob) != null;
    }

    // -- How it comes into a hand -----------------------------------------------------------------------------------------

    /** Low: one whose way into the level has been barred is not here. */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof Mob mob && carries(mob)) {
            note(mob);
            if (mob instanceof Villager villager) {
                TakenVillager.quiet(level, villager);
            }
        }
    }

    /** A copy in which somebody only foresees what the creature will do says so too, and has no sword that needs looking after. */
    @SubscribeEvent
    static void onHandChanged(LivingEquipmentChangeEvent event) {
        if (event.getEntity() instanceof Mob mob && !mob.level().isClientSide() && event.getSlot().getType() == EquipmentSlot.Type.HAND
                && Dwelling.of(event.getTo()) != null && !EntitySimulations.isSimulated(mob)) {
            note(mob);
        }
    }

    /** After the grips. */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void onServerTick(ServerTickEvent.Pre event) {
        List.copyOf(LEFT).forEach(mob -> settleGone(event.getServer(), mob));
        LEFT.clear();
        DesertCarrier.setOutChosen();
        List.copyOf(TO_SETTLE).forEach(Carriers::settle);
        TO_SETTLE.clear();
        CARRYING.removeIf(Carriers::hasParted);
        Swordsman.endWhereItIsGone();
    }

    private static boolean hasParted(Mob mob) {
        if (!mob.isRemoved() && !carries(mob)) {
            // Whoever has taken it out of that hand has met the creature.
            DesertCarrier.met(mob);
            return true;
        }
        return mob.isRemoved();
    }

    private static void settle(Mob mob) {
        InteractionHand hand = mob.isRemoved() || !mob.isAlive() ? null : Grips.handWithSpirit(mob);
        ItemStack sword = hand == null ? ItemStack.EMPTY : mob.getItemInHand(hand);
        if (hand != null && Dwellings.settle(mob, sword)) {
            if (Grips.of(mob) == null && mob.level().getDifficulty() != Difficulty.PEACEFUL) {
                if (hadItLast(mob, SwordStacks.identity(sword))) {
                    Grips.resume(mob);
                } else if (Takers.canTake(mob)) {
                    Grips.takeUp(mob, hand, sword, true);
                }
            }
            // A copy of one that is awake in another hand has turned out to be steel by now.
            SwordIdentity identity = SwordStacks.identity(sword);
            if (Grips.of(mob) == null && identity != null) {
                SpiritLedger.get(mob.getServer()).alone(identity, Sighting.of(mob, sword));
            }
        }
        if (Grips.of(mob) != null) {
            Swordsman.begin(mob);
        } else if (mob instanceof Villager villager) {
            TakenVillager.wake(villager);
            if (hand != null) {
                // The spirit does not want them, or cannot in a peaceful world; and what they have in hand they lay away for good.
                fallOutOf(mob, hand);
            }
        }
    }

    /** Whether the sword had it before its chunk went or it came into another level: then that hold only goes on. */
    private static boolean hadItLast(Mob mob, SwordIdentity identity) {
        return mob.getUUID().equals(SpiritLedger.get(mob.getServer()).spirit().lastHolder(identity.part()));
    }

    // -- How it stays there -----------------------------------------------------------------------------------------------

    @SubscribeEvent
    static void onDespawn(MobDespawnEvent event) {
        Mob mob = event.getEntity();
        if (!CARRYING.contains(mob)) {
            return;
        }
        if (mob.level().getDifficulty() == Difficulty.PEACEFUL && !mob.getType().getCategory().isFriendly()) {
            // The game takes it out of the world now, and one nobody has met goes with its sword.
            if (!DesertCarrier.isUnmet(mob)) {
                letFall(mob);
            }
        } else if (!DesertCarrier.isUnmet(mob) || mob.level().hasNearbyAlivePlayer(mob.getX(), mob.getY(), mob.getZ(),
                mob.getType().getCategory().getDespawnDistance())) {
            event.setResult(MobDespawnEvent.Result.DENY);
        }
    }

    /** Into something else it would turn with empty hands. */
    @SubscribeEvent
    static void onConversion(LivingConversionEvent.Pre event) {
        if (event.getEntity() instanceof Mob mob && !mob.level().isClientSide() && carries(mob)) {
            event.setCanceled(true);
        }
    }

    /** The game asks this before a creature picks something up: a better sword would take the place of this one. */
    @SubscribeEvent
    static void onGriefing(EntityMobGriefingEvent event) {
        if (event.getEntity() instanceof Mob mob && !mob.level().isClientSide() && carries(mob)) {
            event.setCanGrief(false);
        }
    }

    // -- How it leaves it ------------------------------------------------------------------------------------------------

    /** Last, and only for a death that nothing has prevented. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof Mob mob && !mob.level().isClientSide()) {
            letFall(mob);
        }
    }

    /** A Stand nullification that reaches a creature the sword has frees it, as a death would. */
    @SubscribeEvent
    static void onNullified(StandNullificationEvent.Others event) {
        List<? extends LivingEntity> reached = event.isContact() ? event.getContactBodies()
                : event.getLevel().getEntitiesOfClass(Mob.class, event.getRegion(), LivingEntity::isAlive);
        for (LivingEntity body : reached) {
            if (body instanceof Mob mob && carries(mob) && Grips.of(mob) != null) {
                letFall(mob);
            }
        }
    }

    /**
     * The sword leaves the creature, whether it lives, dies or is gone: it whirls out of its hand and stands where it comes down.
     * Nothing when it has none.
     */
    static void letFall(Mob mob) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack sword = mob.getItemInHand(hand);
            if (Dwelling.of(sword) == null || SwordStacks.isLent(sword)) {
                continue;
            }
            DesertCarrier.met(mob);
            if (!Grips.holdsBare(mob, sword) || !Grips.disarm(mob, whirl(mob))) {
                // The spirit never had it, or its death has ended that already.
                fallOutOf(mob, hand);
            }
        }
    }

    /**
     * The spirit has gone out of the sword that this creature had it in, and let go of it: so does the hand, which would keep the steel
     * for good. Nothing when it is not there any more, or when the spirit still lives in it.
     *
     * @param sword the stack that was in its hand
     */
    static void letSteelFall(Mob mob, ItemStack sword) {
        for (InteractionHand hand : InteractionHand.values()) {
            if (!sword.isEmpty() && mob.getItemInHand(hand) == sword && Dwelling.of(sword) == null) {
                fallOutOf(mob, hand);
            }
        }
    }

    /** Whatever is in this hand, and whether it is anybody's home or not. */
    private static void fallOutOf(Mob mob, InteractionHand hand) {
        ItemStack sword = mob.getItemInHand(hand);
        mob.setItemInHand(hand, ItemStack.EMPTY);
        FlyingBlade.knockAway(mob, sword, whirl(mob));
    }

    private static Vec3 whirl(Mob mob) {
        return Vec3.directionFromRotation(0, mob.getRandom().nextFloat() * 360).scale(WHIRLS_ASIDE_BLOCKS_PER_TICK)
                .add(0, WHIRLS_UP_BLOCKS_PER_TICK, 0);
    }

    @SubscribeEvent
    static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel && event.getEntity() instanceof Mob mob && (DesertCarrier.isUnmet(mob) || carries(mob))) {
            LEFT.add(mob);
        }
    }

    /** A portal, or time turned back, puts the same creature into a level again at once: only now it is known whether it has gone. */
    private static void settleGone(MinecraftServer server, Mob mob) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(mob.getUUID()) != null) {
                return;
            }
        }
        if (DesertCarrier.isUnmet(mob)) {
            DesertCarrier.gone(mob);
        } else if (mob.getRemovalReason() == Entity.RemovalReason.DISCARDED || mob.getRemovalReason() == Entity.RemovalReason.KILLED) {
            // With any other reason it is saved with what it carries.
            letFall(mob);
        }
    }

    // -- Every tick -----------------------------------------------------------------------------------------------------

    /** In the creature's own ticks: whatever slows or stops those slows or stops the hand with the sword. */
    @SubscribeEvent
    static void onOwnTick(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof Mob mob && !CARRYING.isEmpty() && CARRYING.contains(mob)) {
            Swordsman.tick(mob);
        }
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        CARRYING.clear();
        TO_SETTLE.clear();
        LEFT.clear();
        DesertCarrier.forgetAll();
        Swordsman.forgetAll();
        TakenVillager.forgetAll();
    }
}
