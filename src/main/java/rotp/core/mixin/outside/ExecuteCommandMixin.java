package rotp.core.mixin.outside;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.brigadier.ResultConsumer;
import com.mojang.brigadier.context.CommandContext;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.execution.tasks.ExecuteCommand;
import rotp.core.subsystems.outside.OutsideCommands;

@Mixin(ExecuteCommand.class)
public abstract class ExecuteCommandMixin {
	@WrapOperation(method = "execute(Lnet/minecraft/commands/ExecutionCommandSource;Lnet/minecraft/commands/execution/ExecutionContext;Lnet/minecraft/commands/execution/Frame;)V",
			at = @At(value = "INVOKE", remap = false,
					target = "Lcom/mojang/brigadier/context/ContextChain;runExecutable(Lcom/mojang/brigadier/context/CommandContext;Ljava/lang/Object;Lcom/mojang/brigadier/ResultConsumer;Z)I"))
	private int jojo_ripples$noteCommand(CommandContext<?> command, Object source, ResultConsumer<?> results, boolean forked,
			Operation<Integer> original) {
		if (!(source instanceof CommandSourceStack sender) || !sender.getServer().isSameThread()) {
			return original.call(command, source, results, forked);
		}
		OutsideCommands.begin(sender, command);
		try {
			return original.call(command, source, results, forked);
		}
		finally {
			OutsideCommands.end();
		}
	}
}
