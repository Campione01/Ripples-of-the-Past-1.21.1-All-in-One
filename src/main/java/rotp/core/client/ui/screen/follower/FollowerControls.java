package rotp.core.client.ui.screen.follower;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureOrderType;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.FollowerMode;
import rotp.core.api.creature.FollowerRow;
import rotp.core.api.creature.FollowerRules;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.OrderParamKind;
import rotp.core.api.creature.OrderView;
import rotp.core.api.creature.Stance;
import rotp.core.client.creature.ClientFollowerRoster;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.network.c2s.ClFollowerPanelPacket;
import rotp.core.network.s2c.TrFollowerRosterPacket.Aimed;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The buttons both follower panels share, for the followers picked: their settings (as their profiles allow), the
 * orders all of them may take now and the cancel of his orders. An order that needs something first asks for it here: a
 * target, a stance or a named mode. An order to a place takes where its owner stands.
 */
final class FollowerControls {
	static final String TEXT = "jojo_ripples.followers.";
	private static final int MAX_PLAYERS = 16;

	private final Runnable changed;
	// an order that waits for its parameter
	@Nullable private CreatureOrderType choosing;

	FollowerControls(Runnable changed) {
		this.changed = changed;
	}

	/** What the buttons depend on, to build them again only when it changes. */
	String key(List<FollowerRow> picked) {
		ResourceLocation chosenId = choosing == null ? null : choosing.id();
		StringBuilder key = new StringBuilder(chosenId != null ? chosenId.toString() : "-");
		if (choosing != null && (choosing.param() == OrderParamKind.ENTITY || choosing.param() == OrderParamKind.OPTIONAL_ENTITY)) {
			key.append('|').append(ClientFollowerRoster.aimed());
		}
		for (FollowerRow row : picked) {
			key.append('|').append(row.id()).append(row.rules()).append(row.offered()).append(row.orders().isEmpty())
					.append(row.follow()).append(row.mode());
			if (choosing != null && !choosing.modes().isEmpty()) {
				key.append('|').append(modeOf(row, chosenId));
			}
		}
		return key.toString();
	}

	void stopChoosing() {
		if (choosing != null) {
			choosing = null;
			changed.run();
		}
	}

	/** Follow on / off and the modes, when one of the picked may take them. */
	List<AbstractWidget> settings(Font font, List<FollowerRow> picked) {
		List<AbstractWidget> widgets = new ArrayList<>();
		List<UUID> ids = ids(picked);
		boolean follow = false;
		Set<FollowerMode> modes = new LinkedHashSet<>();
		boolean allFollow = !picked.isEmpty();
		for (FollowerRow row : picked) {
			FollowerRules rules = row.rules();
			if (rules != null) {
				follow |= rules.follow();
				for (FollowerMode mode : FollowerMode.values()) {
					if (mode != FollowerMode.IDLE && rules.allows(mode) && (mode != FollowerMode.PICKUP || row.backpack() > 0)) {
						modes.add(mode);
					}
				}
			}
			allFollow &= row.follow();
		}
		if (follow) {
			boolean next = !allFollow;
			widgets.add(button(font, Component.translatable(TEXT + (next ? "follow" : "stay")),
					() -> send(ClFollowerPanelPacket.settings(ids, next, null))));
		}
		if (!modes.isEmpty()) {
			modes.add(FollowerMode.IDLE);
			for (FollowerMode mode : FollowerMode.values()) {
				if (modes.contains(mode)) {
					AbstractWidget modeButton = button(font, Component.translatable(mode.translationKey()),
							() -> send(ClFollowerPanelPacket.settings(ids, null, mode)));
					modeButton.active = picked.stream().anyMatch(row -> row.mode() != mode);
					widgets.add(modeButton);
				}
			}
		}
		return widgets;
	}

	/** The orders all the picked may take now, or the choices of the one that waits for its parameter. */
	List<AbstractWidget> orders(Font font, Minecraft minecraft, List<FollowerRow> picked) {
		List<AbstractWidget> widgets = new ArrayList<>();
		List<UUID> ids = ids(picked);
		if (ids.isEmpty()) {
			return widgets;
		}
		if (choosing != null) {
			CreatureOrderType type = choosing;
			if (type.id().equals(CoreOrders.STANCE.getId())) {
				for (Stance stance : Stance.values()) {
					if (stance != Stance.NATURAL) {
						widgets.add(button(font, Component.translatable(stance.translationKey()),
								() -> give(ids, type, OrderParam.mode(stance.id()))));
					}
				}
			}
			else if (!type.modes().isEmpty()) {
				ResourceLocation typeId = type.id();
				for (String mode : type.modes()) {
					String key = type.translationKey() + ".mode." + mode;
					AbstractWidget choice = button(font, Component.translatable(key),
							() -> give(ids, type, OrderParam.mode(mode)));
					choice.setTooltip(Tooltip.create(Component.translatable(key + ".desc")));
					choice.active = picked.stream().anyMatch(row -> !mode.equals(modeOf(row, typeId)));
					widgets.add(choice);
				}
			}
			else {
				Aimed aimed = ClientFollowerRoster.aimed();
				if (aimed != null) {
					widgets.add(button(font, Component.translatable(TEXT + "aimed", aimed.name()),
							() -> give(ids, type, OrderParam.entity(aimed.id()))));
				}
				for (PlayerInfo info : players(minecraft)) {
					UUID playerId = info.getProfile().getId();
					if (aimed == null || !aimed.id().equals(playerId)) {
						widgets.add(button(font, Component.literal(info.getProfile().getName()),
								() -> give(ids, type, OrderParam.entity(playerId))));
					}
				}
				if (type.param() == OrderParamKind.OPTIONAL_ENTITY) {
					widgets.add(button(font, Component.translatable(TEXT + "without_target"),
							() -> give(ids, type, OrderParam.NONE)));
				}
				else if (widgets.isEmpty()) {
					AbstractWidget none = button(font, Component.translatable(TEXT + "no_players"), () -> {});
					none.active = false;
					widgets.add(none);
				}
			}
			widgets.add(button(font, Component.translatable(TEXT + "back"), this::stopChoosing));
			return widgets;
		}
		for (ResourceLocation id : common(picked)) {
			CreatureOrderType type = CreatureOrders.type(id);
			if (type != null && fillable(type)) {
				AbstractWidget order = button(font, type.name(), () -> pick(ids, type, minecraft));
				order.setTooltip(Tooltip.create(Component.translatable(type.translationKey() + ".desc")));
				widgets.add(order);
			}
		}
		if (picked.stream().anyMatch(row -> !row.orders().isEmpty())) {
			widgets.add(button(font, Component.translatable(TEXT + "cancel_orders"),
					() -> send(ClFollowerPanelPacket.cancel(ids, null))));
		}
		return widgets;
	}

	@Nullable
	private static String modeOf(FollowerRow row, ResourceLocation type) {
		for (OrderView order : row.orders()) {
			if (order.id().equals(type)) {
				return order.param().mode();
			}
		}
		return null;
	}

	// the orders every one of the picked is offered, in the first one's order
	private static List<ResourceLocation> common(List<FollowerRow> picked) {
		List<ResourceLocation> common = new ArrayList<>(picked.get(0).offered());
		for (FollowerRow row : picked) {
			common.retainAll(row.offered());
		}
		return common;
	}

	/** Whether the panel can supply the order's parameter. */
	static boolean fillable(CreatureOrderType type) {
		return switch (type.param()) {
			case NONE, OPTIONAL_ENTITY, OPTIONAL_POSITION, ENTITY, POSITION -> true;
			case MODE -> type.id().equals(CoreOrders.STANCE.getId()) || !type.modes().isEmpty();
			case TICKS, HIDING_PLACE -> false;
		};
	}

	private void pick(List<UUID> ids, CreatureOrderType type, Minecraft minecraft) {
		switch (type.param()) {
			case ENTITY, OPTIONAL_ENTITY, MODE -> {
				choosing = type;
				changed.run();
			}
			case POSITION -> {
				Player player = minecraft.player;
				if (player != null) {
					give(ids, type, OrderParam.position(player.level().dimension(), player.position()));
				}
			}
			default -> give(ids, type, OrderParam.NONE);
		}
	}

	private void give(List<UUID> ids, CreatureOrderType type, OrderParam param) {
		send(ClFollowerPanelPacket.order(ids, type.id(), param));
		stopChoosing();
	}

	/** The other players online, by name (the server keeps to those in the creatures' dimension). */
	private static List<PlayerInfo> players(Minecraft minecraft) {
		if (minecraft.getConnection() == null || minecraft.player == null) {
			return List.of();
		}
		UUID self = minecraft.player.getUUID();
		return minecraft.getConnection().getOnlinePlayers().stream()
				.filter(info -> !info.getProfile().getId().equals(self))
				.sorted(Comparator.comparing(info -> info.getProfile().getName(), String.CASE_INSENSITIVE_ORDER))
				.limit(MAX_PLAYERS).toList();
	}

	static List<UUID> ids(List<FollowerRow> rows) {
		return rows.stream().map(FollowerRow::id).limit(CreatureOrders.MAX_CREATURES_PER_ORDER).toList();
	}

	static void send(ClFollowerPanelPacket packet) {
		PacketDistributor.sendToServer(packet);
	}

	static AbstractWidget button(Font font, Component label, Runnable press) {
		return new PaperKit.Action(0, 0, font.width(label) + 12, PaperKit.CONTROL_HEIGHT, label, press);
	}

	/**
	 * Lays the widgets out from left to right between x and right, wrapping; returns the height they take (0 for none).
	 * With {@code place} false they are only measured.
	 */
	static int flow(List<AbstractWidget> widgets, int x, int y, int right, boolean place, Consumer<AbstractWidget> add) {
		if (widgets.isEmpty()) {
			return 0;
		}
		int cursor = x;
		int top = y;
		for (AbstractWidget widget : widgets) {
			widget.setWidth(Math.min(widget.getWidth(), right - x));
			if (cursor + widget.getWidth() > right && cursor > x) {
				cursor = x;
				y += PaperKit.CONTROL_HEIGHT + 2;
			}
			if (place) {
				widget.setPosition(cursor, y);
				add.accept(widget);
			}
			cursor += widget.getWidth() + 3;
		}
		return y - top + PaperKit.CONTROL_HEIGHT;
	}

	/** An order's name, with the seconds left while it has a time (no countdown for an unlimited one). */
	static Component orderText(OrderView order, long elapsedTicks) {
		CreatureOrderType type = CreatureOrders.type(order.id());
		Component name = type != null ? type.name() : Component.literal(order.id().getPath());
		if (order.isUnlimited()) {
			return name;
		}
		long left = Math.max(0L, order.ticksLeft() - elapsedTicks);
		return Component.translatable(TEXT + "order_left", name, (left + 19) / 20);
	}
}
