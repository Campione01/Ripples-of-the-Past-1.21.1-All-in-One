package rotp.core.mixin.outside;

import java.util.UUID;

import org.spongepowered.asm.mixin.Mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.brigadier.ParseResults;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import rotp.core.subsystems.outside.OutsideCommands;

/** Who has begun the line, before "/execute as" puts another in their place. */
@Mixin(Commands.class)
public abstract class CommandsMixin {
	@WrapMethod(method = "performCommand(Lcom/mojang/brigadier/ParseResults;Ljava/lang/String;)V")
	private void jojo_ripples$noteStarter(ParseResults<CommandSourceStack> line, String command, Operation<Void> original) {
		CommandSourceStack source = line.getContext().getSource();
		if (!source.getServer().isSameThread()) {
			original.call(line, command);
			return;
		}
		UUID before = OutsideCommands.beginLine(source);
		try {
			original.call(line, command);
		}
		finally {
			OutsideCommands.endLine(before);
		}
	}
}
