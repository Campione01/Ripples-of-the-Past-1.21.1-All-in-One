package rotp.addons.ger.state;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.state.GerHitAnswerService.Policy;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Intent;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Mode;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.powersystem.standpower.StandPower;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * What a foreign power would put on Requiem's user or take hold of is returned to zero as a harmful effect is
 * ({@link GerHitAnswerService}): the same policy, the same price, the same answer to whoever did it. A test asks
 * without paying.
 */
@EventBusSubscriber(modid = GoldExperienceRequiemAddon.MOD_ID)
public final class GerPowerReturn implements PowerEffectImmunity.Provider {
    private static final ResourceLocation ID = GoldExperienceRequiemAddon.id("power_return");
    private static final int PRIORITY = 60;
    private static final Set<Kind> RETURNED_KINDS =
            EnumSet.of(Kind.CONTROL, Kind.STATE, Kind.TRANSFORM, Kind.INVENTORY);
    private static final Map<LivingEntity, Map<Harm, Long>> ANSWERED_UNTIL = new WeakHashMap<>();

    private record Harm(@Nullable UUID user, @Nullable ResourceLocation source) {}

    private GerPowerReturn() {}

    public static void register() {
        PowerEffectImmunity.register(ID, PRIORITY, new GerPowerReturn());
    }

    @SubscribeEvent
    public static void mark(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof LivingEntity living && !living.level().isClientSide()) {
            if (GerHitAnswerService.policyOf(living) != null) {
                PowerEffectImmunity.protect(ID, living);
            }
            else if (PowerEffectImmunity.isProtected(living)) {
                PowerEffectImmunity.unprotect(ID, living);
            }
        }
    }

    @Override
    public Mode mode() {
        return Mode.RETURN;
    }

    @Override
    public boolean protects(Entity entity) {
        return entity instanceof LivingEntity user && GerHitAnswerService.policyOf(user) != null;
    }

    @Override
    public Verdict test(Query query) {
        LivingEntity user = (LivingEntity) query.target();
        if (query.intent() != Intent.HARMFUL || query.consented() || !RETURNED_KINDS.contains(query.kind())
                || GerHitAnswerService.givingOwnEffects()
                || GerSides.isOwn(user, query.sourceUser()) || GerSides.isOwn(user, query.direct())) {
            return Verdict.PASS;
        }
        return GerHitAnswerService.policyOf(user) == Policy.FREE || isAnswered(user, harmOf(query)) || canPay(user)
                ? Verdict.RETURNED : Verdict.PASS;
    }

    @Override
    public Verdict commit(Query query) {
        if (test(query) == Verdict.PASS) {
            return Verdict.PASS;
        }
        LivingEntity user = (LivingEntity) query.target();
        Harm harm = harmOf(query);
        if (!isAnswered(user, harm)) {
            Policy policy = GerHitAnswerService.policyOf(user);
            if (!GerHitAnswerService.pay(user, GoldExperienceRequiemAddon.livingState(user), query.sourceUser(),
                    policy == Policy.PAID ? GerHitAnswerService.STAMINA_PER_EFFECT : 0.0F)) {
                return Verdict.PASS;
            }
            markAnswered(user, harm);
            GerHitAnswerService.answer(user, query.direct(), query.sourceUser(), policy);
        }
        return Verdict.RETURNED;
    }

    private static boolean canPay(LivingEntity user) {
        StandPower power = StandPower.get(user);
        return power != null && (power.isStaminaInfinite()
                || power.getStamina() >= GerHitAnswerService.STAMINA_PER_EFFECT);
    }

    private static Harm harmOf(Query query) {
        return new Harm(query.sourceUser() != null ? query.sourceUser().getUUID() : null, query.sourceId());
    }

    // The same harm, tried again every tick by what goes on, is answered as often as a harmful effect is.
    private static boolean isAnswered(LivingEntity user, Harm harm) {
        Map<Harm, Long> answered = ANSWERED_UNTIL.get(user);
        Long until = answered != null ? answered.get(harm) : null;
        long now = user.level().getGameTime();
        return until != null && now <= until && until - now <= GerHitAnswerService.EFFECT_ANSWER_TICKS;
    }

    private static void markAnswered(LivingEntity user, Harm harm) {
        long now = user.level().getGameTime();
        Map<Harm, Long> answered = ANSWERED_UNTIL.computeIfAbsent(user, one -> new HashMap<>());
        answered.values().removeIf(until -> until < now);
        answered.put(harm, now + GerHitAnswerService.EFFECT_ANSWER_TICKS);
    }
}
