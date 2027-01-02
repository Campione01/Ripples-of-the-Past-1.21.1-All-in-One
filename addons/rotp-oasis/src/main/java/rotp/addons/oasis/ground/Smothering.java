package rotp.addons.oasis.ground;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.event.entity.living.LivingDrownEvent;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.WearerDamageSource;
import rotp.core.util.functions.DamageUtil;

/** Whoever has his eyes under the mud has no air there, as under water. On both sides, so that his own client counts along. */
@EventBusSubscriber(modid = OasisAddon.MOD_ID)
public final class Smothering {
    public static final ResourceKey<DamageType> TYPE = ResourceKey.create(Registries.DAMAGE_TYPE, OasisAddon.id("mud"));

    private Smothering() {}

    @SubscribeEvent
    public static void onBreathe(LivingBreatheEvent event) {
        LivingEntity body = event.getEntity();
        if (Sunken.find(body) instanceof Sunken sunken && sunken.eyesUnder()
                && !body.canBreatheUnderwater() && !MobEffectUtil.hasWaterBreathing(body)) {
            event.setCanBreathe(false);
        }
    }

    // The game's own damage would tell him that he drowned.
    @SubscribeEvent
    public static void onDrown(LivingDrownEvent event) {
        LivingEntity body = event.getEntity();
        if (!(Sunken.find(body) instanceof Sunken sunken) || !sunken.eyesUnder()) {
            return;
        }
        event.setBubbleCount(0);
        event.setDamageAmount(0);
        if (event.isDrowning() && body.level() instanceof ServerLevel level) {
            DamageUtil.hurtThroughInvulTicks(body, new WearerDamageSource(level, TYPE, sunken.by), OasisSpec.DOMAIN_SMOTHER_DAMAGE);
        }
    }
}
