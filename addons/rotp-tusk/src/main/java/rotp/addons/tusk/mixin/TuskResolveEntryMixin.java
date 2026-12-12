package rotp.addons.tusk.mixin;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.state.TuskEvolution;
import rotp.core.mechanics.resolve.ResolveModeEffect;

@Mixin(value = ResolveModeEffect.class, remap = false)
abstract class TuskResolveEntryMixin {
    @WrapMethod(method = "onAdded")
    private void tusk$onResolveEntry(LivingEntity entity, MobEffectInstance effect, @Nullable Entity source,
            Operation<Void> original) {
        TuskEvolution evolution = entity instanceof ServerPlayer player && TuskAddon.isTuskUser(player)
                ? TuskAddon.state(player).evolution() : null;
        int qualifiedAct = evolution != null ? evolution.onResolveEntering() : -1;
        original.call(entity, effect, source);
        if (qualifiedAct >= 0) {
            evolution.onResolveEntered(qualifiedAct);
        }
    }
}
