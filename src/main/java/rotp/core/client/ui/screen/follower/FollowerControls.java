package rotp.core.client.ui.screen.follower;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureOrderType;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.FollowerMode;
import rotp.core.api.creature.FollowerRow;
import rotp.core.api.creature.FollowerRules;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.OrderParamKind;
import rotp.core.api.creature.OrderVariants;
import rotp.core.api.creature.OrderView;
import rotp.core.api.creature.Stance;
import rotp.core.client.creature.ClientFollowerRoster;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.impl.stands.goldexperience.GoldExperienceOrders;
import rotp.core.network.c2s.ClFollowerPanelPacket;
import rotp.core.network.s2c.TrFollowerRosterPacket.Aimed;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The buttons both follower panels share, for the followers picked: their settings (as their profiles allow), the
 * orders all of them may take now and the cancel of his orders. An order that needs something first asks for it here: a
 * target, a stance, a named mode or a time. An order to a place takes where its owner stands. An order and its variants
 * (OrderVariants: Timed return and its touch returns) are one entry under the parent's name with a variant selector.
 */
final class FollowerControls {
	static final String TEXT = "jojo_ripples.followers.";
	private static final int MAX_PLAYERS = 16;

	private final Runnable changed;
	// what an order or mode button's hover box says, for the buttons of the last orders()
	private final Map<AbstractWidget, Component> hovers = new IdentityHashMap<>();
	// an order that waits for its parameter
	@Nullable private CreatureOrderType choosing;
	// the entry it was picked from, when that has variants (its selector stays shown)
	@Nullable private OrderVariants.Entry choosingEntry;
	// the time a timed order is given for, kept across rebuilds while it is chosen
	private int ticks;

	FollowerControls(Runnable changed) {
		this.changed = changed;
	}

	/** What the buttons depend on, to build them again only when it changes. */
	String key(List<FollowerRow> picked) {
		ResourceLocation chosenId = choosing == null ? null : choosing.id();
		StringBuilder key = new StringBuilder(chosenId != null ? chosenId.toString() : "-");
		if (choosingEntry != null) {
			key.append('@').append(choosingEntry.id());
		}
		if (choosing != null && (choosing.param() == OrderParamKind.ENTITY || choosing.param() == OrderParamKind.OPTIONAL_ENTITY)) {
			key.append('|').append(ClientFollowerRoster.aimed());
		}
		for (FollowerRow row : picked) {
			key.append('|').append(row.id()).append(row.rules()).append(row.offered())
					.append(row.follow()).append(row.mode());
			for (OrderView order : row.orders()) {
				key.append('|').append(order.id());
				String mode = order.param().mode();
				if (mode != null) {
					key.append('=').append(mode);
				}
			}
		}
		return key.toString();
	}

	void stopChoosing() {
		if (choosing != null || choosingEntry != null) {
			choosing = null;
			choosingEntry = null;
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
					widgets.add(choice(font, Component.translatable(mode.translationKey()),
							chosen(picked, row -> row.mode() == mode),
							() -> send(ClFollowerPanelPacket.settings(ids, null, mode))));
				}
			}
		}
		return widgets;
	}

	/** The orders all the picked may take now, or the choices of the one that waits for its parameter. */
	List<AbstractWidget> orders(Font font, Minecraft minecraft, List<FollowerRow> picked) {
		hovers.clear();
		List<AbstractWidget> widgets = new ArrayList<>();
		List<UUID> ids = ids(picked);
		if (ids.isEmpty()) {
			return widgets;
		}
		if (choosing != null) {
			CreatureOrderType type = choosing;
			if (choosingEntry != null && choosingEntry.grouped()) {
				// the variant selector, the chosen one underlined; each variant keeps its own parameter below
				for (ResourceLocation member : choosingEntry.members()) {
					CreatureOrderType variant = CreatureOrders.type(member);
					if (variant == null) {
						continue;
					}
					Component name = variantName(variant);
					AbstractWidget choice = button(font, variant == type ? name.copy().withStyle(ChatFormatting.UNDERLINE) : name,
							() -> chooseVariant(variant, minecraft));
					hover(choice, variant.description());
					widgets.add(choice);
				}
			}
			if (type.param() == OrderParamKind.TICKS) {
				int max = maxTicks(type, minecraft);
				FollowerTimeSlider time = new FollowerTimeSlider(Mth.clamp(ticks, Math.min(OrderVariants.TICKS_STEP, max), max),
						max, chosen -> ticks = chosen);
				hover(time, type.description());
				widgets.add(time);
				widgets.add(button(font, Component.translatable(TEXT + "give"), () -> give(ids, type, OrderParam.ticks(time.ticks()))));
			}
			else if (type.param() == OrderParamKind.POSITION) {
				widgets.add(button(font, Component.translatable(TEXT + "give"), () -> pick(ids, type, minecraft)));
			}
			else if (type.param() != OrderParamKind.ENTITY && type.param() != OrderParamKind.OPTIONAL_ENTITY
					&& type.param() != OrderParamKind.MODE) {
				widgets.add(button(font, Component.translatable(TEXT + "give"), () -> give(ids, type, OrderParam.NONE)));
			}
			else if (type.id().equals(CoreOrders.STANCE.getId())) {
				for (Stance stance : Stance.values()) {
					if (stance != Stance.NATURAL) {
						widgets.add(button(font, Component.translatable(stance.translationKey()),
								() -> give(ids, type, OrderParam.mode(stance.id()))));
					}
				}
			}
			else if (!type.modes().isEmpty()) {
				ResourceLocation typeId = type.id();
				List<String> modes = type.modes();
				for (int i = 0; i < modes.size(); i++) {
					String mode = modes.get(i);
					String key = modeKey(type.translationKey(), mode);
					AbstractWidget choice = choice(font, modeName(type.translationKey(), mode),
							chosen(picked, row -> mode.equals(modeOf(row, typeId))),
							() -> give(ids, type, OrderParam.mode(mode)));
					Component tooltip = modeTooltip(Language.getInstance().has(key + ".desc")
							? Component.translatable(key + ".desc") : null, i == 0);
					if (tooltip != null) {
						hover(choice, tooltip);
					}
					widgets.add(choice);
				}
			}
			else {
				int targets = widgets.size();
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
				else if (widgets.size() == targets) {
					AbstractWidget none = button(font, Component.translatable(TEXT + "no_players"), () -> {});
					none.active = false;
					widgets.add(none);
				}
			}
			widgets.add(button(font, Component.translatable(TEXT + "back"), this::stopChoosing));
			return widgets;
		}
		// an order and its variants are one entry under the parent's name (Timed return and its touch returns)
		for (OrderVariants.Entry entry : OrderVariants.fillable(common(picked),
				type -> OrderVariants.panelCanFill(type, maxTicks(type, minecraft)))) {
			if (entry.grouped()) {
				CreatureOrderType parent = CreatureOrders.type(entry.id());
				AbstractWidget order = button(font, parent.name(), () -> pickEntry(entry, minecraft));
				hover(order, variantsText(entry));
				widgets.add(order);
			}
			else {
				CreatureOrderType type = CreatureOrders.type(entry.first());
				AbstractWidget order = button(font, type.name(), () -> pick(ids, type, minecraft));
				hover(order, type.description());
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

	// the longest time the panel offers for a timed order: Gold Experience's numbers for its user (0: not offered)
	private static int maxTicks(CreatureOrderType type, Minecraft minecraft) {
		if (type.param() != OrderParamKind.TICKS || minecraft.player == null) {
			return 0;
		}
		return GoldExperienceOrders.maxTicks(type.id(), StandPower.get(minecraft.player));
	}

	// the selector's short name of a variant, its full name where none is written
	private static Component variantName(CreatureOrderType type) {
		return Component.translatableWithFallback(OrderVariants.variantKey(type), type.name().getString());
	}

	// an entry's tooltip: its variants by their short names
	private static Component variantsText(OrderVariants.Entry entry) {
		MutableComponent names = Component.empty();
		for (ResourceLocation member : entry.members()) {
			CreatureOrderType type = CreatureOrders.type(member);
			if (type != null) {
				if (!names.getSiblings().isEmpty()) {
					names.append(" / ");
				}
				names.append(variantName(type));
			}
		}
		return Component.translatable(TEXT + "variants", names);
	}

	private void pickEntry(OrderVariants.Entry entry, Minecraft minecraft) {
		CreatureOrderType first = CreatureOrders.type(entry.first());
		if (first != null) {
			choosingEntry = entry;
			choosing = first;
			ticks = OrderVariants.defaultTicks(maxTicks(first, minecraft));
			changed.run();
		}
	}

	private void chooseVariant(CreatureOrderType variant, Minecraft minecraft) {
		if (variant != choosing) {
			int max = maxTicks(variant, minecraft);
			// a time already set carries over to another timed variant
			ticks = choosing != null && choosing.param() == OrderParamKind.TICKS && max > 0 ? Math.min(ticks, max)
					: OrderVariants.defaultTicks(max);
			choosing = variant;
			changed.run();
		}
	}

	private void pick(List<UUID> ids, CreatureOrderType type, Minecraft minecraft) {
		switch (type.param()) {
			case ENTITY, OPTIONAL_ENTITY, MODE, TICKS -> {
				choosing = type;
				choosingEntry = null;
				ticks = OrderVariants.defaultTicks(maxTicks(type, minecraft));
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

	/** One of a set of choices: pressed in while it is in force. */
	static AbstractWidget choice(Font font, Component label, boolean chosen, Runnable press) {
		return new FollowerChoiceButton(font.width(label) + 12, label, chosen, press);
	}

	/** A choice is in force when every one of the picked has it (with some on another, it can still be given). */
	static boolean chosen(List<FollowerRow> picked, Predicate<FollowerRow> has) {
		return !picked.isEmpty() && picked.stream().allMatch(has);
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

	/** An order's name and its named mode, with the seconds left while it has a time (no countdown for an unlimited one). */
	static Component orderText(OrderView order, long elapsedTicks) {
		CreatureOrderType type = CreatureOrders.type(order.id());
		Component name = type != null ? type.name() : Component.literal(order.id().getPath());
		Component mode = type != null && order.param().mode() != null ? givenMode(type, order.param().mode()) : null;
		return orderText(name, mode, order.isUnlimited(), order.ticksLeft(), elapsedTicks);
	}

	/** "Name", "Name: Mode", and either with the seconds left (rounded up) for an order with a time. */
	static Component orderText(Component name, @Nullable Component mode, boolean unlimited, int ticksLeft, long elapsedTicks) {
		Component named = mode != null ? Component.translatable(TEXT + "order_mode", name, mode) : name;
		if (unlimited) {
			return named;
		}
		long left = Math.max(0L, ticksLeft - elapsedTicks);
		return Component.translatable(TEXT + "order_left", named, (left + 19) / 20);
	}

	// the mode an order was given in: one of its named modes, or the Stance order's stance; null for anything else
	@Nullable
	private static Component givenMode(CreatureOrderType type, String mode) {
		if (type.modes().contains(mode)) {
			return modeName(type.translationKey(), mode);
		}
		if (type.id().equals(CoreOrders.STANCE.getId())) {
			Stance stance = Stance.byId(mode);
			return stance != null ? Component.translatable(stance.translationKey()) : null;
		}
		return null;
	}

	static String modeKey(String orderKey, String mode) {
		return orderKey + ".mode." + mode;
	}

	/** A named mode's name; an add-on that wrote none shows the mode's id. */
	static Component modeName(String orderKey, String mode) {
		return Component.translatableWithFallback(modeKey(orderKey, mode), mode);
	}

	/**
	 * A mode button's tooltip: its description, and for the first mode (the one an order without a mode takes) a line that
	 * says it is the default; null when there is neither.
	 */
	@Nullable
	static Component modeTooltip(@Nullable Component description, boolean isDefault) {
		if (!isDefault) {
			return description;
		}
		Component marker = Component.translatable(TEXT + "mode_default").withColor(PaperKit.INK_FAINT & 0xFFFFFF);
		return description != null ? Component.empty().append(description).append("\n").append(marker) : marker;
	}

	/** A button's tooltip in the paper's ink (the panels draw their tooltips on paper: FollowerTooltips). */
	static Tooltip tip(Component text) {
		return Tooltip.create(FollowerTooltips.ink(text));
	}

	// what an order does goes in the hover box: the button is its own item
	private void hover(AbstractWidget widget, Component text) {
		hovers.put(widget, text);
	}

	/** Offers the hover box of the order and mode buttons the screen shows ({@code shown}: its widgets now). */
	void offerHoverTips(HoverTip tip, List<? extends GuiEventListener> shown, int mouseX, int mouseY) {
		hovers.forEach((widget, text) -> {
			if (shown.contains(widget)) {
				tip.offer(widget, mouseX, mouseY, () -> List.of(text));
			}
		});
	}
}
