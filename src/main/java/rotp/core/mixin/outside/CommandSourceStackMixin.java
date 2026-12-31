package rotp.core.mixin.outside;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import rotp.core.subsystems.outside.OutsideCommands;

/** The forms of a command that name nobody: "/execute as somebody run kill". */
@Mixin(CommandSourceStack.class)
public abstract class CommandSourceStackMixin {
	@Inject(method = "getEntityOrException", at = @At("RETURN"))
	private void jojo_ripples$guardOwnEntity(CallbackInfoReturnable<Entity> cir) throws CommandSyntaxException {
		if (OutsideCommands.keepsOffItsOwn((CommandSourceStack) (Object) this, cir.getReturnValue())) {
			throw CommandSourceStack.ERROR_NOT_ENTITY.create();
		}
	}

	@Inject(method = "getPlayerOrException", at = @At("RETURN"))
	private void jojo_ripples$guardOwnPlayer(CallbackInfoReturnable<ServerPlayer> cir) throws CommandSyntaxException {
		if (OutsideCommands.keepsOffItsOwn((CommandSourceStack) (Object) this, cir.getReturnValue())) {
			throw CommandSourceStack.ERROR_NOT_PLAYER.create();
		}
	}
}
