package rotp.core.subsystems.outside;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.context.ParsedCommandNode;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.LiteralCommandNode;

import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.ResourceArgument;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.Entity;
import rotp.core.api.power.OutsideForces;
import rotp.core.api.power.OutsideForces.Shelter;

/**
 * The command that runs now, who has sent it, and whom it does not reach. Every plain command of the game goes through one
 * place (ExecuteCommand), whoever sends it and whatever function it stands in; there it is noted here, and where it looks up
 * its targets a sheltered player is left out. So the others are still reached, and the game's own answer is true.
 */
public final class OutsideCommands {
	/** What a command does to those it names. */
	private enum Deed {
		HARM,
		/** A gift, or administration: only {@link Shelter#EVERYTHING} keeps it off. */
		OTHER,
		/** Words, a data pack's bookkeeping, the server's own, the world, and all of ours: the operator's way out. */
		FREE,
		/** Another mod's, of which nothing is known. */
		UNKNOWN
	}

	private static final Set<String> HARMFUL = Set.of(
			"kill", "damage", "clear", "teleport", "spreadplayers", "ride", "item");
	private static final Set<String> GIFTS_AND_ADMINISTRATION = Set.of(
			"give", "enchant", "gamemode", "spawnpoint", "advancement", "recipe", "spectate");
	private static final Set<String> TARGETS = Set.of("target", "targets");
	/** Where those a command acts on have another name. The rest of its entities only help to say what it does. */
	private static final Map<String, Set<String>> TARGETS_OF = Map.of(
			"loot", Set.of("players", "entities"),
			"spectate", Set.of("player"));

	private record Running(CommandSourceStack sender, @Nullable UUID starter, CommandContext<?> context, String name,
			Deed deedOfItsCode, @Nullable Running outer) {}

	// Server thread only.
	@Nullable private static Running running;
	@Nullable private static UUID starter;

	private OutsideCommands() {}

	// ---- what runs

	/** @return what to hand to {@link #endLine} */
	@Nullable
	public static UUID beginLine(CommandSourceStack source) {
		UUID before = starter;
		starter = source.getEntity() == null ? null : source.getEntity().getUUID();
		return before;
	}

	public static void endLine(@Nullable UUID before) {
		starter = before;
	}

	public static void begin(CommandSourceStack sender, CommandContext<?> context) {
		running = new Running(sender, starter, context, nameOf(context), deedOfItsCode(context), running);
	}

	public static void end() {
		running = running.outer();
	}

	/** "tp" and "xp" lead on to another command: what runs then begins with its arguments, below the node of that one. */
	private static String nameOf(CommandContext<?> context) {
		if (context.getRootNode() instanceof LiteralCommandNode<?> led) {
			return led.getName();
		}
		return context.getNodes().isEmpty() ? "" : context.getNodes().getFirst().getNode().getName();
	}

	private static Deed deedOfItsCode(CommandContext<?> context) {
		return context.getCommand() != null && ForeignCode.isForeign(context.getCommand().getClass()) ? Deed.UNKNOWN : Deed.FREE;
	}

	/**
	 * Whether the player has sent it. Not whose name it runs in: "/execute as" changes that one and never the sender. A sign
	 * sends in nobody's name, so for it the one counts who has clicked it.
	 */
	private static boolean isSentBy(Running command, ServerPlayer player) {
		CommandSource source = command.sender().source;
		return source instanceof ServerPlayer sender ? sender.getUUID().equals(player.getUUID())
				: source == CommandSource.NULL && player.getUUID().equals(command.starter());
	}

	// ---- whom it reaches

	/**
	 * @param context  the one in which a target is looked up
	 * @param argument the name of the argument that gives it
	 * @return whether this entity has to be left out; it is shown then
	 */
	public static boolean keepsOff(CommandContext<?> context, String argument, Entity target) {
		Running command = running;
		if (command == null || command.context().getNodes() != context.getNodes() || !namesTargets(command, argument)) {
			return false;
		}
		return keepsOff(command, target);
	}

	/** @return those found, or a new collection without the ones that are to be left out */
	public static <E extends Entity> Collection<E> reached(CommandContext<?> context, String argument, Collection<E> found) {
		if (running == null || found.isEmpty()) {
			return found;
		}
		List<E> reached = new ArrayList<>(found.size());
		for (E target : found) {
			if (!keepsOff(context, argument, target)) {
				reached.add(target);
			}
		}
		return reached.size() == found.size() ? found : reached;
	}

	/** As {@link #keepsOff(CommandContext, String, Entity)} for a command that names nobody and so acts on whose name it runs in. */
	public static boolean keepsOffItsOwn(CommandSourceStack source, @Nullable Entity target) {
		Running command = running;
		if (command == null || target == null || command.sender() != source || deedOf(command, null) == Deed.UNKNOWN
				|| command.context().getNodes().stream().anyMatch(node -> namesTargets(command, node.getNode().getName()))) {
			return false;
		}
		return keepsOff(command, target);
	}

	private static boolean keepsOff(Running command, Entity target) {
		ServerPlayer player = OutsideForces.playerBehind(target);
		if (player == null || !comesFromOutside(command, player)) {
			return false;
		}
		Shelter shelter = OutsideForces.shelterOf(player);
		if (shelter == null) {
			return false;
		}
		boolean kept = switch (deedOf(command, player)) {
			case HARM -> true;
			case OTHER, UNKNOWN -> shelter == Shelter.EVERYTHING;
			case FREE -> false;
		};
		if (kept) {
			OutsideForces.kept(player);
		}
		return kept;
	}

	private static boolean comesFromOutside(Running command, ServerPlayer player) {
		return !isSentBy(command, player);
	}

	private static boolean namesTargets(Running command, String argument) {
		return command.deedOfItsCode() == Deed.UNKNOWN || TARGETS_OF.getOrDefault(command.name(), TARGETS).contains(argument);
	}

	/** @param player whom it is about to reach; null while that is not known */
	private static Deed deedOf(Running command, @Nullable ServerPlayer player) {
		if (command.deedOfItsCode() == Deed.UNKNOWN) {
			return Deed.UNKNOWN;
		}
		CommandContext<?> context = command.context();
		if (HARMFUL.contains(command.name())) {
			return Deed.HARM;
		}
		if (GIFTS_AND_ADMINISTRATION.contains(command.name())) {
			return Deed.OTHER;
		}
		return switch (command.name()) {
			case "loot" -> has(context, "replace") ? Deed.HARM : Deed.OTHER;
			case "attribute" -> has(context, "get") ? Deed.FREE : Deed.HARM;
			case "experience" -> has(context, "query") ? Deed.FREE
					: has(context, "add") && IntegerArgumentType.getInteger(context, "amount") >= 0 ? Deed.OTHER : Deed.HARM;
			case "effect" -> deedOfEffect(context, player);
			default -> Deed.FREE;
		};
	}

	private static Deed deedOfEffect(CommandContext<?> context, @Nullable ServerPlayer player) {
		boolean takesAway = has(context, "clear");
		if (!has(context, "effect", true)) {
			return player != null && player.getActiveEffects().stream().allMatch(effect -> isHarmful(effect.getEffect().value().getCategory()))
					? Deed.OTHER : Deed.HARM;
		}
		return isHarmful(categoryOf(context)) == takesAway ? Deed.OTHER : Deed.HARM;
	}

	private static boolean isHarmful(@Nullable MobEffectCategory category) {
		return category == MobEffectCategory.HARMFUL;
	}

	@SuppressWarnings("unchecked")
	@Nullable
	private static MobEffectCategory categoryOf(CommandContext<?> context) {
		try {
			return ResourceArgument.getMobEffect((CommandContext<CommandSourceStack>) context, "effect").value().getCategory();
		}
		catch (CommandSyntaxException unknown) {
			// the command itself fails on it in the same way
			return null;
		}
	}

	private static boolean has(CommandContext<?> context, String literal) {
		return has(context, literal, false);
	}

	private static boolean has(CommandContext<?> context, String name, boolean argument) {
		List<? extends ParsedCommandNode<?>> nodes = context.getNodes();
		return nodes.stream().anyMatch(node -> node.getNode().getName().equals(name)
				&& node.getNode() instanceof LiteralCommandNode<?> != argument);
	}

	// ---- what comes of it without a target of its own

	/** Whether a command of another mod runs now that somebody else has sent, or a harmful one of the game. */
	static boolean strikesFromOutside(ServerPlayer player) {
		Running command = running;
		return command != null && comesFromOutside(command, player) && deedOf(command, player) != Deed.FREE;
	}

	/** Whether the player has sent the command that runs now. */
	public static boolean isOwn(ServerPlayer player) {
		return running != null && !comesFromOutside(running, player);
	}
}
