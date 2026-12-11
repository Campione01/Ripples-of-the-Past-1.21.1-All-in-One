package rotp.addons.stand_bearing_creatures.entity.tactic;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.entity.player.Player;
import rotp.addons.stand_bearing_creatures.entity.tactic.FriendlySupportLineup.Entry;
import rotp.core.api.creature.Bond;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.OwnerCombatMemory;
import rotp.core.api.creature.Relation;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.stand.StandSlots;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class FriendlyStandSupport {
    private static final int REPEAT_TICKS = 8 * 20;
    private static final int CALM_DISPLAY_TICKS = 50;
    private static final int RECOVERY_DISPLAY_TICKS = 20;
    private static final double THREAT_RANGE = 6.0D;
    private static final double SEARCH_RANGE = 10.0D;
    private static final int EMERGENCY = 1;
    private static final int OWNER = 2;
    private static final int ALLY = 3;
    private static final int SELF = 4;
    private static final float RESERVE = 0.20F;

    private final Mob mob;
    private final FriendlySupportCombat combatState = new FriendlySupportCombat();
    private final FriendlySupportLineup lineup;
    private final FriendlySupportRecovery recovery;

    public FriendlyStandSupport(Mob mob) {
        this.mob = mob;
        lineup = new FriendlySupportLineup(mob);
        recovery = new FriendlySupportRecovery(mob);
    }

    public boolean hasSupportPower(@Nullable StandPower main) {
        if (!CreatureBonds.isBonded(mob)) {
            return false;
        }
        if (Kind.of(main) != null) {
            return true;
        }
        return StandSlots.powers(mob).stream().anyMatch(power -> Kind.of(power) != null);
    }

    public boolean replacesNativeTactic(StandPower power) {
        return supportOnly(power) && CreatureBonds.isBonded(mob);
    }

    static boolean supportOnly(StandPower power) {
        Kind kind = Kind.of(power);
        return kind != null && kind.supportOnly();
    }

    public void advance() {
        if (!hasSupportPower(StandPower.get(mob))) {
            lineup.clearManifestation();
            combatState.clearThreatSample();
        }
        else {
            lineup.advance();
        }
        if (CreatureBonds.isBonded(mob)) {
            recovery.reconcile(lineup);
        }
    }

    public void onDenied() {
        lineup.clearSelection();
    }

    public boolean holdsCombatPick() {
        return lineup.barraging() && CreatureBonds.isBonded(mob);
    }

    public boolean keepsSummoned(StandPower power) {
        return hasSupportPower(StandPower.get(mob)) && (lineup.actionKeepsOut(power)
                || combatState.inCombat(mob.level().getGameTime())
                || supportOnly(power) && recovery.recallPending(power) && lineup.recallProtected(power));
    }

    public boolean blocksNativeSummon(StandPower power) {
        return hasSupportPower(StandPower.get(mob)) && !lineup.mayHandoff(power, nativeEntry(power), false);
    }

    public void prepareNative(StandPower power, BooleanSupplier summon) {
        if (!hasSupportPower(StandPower.get(mob))) {
            if (!power.isSummoned()) {
                summon.getAsBoolean();
            }
            return;
        }
        if (!FriendlySupportLineup.manifested(power)) {
            lineup.handoff(power, nativeEntry(power), false, 0, () -> manifestForCombat(power, summon));
        }
    }

    private boolean manifestForCombat(StandPower power, BooleanSupplier summon) {
        if (!MobStandAI.maySummon(mob, power)) {
            return false;
        }
        if (!power.isSummoned()) {
            return summon.getAsBoolean();
        }
        StandEntity stand = power.getSummonedStandEntity();
        if (stand == null || !stand.isAlive()) {
            return false;
        }
        if (FriendlySupportLineup.unsummoning(stand)) {
            stand.stopRetraction();
        }
        return true;
    }

    private Entry nativeEntry(StandPower power) {
        return lineup.resumesManagedSupport(power) ? Entry.COMBAT_RETURN : Entry.NATIVE;
    }

    public boolean think(StandPower main, @Nullable LivingEntity standTarget) {
        if (!(mob.level() instanceof ServerLevel level) || MobStandAI.think(mob) != MobStandAI.Think.PRESS) {
            return false;
        }
        Bond bond = CreatureBonds.bondOf(mob);
        if (bond == null) {
            return false;
        }
        advance();
        if (lineup.barraging()) {
            return true;
        }
        List<StandPower> slots = StandSlots.powers(mob);
        if (slots.stream().noneMatch(power -> Kind.of(power) != null)) {
            return false;
        }
        long now = level.getGameTime();
        var owner = CreatureBonds.ownerEntity(level, bond.owner());
        var bounds = mob.getBoundingBox().inflate(SEARCH_RANGE);
        boolean shieldAvailable = slots.stream().anyMatch(power -> Kind.of(power) == Kind.CREAM_STARTER);
        boolean ownerInShieldRange = shieldAvailable && owner != null && within(owner, Kind.CREAM_STARTER.range);
        if (ownerInShieldRange) {
            bounds = bounds.minmax(owner.getBoundingBox().inflate(THREAT_RANGE));
        }
        List<LivingEntity> nearby = level.getEntitiesOfClass(LivingEntity.class, bounds,
                entity -> entity.isAlive() && !(entity instanceof StandEntity)
                        && (within(entity, SEARCH_RANGE) || ownerInShieldRange && withinThreatRange(entity, owner)));
        Set<UUID> friends = nearby.stream()
                .filter(entity -> entity instanceof ServerPlayer && within(entity, SEARCH_RANGE))
                .filter(player -> CreatureBonds.relationUnder(bond, mob, player) == Relation.FRIEND)
                .map(LivingEntity::getUUID).collect(Collectors.toUnmodifiableSet());
        boolean threatened = false;
        boolean shieldThreat = false;
        for (LivingEntity entity : nearby) {
            if (!(entity instanceof Mob enemy) || friendly(enemy, bond, friends)) {
                continue;
            }
            LivingEntity target = body(enemy.getTarget());
            boolean targetsAlly = target != null && friendly(target, bond, friends);
            threatened |= targetsAlly && within(enemy, SEARCH_RANGE);
            if (shieldAvailable && withinThreatRange(enemy, owner)
                    && (enemy instanceof Creeper creeper && creeper.getSwellDir() > 0
                            || enemy instanceof Ravager ravager && targetsAlly && approaching(ravager, owner)
                            || owner != null && target == owner && BossLikeEntities.is(enemy))) {
                shieldThreat = true;
            }
        }
        boolean combat = combatState.update(mob, owner, threatened, now);
        boolean followUp = combatState.followsUp(now) && owner != null
                && (health(owner) < 0.90F || hungry(owner) || FriendlySupportEffects.hasHarmfulEffect(owner));
        var scene = new Situation(bond, owner, friends, combat, followUp, shieldThreat,
                FriendlySupportCombat.ownerTarget(owner, now), FriendlySupportCombat.targetId(standTarget), now);

        ServerPlayer chefOwner = !combat && owner instanceof ServerPlayer player && within(player, SEARCH_RANGE)
                && slots.stream().anyMatch(power -> Kind.of(power) == Kind.PEARL_JAM) ? player : null;
        boolean alreadyServed = chefOwner != null && FriendlySupportMeals.alreadyServed(chefOwner);
        BooleanSupplier dish = chefOwner != null && !alreadyServed ? FriendlySupportMeals.prepare(mob, chefOwner) : null;
        List<SupportSlot> ready = readySlots(slots, scene, dish != null);
        if (ready.isEmpty()) {
            return false;
        }
        StandPower current = lineup.current();
        List<LivingEntity> patients = patients(nearby, scene);
        Meal meal = meal(chefOwner, alreadyServed, patients, dish);
        Treatment best = choose(ready, current, patients, scene, meal);
        if (best == null || !perform(best, scene)) {
            return false;
        }
        if (best.target() == owner && followUp) {
            combatState.markFollowedUp();
        }
        return true;
    }

    private boolean withinThreatRange(LivingEntity enemy, @Nullable LivingEntity owner) {
        return within(enemy, THREAT_RANGE)
                || owner != null && owner.distanceToSqr(enemy) <= THREAT_RANGE * THREAT_RANGE;
    }

    private static boolean approaching(Ravager ravager, @Nullable LivingEntity owner) {
        return owner != null && ravager.getDeltaMovement().multiply(1, 0, 1)
                .dot(owner.position().subtract(ravager.position())) > 0;
    }

    private List<LivingEntity> patients(List<LivingEntity> nearby, Situation scene) {
        List<LivingEntity> patients = new ArrayList<>();
        for (LivingEntity entity : nearby) {
            if (within(entity, SEARCH_RANGE) && eligible(entity, scene)) {
                patients.add(entity);
            }
        }
        if (!nearby.contains(mob) && eligible(mob, scene)) {
            patients.add(mob);
        }
        LivingEntity owner = scene.owner();
        if (owner != null && !nearby.contains(owner) && within(owner, SEARCH_RANGE) && eligible(owner, scene)) {
            patients.add(owner);
        }
        return patients;
    }

    private static Meal meal(@Nullable ServerPlayer owner, boolean alreadyServed, List<LivingEntity> patients,
            @Nullable BooleanSupplier dish) {
        if (owner == null || alreadyServed || !patients.contains(owner)
                || !(health(owner) < 0.85F || hungry(owner) || FriendlySupportEffects.removableEffect(owner) != null)) {
            return Meal.NOT_NEEDED;
        }
        return new Meal(true, dish);
    }

    private List<SupportSlot> readySlots(List<StandPower> slots, Situation scene, boolean canCook) {
        List<SupportSlot> ready = new ArrayList<>();
        for (StandPower power : slots) {
            Kind kind = Kind.of(power);
            if (kind == null) {
                continue;
            }
            float ratio = power.isStaminaInfinite() || power.getMaxStamina() <= 0 ? 1 : power.getStaminaRatio();
            if (kind.supportOnly()) {
                int ordinary = kind.cost(scene.combat(), false, false, canCook && kind == Kind.PEARL_JAM);
                int emergency = kind.cost(scene.combat(), true, false, canCook && kind == Kind.PEARL_JAM);
                recovery.evaluate(power, ratio, pays(power, ordinary, RESERVE), pays(power, emergency, 0), lineup);
            }
            if ((!kind.supportOnly() || recovery.permits(power, true)) && TacticCooldowns.ready(mob, kind.casterKey)
                    && (FriendlySupportLineup.manifested(power) || MobStandAI.maySummon(mob, power))) {
                ready.add(new SupportSlot(power, kind, ratio));
            }
        }
        return ready;
    }

    @Nullable
    private Treatment choose(List<SupportSlot> slots, @Nullable StandPower current, List<LivingEntity> patients,
            Situation scene, Meal meal) {
        SupportSlot active = slots.stream().filter(slot -> slot.power() == current).findFirst().orElse(null);
        Treatment best = null;
        for (LivingEntity patient : patients) {
            Treatment activeTreatment = active == null ? null : candidate(active, patient, scene, meal);
            for (SupportSlot slot : slots) {
                Treatment treatment = slot == active ? activeTreatment : candidate(slot, patient, scene, meal);
                if (treatment == null || slot != active && scene.combat() && activeTreatment != null
                        && !treatment.special()) {
                    continue;
                }
                if (best == null || compare(treatment, best, slot.ratio()) < 0) {
                    best = treatment;
                }
            }
        }
        return best;
    }

    private static Entry supportEntry(Kind kind, StandPower power, boolean combat) {
        return combat && kind == Kind.GOLD_EXPERIENCE && FriendlySupportLineup.manifested(power)
                ? Entry.IN_PLACE_SUPPORT : Entry.SUPPORT;
    }

    private static int compare(Treatment first, Treatment second, float firstRatio) {
        int priority = Integer.compare(first.priority(), second.priority());
        if (priority != 0) {
            return priority;
        }
        if (first.target() != second.target()) {
            return Float.compare(first.health(), second.health());
        }
        if (firstRatio <= 0.5F || second.power().getStaminaRatio() <= 0.5F) {
            int cost = Float.compare(actualCost(first.power(), first.estimatedCost()), actualCost(second.power(), second.estimatedCost()));
            if (cost != 0) {
                return cost;
            }
        }
        int followUp = Integer.compare(first.followUpOrder(), second.followUpOrder());
        return followUp != 0 ? followUp : Boolean.compare(second.special(), first.special());
    }

    @Nullable
    private Treatment candidate(SupportSlot slot, LivingEntity target, Situation scene, Meal meal) {
        StandPower power = slot.power();
        Kind kind = slot.kind();
        float ratio = slot.ratio();
        boolean owner = target == scene.owner();
        boolean self = target == mob;
        if (!TacticCooldowns.ready(target, kind.recipientKey)
                || self && !kind.permitsSelf) {
            return null;
        }
        float health = health(target);
        boolean emergency = !self && health <= (owner ? 0.35F : 0.25F);
        boolean shield = kind == Kind.CREAM_STARTER && owner && scene.shieldThreat() && ratio > 0.6F
                && target.getAbsorptionAmount() <= 0;
        boolean combat = scene.combat() || shield;
        boolean intercept = kind == Kind.GOLD_EXPERIENCE && owner && combat && health < 0.85F
                && FriendlySupportEffects.needsLifeEnergy(target);
        boolean finish = owner && scene.followUp();
        boolean cooked = kind == Kind.PEARL_JAM && owner && meal.delivery() != null;
        boolean quiet = owner && !emergency && !shield && !finish
                && health >= 0.90F && !FriendlySupportEffects.hasHarmfulEffect(target)
                && !(cooked && hungry(target));
        if (quiet || !emergency && (busy(scene.owner()) || owner && combatState.settling(scene.now()))
                || !emergency && ratio < 0.25F || kind.supportOnly() && !recovery.permits(power, emergency)) {
            return null;
        }
        int priority;
        if (kind == Kind.PEARL_JAM && !cooked) {
            boolean fallback = !combat && owner && meal.needed()
                    && (health < 0.80F || FriendlySupportEffects.removableEffect(target) != null);
            priority = combat && emergency ? EMERGENCY : fallback ? (emergency ? EMERGENCY : OWNER) : 0;
        }
        else if (emergency) {
            priority = EMERGENCY;
        }
        else if (owner) {
            priority = health < 0.80F || shield || intercept || cooked || finish && health < 0.90F ? OWNER : 0;
        }
        else if (self) {
            priority = health < 0.60F ? SELF : 0;
        }
        else {
            priority = health < 0.70F && ratio > 0.50F ? ALLY : 0;
        }
        if (priority == 0 || !within(target, cooked ? 10 : kind.range)
                || !lineup.mayHandoff(power, supportEntry(kind, power, combat), priority == EMERGENCY)) {
            return null;
        }
        int cost = kind.cost(combat, emergency, self, cooked);
        float floor = emergency ? 0 : RESERVE;
        if (!pays(power, cost, floor)) {
            return null;
        }
        boolean special = shield || intercept || kind == Kind.PEARL_JAM && FriendlySupportEffects.removableEffect(target) != null;
        int followUpOrder = finish ? followUpOrder(kind, target, cooked) : 0;
        int estimatedCost = kind == Kind.CRAZY_DIAMOND && !combat
                ? 120 + 12 * Math.min(10, (int) Math.ceil((target.getMaxHealth() - target.getHealth()) / 2)) : cost;
        return new Treatment(power, kind, target, priority, health, followUpOrder, cost, estimatedCost, floor,
                special, combat, cooked ? meal.delivery() : null);
    }

    private int followUpOrder(Kind kind, LivingEntity owner, boolean cooked) {
        if (cooked && (hungry(owner) || FriendlySupportEffects.hasHarmfulEffect(owner))) {
            return 0;
        }
        if (kind == Kind.CRAZY_DIAMOND && health(owner) < 0.80F) {
            return 1;
        }
        if (kind == Kind.GOLD_EXPERIENCE && combatState.moving()) {
            return 2;
        }
        return kind == Kind.CREAM_STARTER ? 3 : 4;
    }

    public void resumeCombatStand() {
        for (StandPower power : StandSlots.powers(mob)) {
            if (power.hasPower() && !supportOnly(power) && lineup.returnsCombatTo(power)
                    && lineup.handoff(power, Entry.COMBAT_RETURN, false, 0,
                            () -> manifestForCombat(power, () -> StandSlots.summon(mob, StandSlots.slotOf(power))))) {
                return;
            }
        }
    }

    private int displayTicks(StandPower power, boolean combat) {
        if (recovery.breakingRecovery(power)
                && (combat || StandSlots.powers(mob).stream().filter(StandPower::hasPower).count() == 1)) {
            return RECOVERY_DISPLAY_TICKS;
        }
        return combat ? 0 : CALM_DISPLAY_TICKS;
    }

    private boolean perform(Treatment treatment, Situation scene) {
        StandPower power = treatment.power();
        Kind kind = treatment.kind();
        boolean emergency = treatment.priority() == EMERGENCY;
        int display = displayTicks(power, treatment.combat());
        if (!lineup.handoff(power, supportEntry(kind, power, treatment.combat()), emergency, display,
                () -> activate(treatment, scene))) {
            return false;
        }
        if (kind.supportOnly()) {
            recovery.spent(power);
        }
        TacticCooldowns.start(mob, kind.casterKey, kind.cooldown(treatment.combat(), treatment.delivery() != null));
        TacticCooldowns.start(treatment.target(), kind.recipientKey, REPEAT_TICKS);
        return true;
    }

    private boolean activate(Treatment treatment, Situation scene) {
        StandPower power = treatment.power();
        if (treatment.kind() == Kind.CRAZY_DIAMOND) {
            return CrazyDiamondSupportBarrage.start(mob, power, treatment.target(), treatment.combat(),
                    treatment.priority() == EMERGENCY, treatment.floor(), target -> {
                        long now = mob.level().getGameTime();
                        return now == scene.now() || CreatureBonds.isBondedTo(mob, scene.bond().owner())
                                && (!(target instanceof Player) || target.getUUID().equals(scene.bond().owner())
                                        || CreatureBonds.relationUnder(scene.bond(), mob, target) == Relation.FRIEND)
                                && isEligible(target, scene.bond(), scene.friends(),
                                        FriendlySupportCombat.ownerTarget(scene.owner(), now),
                                        FriendlySupportCombat.targetId(MobStandAI.target(mob)), now);
                    });
        }

        int slot = StandSlots.slotOf(power);
        boolean summonedHere = !power.isSummoned();
        if (summonedHere && !StandSlots.summon(mob, slot)) {
            return false;
        }
        if (treatment.delivery() != null && !treatment.delivery().getAsBoolean()) {
            if (summonedHere) {
                StandSlots.unsummon(mob, slot);
            }
            return false;
        }
        power.consumeStamina(scaledCost(power, treatment.cost()));
        if (treatment.delivery() == null) {
            FriendlySupportEffects.apply(treatment.kind(), treatment.target(), mob, treatment.combat());
        }
        return true;
    }

    private boolean eligible(LivingEntity target, Situation scene) {
        return isEligible(target, scene.bond(), scene.friends(), scene.ownerTarget(), scene.standTarget(), scene.now());
    }

    private boolean isEligible(LivingEntity target, Bond bond, Set<UUID> friends,
            @Nullable UUID ownerTarget, @Nullable UUID standTarget, long now) {
        UUID id = target.getUUID();
        if (target.level() != mob.level() || !target.isAlive()
                || target instanceof Player player && (player.isCreative() || player.isSpectator())
                || !friendly(target, bond, friends) || id.equals(ownerTarget) || id.equals(standTarget)
                || OwnerCombatMemory.attackedRecently(bond.owner(), id, now)) {
            return false;
        }
        for (UUID friend : friends) {
            if (OwnerCombatMemory.attackedVictim(friend, id, friend, now)) {
                return false;
            }
        }
        return true;
    }

    private boolean friendly(LivingEntity target, Bond bond, Set<UUID> friends) {
        UUID id = target.getUUID();
        return target == mob || id.equals(bond.owner()) || friends.contains(id)
                || CreatureBonds.isBondedTo(target, bond.owner());
    }

    @Nullable
    private static LivingEntity body(@Nullable LivingEntity entity) {
        return entity instanceof StandEntity stand ? stand.getUser() : entity;
    }

    private boolean within(LivingEntity target, double range) {
        return mob.distanceToSqr(target) <= range * range;
    }

    private static float health(LivingEntity target) {
        return target.getHealth() / target.getMaxHealth();
    }

    private static boolean hungry(LivingEntity target) {
        return target instanceof Player player && player.getFoodData().getFoodLevel() <= 16;
    }

    private static boolean busy(@Nullable LivingEntity target) {
        if (target == null) {
            return false;
        }
        return target.isSleeping() || target.isUsingItem() && target.getUseItem().getFoodProperties(target) != null
                || target instanceof Player player && player.containerMenu != player.inventoryMenu;
    }

    private static boolean pays(StandPower power, float nominal, float floor) {
        return power.isStaminaInfinite() || power.getStamina() >= power.getMaxStamina() * floor + actualCost(power, nominal);
    }

    private static float actualCost(StandPower power, float nominal) {
        return power.getStaminaCostShare(scaledCost(power, nominal));
    }

    private static float scaledCost(StandPower power, float nominal) {
        return nominal * power.getMaxStamina() / 1000;
    }

    enum Kind {
        PEARL_JAM(MobStandAdapters.PEARL_JAM, 8, false),
        CRAZY_DIAMOND(ResourceLocation.fromNamespaceAndPath("jojo_ripples", "crazy_diamond"), 5, false),
        GOLD_EXPERIENCE(ResourceLocation.fromNamespaceAndPath("jojo_ripples", "gold_experience"), 6, true),
        CREAM_STARTER(MobStandAdapters.CREAM_STARTER, 7, true);

        private static final Kind[] SUPPORTED = values();

        final ResourceLocation id;
        final double range;
        final boolean permitsSelf;
        final String casterKey;
        final String recipientKey;

        Kind(ResourceLocation id, double range, boolean permitsSelf) {
            this.id = id;
            this.range = range;
            this.permitsSelf = permitsSelf;
            casterKey = "rotp_mwp:support_ready/" + id;
            recipientKey = "rotp_mwp:support_again/" + id;
        }

        boolean supportOnly() {
            return this == PEARL_JAM || this == CREAM_STARTER;
        }

        int cost(boolean combat, boolean emergency, boolean self, boolean cooked) {
            return switch (this) {
                case PEARL_JAM -> cooked ? 100 : 140;
                case CRAZY_DIAMOND -> combat ? (emergency ? 220 : 180) : 132;
                case GOLD_EXPERIENCE -> combat ? (self ? 130 : 170) : (self ? 110 : 140);
                case CREAM_STARTER -> combat ? 90 : 75;
            };
        }

        int cooldown(boolean combat, boolean cooked) {
            return 20 * switch (this) {
                case PEARL_JAM -> cooked ? 25 : 16;
                case CRAZY_DIAMOND -> combat ? 14 : 18;
                case GOLD_EXPERIENCE -> combat ? 16 : 20;
                case CREAM_STARTER -> combat ? 10 : 12;
            };
        }

        @Nullable
        static Kind of(@Nullable StandPower power) {
            if (power == null || !power.hasPower() || power.getPowerType() == null) {
                return null;
            }
            ResourceLocation id = power.getPowerType().getId();
            for (Kind kind : SUPPORTED) {
                if (kind.id.equals(id)) {
                    return kind;
                }
            }
            return null;
        }
    }

    private record Situation(Bond bond, @Nullable LivingEntity owner, Set<UUID> friends, boolean combat,
            boolean followUp, boolean shieldThreat, @Nullable UUID ownerTarget, @Nullable UUID standTarget, long now) {}

    private record Meal(boolean needed, @Nullable BooleanSupplier delivery) {
        static final Meal NOT_NEEDED = new Meal(false, null);
    }

    private record SupportSlot(StandPower power, Kind kind, float ratio) {}

    private record Treatment(StandPower power, Kind kind, LivingEntity target, int priority, float health,
            int followUpOrder, int cost, int estimatedCost, float floor, boolean special, boolean combat, @Nullable BooleanSupplier delivery) {}
}
