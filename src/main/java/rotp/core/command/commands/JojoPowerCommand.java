package rotp.core.command.commands;

import java.util.Collection;
import java.util.List;

import javax.annotation.Nullable;

import rotp.core.command.MultipleTargetsCommandResult;
import rotp.core.command.argument.PlayerPowerTypeArgument;
import rotp.core.core.JojoMod;
import rotp.core.init.ModCriteriaTriggers;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;
import com.google.common.collect.ImmutableList;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

public class JojoPowerCommand {
	public static final MultipleTargetsCommandResult GIVE_MSG = new MultipleTargetsCommandResult(
			"rotp.commands.non_stand.give");
	public static final MultipleTargetsCommandResult QUERY_MSG = new MultipleTargetsCommandResult(
			"rotp.commands.non_stand.query");
	public static final MultipleTargetsCommandResult REMOVE_MSG = new MultipleTargetsCommandResult(
			"rotp.commands.non_stand.remove", QUERY_MSG.fail);

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext context) {
		dispatcher.register(
		Commands.literal(JojoMod.MOD_ID).then(
			Commands.literal("power")
				.requires(src -> src.hasPermission(2))
				
				.then(
				Commands.literal("give")
					.then(
					Commands.argument("targets", EntityArgument.entities())
						.then(
						Commands.argument("player_power", PlayerPowerTypeArgument.power(context))
							.executes(
							src -> setPower(
								src.getSource(),
								EntityArgument.getEntities(src, "targets"),
                                PlayerPowerTypeArgument.getPlayerPower(src, "player_power")
								)
							)
						)
					)
				)
				.then(
				Commands.literal("remove")
					.executes(src -> removePower(src.getSource(), ImmutableList.of(src.getSource().getEntityOrException()), null))
					.then(
					Commands.argument("targets", EntityArgument.entities())
						.executes(src -> removePower(src.getSource(), EntityArgument.getEntities(src, "targets"), null))
						.then(
						Commands.argument("player_power", PlayerPowerTypeArgument.power(context))
							.executes(
							src -> removePower(
								src.getSource(),
								EntityArgument.getEntities(src, "targets"),
								PlayerPowerTypeArgument.getPlayerPower(src, "player_power")
								)
							)
						)
					)
				)
			)
		);
		JojoCommandsCommand.addCommand("power");
	}
	
	private static int setPower(CommandSourceStack src, Collection<? extends Entity> targets, PlayerPowerType<?> powerType) throws CommandSyntaxException {
		int i = 0;
		for (Entity entity : targets) {
			if (entity instanceof LivingEntity living) {
				PowerClass.PLAYER_POWER.attachPower(living);
				PlayerPower power = PowerClass.PLAYER_POWER.get(living);
				if (power != null && power.trySetPowerType(powerType)) {
					i++;
					// 1.16 /jojopower give made a full-power vampire, not a Blood Gift one
					if (powerType == ModPlayerPowers.VAMPIRISM.get()) {
						power.getCurTypeData(ModPlayerPowers.VAMPIRISM)
								.ifPresent(vampirism -> vampirism.setVampireFullPower(true, living));
					}
				}
			}
		}
		
		return GIVE_MSG.trySend(src, true, targets, i, powerType.name.get());
	}
	
	/** Takes {@code only} away, or everything with null. */
	private static int removePower(CommandSourceStack src, Collection<? extends Entity> targets,
			@Nullable PlayerPowerType<?> only) throws CommandSyntaxException {
		int i = 0;
		List<PlayerPowerType<?>> removed = List.of();
		for (Entity entity : targets) {
			PlayerPower power = entity instanceof LivingEntity living ? PlayerPower.get(living) : null;
			if (power == null || !(only != null ? power.holds(only) : power.hasPower())) {
				continue;
			}
			if (only != null) {
				removed = List.of(only);
				power.takePower(only);
			}
			else {
				removed = power.heldTypes();
				power.setPowerType(null);
			}
			if (entity instanceof ServerPlayer player && removed.contains(ModPlayerPowers.HAMON.get())) {
				ModCriteriaTriggers.triggerAbandonHamon(player);
			}
			i++;
		}

		return REMOVE_MSG.trySend(src, true, targets, i,
				new Object[] { ComponentUtils.formatList(removed, type -> type.name.get()) },
				new Object[] {});
	}
}
