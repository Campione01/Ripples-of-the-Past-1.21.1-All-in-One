package rotp.core.mixin.outside;

import java.util.Collection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import rotp.core.subsystems.outside.OutsideCommands;

/** Whoever a command does not reach is not found by it. getEntities goes through getOptionalEntities. */
@Mixin(EntityArgument.class)
public abstract class EntityArgumentMixin {
	@Inject(method = "getEntity", at = @At("RETURN"))
	private static void jojo_ripples$guardEntity(CommandContext<CommandSourceStack> context, String name,
			CallbackInfoReturnable<Entity> cir) throws CommandSyntaxException {
		if (OutsideCommands.keepsOff(context, name, cir.getReturnValue())) {
			throw EntityArgument.NO_ENTITIES_FOUND.create();
		}
	}

	@Inject(method = "getPlayer", at = @At("RETURN"))
	private static void jojo_ripples$guardPlayer(CommandContext<CommandSourceStack> context, String name,
			CallbackInfoReturnable<ServerPlayer> cir) throws CommandSyntaxException {
		if (OutsideCommands.keepsOff(context, name, cir.getReturnValue())) {
			throw EntityArgument.NO_PLAYERS_FOUND.create();
		}
	}

	@Inject(method = "getOptionalEntities", at = @At("RETURN"), cancellable = true)
	private static void jojo_ripples$guardEntities(CommandContext<CommandSourceStack> context, String name,
			CallbackInfoReturnable<Collection<? extends Entity>> cir) {
		Collection<? extends Entity> found = cir.getReturnValue();
		Collection<? extends Entity> reached = OutsideCommands.reached(context, name, found);
		if (reached != found) {
			cir.setReturnValue(reached);
		}
	}

	@ModifyReturnValue(method = "getOptionalPlayers", at = @At("RETURN"))
	private static Collection<ServerPlayer> jojo_ripples$guardOptionalPlayers(Collection<ServerPlayer> found,
			CommandContext<CommandSourceStack> context, String name) {
		return OutsideCommands.reached(context, name, found);
	}

	@ModifyReturnValue(method = "getPlayers", at = @At("RETURN"))
	private static Collection<ServerPlayer> jojo_ripples$guardPlayers(Collection<ServerPlayer> found,
			CommandContext<CommandSourceStack> context, String name) throws CommandSyntaxException {
		Collection<ServerPlayer> reached = OutsideCommands.reached(context, name, found);
		if (reached.isEmpty()) {
			throw EntityArgument.NO_PLAYERS_FOUND.create();
		}
		return reached;
	}
}
