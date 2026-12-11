package rotp.addons.whitealbum;

import java.util.UUID;

import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.init.ModStatusEffects;

@EventBusSubscriber(modid = WhiteAlbumAddon.MOD_ID)
public final class WhiteAlbumEffects {
    private WhiteAlbumEffects() {}

    public static void freeze(LivingEntity user, LivingEntity target, int duration, int amplifier) {
        target.addEffect(new AppliedEffect(ModStatusEffects.FREEZE, duration, amplifier, user.getUUID()));
    }

    static void iceSpeed(LivingEntity user) {
        user.addEffect(new AppliedEffect(MobEffects.MOVEMENT_SPEED, 20, 2, user.getUUID()));
    }

    static void endFreeze(LivingEntity target, StandNullificationEvent.Others event) {
        if (target.getEffect(ModStatusEffects.FREEZE) instanceof AppliedEffect freeze
                && !freeze.shared && !event.isCaster(freeze.owner)) {
            target.removeEffect(ModStatusEffects.FREEZE);
        }
    }

    static void endIceSpeed(LivingEntity user) {
        if (user.getEffect(MobEffects.MOVEMENT_SPEED) instanceof AppliedEffect speed && !speed.shared) {
            user.removeEffect(MobEffects.MOVEMENT_SPEED);
        }
    }

    @SubscribeEvent
    public static void onEffectAdded(MobEffectEvent.Added event) {
        // Vanilla merges into the active object, including a hidden effect when the incoming one is weaker.
        if (event.getOldEffectInstance() instanceof AppliedEffect existing
                && !(event.getEffectInstance() instanceof AppliedEffect incoming && existing.owner.equals(incoming.owner))) {
            existing.shared = true;
        }
    }

    // Only a successful installation makes this instance active. Native saves restore ordinary, unclaimed effects.
    private static final class AppliedEffect extends MobEffectInstance {
        private final UUID owner;
        private boolean shared;

        private AppliedEffect(Holder<MobEffect> effect, int duration, int amplifier, UUID owner) {
            super(effect, duration, amplifier);
            this.owner = owner;
        }
    }
}
