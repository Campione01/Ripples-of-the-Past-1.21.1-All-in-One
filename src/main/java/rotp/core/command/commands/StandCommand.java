package rotp.core.command.commands;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.command.MultipleTargetsCommandResult;
import rotp.core.command.argument.StandArgument;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.datapack.DataDrivenStandsLoader;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.uniqueness.StandUniqueness;
import com.google.common.collect.ImmutableList;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.datafixers.util.Either;

import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

// XXX "/jojo_ripples stand random"
public class StandCommand {
	public static final MultipleTargetsCommandResult GIVE_MSG = new MultipleTargetsCommandResult(
			"rotp.commands.stand.give");
	public static final MultipleTargetsCommandResult RANDOM_MSG = new MultipleTargetsCommandResult(
			"rotp.commands.stand.give.random");
	public static final MultipleTargetsCommandResult QUERY_MSG = new MultipleTargetsCommandResult(
			"rotp.commands.stand.query");
	public static final MultipleTargetsCommandResult REMOVE_MSG = new MultipleTargetsCommandResult(
			"rotp.commands.stand.remove", QUERY_MSG.fail);


	public static void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext context) {
		dispatcher.register(
		Commands.literal(JojoMod.MOD_ID).then(
			Commands.literal("stand")
				.requires(src -> src.hasPermission(2))
				
				.then(
				Commands.literal("give")
					.then(
					Commands.argument("targets", EntityArgument.entities())
						.then(
						Commands.argument("stand", StandArgument.stand(context))
							.executes(
							src -> setStand(
								src.getSource(),
								EntityArgument.getEntities(src, "targets"),
								StandArgument.getStand(src, "stand"),
								false
								)
							)
							.then(
							Commands.argument("replace", BoolArgumentType.bool())
								.executes(
								src -> setStand(
									src.getSource(),
									EntityArgument.getEntities(src, "targets"),
									StandArgument.getStand(src, "stand"),
									BoolArgumentType.getBool(src, "replace")
									)
								)
								.then(
								Commands.literal("force")
									.requires(src -> src.hasPermission(4))
									.executes(
									src -> setStand(
										src.getSource(),
										EntityArgument.getEntities(src, "targets"),
										StandArgument.getStand(src, "stand"),
										BoolArgumentType.getBool(src, "replace"),
										true
										)
									)
								)
							)
						)
					)
				)
				.then(
				Commands.literal("random")
					.then(
					Commands.argument("targets", EntityArgument.players())
						.executes(
						src -> setRandomStand(
							src.getSource(),
							EntityArgument.getPlayers(src, "targets"),
							false
							)
						)
						.then(
						Commands.argument("replace", BoolArgumentType.bool())
							.executes(
							src -> setRandomStand(
								src.getSource(),
								EntityArgument.getPlayers(src, "targets"),
								BoolArgumentType.getBool(src, "replace")
								)
							)
						)
					)
				)
				.then(
				Commands.literal("remove")
					.executes(src -> removeStand(src.getSource(), ImmutableList.of(src.getSource().getEntityOrException())))
					.then(
					Commands.argument("targets", EntityArgument.entities())
						.executes(src -> removeStand(src.getSource(), EntityArgument.getEntities(src, "targets")))
					)
				)
				.then(
				Commands.literal("type")
					.then(
					Commands.argument("target", EntityArgument.player())
						.executes(src -> queryStand(src.getSource(), EntityArgument.getPlayer(src, "target")))
					)
				)
			)
		);
		JojoCommandsCommand.addCommand("stand");
	}
	
	private static int setStand(CommandSourceStack src, Collection<? extends Entity> targets, StandType standType, boolean replace) throws CommandSyntaxException {
		return setStand(src, targets, standType, replace, false);
	}

	private static int setStand(CommandSourceStack src, Collection<? extends Entity> targets, StandType standType, boolean replace,
			boolean force) throws CommandSyntaxException {
		if (force && !JojoModConfig.getCommonConfigInstance(false).operatorOverride.get()) {
			src.sendFailure(Component.translatable("rotp.commands.stand.give.force_disabled"));
			return 0;
		}
		int i = 0;
		int refused = 0;
		// a forced grant gives every target the Stand whoever has it, logged
		try (StandUniqueness.OverrideScope scope = force ? StandUniqueness.override() : null) {
			for (Entity entity : targets) {
				if (entity instanceof LivingEntity living) {
					PowerClass.STAND.attachPower(living);
					StandPower stand = PowerClass.STAND.get(living);
					if (stand == null || !replace && holdsAStand(stand)) {
						continue;
					}
					// before the clear, so a refusal leaves the target's Stand as it was
					if (isRefused(src, living, standType)) {
						refused++;
						continue;
					}
					clearBeforeReplace(stand);
					stand.setStand(standType);
					if (stand.getPowerType() == standType) {
						i++;
						if (force) {
							JojoMod.getLogger().info("{} forced {} on {} past the Stand uniqueness rules", src.getTextName(),
									standType.getId(), living.getName().getString());
						}
					}
				}
			}
		}

		// each refusal said why; "already has a Stand" would not be true
		if (i == 0 && refused > 0) {
			return 0;
		}
		return GIVE_MSG.trySend(src, true, targets, i, standType.name.get());
	}

	// an operator learns who holds it, the first target given the Stand blocks the rest; a forced grant asks nobody
	private static boolean isRefused(CommandSourceStack src, LivingEntity target, StandType standType) {
		if (StandUniqueness.refusesCocoJumboStand(target, standType.getId())) {
			// the game's own words for a command that has nothing to do with its target
			src.sendFailure(Component.translatable("commands.attribute.failed.entity", target.getDisplayName()));
			return true;
		}
		UUID holder = StandUniqueness.blockingHolderOnceCleared(target, standType.getId());
		if (holder == null) {
			return false;
		}
		src.sendFailure(Component.translatable("rotp.commands.stand.give.failed.held", target.getDisplayName(),
				StandUniqueness.heldMessage(src.getServer(), standType.getId(), holder, src.hasPermission(2))));
		return true;
	}
	
	/**
	 * 1.16 /stand give ... true and /stand random ... true called power.clear() before giving: the Stand was
	 * unsummoned and removed with its Resolve value, boosts and records (ResolveCounter.onClearStandType), so the
	 * same Stand was given anew. The port's clear is the stand remover's transition. During a temporary loan the Stand
	 * being replaced is the reserved one, so the loan ends first.
	 */
	private static void clearBeforeReplace(StandPower stand) {
		StandPowerTransitions.abortTemporaryLoan(stand);
		if (stand.hasPower()) {
			stand.applyDestructiveTransition(false);
		}
	}

	// a Stand reserved during a temporary loan is held, even while the borrowed one is lost: only replace may take it
	private static boolean holdsAStand(StandPower stand) {
		return stand.hasPower() || stand.temporaryLoanId() != null;
	}

	private static int setRandomStand(CommandSourceStack src, Collection<ServerPlayer> targets, boolean replace) {
		int i = 0;
		for (ServerPlayer player : targets) {
			PowerClass.STAND.attachPower(player);
			StandPower stand = PowerClass.STAND.get(player);
			if (stand == null) {
				continue;
			}
			if (!replace && holdsAStand(stand)) {
				src.sendFailure(Component.translatable("rotp.commands.stand.give.failed.single", player.getDisplayName()));
				continue;
			}
			
			Either<StandType, Component> standOrError = StandUtil.unadjustedRandomStandOrError(player, player.getRandom());
			if (standOrError.right().isPresent()) {
				src.sendFailure(Component.translatable("commands.list.nameAndId",
						Component.translatable("rotp.commands.stand.give.random.failed.single", player.getDisplayName()),
						standOrError.right().get()));
				continue;
			}
			
			StandType standType = standOrError.left().orElse(null);
			if (standType != null) {
				clearBeforeReplace(stand);
				stand.setStand(standType);
				if (stand.getPowerType() == standType) {
					i++;
				}
			}
		}
		
		if (i > 0) {
			RANDOM_MSG.success.send(src, true, targets, i, new Object[] {}, new Object[] {});
		}
		return i;
	}
	
	private static int removeStand(CommandSourceStack src, Collection<? extends Entity> targets) throws CommandSyntaxException {
		int i = 0;
		StandType singlePrevType = null;
		for (Entity entity : targets) {
			if (entity instanceof LivingEntity living) {
				StandPower stand = StandPower.get(living);
				if (stand != null) {
					StandPowerTransitions.abortTemporaryLoan(stand);
					if (stand.hasPower()) {
						singlePrevType = stand.getPowerType();
					}
					// 1.16 /stand clear: power.clear() and fullStandClear(). The Resolve value, boosts and records go
					// with the Stand, and so do the Resolve levels, the learning of every Stand and the had-a-Stand flag.
					// A target without a Stand still had its Stand progression wiped.
					stand.applyDestructiveTransition(true);
					i++;
				}
			}
		}
		
		if (i > 0 && targets.size() == 1 && singlePrevType == null) {
			Component target = targets.iterator().next().getDisplayName();
			src.sendSuccess(() -> Component.translatable("rotp.commands.stand.remove.success.single.no_stand", target), true);
			return i;
		}
		return REMOVE_MSG.trySend(src, true, targets, i, 
				singlePrevType != null ? new Object[] { singlePrevType.name.get() } : new Object[] {},
				new Object[] {});
	}

	// 1.16 /stand type: names the player's Stand and returns its numeric id
	private static int queryStand(CommandSourceStack src, ServerPlayer player) throws CommandSyntaxException {
		StandPower stand = StandPower.get(player);
		if (stand != null && stand.hasPower()) {
			StandType type = stand.getPowerType();
			src.sendSuccess(() -> Component.translatable("rotp.commands.stand.query.success",
					player.getDisplayName(), type.name.get()), false);
			return standNumericId(type);
		}
		throw QUERY_MSG.fail.ERROR_SINGLE.create(player.getDisplayName());
	}

	// Registry id as in 1.16; datapack Stands follow the registry, sorted by id
	static int standNumericId(StandType type) {
		ResourceLocation id = type.getId();
		StandType registered = JojoRegistries.DEFAULT_STANDS_REG.get(id);
		if (registered != null) {
			return JojoRegistries.DEFAULT_STANDS_REG.getId(registered);
		}
		List<ResourceLocation> datapackIds = DataDrivenStandsLoader.getAllDatapackStands()
				.map(StandType::getId).sorted().toList();
		int index = datapackIds.indexOf(id);
		return index >= 0 ? JojoRegistries.DEFAULT_STANDS_REG.size() + index : id.hashCode() & Integer.MAX_VALUE;
	}


	public static Collection<StandPower> getStands(Collection<? extends Entity> targets) throws CommandSyntaxException {
		List<StandPower> stands = new ArrayList<>();
		for (Entity entity : targets) {
			if (entity instanceof LivingEntity living) {
				StandPower stand = StandPower.get(living);
				if (stand != null && stand.hasPower()) {
					stands.add(stand);
				}
			}
		}
		if (stands.isEmpty()) {
			throw StandCommand.QUERY_MSG.fail.create(targets);
		}
		else {
			return stands;
		}
	}
}
