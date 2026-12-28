package rotp.addons.twoh.overwrite.past;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.neoforged.neoforge.common.CommonHooks;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.past.PastDeed.Fed;
import rotp.addons.twoh.overwrite.past.PastDeed.Shorn;
import rotp.addons.twoh.overwrite.past.PastRefusal.Why;
import rotp.core.api.overwrite.Refusal.Code;

/** The rewrites of what somebody was given to eat, and of shears. */
final class PastCarePlans {
    private PastCarePlans() {}

    static void plan(PastAsk ask, PastPlan plan) throws PastRefusal {
        plan.costs(PastRules.current().prices().ties().smallSouls() * PastPrice.weight(ask.writer(), ask.being()) * ask.ageFactor());
        if (ask.option() == PastOption.CARE_UNSHORN) {
            if (!(ask.entry().deed() instanceof Shorn)) throw new PastRefusal(Code.WRONG_TARGET);
            if (PastCare.hasCoat(ask.being())) throw new PastRefusal(Why.OVER);
            plan.does(acts -> acts.set(ask.being(), PastFacets.COAT, true)).says(ask, ask.fact());
            return;
        }
        if (!(ask.entry().deed() instanceof Fed meal)) throw new PastRefusal(Code.WRONG_TARGET);
        switch (ask.option()) {
            case CARE_UNFED -> unfed(ask, plan, meal);
            case CARE_LACED -> laced(ask, plan);
            default -> throw new PastRefusal(Code.WRONG_TARGET);
        }
    }

    /** What the meal did goes, as far as it is still there. Nothing comes out of anybody's bag for it. */
    private static void unfed(PastAsk ask, PastPlan plan, Fed meal) throws PastRefusal {
        LivingEntity being = ask.being();
        boolean any = false;
        double healed = Math.min(meal.health(), being.getHealth() - 1);
        if (healed > 0) {
            plan.costs(PastPrice.taken(ask.writer(), being, healed)).does(acts -> acts.health(being, -healed, 0));
            any = true;
        }
        if (being instanceof Player player) {
            if (!ask.own()) plan.harms();
            FoodData data = player.getFoodData();
            int food = Math.min(meal.food(), data.getFoodLevel());
            float saturation = Math.min(meal.saturation(), data.getSaturationLevel());
            if (food > 0 || saturation > 0) {
                plan.does(acts -> acts.food(player, -food, -saturation));
                any = true;
            }
        }
        if (meal.courting() && being instanceof Animal animal && animal.isInLove()) {
            plan.does(acts -> acts.set(animal, PastFacets.LOVE, 0));
            any = true;
        }
        if (meal.growthTicks() > 0 && being instanceof AgeableMob child && child.getAge() < 0) {
            int age = Math.max(AgeableMob.BABY_START_AGE, child.getAge() - meal.growthTicks());
            plan.does(acts -> acts.set(child, PastFacets.AGE, new PastAge(true, age)));
            any = true;
        }
        if (meal.temper() > 0 && being instanceof AbstractHorse horse && !horse.isTamed() && horse.getTemper() > 0) {
            plan.does(acts -> acts.set(horse, PastFacets.TEMPER, Math.max(0, horse.getTemper() - meal.temper())));
            any = true;
        }
        if (!any) throw new PastRefusal(Why.OVER);
        plan.says(ask, ask.fact());
    }

    /** One of the effects that can be written on somebody, at the price that it has there. */
    private static void laced(PastAsk ask, PastPlan plan) throws PastRefusal {
        LivingEntity being = ask.being();
        ResourceLocation id = ask.effect();
        Holder<MobEffect> effect = id == null ? null : BuiltInRegistries.MOB_EFFECT.getHolder(id).orElse(null);
        double souls = effect == null ? 0 : PastPrice.offered(id.toString(), effect.value().isBeneficial());
        if (souls <= 0) throw new PastRefusal(Code.WRONG_TARGET);
        var given = new MobEffectInstance(effect, PastRules.current().lacedTicks());
        MobEffectInstance present = being.getEffect(effect);
        if (present != null && (present.getAmplifier() > given.getAmplifier() || !present.endsWithin(given.getDuration()))) {
            throw new PastRefusal(Why.OUTDONE);
        }
        if (!CommonHooks.canMobEffectBeApplied(being, given, ask.writer())) throw new PastRefusal(Code.IMMUNE);
        boolean benefit = effect.value().isBeneficial();
        if (!benefit && !ask.own() && being instanceof Player) plan.harms();
        plan.costs(souls * OverwriteCost.timeFactor(given.getDuration(), !ask.own()) * (benefit ? 1 : PastPrice.weight(ask.writer(), being)))
                .does(acts -> acts.effect(being, effect, given)).says(ask, ask.fact().thing(effect.value().getDisplayName()));
    }
}
