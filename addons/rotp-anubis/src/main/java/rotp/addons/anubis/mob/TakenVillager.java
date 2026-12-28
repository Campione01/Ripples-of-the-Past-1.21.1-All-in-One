package rotp.addons.anubis.mob;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;

import com.google.common.collect.ImmutableList;
import com.mojang.datafixers.util.Pair;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.InteractWithDoor;
import net.minecraft.world.entity.ai.behavior.LookAtTargetSink;
import net.minecraft.world.entity.ai.behavior.MoveToTargetSink;
import net.minecraft.world.entity.ai.behavior.Swim;
import net.minecraft.world.entity.ai.gossip.GossipContainer;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.schedule.Activity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.grip.GripView;
import rotp.addons.anubis.grip.Grips;
import rotp.core.init.ModStatusEffects;

/**
 * A villager whom the sword has. Their own mind sleeps, and only the body still knows how to walk, swim and open doors. Nobody can
 * trade with them, and nobody is blamed for striking them; no blow kills them, for they come free with the last of their health.
 * One for each hold the sword has on a villager. Server thread only, except where it says otherwise.
 */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID)
final class TakenVillager {
    private static final float FREE_AT_HEALTH_SHARE = 0.2F;
    private static final int SAFE_WHEN_FREE_TICKS = 20;
    private static final int DAZED_WHEN_FREE_TICKS = 60;

    /** Which mind sleeps in whom. A villager who is loaded anew where they stand has another one afterwards, and it is awake. */
    private static final Map<Villager, Brain<Villager>> QUIET = new IdentityHashMap<>();

    private final Villager villager;
    private final Map<UUID, Object2IntMap<GossipType>> thoughtBefore = new HashMap<>();

    TakenVillager(ServerLevel level, Villager villager) {
        this.villager = villager;
        villager.getGossips().getGossipEntries().forEach((who, thoughts) -> thoughtBefore.put(who, new Object2IntOpenHashMap<>(thoughts)));
        quiet(level, villager);
    }

    // -- The mind ----------------------------------------------------------------------------------------------------------

    /**
     * The mind they have now falls asleep; nothing when it does already. Whoever is loaded with the sword gives up the work they have no
     * place for in their very first tick, so this comes before that.
     */
    static void quiet(ServerLevel level, Villager villager) {
        Brain<Villager> brain = villager.getBrain();
        if (QUIET.put(villager, brain) != brain) {
            brain.stopAll(level, villager);
            brain.removeAllBehaviors();
            brain.addActivity(Activity.CORE, theBodyAlone());
        }
    }

    private static ImmutableList<Pair<Integer, ? extends BehaviorControl<? super Villager>>> theBodyAlone() {
        return ImmutableList.of(Pair.of(0, new Swim(0.8F)), Pair.of(0, InteractWithDoor.create()), Pair.of(0, new LookAtTargetSink(45, 90)),
                Pair.of(1, new MoveToTargetSink()));
    }

    /** Whoever turns time back may have loaded them since their last tick. */
    @SubscribeEvent
    static void beforeTheyAct(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof Villager villager && villager.level() instanceof ServerLevel level && QUIET.containsKey(villager)) {
            quiet(level, villager);
        }
    }

    /** Their mind wakes up as it was; nothing when it is awake. */
    static void wake(Villager villager) {
        if (QUIET.remove(villager) != null && !villager.isRemoved() && villager.level() instanceof ServerLevel level) {
            villager.refreshBrain(level);
        }
    }

    // -- As long as it lasts -----------------------------------------------------------------------------------------------

    void tick() {
        forgive();
    }

    /** What they think of whoever has struck them since is what they thought before: it was the sword that was struck. */
    private void forgive() {
        GossipContainer gossips = villager.getGossips();
        gossips.getGossipEntries().forEach((who, thoughts) -> {
            Object2IntMap<GossipType> before = thoughtBefore.getOrDefault(who, new Object2IntOpenHashMap<>());
            for (GossipType grudge : new GossipType[] {GossipType.MINOR_NEGATIVE, GossipType.MAJOR_NEGATIVE}) {
                int more = thoughts.getInt(grudge) - before.getInt(grudge);
                if (more > 0) {
                    gossips.remove(who, grudge, more);
                }
            }
        });
    }

    /** The sword has left them. */
    void end() {
        forgive();
        wake(villager);
        if (villager.isAlive() && !villager.isRemoved()) {
            villager.addEffect(new MobEffectInstance(ModStatusEffects.STUN, DAZED_WHEN_FREE_TICKS, 0, false, false, true));
        }
    }

    static void forgetAll() {
        QUIET.clear();
    }

    // -- What happens to them ---------------------------------------------------------------------------------------------

    /** The blow that would leave them hardly anything makes them let go instead. */
    @SubscribeEvent
    static void onBlow(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof Villager villager) || villager.level().isClientSide() || Grips.of(villager) == null
                || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        float least = villager.getMaxHealth() * FREE_AT_HEALTH_SHARE;
        if (villager.getHealth() <= least) {
            villager.setHealth(least);
            villager.setData(MobSetup.LET_GO, villager.level().getGameTime());
            Carriers.letFall(villager);
        }
    }

    /** The last strokes at the sword must not hit whoever has just dropped it. */
    @SubscribeEvent
    static void onDanger(EntityInvulnerabilityCheckEvent event) {
        if (event.getEntity() instanceof Villager villager && !villager.level().isClientSide()
                && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY) && Grips.of(villager) == null
                && Takers.hasLetGoWithin(villager, SAFE_WHEN_FREE_TICKS)) {
            event.setInvulnerable(true);
        }
    }

    /** Both sides. The hand of the other does what it would do without somebody there: a shield still goes up. */
    @SubscribeEvent
    static void onSpokenTo(PlayerInteractEvent.EntityInteract event) {
        if (event.getTarget() instanceof Villager villager && GripView.of(villager) != null) {
            event.setCancellationResult(InteractionResult.PASS);
            event.setCanceled(true);
        }
    }
}
