package rotp.core.command.commands;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;
import rotp.core.subsystems.uniqueness.CreatureStandRegistry;
import rotp.core.subsystems.uniqueness.CreatureStands;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry.Holding;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry.Reservation;
import rotp.core.subsystems.uniqueness.StandFamilies;
import rotp.core.subsystems.uniqueness.StandUniqueness;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * "/jojo_ripples stand_registry": the Stands the uniqueness rules count, per player, online and offline, and per creature. An
 * operator frees an offline player's Stands with release (the owner, 2026-11-18: offline players keep blocking, an operator
 * can release), and with release_uuid those of a creature that is in no loaded chunk.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class StandRegistryCommand {
	private StandRegistryCommand() {}

	@SubscribeEvent
	public static void onRegisterCommands(RegisterCommandsEvent event) {
		register(event.getDispatcher());
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal(JojoMod.MOD_ID).then(
				Commands.literal("stand_registry")
					.requires(src -> src.hasPermission(2))
					.then(Commands.literal("list")
						.executes(ctx -> list(ctx.getSource())))
					.then(Commands.literal("duplicates")
						.executes(ctx -> duplicates(ctx.getSource())))
					.then(Commands.literal("release")
						.requires(src -> src.hasPermission(3))
						.then(Commands.argument("player", GameProfileArgument.gameProfile())
							.executes(ctx -> release(ctx.getSource(), GameProfileArgument.getGameProfiles(ctx, "player")))))
					.then(Commands.literal("release_uuid")
						.requires(src -> src.hasPermission(3))
						.then(Commands.argument("uuid", UuidArgument.uuid())
							.executes(ctx -> release(ctx.getSource(), UuidArgument.getUuid(ctx, "uuid"), null))))
					.then(Commands.literal("resync")
						.requires(src -> src.hasPermission(3))
						.executes(ctx -> resync(ctx.getSource())))));
		JojoCommandsCommand.addCommand("stand_registry");
	}

	private static int list(CommandSourceStack src) {
		MinecraftServer server = src.getServer();
		PlayerStandRegistry.Snapshot snapshot = PlayerStandRegistry.get(server).snapshot();
		List<Component> lines = new ArrayList<>();
		snapshot.holdings().forEach((player, holding) -> lines.add(Component.translatable("rotp.commands.stand_registry.list.entry",
				name(server, player, holding), status(snapshot, player), stands(holding))));
		src.sendSuccess(() -> lines.isEmpty() ? Component.translatable("rotp.commands.stand_registry.list.empty")
				: join(Component.translatable("rotp.commands.stand_registry.list.header", lines.size()), lines), false);
		List<Component> creatures = new ArrayList<>();
		CreatureStandRegistry.get(server).rows().forEach((creature, row) -> creatures.add(Component.translatable(
				"rotp.commands.stand_registry.list.entry", StandUniqueness.holderName(server, creature),
				row.dimension().location() + " " + row.lastSeen().toShortString() + ", " + creature,
				listed(row.stands().stream().map(StandUniqueness::standName).toList()))));
		if (!creatures.isEmpty()) {
			src.sendSuccess(() -> join(Component.translatable("rotp.commands.stand_registry.list.creatures", creatures.size()), creatures), false);
		}
		return lines.size() + creatures.size();
	}

	private static int duplicates(CommandSourceStack src) {
		MinecraftServer server = src.getServer();
		Map<ResourceLocation, List<UUID>> shared = StandUniqueness.duplicates(server);
		if (shared.isEmpty()) {
			src.sendSuccess(() -> Component.translatable("rotp.commands.stand_registry.duplicates.none"), false);
			return 0;
		}
		PlayerStandRegistry registry = PlayerStandRegistry.get(server);
		List<Component> lines = new ArrayList<>();
		shared.forEach((family, players) -> {
			MutableComponent holders = Component.empty();
			for (int i = 0; i < players.size(); i++) {
				UUID player = players.get(i);
				Holding holding = registry.holding(player);
				ResourceLocation stand = holding == null ? family : holding.heldIds(true)
						.filter(id -> StandFamilies.identityOf(id).equals(family)).findFirst().orElse(family);
				if (i > 0) {
					holders.append(", ");
				}
				holders.append(Component.translatable("rotp.commands.stand_registry.duplicates.holder",
						name(server, player, holding), StandUniqueness.standName(stand)));
			}
			lines.add(Component.translatable("rotp.commands.stand_registry.duplicates.entry", family.toString(), holders));
		});
		src.sendSuccess(() -> join(Component.translatable("rotp.commands.stand_registry.duplicates.header", lines.size()), lines), false);
		return lines.size();
	}

	private static int release(CommandSourceStack src, Collection<GameProfile> profiles) throws CommandSyntaxException {
		int released = 0;
		for (GameProfile profile : profiles) {
			released += release(src, profile.getId(), profile.getName());
		}
		return released;
	}

	private static int release(CommandSourceStack src, UUID player, @Nullable String name) {
		MinecraftServer server = src.getServer();
		Component shown = name != null ? Component.literal(name) : StandUniqueness.holderName(server, player);
		// a holder's Stand is with them while they are in the world: freeing only the record would make a second holder of it
		if (server.getPlayerList().getPlayer(player) != null || CreatureStands.isInTheWorld(server, player)) {
			src.sendFailure(Component.translatable("rotp.commands.stand_registry.release.online", shown));
			return 0;
		}
		CreatureStandRegistry.Row creature = CreatureStands.release(server, player);
		if (creature != null) {
			Component stands = listed(creature.stands().stream().map(StandUniqueness::standName).toList());
			JojoMod.getLogger().info("{} released the Stands of {} ({}) from the uniqueness registry", src.getTextName(),
					shown.getString(), player);
			src.sendSuccess(() -> Component.translatable("rotp.commands.stand_registry.release.success", shown, stands), true);
			return 1;
		}
		Holding removed = StandUniqueness.releaseAll(server, player);
		if (removed == null) {
			src.sendFailure(Component.translatable("rotp.commands.stand_registry.release.none", shown));
			return 0;
		}
		JojoMod.getLogger().info("{} released the Stands of {} ({}) from the uniqueness registry", src.getTextName(),
				shown.getString(), player);
		src.sendSuccess(() -> Component.translatable("rotp.commands.stand_registry.release.success", shown, stands(removed)), true);
		return 1;
	}

	private static int resync(CommandSourceStack src) {
		int changed = StandUniqueness.resyncFromPlayerData(src.getServer());
		src.sendSuccess(() -> Component.translatable("rotp.commands.stand_registry.resync.success", changed), true);
		return changed;
	}

	private static Component name(MinecraftServer server, UUID player, @Nullable Holding holding) {
		return holding != null && !holding.name().isEmpty() ? Component.literal(holding.name())
				: StandUniqueness.holderName(server, player);
	}

	private static Component status(PlayerStandRegistry.Snapshot snapshot, UUID player) {
		return Component.translatable(snapshot.online().contains(player)
				? "rotp.commands.stand_registry.online" : "rotp.commands.stand_registry.offline");
	}

	private static Component stands(Holding holding) {
		List<Component> parts = new ArrayList<>();
		if (holding.equipped() != null) {
			parts.add(StandUniqueness.standName(holding.equipped()));
		}
		if (holding.loanReserved() != null) {
			parts.add(Component.translatable("rotp.commands.stand_registry.loan", StandUniqueness.standName(holding.loanReserved())));
		}
		for (Reservation reservation : holding.reservations()) {
			parts.add(Component.translatable("rotp.commands.stand_registry.reserved",
					StandUniqueness.standName(reservation.standId()), reservation.key()));
		}
		return listed(parts);
	}

	private static Component listed(List<Component> parts) {
		MutableComponent text = Component.empty();
		for (int i = 0; i < parts.size(); i++) {
			if (i > 0) {
				text.append(", ");
			}
			text.append(parts.get(i));
		}
		return text;
	}

	private static Component join(Component header, List<Component> lines) {
		MutableComponent text = header.copy();
		lines.forEach(line -> text.append("\n").append(Component.literal(" ").append(line).withStyle(ChatFormatting.GRAY)));
		return text;
	}
}
