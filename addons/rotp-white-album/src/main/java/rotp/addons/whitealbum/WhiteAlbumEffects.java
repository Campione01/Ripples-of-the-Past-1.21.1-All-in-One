package rotp.addons.whitealbum;

import java.util.UUID;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import rotp.core.api.power.NativeGift;
import rotp.core.api.power.NativeGifts;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.init.ModStatusEffects;

@EventBusSubscriber(modid = WhiteAlbumAddon.MOD_ID)
public final class WhiteAlbumEffects {
    private static final ResourceLocation ICE_SPEED = WhiteAlbumAddon.id("ice_speed");

    private WhiteAlbumEffects() {}

    public static void freeze(LivingEntity user, LivingEntity target, int duration, int amplifier) {
        target.addEffect(new AppliedEffect(ModStatusEffects.FREEZE, duration, amplifier, user.getUUID()));
    }

    // 1.16 Speed III for a second, now the suit's wearer's by nature
    static void iceSpeed(LivingEntity user) {
        NativeGifts.lend(user, ICE_SPEED, NativeGift.SPEED, 3, 20);
    }

    static void endFreeze(LivingEntity target, StandNullificationEvent.Others event) {
        if (target.getEffect(ModStatusEffects.FREEZE) instanceof AppliedEffect freeze
                && !freeze.shared && !event.isCaster(freeze.owner)) {
            target.removeEffect(ModStatusEffects.FREEZE);
        }
    }

    static void endIceSpeed(LivingEntity user) {
        NativeGifts.takeBack(user, ICE_SPEED);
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
