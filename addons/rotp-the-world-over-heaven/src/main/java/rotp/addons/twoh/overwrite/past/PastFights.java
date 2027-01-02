package rotp.addons.twoh.overwrite.past;

import java.util.List;
import java.util.Optional;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.past.PastDeed.Chased;
import rotp.addons.twoh.overwrite.past.PastDeed.EffectLeft;
import rotp.addons.twoh.overwrite.past.PastDeed.EffectTook;
import rotp.addons.twoh.overwrite.past.PastDeed.Healed;
import rotp.addons.twoh.overwrite.past.PastDeed.Killed;
import rotp.addons.twoh.overwrite.past.PastDeed.Wound;
import rotp.addons.twoh.overwrite.taken.HitSource;
import rotp.addons.twoh.overwrite.taken.TakenEffects;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.damage.LimitBreakingHits;
import rotp.core.api.power.NativeGift;
import rotp.core.api.power.NativeGifts;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.standpower.type.SummonedStand;

/** Wounds, healing, effects, and whom a being killed or went after. */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
final class PastFights {
    /** The hit that is on its way: the damage event afterwards no longer knows what the body had. */
    @Nullable private static LivingEntity struck;
    private static float healthBefore;
    private static int fireTicksBefore;

    private PastFights() {}

    static void forget() {
        struck = null;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void beforeDamage(LivingDamageEvent.Pre event) {
        if (!PastWatch.isOn()) return;
        struck = event.getEntity();
        healthBefore = struck.getHealth();
        fireTicksBefore = struck.getRemainingFireTicks();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void afterDamage(LivingDamageEvent.Post event) {
        LivingEntity being = event.getEntity();
        boolean known = struck == being;
        struck = null;
        float health = known ? Math.min(event.getNewDamage(), healthBefore) : event.getNewDamage();
        float golden = event.getReduction(DamageContainer.Reduction.ABSORPTION);
        if (health + golden <= 0 || !PastWatch.watches(being)) return;
        DamageSource source = HitSource.unlinked(event.getSource());
        if (source.is(DamageTypeTags.IS_FALL) && PastPlaces.fell(being, health, golden)
                || source.is(DamageTypeTags.IS_EXPLOSION) && PastGround.caught(being, health, golden)) return;
        boolean kindled = source.getDirectEntity() != null && source.getDirectEntity().isOnFire();
        wounded(being, source, health, golden, kindled ? 0 : known ? fireTicksBefore : Integer.MAX_VALUE);
    }

    /** Empty for the surroundings, and for what a being did to itself. */
    private static Optional<PastBeing> by(LivingEntity being, DamageSource source) {
        LivingEntity attacker = HitSource.attacker(source);
        if (attacker != null) return attacker == being ? Optional.empty() : Optional.of(PastBeing.of(attacker));
        if (source instanceof LimitBreakingHits.Attribution away && away.attackerId() != null && away.attackerName() != null) {
            return Optional.of(new PastBeing(away.attackerId(), BuiltInRegistries.ENTITY_TYPE.getKey(EntityType.PLAYER),
                    Component.literal(away.attackerName()), true));
        }
        return Optional.empty();
    }

    /** @param burningTicks how long the body would have burned without this hit */
    private static void wounded(LivingEntity being, DamageSource source, float health, float golden, int burningTicks) {
        long now = PastWatch.now(being);
        Optional<PastBeing> other = by(being, source);
        PastLog log = PastLogs.orNew(being);
        if (other.isEmpty()) {
            Holder<MobEffect> effect = TakenEffects.dealing(being, source);
            boolean burning = effect == null && source.is(DamageTypes.ON_FIRE);
            PastEntry fight = log.newest(entry -> entry.deed() instanceof Wound wound && entry.other().isPresent()
                    && !log.isRewritten(entry) && now - entry.until() <= PastRules.current().join().lastingGapTicks()
                    && (burning ? wound.fireTicks() > 0 : effect != null && has(wound.effects(), effect)));
            if (fight != null) {
                log.renew(fight.with(((Wound) fight.deed()).more(health, golden), now));
                return;
            }
            if (effect != null) {
                PastEntry given = log.newest(entry -> entry.deed() instanceof EffectTook took && took.effect().getEffect().equals(effect));
                if (given != null) other = given.other();
            }
        }
        PastEntry entry = PastLogs.add(being, PastEntry.at(now, other, new Wound(PastHow.of(source), health, golden, 1, 0, List.of())));
        if (other.isEmpty()) return;
        takeEffectsGivenWithIt(log, entry, now);
        PastWatch.later(() -> {
            PastEntry blow = log.entry(entry.key());
            if (blow != null && blow.deed() instanceof Wound wound && being.getRemainingFireTicks() > burningTicks) {
                log.replace(blow.with(wound.withFire(being.getRemainingFireTicks())));
            }
        });
    }

    private static boolean has(List<MobEffectInstance> effects, Holder<MobEffect> effect) {
        return effects.stream().anyMatch(given -> given.getEffect().equals(effect));
    }

    /** Some give the effect first and strike then. */
    private static void takeEffectsGivenWithIt(PastLog log, PastEntry blow, long now) {
        for (PastEntry entry : List.copyOf(log.entries())) {
            if (entry.deed() instanceof EffectTook took && entry.from() == now && entry.sameOther(blow)) {
                log.remove(entry);
                blow = blow.with(((Wound) blow.deed()).with(took.effect()));
                log.replace(blow);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void healed(LivingHealEvent event) {
        LivingEntity being = event.getEntity();
        float health = Math.min(event.getAmount(), being.getMaxHealth() - being.getHealth());
        if (health <= 0 || being.getHealth() <= 0 || PastCare.isTended(being) || !PastWatch.watches(being)) return;
        LivingEntity healer = PastWatch.actor();
        boolean byAnother = healer != null && healer != being;
        // A full stomach heals all day long; that is no event.
        boolean regenerates = being.hasEffect(MobEffects.REGENERATION) || NativeGifts.level(being, NativeGift.HEALING) > 0;
        if (!byAnother && health < PastRules.current().log().leastHealingPoints() && !regenerates) return;
        PastLogs.add(being, byAnother ? Optional.of(PastBeing.of(healer)) : Optional.empty(), new Healed(health, being.getHealth()));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void effectTook(MobEffectEvent.Added event) {
        LivingEntity being = event.getEntity();
        MobEffectInstance effect = event.getEffectInstance();
        if (effect == null || !isSeen(effect) || !isMore(event.getOldEffectInstance(), effect) || !PastWatch.watches(being)) return;
        LivingEntity giver = StandNullificationEvent.standUserOf(event.getEffectSource());
        // The instance of the event is the one that will run down on the body.
        MobEffectInstance asGiven = new MobEffectInstance(effect);
        Optional<PastBeing> other = giver == null || giver == being ? Optional.empty() : Optional.of(PastBeing.of(giver));
        long now = PastWatch.now(being);
        PastLog log = PastLogs.orNew(being);
        PastEntry blow = other.isEmpty() ? null : log.newest(entry -> entry.deed() instanceof Wound && entry.until() == now
                && entry.by(giver.getUUID()) && !log.isRewritten(entry));
        if (blow != null) log.replace(blow.with(((Wound) blow.deed()).with(asGiven)));
        else PastLogs.add(being, other, new EffectTook(asGiven));
    }

    /** A beacon's or a mod's hidden helper is nothing a being would tell. */
    private static boolean isSeen(MobEffectInstance effect) {
        return !effect.isAmbient() && (effect.isVisible() || effect.showIcon());
    }

    private static boolean isMore(@Nullable MobEffectInstance had, MobEffectInstance now) {
        return had == null || now.getAmplifier() > had.getAmplifier() || now.getAmplifier() == had.getAmplifier()
                && !had.isInfiniteDuration() && (now.isInfiniteDuration() || now.getDuration() > had.getDuration());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void effectRanOut(MobEffectEvent.Expired event) {
        effectLeft(event.getEntity(), event.getEffectInstance(), false);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void effectTakenAway(MobEffectEvent.Remove event) {
        effectLeft(event.getEntity(), event.getEffectInstance(), true);
    }

    /** It takes the place of the entry that it began with. One that ran out is only worth telling when its whole time is known. */
    private static void effectLeft(LivingEntity being, @Nullable MobEffectInstance effect, boolean takenAway) {
        if (effect == null || !isSeen(effect) || !being.isAlive() || !PastWatch.watches(being)) return;
        PastLog log = PastLogs.of(being);
        PastEntry began = log == null ? null : log.newest(entry -> entry.deed() instanceof EffectTook took
                && took.effect().getEffect().equals(effect.getEffect()) && !log.isRewritten(entry));
        if (began != null) log.remove(began);
        if (!takenAway && began == null) return;
        MobEffectInstance back = takenAway ? effect : ((EffectTook) began.deed()).effect();
        PastLogs.add(being, Optional.empty(), new EffectLeft(new MobEffectInstance(back), takenAway));
    }

    /** Whoever keeps this body to give it back gets its past as it is by now. */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void dies(LivingDeathEvent event) {
        PastLog log = event.getEntity() instanceof Player ? null : PastLogs.rewritten(event.getEntity());
        if (log != null) log.settle();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void killed(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (!PastWatch.isOn() || dead.level().isClientSide() || dead instanceof ArmorStand || dead instanceof SummonedStand) return;
        LivingEntity killer = HitSource.attacker(HitSource.unlinked(event.getSource()));
        if (killer == null || killer == dead) killer = dead.getKillCredit();
        if (killer == null || killer == dead || !PastWatch.watches(killer)) return;
        boolean dear = dead instanceof Player || CreatureBonds.ownerOf(dead) != null;
        PastLogs.add(killer, Optional.of(PastBeing.of(dead)), new Killed(dear, PastBody.of(dead)));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void chased(LivingChangeTargetEvent event) {
        LivingEntity target = event.getNewAboutToBeSetTarget();
        if (target == null || !(event.getEntity() instanceof Mob mob) || mob.getTarget() == target || !PastWatch.watches(mob)) return;
        LivingEntity prey = StandNullificationEvent.standUserOf(target);
        PastLogs.add(mob, Optional.of(PastBeing.of(prey)), new Chased(mob.getLastHurtByMob() == target));
    }
}
