package rotp.addons.twoh.overwrite.past;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.CorpseMiracles;
import rotp.addons.twoh.overwrite.HostileWrites;
import rotp.addons.twoh.overwrite.MobOrders;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.past.PastRefusal.Why;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.overwrite.Refusal.Code;
import rotp.core.api.stand.StandNullificationEvent;

/** Whom a mob is after: the rewrites that turn it on somebody else or on nobody, and what keeps it to them afterwards. */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
final class PastHunts {
    private PastHunts() {}

    /** A grudge it holds, or a hunt it was on. */
    static void plan(PastAsk ask, PastPlan plan) throws PastRefusal {
        if (!(ask.being() instanceof Mob mob)) throw new PastRefusal(Code.WRONG_TARGET);
        if (ask.present()) {
            now(ask, plan, mob);
            return;
        }
        boolean ofThePresent = ask.entry() == null;
        if (ofThePresent && !PastGrudge.canHold(mob)) throw new PastRefusal(Code.WRONG_TARGET);
        UUID oldFoe = oldFoe(ask).or(() -> ofThePresent ? hatedNow(ask, mob) : Optional.empty()).orElse(null);
        if (oldFoe == null && (!ofThePresent || ask.option() == PastOption.GRUDGE_NEVER)) throw new PastRefusal(Why.OVER);
        LivingEntity foe = switch (ask.option()) {
            case GRUDGE_OTHER, CHASE_OTHER -> ask.who();
            case GRUDGE_NEARBY -> nearestFoe(ask, mob, oldFoe);
            default -> null;
        };
        if (foe != null && (foe.getUUID().equals(oldFoe) || isNamed(ask, foe))) throw new PastRefusal(Code.ALREADY_EXISTS);
        if (!isOpen(mob, foe)) throw new PastRefusal(Code.PROTECTED);
        if (foe != null) mayTurn(mob, foe);
        one(ask, plan, mob, oldFoe, foe);
        if (!ask.together() || oldFoe == null) return;
        for (Mob other : near(mob)) {
            if (PastGrudge.of(other).isAgainst(oldFoe) && canTurn(other, foe)) one(ask.of(other, oldFoe), plan, other, oldFoe, foe);
        }
    }

    /** Whom it hates from now on, whoever that was before, and with it those of its kind around it. */
    private static void now(PastAsk ask, PastPlan plan, Mob mob) throws PastRefusal {
        LivingEntity foe = ask.who();
        Optional<UUID> before = hatedNow(ask, mob);
        if (foe == null && before.isEmpty()) throw new PastRefusal(Why.OVER);
        if (foe != null && PastGrudge.of(mob).isAgainst(foe.getUUID())) throw new PastRefusal(Code.ALREADY_EXISTS);
        if (!isOpen(mob, foe)) throw new PastRefusal(Code.PROTECTED);
        if (foe != null) mayTurn(mob, foe);
        one(ask, plan, mob, before.orElse(null), foe);
        if (!ask.together()) return;
        for (Mob other : mob.level().getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(PastGates.turnsWithinBlocks(ask.writer())),
                kin -> kin != mob && kin.getType() == mob.getType() && kin.isAlive() && canTurn(kin, foe)
                        && !HostileWrites.hasWholeCorpse(null, kin))) {
            PastAsk its = ask.alike(other);
            Optional<UUID> hated = hatedNow(its, other);
            if (foe == null ? hated.isPresent() : !PastGrudge.of(other).isAgainst(foe.getUUID())) {
                one(its, plan, other, hated.orElse(null), foe);
            }
        }
    }

    /** Whom it is after, or is said to be as long as nobody else came into its way. */
    private static Optional<UUID> hatedNow(PastAsk ask, Mob mob) {
        return PastGrudge.of(mob).foe().or(() -> holdsStill(ask) ? ask.standing().now().who().map(PastBeing::id) : Optional.empty());
    }

    /** Whether a rewrite of this line has it after that one already. */
    private static boolean isNamed(PastAsk ask, LivingEntity foe) {
        return holdsStill(ask) && ask.standing().now().who().filter(who -> who.id().equals(foe.getUUID())).isPresent();
    }

    /** @param oldFoe null when it was after nobody */
    private static void one(PastAsk ask, PastPlan plan, Mob mob, @Nullable UUID oldFoe, @Nullable LivingEntity foe) {
        plan.costs(PastRules.current().prices().ties().grudgeSouls() * PastPrice.weight(ask.writer(), mob) * ask.ageFactor())
                .says(ask, ask.fact().by(Optional.ofNullable(foe).map(PastBeing::of)), ask.entry() != null ? Optional.empty()
                        : Optional.of(oldFoe == null ? PastOption.GRUDGE_NEVER.fact() : PastPresent.grudge(ask.writer().server, oldFoe)));
        PastGrudge present = PastGrudge.of(mob);
        boolean isAfterThem = oldFoe != null && present.isAgainst(oldFoe) || ask.heldAgainst().filter(present::isAgainst).isPresent();
        if (foe != null || isAfterThem) plan.does(acts -> turn(acts, mob, foe, true));
        if (foe instanceof Player && foe != ask.writer()) plan.harms();
    }

    static void mayTurn(Mob mob, LivingEntity foe) throws PastRefusal {
        if (foe == mob) throw new PastRefusal(Code.WRONG_TARGET);
        if (CreatureBonds.isFriendlyFire(mob, foe)) throw new PastRefusal(Why.LOYAL);
        if (!mob.canAttack(foe)) throw new PastRefusal(Code.IMMUNE);
    }

    /** @param must whether the rewrite is about nothing else */
    static void turn(PastActs acts, Mob mob, @Nullable LivingEntity foe, boolean must) throws PastRefusal {
        acts.set(mob, PastFacets.GRUDGE, foe == null ? PastGrudge.NONE : PastGrudge.against(foe));
        if (must && foe != null && !PastGrudge.of(mob).isAgainst(foe.getUUID())) throw new PastRefusal(Code.PROTECTED);
    }

    private static Optional<UUID> oldFoe(PastAsk ask) {
        if (ask.entry() != null) return ask.otherId();
        return holdsStill(ask) ? oldFoe(ask.log(), ask.standing()) : PastGrudge.of((Mob) ask.being()).foe();
    }

    /** Whether the grudge that a rewrite gave it, or took from it, is the one it has. By now it may hate somebody new. */
    static boolean holdsStill(PastAsk ask) {
        if (ask.standing() == null) return false;
        Optional<UUID> present = ask.being() instanceof Mob mob ? PastGrudge.of(mob).foe() : Optional.empty();
        return ask.entry() != null || present.isEmpty() || present.equals(ask.standing().now().who().map(PastBeing::id));
    }

    /** Whom the mob was after before this rewrite. */
    private static Optional<UUID> oldFoe(PastLog log, PastRewrite rewrite) {
        PastEntry entry = rewrite.subject().key() == 0 ? null : log.entry(rewrite.subject().key());
        return (entry == null ? rewrite.was().flatMap(PastFact::who) : entry.other()).map(PastBeing::id);
    }

    private static LivingEntity nearestFoe(PastAsk ask, Mob mob, @Nullable UUID oldFoe) throws PastRefusal {
        double blocks = PastRules.current().reach().foeBlocks();
        LivingEntity nearest = null;
        for (LivingEntity near : mob.level().getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(blocks))) {
            boolean foe = near != mob && near != ask.writer() && near.isAlive() && !near.getUUID().equals(oldFoe)
                    && !(near instanceof Player player && (player.isCreative() || player.isSpectator()))
                    && (near instanceof Mob other ? PastGrudge.canHold(other) : near instanceof Player)
                    && StandNullificationEvent.standUserOf(near) == near && !CreatureBonds.isBondedTo(near, ask.writer().getUUID())
                    && !CreatureBonds.isFriendlyFire(mob, near) && mob.canAttack(near) && !near.getType().is(PastBodies.IMMUNE)
                    && !HostileWrites.hasWholeCorpse(ask.writer(), near);
            if (foe && (nearest == null || mob.distanceToSqr(near) < mob.distanceToSqr(nearest))) nearest = near;
        }
        if (nearest == null) throw new PastRefusal(Why.NO_FOE);
        return nearest;
    }

    /** The mobs around a being that can be taken in as well when its past is rewritten. */
    static List<Mob> near(LivingEntity being) {
        double blocks = PastRules.current().reach().kinBlocks();
        return being.level().getEntitiesOfClass(Mob.class, being.getBoundingBox().inflate(blocks),
                other -> other != being && other.isAlive() && !other.getType().is(PastBodies.IMMUNE)
                        && !HostileWrites.hasWholeCorpse(null, other));
    }

    /**
     * Those who hold it against somebody for the sake of a being that was hurt or killed: its own kind, the village, its
     * companions and those of the same owner.
     */
    static List<Mob> kin(LivingEntity around, Vec3 place, EntityType<?> type, Set<UUID> itsOwn, UUID oldFoe) {
        double blocks = PastRules.current().reach().kinBlocks();
        return around.level().getEntitiesOfClass(Mob.class, AABB.ofSize(place, 2 * blocks, 2 * blocks, 2 * blocks), mob -> {
            if (mob == around || !mob.isAlive() || mob.getType().is(PastBodies.IMMUNE) || !PastGrudge.of(mob).isAgainst(oldFoe)
                    || HostileWrites.hasWholeCorpse(null, mob)) return false;
            UUID owner = CreatureBonds.ownerOf(mob);
            return mob.getType() == type || isOfVillage(type) && isOfVillage(mob.getType()) || owner != null && itsOwn.contains(owner)
                    || itsOwn.contains(mob.getUUID());
        });
    }

    private static boolean isOfVillage(EntityType<?> type) {
        return type == EntityType.VILLAGER || type == EntityType.IRON_GOLEM;
    }

    /**
     * They turn as well, and their own pasts say so. That costs nothing more, and who cannot turn stays as they are.
     *
     * @param oldFoe null when they need not have been after the same one
     * @param foe null when they are after nobody from now on
     */
    static void turnKin(PastAsk ask, PastPlan plan, List<? extends Mob> kin, @Nullable UUID oldFoe, @Nullable LivingEntity foe) {
        PastFact now = foe == null ? PastOption.GRUDGE_NEVER.fact() : PastOption.GRUDGE_OTHER.fact().by(PastBeing.of(foe));
        for (Mob mob : kin) {
            if (plan.tells(mob) || !canTurn(mob, foe)) continue;
            Optional<PastFact> held = oldFoe == null ? PastPresent.grudge(mob) : Optional.of(PastPresent.grudge(ask.writer().server, oldFoe));
            plan.does(acts -> turn(acts, mob, foe, false)).says(mob, PastSubject.Live.GRUDGE.subject(), now, held);
        }
    }

    /** Whether the server and the mob's own nature let a write decide whom it is after. */
    private static boolean isOpen(Mob mob, @Nullable LivingEntity foe) {
        return (!BossLikeEntities.is(mob) || TwohConfig.allowBossCommands()) && !CorpseMiracles.protectsWill(mob)
                && MobOrders.canObey(mob, foe == null ? Handler.WILL_PACIFY : Handler.WILL_ENRAGE, "");
    }

    /** @param foe null when it would be after nobody */
    static boolean canTurn(Mob mob, @Nullable LivingEntity foe) {
        return isOpen(mob, foe) && (foe == null || mob != foe && !CreatureBonds.isFriendlyFire(mob, foe) && mob.canAttack(foe));
    }

    /** What its past says now holds on: the mob does not go back to the one it never hunted, until that one gives it a new reason. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void choosing(LivingChangeTargetEvent event) {
        LivingEntity target = event.getNewAboutToBeSetTarget();
        if (target == null || !(event.getEntity() instanceof Mob mob) || mob.level().isClientSide() || PastWatch.isQuiet()) return;
        PastLog log = PastLogs.rewritten(mob);
        if (log == null) return;
        log.forgetUndone(mob.getServer());
        LivingEntity prey = StandNullificationEvent.standUserOf(target);
        List<PastRewrite> rewrites = log.rewrites();
        Map<PastSubject, PastRewrite> newest = new HashMap<>();
        for (int i = rewrites.size() - 1; i >= 0; i--) {
            PastRewrite rewrite = rewrites.get(i);
            PastOption option = PastOption.of(rewrite.now().form());
            if (option == null || !option.turnsGrudge()) continue;
            newest.putIfAbsent(rewrite.subject(), rewrite);
            PastRewrite standing = newest.get(rewrite.subject());
            if (standing.now().who().filter(now -> now.id().equals(prey.getUUID())).isPresent()) return;
            LivingEntity instead = standing.now().who().map(now -> now.find(mob.getServer())).orElse(null);
            boolean isThere = instead != null && instead.level() == mob.level() && mob.canAttack(instead);
            Optional<UUID> oldFoe = oldFoe(log, rewrite);
            // Written where it hated nobody, it says whom it goes for before all others.
            boolean isFirst = rewrite == standing && rewrite.subject().key() == 0 && isThere;
            if (oldFoe.isPresent() ? !oldFoe.get().equals(prey.getUUID()) : !isFirst) continue;
            if (hasNewReason(mob, log, prey, standing)) return;
            if (isThere) event.setNewAboutToBeSetTarget(instead);
            else event.setCanceled(true);
            return;
        }
    }

    private static boolean hasNewReason(Mob mob, PastLog log, LivingEntity prey, PastRewrite rewrite) {
        return mob.getLastHurtByMob() == prey
                || log.newest(entry -> entry.kind() == PastKind.WOUND && entry.by(prey.getUUID()) && entry.until() > rewrite.gameTime()) != null;
    }
}
