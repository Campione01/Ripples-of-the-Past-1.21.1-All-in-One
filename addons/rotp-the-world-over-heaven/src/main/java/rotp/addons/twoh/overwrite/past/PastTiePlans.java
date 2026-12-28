package rotp.addons.twoh.overwrite.past;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PlayerRideable;
import net.minecraft.world.entity.Saddleable;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.CorpseMiracles;
import rotp.addons.twoh.overwrite.MobOrders;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.past.PastDeed.Named;
import rotp.addons.twoh.overwrite.past.PastRefusal.Why;
import rotp.addons.twoh.overwrite.past.mixin.PastMobAccess;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.overwrite.Refusal.Code;

/** The rewrites of whose a being is, what it is called, whom it carries and who holds its lead. */
final class PastTiePlans {
    /** More than this only for what a mob picked up, and for what somebody made sure to drop. */
    private static final float OWN_THINGS_CHANCE = 1;

    private PastTiePlans() {}

    /** From the line that tells whose it is, or from the taming itself. */
    static void owner(PastAsk ask, PastPlan plan) throws PastRefusal {
        if (!(ask.being() instanceof Mob mob)) throw new PastRefusal(Code.WRONG_TARGET);
        LivingEntity master = ask.option().givesMaster() ? ask.who() : null;
        if (ask.isOutdone()) throw new PastRefusal(Why.OUTDONE);
        Optional<UUID> present = PastTies.masterOf(mob);
        if (present.equals(Optional.ofNullable(master).map(Entity::getUUID))) {
            throw ask.entry() != null && master == null ? new PastRefusal(Why.OVER) : new PastRefusal(Code.ALREADY_EXISTS);
        }
        // Who built or tamed it stays told when it is not theirs any more. Whose it is now has a line of its own.
        if (master != null && ask.option().kind() != PastKind.OWNER && ask.named().filter(master.getUUID()::equals).isPresent()) {
            throw new PastRefusal(Code.ALREADY_EXISTS);
        }
        if (PastTies.isSworn(mob)) throw new PastRefusal(Why.SWORN);
        if (CorpseMiracles.protectsWill(mob) || (master == null || PastOwner.takesAny(mob)) && !PastTies.canLetGo(mob)) {
            throw new PastRefusal(Code.PROTECTED);
        }
        plan.does(acts -> acts.set(mob, PastFacets.GRUDGE, PastGrudge.NONE));
        if (master != null) {
            mayBelongToSomebody(ask.writer(), mob);
        } else {
            if (StandProof.carriesProtected(mob)) throw new PastRefusal(Why.CORPSE_PART);
            plan.does(acts -> {
                if (!PastLeash.of(mob).isNone()) acts.untie(mob);
                shedGear(acts, mob);
            });
        }
        plan.does(acts -> acts.set(mob, PastFacets.OWNER, PastOwner.of(mob).now(mob, master)));
        // Kinds that cannot be tamed would vanish while their master is away.
        if (!PastOwner.takesAny(mob) && (master != null || staysOnlyByIt(ask.log(), mob))) {
            plan.does(acts -> acts.set(mob, PastFacets.STAYS, master != null));
        }
        plan.costs(PastRules.current().prices().ties().ownerSouls() * PastPrice.weight(ask.writer(), mob))
                .says(ask, ask.fact().by(Optional.ofNullable(master).map(PastBeing::of)),
                        shown(ask, ask.option().kind() == PastKind.ORIGIN ? PastPresent.origin(mob) : PastPresent.master(mob)));
        if (ask.entry() == null && ask.option() != PastOption.OWNER_NOBODY) {
            plan.undoes(line -> line.kind() == PastKind.TAMED && (master == null || !line.by(master.getUUID())));
        }
    }

    private static Optional<PastFact> shown(PastAsk ask, PastFact fact) {
        return ask.entry() == null ? Optional.of(fact) : Optional.empty();
    }

    /** Who can be made to obey can belong to somebody, and as many of them. */
    private static void mayBelongToSomebody(ServerPlayer writer, Mob mob) throws PastRefusal {
        if (BossLikeEntities.is(mob) && !TwohConfig.allowBossAllies() || !MobOrders.canObey(mob, Handler.WILL_ALLY, "")) {
            throw new PastRefusal(Code.PROTECTED);
        }
        if (PastTies.given(writer, mob) >= PastGates.mostOwned(writer)) throw new PastRefusal(Code.LIMIT_REACHED);
    }

    /** What its master put on it was never put on. A chest goes last, since what is in it needs it. */
    static void shedGear(PastActs acts, Mob mob) {
        if (!PastOwner.takesAny(mob)) return;
        if (mob instanceof AbstractHorse) acts.shed(mob, AbstractHorse.EQUIPMENT_SLOT_OFFSET);
        acts.shed(mob, LivingEntity.BODY_ARMOR_OFFSET);
        if (mob instanceof Allay) acts.shed(mob, LivingEntity.EQUIPMENT_SLOT_OFFSET);
        if (!(mob instanceof AbstractHorse horse)) return;
        for (int i = 0; i < horse.getInventory().getContainerSize() - 1; i++) acts.shed(horse, AbstractHorse.INVENTORY_SLOT_OFFSET + i);
        acts.shed(horse, AbstractHorse.CHEST_SLOT_OFFSET);
    }

    /** Whether only a rewrite that gave it to somebody keeps it from vanishing. */
    private static boolean staysOnlyByIt(PastLog log, Mob mob) {
        PastRewrite tie = log.tie();
        return tie != null && tie.now().who().isPresent() && mob.isPersistenceRequired() && !mob.hasCustomName() && mayVanish(log, mob);
    }

    static void name(PastAsk ask, PastPlan plan) throws PastRefusal {
        if (!(ask.being() instanceof Mob mob)) throw new PastRefusal(Code.WRONG_TARGET);
        if (ask.isOutdone()) throw new PastRefusal(Why.OUTDONE);
        PastFact now = ask.fact();
        if (ask.option() == PastOption.NAME_NONE) {
            if (!mob.hasCustomName()) throw new PastRefusal(Why.OVER);
            plan.does(acts -> acts.set(mob, PastFacets.NAME, Optional.empty()));
            if (PastTies.masterOf(mob).isEmpty() && mayVanish(ask.log(), mob)) plan.does(acts -> acts.set(mob, PastFacets.STAYS, false));
            plan.undoes(line -> line.deed() instanceof Named && line != ask.entry());
        } else {
            String chosen = StringUtil.filterText(ask.name());
            if (chosen.isBlank() || chosen.length() > AnvilMenu.MAX_NAME_LENGTH) throw new PastRefusal(Code.WRONG_TARGET);
            if (mob.hasCustomName() && mob.getCustomName().getString().equals(chosen)) throw new PastRefusal(Code.ALREADY_EXISTS);
            Component name = Component.literal(chosen);
            plan.does(acts -> acts.set(mob, PastFacets.STAYS, true)).does(acts -> acts.set(mob, PastFacets.NAME, Optional.of(name)));
            now = now.thing(name);
        }
        small(ask, plan).says(ask, now, shown(ask, PastPresent.name(mob)));
    }

    /** Whether a mob would vanish like any other of its kind, had it no name and no master. */
    private static boolean mayVanish(PastLog log, Mob mob) {
        Optional<Named> first = log.entries().stream().map(PastEntry::deed).filter(Named.class::isInstance).map(Named.class::cast).findFirst();
        MobSpawnType origin = mob.getSpawnType();
        if (first.map(Named::stayed).orElse(origin == null || origin == MobSpawnType.STRUCTURE || origin == MobSpawnType.CONVERSION)) return false;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (!mob.getItemBySlot(slot).isEmpty() && !isItsOwn(mob, slot)) return false;
        }
        return true;
    }

    /** Whether it did not pick up what it has there. */
    static boolean isItsOwn(Mob mob, EquipmentSlot slot) {
        return ((PastMobAccess) mob).twoh$dropChance(slot) <= OWN_THINGS_CHANCE;
    }

    static PastPlan small(PastAsk ask, PastPlan plan) {
        return plan.costs(PastRules.current().prices().ties().smallSouls() * PastPrice.weight(ask.writer(), ask.being()));
    }

    static void riding(PastAsk ask, PastPlan plan) throws PastRefusal {
        if (!(ask.being() instanceof Mob mob)) throw new PastRefusal(Code.WRONG_TARGET);
        LivingEntity who = ask.who();
        switch (ask.option()) {
            case RIDING_NO_ONE -> {
                if (!mob.isVehicle()) throw new PastRefusal(Why.OVER);
                seat(ask, plan, mob, Optional.empty());
            }
            case RIDING_BY -> {
                if (!canCarry(mob)) throw new PastRefusal(Code.WRONG_TARGET);
                if (who.getVehicle() == mob) throw new PastRefusal(Code.ALREADY_EXISTS);
                if (!who.closerThan(mob, PastRules.current().reach().seatBlocks())) throw new PastRefusal(Code.OUT_OF_REACH);
                seat(ask, plan, mob, Optional.of(who));
            }
            case LEASH_UNTIED -> {
                if (PastLeash.of(mob).isNone()) throw new PastRefusal(Why.OVER);
                plan.does(acts -> acts.untie(mob)).says(ask, ask.fact(), Optional.of(PastPresent.leash(mob)));
            }
            case LEASH_BY -> {
                PastLeash held = PastLeash.heldBy(who);
                if (!mob.canBeLeashed()) throw new PastRefusal(Code.WRONG_TARGET);
                if (PastLeash.of(mob).equals(held)) throw new PastRefusal(Code.ALREADY_EXISTS);
                if (!who.closerThan(mob, Leashable.LEASH_TOO_FAR_DIST)) throw new PastRefusal(Code.OUT_OF_REACH);
                plan.does(acts -> {
                    acts.set(mob, PastFacets.LEASH, held);
                    if (!PastLeash.of(mob).equals(held)) throw new PastRefusal(Code.PROTECTED);
                }).says(ask, ask.fact().by(PastBeing.of(who)), Optional.of(PastPresent.leash(mob)));
            }
            default -> throw new PastRefusal(Code.WRONG_TARGET);
        }
        small(ask, plan);
    }

    static boolean canCarry(Mob mob) {
        return !mob.isBaby() && (mob.isVehicle() || mob instanceof PlayerRideable || mob instanceof Saddleable);
    }

    private static void seat(PastAsk ask, PastPlan plan, Mob mob, Optional<LivingEntity> rider) {
        List<UUID> riders = rider.map(Entity::getUUID).stream().toList();
        plan.does(acts -> {
            acts.set(mob, PastFacets.RIDERS, riders);
            if (!PastFacets.RIDERS.read(mob).equals(riders)) throw new PastRefusal(Code.PROTECTED);
        }).says(ask, ask.fact().by(rider.map(PastBeing::of)), Optional.of(PastPresent.rider(mob)));
        var moved = new ArrayList<>(mob.getPassengers());
        rider.ifPresent(moved::add);
        moves(ask, plan, moved);
    }

    /** A player among those who have to get on or off has to be there, and may not want it. */
    static void moves(PastAsk ask, PastPlan plan, List<Entity> riders) {
        for (Entity somebody : riders) {
            if (!(somebody instanceof Player player)) continue;
            plan.with(player);
            if (player != ask.writer()) plan.harms();
        }
    }
}
