package rotp.addons.twoh.overwrite.past;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.animal.MushroomCow;
import net.minecraft.world.entity.animal.MushroomCow.MushroomType;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.frog.Tadpole;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.ZombieVillager;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.inventory.HorseInventoryMenu;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.past.PastDeed.Cause;
import rotp.addons.twoh.overwrite.past.PastDeed.Converted;
import rotp.addons.twoh.overwrite.past.PastRefusal.Why;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.overwrite.Refusal.Code;

/** The rewrites of what a being was before it changed, and of how old it is. */
final class PastShapePlans {
    /** What can befall a being only in the shape that it has. */
    private static final Set<PastKind> OF_THE_SHAPE = EnumSet.of(PastKind.CONVERSION, PastKind.WOUND, PastKind.HEALING, PastKind.EFFECT,
            PastKind.CHASE, PastKind.CARE, PastKind.FALL);

    private PastShapePlans() {}

    /** What says that such a change never was. */
    static PastOption undone(Cause cause) {
        return switch (cause) {
            case BITTEN -> PastOption.CONVERSION_NEVER_BITTEN;
            case DROWNED -> PastOption.CONVERSION_NEVER_DROWNED;
            case STRUCK -> PastOption.CONVERSION_NEVER_STRUCK;
            case CHANGED, CURED, GROWN -> PastOption.CONVERSION_FORMER;
        };
    }

    static void conversion(PastAsk ask, PastPlan plan) throws PastRefusal {
        if (!(ask.being() instanceof Mob mob)) throw new PastRefusal(Code.WRONG_TARGET);
        Converted change = ask.entry() != null ? (Converted) ask.entry().deed()
                : PastPresent.converted(mob).orElseThrow(() -> new PastRefusal(Why.FORGOTTEN));
        PastOption undone = undone(change.cause());
        plan.says(ask, ask.fact(), ask.entry() == null ? Optional.of(PastPresent.conversion(change)) : Optional.empty());
        if (ask.option() == PastOption.CONVERSION_ALWAYS) {
            PastTiePlans.small(ask, plan);
            return;
        }
        if (ask.option() != undone) throw new PastRefusal(Code.WRONG_TARGET);
        // Its own record brings it back, and knows more than its past.
        if (ConversionService.concerns(ask.writer().server, mob.getUUID())) throw new PastRefusal(Why.OUTDONE);
        plan.costs(PastRules.current().prices().shapes().formerSouls() * PastPrice.weight(ask.writer(), mob))
                .undoes(line -> line.key() > ask.subject().key() && OF_THE_SHAPE.contains(line.kind()));
        if (change.cause() == Cause.STRUCK && change.body().isEmpty() && change.former().equals(PastShape.typeOf(mob))) {
            neverStruck(ask, plan, mob);
        } else {
            formerShape(ask, plan, mob, change);
        }
    }

    /** Lightning that made no other creature of it. */
    private static void neverStruck(PastAsk ask, PastPlan plan, Mob mob) throws PastRefusal {
        if (ask.entry() != null && ask.isOutdone()) throw new PastRefusal(Why.OUTDONE);
        switch (mob) {
            case Creeper creeper when creeper.isPowered() -> plan.does(acts -> acts.set(creeper, PastFacets.CHARGED, false));
            case MushroomCow cow -> {
                MushroomType former = cow.getVariant() == MushroomType.RED ? MushroomType.BROWN : MushroomType.RED;
                plan.does(acts -> acts.set(cow, PastFacets.COLOUR, former));
            }
            default -> throw new PastRefusal(Why.OVER);
        }
    }

    private static void formerShape(PastAsk ask, PastPlan plan, Mob mob, Converted change) throws PastRefusal {
        if (change.former().equals(PastShape.typeOf(mob))) throw new PastRefusal(Why.OVER);
        PastShape former = change.body().map(PastShape::of).orElse(mob instanceof ZombieVillager zombie ? PastShapes.villager(zombie) : null);
        if (former == null) throw new PastRefusal(Why.FORGOTTEN);
        if (BossLikeEntities.is(mob) || BossLikeEntities.is(former.kind())) PastGates.bossChanges(ask.writer());
        if (StandProof.carriesProtected(mob)) throw new PastRefusal(Why.CORPSE_PART);
        mayBeTouched(mob);
        if (!PastShapes.hasRoom(mob, former.kind())) throw new PastRefusal(Why.NO_ROOM);
        plan.does(acts -> {
            leavesThings(acts, mob, change.cause(), former);
            acts.turn(mob, former);
        });
        if (change.cause() != Cause.BITTEN) return;
        // They remember it like a cure that somebody else brought about.
        List<Villager> villagers = PastPresent.villagers(mob);
        plan.does(acts -> villagers.forEach(villager -> acts.opinion(villager, ask.writer().getUUID(), GossipType.MINOR_POSITIVE,
                GossipType.REPUTATION_CHANGE_PER_EVENT)));
    }

    private static void mayBeTouched(Mob mob) throws PastRefusal {
        if (mob instanceof AbstractVillager trader && trader.isTrading()) throw new PastRefusal(Why.BUSY);
    }

    /**
     * What it only has since it changed was never there. What it picked up stays on it, or lies on the ground when its former
     * kind wears nothing.
     */
    private static void leavesThings(PastActs acts, Mob mob, Cause cause, PastShape former) {
        boolean cameWithIt = cause != Cause.DROWNED && cause != Cause.CHANGED;
        boolean wearsNothing = former.kind().create(mob.level()) instanceof AgeableMob;
        if (mob instanceof AbstractVillager villager) {
            for (int i = 0; i < villager.getInventory().getContainerSize(); i++) acts.shed(villager, PastPockets.pocket(i));
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (mob instanceof AbstractVillager && slot.getType() == EquipmentSlot.Type.HAND) continue;
            if (cameWithIt && PastTiePlans.isItsOwn(mob, slot)) {
                acts.vanish(mob, slot);
            } else if (wearsNothing) {
                acts.shed(mob, slot);
            }
        }
    }

    static void age(PastAsk ask, PastPlan plan) throws PastRefusal {
        if (!(ask.being() instanceof Mob mob)) throw new PastRefusal(Code.WRONG_TARGET);
        if (ask.option() == PastOption.AGE_NOT_BRED) {
            if (!(mob instanceof AgeableMob ageable)) throw new PastRefusal(Code.WRONG_TARGET);
            if (ageable.getAge() <= 0) throw new PastRefusal(Why.OVER);
            plan.does(acts -> acts.set(mob, PastFacets.AGE, PastAge.GROWN));
        } else {
            boolean young = ask.option() == PastOption.AGE_YOUNG;
            if (!PastAge.canBecome(mob, young)) {
                throw new PastRefusal(PastAge.canBecome(mob, !young) ? Code.ALREADY_EXISTS : Code.WRONG_TARGET);
            }
            if (mob instanceof Frog || mob instanceof Tadpole) {
                metamorphosis(plan, mob, young ? EntityType.TADPOLE : EntityType.FROG);
            } else {
                if (young) carriesNothing(ask, plan, mob);
                plan.does(acts -> acts.set(mob, PastFacets.AGE, young ? PastAge.newborn(mob) : PastAge.GROWN));
            }
        }
        mayBeTouched(mob);
        plan.costs(PastRules.current().prices().shapes().ageSouls() * PastPrice.weight(ask.writer(), mob))
                .says(ask, ask.fact(), PastPresent.age(mob));
    }

    private static void metamorphosis(PastPlan plan, Mob mob, EntityType<? extends Mob> kind) throws PastRefusal {
        if (!PastShapes.hasRoom(mob, kind)) throw new PastRefusal(Why.NO_ROOM);
        plan.does(acts -> acts.turn(mob, PastShapes.fresh(mob, kind)));
    }

    /** A young one carries neither riders nor gear. */
    private static void carriesNothing(PastAsk ask, PastPlan plan, Mob mob) throws PastRefusal {
        if (StandProof.carriesProtected(mob)) throw new PastRefusal(Why.CORPSE_PART);
        if (mob.isVehicle()) {
            PastTiePlans.moves(ask, plan, mob.getPassengers());
            plan.does(acts -> acts.set(mob, PastFacets.RIDERS, List.of()));
        }
        if (mob instanceof AbstractHorse horse) {
            plan.does(acts -> {
                acts.writer().serverLevel().players().stream().filter(player -> player.containerMenu instanceof HorseInventoryMenu menu
                        && menu.getSlot(0).container == horse.getInventory()).toList().forEach(player -> player.closeContainer());
                PastTiePlans.shedGear(acts, horse);
            });
        }
    }
}
