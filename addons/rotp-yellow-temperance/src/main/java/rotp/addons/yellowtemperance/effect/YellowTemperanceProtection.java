package rotp.addons.yellowtemperance.effect;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.yellowtemperance.YellowTemperanceAddon;
import rotp.core.api.power.NativeGifts;

/**
 * What shields a Yellow Temperance user (1.16's Protection effect): the user's by nature, no potion effect (the owner,
 * 2026-12-31). It has the effect's levels and runs out like it; of the hunger's and the guard's the higher one counts.
 * The effect stays registered, and still protects whoever a command gives it to. Server.
 */
public final class YellowTemperanceProtection {
    /** No protection, as an amplifier. */
    public static final int NONE = -1;
    /** By how much one has eaten, while the Stand is out or a disguise is on. */
    public static final ResourceLocation HUNGER = YellowTemperanceAddon.id("protection_hunger");
    public static final ResourceLocation GUARD = YellowTemperanceAddon.id("protection_guard");

    private YellowTemperanceProtection() {}

    /** Protects the user for some ticks from now on, amplifier 0 being level I. It ends an erosion, as the effect did. */
    public static void give(LivingEntity user, ResourceLocation source, int amplifier, int ticks) {
        NativeGifts.lendModifiers(user, source, YellowTemperanceAddon.PROTECTION, amplifier + 1, ticks);
        if (user.hasEffect(YellowTemperanceAddon.EROSION)) {
            ErosionService.remove(user);
        }
    }

    public static int amplifier(LivingEntity being) {
        MobEffectInstance effect = being.getEffect(YellowTemperanceAddon.PROTECTION);
        return Math.max(effect != null ? effect.getAmplifier() : NONE,
                NativeGifts.lentLevel(being, YellowTemperanceAddon.PROTECTION) - 1);
    }

    public static boolean isProtected(LivingEntity being) {
        return amplifier(being) != NONE;
    }

    public static void end(LivingEntity user) {
        NativeGifts.takeBack(user, HUNGER);
        NativeGifts.takeBack(user, GUARD);
        user.removeEffect(YellowTemperanceAddon.PROTECTION);
    }
}
