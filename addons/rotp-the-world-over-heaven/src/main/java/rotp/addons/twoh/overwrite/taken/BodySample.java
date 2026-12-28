package rotp.addons.twoh.overwrite.taken;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.core.api.entity.PlayerForms;

/** The body at one moment. The difference to the next sample is what happened to it in between, by an event or past it. */
record BodySample(float health, float maxHealth, float absorption, float maxAbsorption, int food, float saturation,
        int fire, int frost, ResourceKey<Level> dimension, Vec3 position, Vec3 motion, @Nullable PlayerForms.Form form,
        Map<Holder<MobEffect>, MobEffectInstance> effects, Set<Object> holds) {
    static BodySample of(ServerPlayer player) {
        Map<Holder<MobEffect>, MobEffectInstance> effects = Map.of();
        if (!player.getActiveEffects().isEmpty()) {
            effects = new HashMap<>();
            for (MobEffectInstance effect : player.getActiveEffects()) {
                effects.put(effect.getEffect(), new MobEffectInstance(effect));
            }
        }
        var food = player.getFoodData();
        return new BodySample(player.getHealth(), player.getMaxHealth(), player.getAbsorptionAmount(), player.getMaxAbsorption(),
                food.getFoodLevel(), food.getSaturationLevel(), player.getRemainingFireTicks(), player.getTicksFrozen(),
                player.level().dimension(), player.position(), player.getDeltaMovement(), PlayerForms.form(player).orElse(null),
                effects, StandHolds.on(player));
    }

    BodySample withFire(int fire) {
        return new BodySample(health, maxHealth, absorption, maxAbsorption, food, saturation, fire, frost, dimension, position,
                motion, form, effects, holds);
    }

    BodySample withMotion(Vec3 motion) {
        return new BodySample(health, maxHealth, absorption, maxAbsorption, food, saturation, fire, frost, dimension, position,
                motion, form, effects, holds);
    }
}
