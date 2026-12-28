package rotp.addons.spin.cholla;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.EffectCure;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.config.ChollaConfig;
import rotp.addons.spin.config.ChollaLessonConfig;
import rotp.addons.spin.config.SpinConfig;

@EventBusSubscriber(modid = SpinAddon.MOD_ID)
public final class ChollaLessons {
    private static final EffectCure BARBS = EffectCure.get("rotp_spin:cholla_barbs");

    private ChollaLessons() {}

    public static void snag(LivingEntity target, int ticks) {
        if (ticks <= 0 || target.level().isClientSide()) return;
        MobEffectInstance current = target.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        if (current != null && !current.getCures().contains(BARBS)) return;
        var snag = new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks);
        snag.getCures().add(BARBS);
        target.addEffect(snag);
    }

    @SubscribeEvent
    public static void onEffectAdded(MobEffectEvent.Added event) {
        // NeoForge merges duration and strength in place, keeping the old instance's cures.
        MobEffectInstance old = event.getOldEffectInstance();
        if (old == null || !old.is(MobEffects.MOVEMENT_SLOWDOWN) || !old.getCures().contains(BARBS)) return;
        MobEffectInstance incoming = event.getEffectInstance();
        if (!incoming.getCures().contains(BARBS) && (incoming.getAmplifier() > old.getAmplifier()
                || incoming.isInfiniteDuration() || incoming.getDuration() >= old.getDuration())) {
            old.getCures().remove(BARBS);
        }
    }

    public static void cure(LivingEntity patient) {
        if (!SpinConfig.HEALING_CURES_HARMFUL.get() || !ChollaLessonConfig.MEDICINE_ENABLED.get()) return;
        MobEffectInstance effect = patient.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        if (effect != null && effect.getAmplifier() == 0 && effect.hiddenEffect == null && effect.getCures().contains(BARBS)) {
            patient.removeEffectsCuredBy(BARBS);
        }
    }

    public static boolean canThrow() {
        return ChollaConfig.ENABLED.get() && ChollaConfig.SPIN_ENABLED.get() && ChollaLessonConfig.BLOCK_THROW_ENABLED.get();
    }
}
