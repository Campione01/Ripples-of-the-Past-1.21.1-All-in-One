package rotp.core.subsystems.entity_possessionv2;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;
import rotp.core.impl.stands.crazydiamond.AngeloRockEntity;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;

/**
 * Server log lines for how a player came to leave an Angelo rock (UC-D26: a sealed player died as rock_broken in a live
 * session that no test reproduced). One line when the rock a possessor remembers is no longer alive, one when the seal is
 * carried over to the level's other instance of that rock, one whenever a player is released from a rock, and one when a
 * player is loaded as sealed and waits for his target. They only report; nothing here changes what happens.
 */
final class AngeloRockExitLog {
	private static final int SOURCE_FRAMES = 4;
	// the possession class's own exit plumbing, which says nothing about who asked for the exit
	private static final Set<String> EXIT_PLUMBING = Set.of("releaseFromRock", "setPossessionTarget", "stopPossession");

	private AngeloRockExitLog() {}

	/** The rock a possessor remembers has been removed: why, and whether the level holds another instance under its UUID. */
	static void instanceGone(Entity possessor, Entity target) {
		if (!(target instanceof AngeloRockEntity rock) || !(possessor.level() instanceof ServerLevel level)) {
			return;
		}
		Entity inLevel = level.getEntity(rock.getUUID());
		JojoMod.getLogger().info(
				"Angelo rock instance gone: possessor={} rock={} rockUuid={} removal={} formed={} inLevel={} sameInstance={} tick={}",
				possessor.getUUID(), rock.getId(), rock.getUUID(), removalOf(rock), rock.isFullyFormed(),
				inLevel != null ? inLevel.getId() : "none", inLevel == rock, level.getGameTime());
	}

	/** A player was loaded as sealed in the target with this UUID, which the level does not have yet. */
	static void awaited(ServerPlayer player, UUID target, @Nullable String type, Optional<GameType> preGameMode) {
		JojoMod.getLogger().info(
				"Possession target awaited after load: player={} target={} type={} preGameMode={} tick={}",
				player.getUUID(), target, type != null ? type : "none", preGameMode.map(GameType::getName).orElse("none"),
				player.level().getGameTime());
	}

	/**
	 * The seal moved to {@code next}, the level's instance of the same rock, after {@code waitedTicks} without one.
	 * {@code gone} is none for a player loaded as sealed, who had no instance of it.
	 */
	static void rebound(ServerPlayer possessor, @Nullable AngeloRockEntity gone, AngeloRockEntity next, int waitedTicks) {
		JojoMod.getLogger().info(
				"Angelo rock rebound: possessor={} rock={} newRock={} rockUuid={} removal={} formed={} waited={} tick={}",
				possessor.getUUID(), gone != null ? gone.getId() : "none", next.getId(), next.getUUID(),
				gone != null ? removalOf(gone) : "none", next.isFullyFormed(), waitedTicks, possessor.level().getGameTime());
	}

	/**
	 * A player is released from the rock, to die as {@code death} if he is still alive; no death means he is spared.
	 * {@code rock} is none for a player loaded as sealed whose rock never came.
	 */
	static void released(ServerPlayer player, UUID rockId, @Nullable AngeloRockEntity rock,
			@Nullable ResourceKey<DamageType> death, int waitedTicks) {
		JojoMod.getLogger().info(
				"Angelo rock release: player={} rock={} rockUuid={} rockRemoval={} formed={} playerAlive={} death={} waited={} tick={} source={}",
				player.getUUID(), rock != null ? rock.getId() : "none", rockId, rock != null ? removalOf(rock) : "none",
				rock != null ? rock.isFullyFormed() : "unknown", player.isAlive(), death != null ? death.location() : "none",
				waitedTicks, player.level().getGameTime(), callSource());
	}

	private static String removalOf(Entity rock) {
		Entity.RemovalReason reason = rock.getRemovalReason();
		return reason != null ? reason.name() : "none";
	}

	// who asked for the exit: the first frames past the possession class's own plumbing, a tick of it included
	private static String callSource() {
		return StackWalker.getInstance().walk(frames -> frames
				.dropWhile(AngeloRockExitLog::isExitPlumbing)
				.limit(SOURCE_FRAMES)
				.map(frame -> simpleName(frame.getClassName()) + "." + frame.getMethodName() + ":" + frame.getLineNumber())
				.collect(Collectors.joining(" < ")));
	}

	private static boolean isExitPlumbing(StackWalker.StackFrame frame) {
		String owner = frame.getClassName();
		return owner.equals(AngeloRockExitLog.class.getName())
				|| (owner.equals(LivingComponentPossession.class.getName()) && EXIT_PLUMBING.contains(frame.getMethodName()));
	}

	private static String simpleName(String className) {
		return className.substring(className.lastIndexOf('.') + 1);
	}
}
