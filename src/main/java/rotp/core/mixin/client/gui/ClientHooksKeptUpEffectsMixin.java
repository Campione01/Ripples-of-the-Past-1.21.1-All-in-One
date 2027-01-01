package rotp.core.mixin.client.gui;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import net.minecraft.client.Minecraft;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.neoforge.client.ClientHooks;
import rotp.core.api.power.KeptUpEffects;

// The inventory lists every effect that passes this filter, also one without icon and particles. An effect can have only
// one set of NeoForge's client extensions, which for vanilla's invisibility is another mod's to take.
@Mixin(value = ClientHooks.class, remap = false)
public abstract class ClientHooksKeptUpEffectsMixin {
	@ModifyReturnValue(method = "shouldRenderEffect", at = @At("RETURN"), remap = false)
	private static boolean jojo_ripples$leaveOutKeptUpEffects(boolean listed, MobEffectInstance effect) {
		return listed && KeptUpEffects.isListed(Minecraft.getInstance().player, effect);
	}
}
