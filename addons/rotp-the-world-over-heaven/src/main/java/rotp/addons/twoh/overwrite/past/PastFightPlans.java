package rotp.addons.twoh.overwrite.past;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.past.PastDeed.EffectLeft;
import rotp.addons.twoh.overwrite.past.PastDeed.EffectTook;
import rotp.addons.twoh.overwrite.past.PastDeed.Healed;
import rotp.addons.twoh.overwrite.past.PastDeed.Killed;
import rotp.addons.twoh.overwrite.past.PastDeed.Wound;
import rotp.addons.twoh.overwrite.past.PastRefusal.Why;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.overwrite.Refusal.Code;

/** The rewrites of wounds, healing, effects and kills. */
final class PastFightPlans {
    /** How long a kill still counts for a player who struck before. */
    private static final int KILL_CREDIT_TICKS = 100;
    /** As long as somebody still flies from a blast, or from what hit them in stopped time. */
    private static final int FLIGHT_TICKS = 20;

    /**
     * What is given back of something that took health.
     *
     * @param points what is paid for: they stay the same while it heals
     * @param any whether any of it is still missing
     */
    record Loss(double points, boolean any) {}

    private PastFightPlans() {}

    static void wound(PastAsk ask, PastPlan plan) throws PastRefusal {
        Wound wound = (Wound) ask.entry().deed();
        LivingEntity being = ask.being();
        if (ask.option() == PastOption.WOUND_NEVER) {
            Loss loss = giveBack(ask, plan, wound.health(), wound.golden());
            boolean rid = takeAwayWhatCameWithIt(being, wound, plan);
            if (!loss.any() && !rid) throw new PastRefusal(Why.HEALED);
            plan.costs(price(ask, loss)).says(ask, ask.fact());
            return;
        }
        double health = wound.health();
        double golden = wound.golden();
        double standing = undoStanding(ask, plan);
        switch (ask.option()) {
            case WOUND_HEAVIER -> {
                if (ask.own()) throw new PastRefusal(Code.WRONG_TARGET);
                strike(ask, plan, being, health + golden, standing);
                plan.says(ask, ask.fact());
            }
            case WOUND_BY -> {
                if (ask.otherId().filter(ask.who().getUUID()::equals).isPresent()) throw new PastRefusal(Code.ALREADY_EXISTS);
                var hurt = new ArrayList<>(List.of(ask));
                if (ask.together()) hurt.addAll(othersHurtByTheSame(ask));
                for (PastAsk one : hurt) blame(one, plan, ask.who());
                for (PastAsk one : hurt) blameByTheKin(one, plan, ask.who());
            }
            case WOUND_RETURNED -> {
                LivingEntity attacker = ask.other();
                if (attacker == ask.writer()) throw new PastRefusal(Code.WRONG_TARGET);
                giveBack(being, plan, health, golden, standing);
                takeAwayWhatCameWithIt(being, wound, plan);
                plan.costs(PastPrice.back(ask.writer(), being, health + golden) * ask.ageFactor())
                        .says(ask, ask.fact().by(ask.entry().other())).with(attacker);
                strike(ask, plan, attacker, health + golden, 0);
            }
            default -> throw new PastRefusal(Code.WRONG_TARGET);
        }
    }

    /** As if it had not lost this. */
    static Loss giveBack(PastAsk ask, PastPlan plan, double health, double golden) {
        LivingEntity being = ask.being();
        double standing = undoStanding(ask, plan);
        double back = giveBack(being, plan, health, golden, standing);
        boolean gilded = golden > 0 && being.getAbsorptionAmount() < being.getMaxAbsorption();
        return new Loss(health + golden, back > 0 || gilded || standing != 0);
    }

    static double price(PastAsk ask, Loss loss) {
        return PastPrice.back(ask.writer(), ask.being(), loss.points()) * ask.ageFactor();
    }

    /** What has just thrown it about does not any more. */
    static void endFlight(PastAsk ask, PastPlan plan) {
        LivingEntity being = ask.being();
        if (ask.now() - ask.entry().until() <= FLIGHT_TICKS) plan.does(acts -> PastTravel.halt(being));
    }

    /**
     * A rewrite over others starts from what happened, so the health that they gave and took goes back first.
     *
     * @return by how much that moves the health of this being, in points
     */
    private static double undoStanding(PastAsk ask, PastPlan plan) {
        Map<UUID, PastBack.Health> moved = new LinkedHashMap<>();
        for (PastRewrite rewrite : ask.log().rewrites()) {
            // What a rewrite of a former life moved, that life has taken along.
            if (!rewrite.subject().equals(ask.subject()) || rewrite.settled()) continue;
            for (PastBack.Health piece : rewrite.moved()) moved.merge(piece.being(), piece, PastBack.Health::plus);
        }
        for (PastBack.Health piece : moved.values()) {
            LivingEntity whose = PastBeing.find(ask.writer().server, piece.being());
            if (whose != null) plan.does(acts -> acts.health(whose, -piece.health(), -piece.golden()));
        }
        PastBack.Health own = moved.get(ask.being().getUUID());
        return own == null ? 0 : after(ask.being(), -own.health()) - ask.being().getHealth();
    }

    private static double after(LivingEntity being, double moved) {
        double health = being.getHealth();
        return Math.min(being.getMaxHealth(), Math.max(Math.min(1, health), health + moved));
    }

    /** @return how much of the health comes back: what has healed by itself does not come twice */
    private static double giveBack(LivingEntity being, PastPlan plan, double health, double golden, double moved) {
        double back = Math.min(health, being.getMaxHealth() - after(being, moved));
        plan.does(acts -> acts.health(being, back, golden));
        return back;
    }

    private static boolean takeAwayWhatCameWithIt(LivingEntity being, Wound wound, PastPlan plan) {
        boolean any = false;
        if (wound.fireTicks() > 0 && being.isOnFire()) {
            plan.does(acts -> acts.set(being, PastFacets.FIRE_TICKS, 0));
            any = true;
        }
        for (MobEffectInstance given : wound.effects()) {
            MobEffectInstance present = being.getEffect(given.getEffect());
            if (present == null || present.getAmplifier() > given.getAmplifier()) continue;
            plan.does(acts -> acts.effect(being, given.getEffect(), null));
            any = true;
        }
        return any;
    }

    /**
     * Takes health from somebody at the price of that much of a life.
     *
     * @param moved what its health moves by before
     */
    private static void strike(PastAsk ask, PastPlan plan, LivingEntity being, double wanted, double moved) {
        double points = LivingOverwriteHandlers.harmCap(being, wanted);
        if (being instanceof Player) plan.harms();
        // Its past goes with it, but the life that this took can still be given back.
        if (being instanceof Mob && PastActs.isDeadly(being, points - moved)) plan.at(being.blockPosition());
        plan.costs(PastPrice.taken(ask.writer(), being, points) * ask.ageFactor()).strikes(acts -> acts.strike(being, points));
    }

    /** Somebody else did it: the being holds it against that one now, and so does whoever counts the kill. */
    private static void blame(PastAsk ask, PastPlan plan, LivingEntity foe) throws PastRefusal {
        LivingEntity being = ask.being();
        plan.costs(PastRules.current().prices().ties().grudgeSouls() * PastPrice.weight(ask.writer(), being) * ask.ageFactor())
                .says(ask, ask.fact().by(PastBeing.of(foe)));
        if (foe instanceof Player && foe != ask.writer()) plan.harms();
        if (being instanceof Mob mob && PastGrudge.canHold(mob)) {
            if (CreatureBonds.isFriendlyFire(mob, foe)) throw new PastRefusal(Why.LOYAL);
            if (PastHunts.canTurn(mob, foe)) plan.does(acts -> PastHunts.turn(acts, mob, foe, false));
        }
        plan.does(acts -> {
            Player player = foe instanceof Player striker ? striker : null;
            being.setLastHurtByPlayer(player);
            being.lastHurtByPlayerTime = player == null ? 0 : KILL_CREDIT_TICKS;
            // A villager would think worse of them for each time this is called.
            if (!(being instanceof Villager)) being.setLastHurtByMob(foe);
        });
        UUID oldFoe = ask.heldAgainst().orElse(null);
        int gossip = GossipType.REPUTATION_CHANGE_PER_EVENT * ((Wound) ask.entry().deed()).blows();
        if (being instanceof Villager villager && oldFoe != null) {
            plan.does(acts -> passOn(acts, villager, GossipType.MINOR_NEGATIVE, gossip, oldFoe, foe));
        }
    }

    private static void blameByTheKin(PastAsk ask, PastPlan plan, LivingEntity foe) {
        LivingEntity being = ask.being();
        UUID oldFoe = ask.heldAgainst().orElse(null);
        if (oldFoe == null) return;
        PastHunts.turnKin(ask, plan, PastHunts.kin(being, being.position(), being.getType(), itsOwn(being), oldFoe), oldFoe, foe);
    }

    /** Everybody near whom the same one hurt last. */
    private static List<PastAsk> othersHurtByTheSame(PastAsk ask) throws PastRefusal {
        UUID attacker = ask.otherId().orElseThrow(() -> new PastRefusal(Why.GONE));
        return PastHunts.near(ask.being()).stream().filter(mob -> mob != ask.who() && !CreatureBonds.isFriendlyFire(mob, ask.who())
                && lastWoundBy(mob, attacker) != null).map(mob -> ask.of(mob, lastWoundBy(mob, attacker))).toList();
    }

    /** Its last wound, when this one gave it and nothing else was written of it; null otherwise. */
    @Nullable
    static PastEntry lastWoundBy(Mob mob, UUID attacker) {
        PastLog log = PastLogs.of(mob);
        PastEntry last = log == null ? null : log.newest(entry -> entry.kind() == PastKind.WOUND && entry.undoneBy().isEmpty());
        return last != null && last.by(attacker) && !log.isRewritten(last) ? last : null;
    }

    private static Set<UUID> itsOwn(LivingEntity being) {
        UUID owner = CreatureBonds.ownerOf(being);
        return owner == null ? Set.of(being.getUUID()) : Set.of(being.getUUID(), owner);
    }

    private static void passOn(PastActs acts, Villager villager, GossipType gossip, int most, UUID from, LivingEntity to) {
        int held = Math.min(most, PastActs.opinion(villager, from, gossip));
        if (held <= 0) return;
        acts.opinion(villager, from, gossip, -held);
        if (to instanceof Player) acts.opinion(villager, to.getUUID(), gossip, held);
    }

    static void healing(PastAsk ask, PastPlan plan) throws PastRefusal {
        Healed healed = (Healed) ask.entry().deed();
        LivingEntity being = ask.being();
        double points = healed.health();
        double standing = undoStanding(ask, plan);
        double present = being.getHealth() + standing;
        switch (ask.option()) {
            case HEALING_NEVER -> {
                if (ask.own()) throw new PastRefusal(Code.WRONG_TARGET);
                double taken = Math.min(points, present - Math.max(1, healed.before()));
                if (taken <= 0) throw new PastRefusal(Why.LOST_AGAIN);
                if (being instanceof Player) plan.harms();
                plan.costs(PastPrice.taken(ask.writer(), being, points) * ask.ageFactor())
                        .does(acts -> acts.health(being, -taken, 0)).says(ask, ask.fact());
            }
            case HEALING_MORE -> {
                double given = Math.min(points, being.getMaxHealth() - present);
                if (given <= 0) throw new PastRefusal(Why.HEALED);
                plan.costs(PastPrice.back(ask.writer(), being, points) * ask.ageFactor())
                        .does(acts -> acts.health(being, given, 0)).says(ask, ask.fact());
            }
            default -> throw new PastRefusal(Code.WRONG_TARGET);
        }
    }

    static void effect(PastAsk ask, PastPlan plan) throws PastRefusal {
        switch (ask.option()) {
            case EFFECT_NEVER -> {
                neverTook(ask, plan);
                if (ask.together()) {
                    for (PastEntry entry : ofTheSameSort(ask.being(), ask.log(), ask.entry())) neverTook(ask.of(ask.being(), entry), plan);
                }
            }
            case EFFECT_STILL -> stillThere(ask, plan);
            case EFFECT_TO_GIVER -> {
                MobEffectInstance present = present(ask);
                LivingEntity giver = ask.other();
                if (!CommonHooks.canMobEffectBeApplied(giver, present, ask.writer())) throw new PastRefusal(Code.IMMUNE);
                MobEffectInstance had = giver.getEffect(present.getEffect());
                if (had != null && had.getAmplifier() > present.getAmplifier()) throw new PastRefusal(Why.OUTDONE);
                if (giver instanceof Player && giver != ask.writer() && !present.getEffect().value().isBeneficial()) plan.harms();
                double souls = PastRules.current().prices().wounds().effectSouls() * ask.ageFactor();
                plan.costs(souls * (PastPrice.weight(ask.writer(), ask.being()) + PastPrice.weight(ask.writer(), giver)))
                        .does(acts -> acts.effect(ask.being(), present.getEffect(), null))
                        .does(acts -> acts.effect(giver, present.getEffect(), present))
                        .says(ask, ask.fact().by(ask.entry().other())).with(giver);
            }
            default -> throw new PastRefusal(Code.WRONG_TARGET);
        }
    }

    /** The effect of this entry as it is on the body now. */
    private static MobEffectInstance present(PastAsk ask) throws PastRefusal {
        if (!(ask.entry().deed() instanceof EffectTook took)) throw new PastRefusal(Code.WRONG_TARGET);
        MobEffectInstance present = ask.being().getEffect(took.effect().getEffect());
        if (present == null) throw new PastRefusal(Why.OVER);
        PastEntry newest = ask.log().newest(entry -> entry.deed() instanceof EffectTook later
                && later.effect().getEffect().equals(took.effect().getEffect()));
        if (present.getAmplifier() > took.effect().getAmplifier() || newest != ask.entry()) throw new PastRefusal(Why.OUTDONE);
        return new MobEffectInstance(present);
    }

    private static void neverTook(PastAsk ask, PastPlan plan) throws PastRefusal {
        MobEffectInstance present = present(ask);
        // To take a benefit from another player is no kindness.
        if (!ask.own() && ask.being() instanceof Player && present.getEffect().value().isBeneficial()) plan.harms();
        plan.costs(PastRules.current().prices().wounds().effectSouls() * PastPrice.weight(ask.writer(), ask.being()) * ask.ageFactor())
                .does(acts -> acts.effect(ask.being(), present.getEffect(), null)).says(ask, ask.fact());
    }

    /** The entries of the other effects of the same sort that are still on the body. */
    static List<PastEntry> ofTheSameSort(LivingEntity being, PastLog log, PastEntry one) {
        var sort = ((EffectTook) one.deed()).effect().getEffect().value().getCategory();
        var seen = new HashSet<>(Set.of(((EffectTook) one.deed()).effect().getEffect()));
        var same = new ArrayList<PastEntry>();
        for (PastEntry entry : log.entries().reversed()) {
            if (entry.deed() instanceof EffectTook took && took.effect().getEffect().value().getCategory() == sort
                    && !log.isRewritten(entry) && entry.undoneBy().isEmpty() && seen.add(took.effect().getEffect())) {
                MobEffectInstance present = being.getEffect(took.effect().getEffect());
                if (present != null && present.getAmplifier() <= took.effect().getAmplifier()) same.add(entry);
            }
        }
        return same;
    }

    private static void stillThere(PastAsk ask, PastPlan plan) throws PastRefusal {
        if (!(ask.entry().deed() instanceof EffectLeft gone)) throw new PastRefusal(Code.WRONG_TARGET);
        MobEffectInstance back = gone.effect();
        if (ask.being().hasEffect(back.getEffect())) throw new PastRefusal(Code.ALREADY_EXISTS);
        if (!CommonHooks.canMobEffectBeApplied(ask.being(), back, ask.writer())) throw new PastRefusal(Code.IMMUNE);
        var prices = PastRules.current().prices().wounds();
        double weight = PastPrice.weight(ask.writer(), ask.being());
        boolean benefit = back.getEffect().value().isBeneficial();
        ResourceLocation id = back.getEffect().unwrapKey().orElseThrow().location();
        plan.costs((benefit ? prices.benefitShare() * PastPrice.benefit(id.toString(), back.getAmplifier() + 1)
                : prices.effectSouls() * weight) * ask.ageFactor())
                .does(acts -> acts.effect(ask.being(), back.getEffect(), back)).says(ask, ask.fact());
        if (!benefit && !ask.own() && ask.being() instanceof Player) plan.harms();
    }

    static void kill(PastAsk ask, PastPlan plan) throws PastRefusal {
        Killed killed = (Killed) ask.entry().deed();
        PastBeing dead = ask.entry().other().orElseThrow(() -> new PastRefusal(Why.FORGOTTEN));
        switch (ask.option()) {
            case KILL_ALIVE -> {
                if (dead.find(ask.writer().server) != null) throw new PastRefusal(Why.ALIVE);
                // A player comes back in their own way.
                if (dead.player()) throw new PastRefusal(Code.WRONG_TARGET);
                PastBody body = killed.body().orElseThrow(() -> new PastRefusal(Why.FORGOTTEN));
                boolean ownFollower = body.owner().filter(ask.writer().getUUID()::equals).isPresent();
                PastBodies.mayReturn(ask.writer(), body, ownFollower);
                Vec3 landing = PastBodies.landing(body, ask.being());
                double souls = PastPrice.life(body, ownFollower);
                // Who is said to have killed it is whom it holds that against.
                LivingEntity blamed = ask.standingOption() != PastOption.KILL_BY ? null
                        : ask.standing().now().who().map(who -> who.find(ask.writer().server)).orElse(null);
                plan.costs(souls).at(BlockPos.containing(landing)).says(ask, ask.fact().by(dead)).does(acts -> {
                    LivingEntity back = acts.revive(body, landing, souls);
                    if (blamed != null && back instanceof Mob mob && blamed.level() == mob.level()) PastHunts.turn(acts, mob, blamed, false);
                });
            }
            case KILL_BY -> {
                LivingEntity foe = ask.who();
                if (foe.getUUID().equals(dead.id())) throw new PastRefusal(Code.WRONG_TARGET);
                plan.costs(PastRules.current().prices().ties().grudgeSouls() * PastPrice.weight(ask.writer(), ask.being()) * ask.ageFactor())
                        .says(ask, ask.fact().by(PastBeing.of(foe)));
                if (foe instanceof Player && foe != ask.writer()) plan.harms();
                blameForTheDead(ask, plan, dead, killed.body(), foe);
            }
            default -> throw new PastRefusal(Code.WRONG_TARGET);
        }
    }

    private static void blameForTheDead(PastAsk ask, PastPlan plan, PastBeing dead, Optional<PastBody> body, LivingEntity foe) {
        LivingEntity killer = ask.being();
        // The killer's own past does not name the killer.
        UUID oldFoe = ask.standingOption() == PastOption.KILL_BY ? ask.heldAgainst().orElseThrow() : killer.getUUID();
        Vec3 place = body.filter(kept -> kept.dimension().equals(killer.level().dimension())).map(PastBody::place).orElse(killer.position());
        var itsOwn = new HashSet<>(Set.of(dead.id()));
        body.flatMap(PastBody::owner).ifPresent(itsOwn::add);
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(dead.type());
        PastHunts.turnKin(ask, plan, PastHunts.kin(killer, place, type, itsOwn, oldFoe), oldFoe, foe);
        if (type != EntityType.VILLAGER) return;
        double blocks = PastRules.current().reach().kinBlocks();
        for (Villager villager : killer.level().getEntitiesOfClass(Villager.class, AABB.ofSize(place, 2 * blocks, 2 * blocks, 2 * blocks))) {
            plan.does(acts -> passOn(acts, villager, GossipType.MAJOR_NEGATIVE, GossipType.REPUTATION_CHANGE_PER_EVENT, oldFoe, foe));
        }
    }
}
