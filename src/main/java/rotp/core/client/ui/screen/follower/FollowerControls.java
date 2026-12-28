package rotp.core.client.ui.screen.follower;

import java.util.ArrayList;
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
import rotp.core.api.creature.CreatureAim;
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
import rotp.core.impl.stands.goldexperience.GoldExperienceOrders;
import rotp.core.network.c2s.ClFollowerPanelPacket;
import rotp.core.network.s2c.TrFollowerRosterPacket;
import rotp.core.network.s2c.TrFollowerRosterPacket.Aimed;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.core.BlockPos;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The buttons both follower panels share, for the followers picked: their settings (as their profiles allow), the
 * orders all of them may take now and the cancel of his orders. An order that needs something first asks for it here: a
 * target, a place, a stance, a named mode or a time. Targets and places are the ones the server offers for the picked and
 * the aim the panel opened with. An order and its variants (OrderVariants: Timed return and its touch returns) are one
 * entry under the parent's name with a variant selector.
 */
final class FollowerControls {
	static final String TEXT = "jojo_ripples.followers.";
	/** The buttons' height: vanilla's, as the Hamon windows' controls. */
	static final int HEIGHT = 20;

	private final Runnable changed;
	private final Runnable ask;
	// the aim the panel opened with: a being by its id, or a block; the server checks both again
	private int aimedEntityId = ClFollowerPanelPacket.NO_AIM;
	@Nullable private BlockHitResult aimedBlock;
	// what an order or mode button's hover box says, for the buttons of the last orders()
	private final Map<AbstractWidget, Component> hovers = new IdentityHashMap<>();
	// an order that waits for its parameter
	@Nullable private CreatureOrderType choosing;
	// the entry it was picked from, when that has variants (its selector stays shown)
	@Nullable private OrderVariants.Entry choosingEntry;
	// the time a timed order is given for, kept across rebuilds while it is chosen
	private int ticks;

	FollowerControls(Runnable changed, Runnable ask) {
		this.changed = changed;
		this.ask = ask;
	}

	/** The panel opened: keeps where the player aims, and forgets the choices another panel was offered. */
	void open(@Nullable Player player) {
		aimedEntityId = ClFollowerPanelPacket.NO_AIM;
		aimedBlock = null;
		TrFollowerRosterPacket.Handler.clearChoices();
		HitResult hit = player != null ? CreatureAim.aim(player) : null;
		if (hit instanceof EntityHitResult entity) {
			aimedEntityId = entity.getEntity().getId();
		}
		else if (hit instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK) {
			aimedBlock = block;
		}
	}

	void close() {
		TrFollowerRosterPacket.Handler.clearChoices();
	}

	/** The panel's poll: its rows, and the choices of the order that waits for a target or a place. */
	ClFollowerPanelPacket browse(boolean full, List<UUID> ids) {
		return ClFollowerPanelPacket.browse(full, ids, choosing != null && needsChoices(choosing.param()) ? choosing.id() : null,
				aimedEntityId, aimedBlock);
	}

	/** Orders whose target or place the server offers (the panel shows only those). */
	static boolean needsChoices(OrderParamKind kind) {
		return switch (kind) {
			case ENTITY, OPTIONAL_ENTITY, POSITION, OPTIONAL_POSITION, HIDING_PLACE -> true;
			default -> false;
		};
	}

	/** Whether the server's choices are those of this order for these followers (in any order). */
	static boolean matches(@Nullable TrFollowerRosterPacket.Choices choices, ResourceLocation order, List<UUID> ids) {
		return choices != null && choices.order().equals(order) && Set.copyOf(choices.creatures()).equals(Set.copyOf(ids));
	}

	@Nullable
	private static TrFollowerRosterPacket.Choices choicesFor(CreatureOrderType type, List<UUID> ids) {
		TrFollowerRosterPacket.Choices choices = TrFollowerRosterPacket.Handler.panelChoices();
		return matches(choices, type.id(), ids) ? choices : null;
	}

	/** What the buttons depend on, to build them again only when it changes. */
	String key(List<FollowerRow> picked) {
		ResourceLocation chosenId = choosing == null ? null : choosing.id();
		StringBuilder key = new StringBuilder(chosenId != null ? chosenId.toString() : "-");
		if (choosingEntry != null) {
			key.append('@').append(choosingEntry.id());
		}
		if (choosing != null && needsChoices(choosing.param())) {
			key.append('|').append(ClientFollowerRoster.aimed());
			TrFollowerRosterPacket.Choices choices = choicesFor(choosing, ids(picked));
			if (choices != null) {
				key.append('#').append(choices.targets().stream().map(Aimed::id).toList()).append(choices.aimedPlace())
						.append(choices.defaultAvailable());
			}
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
				// the variant selector, the chosen one pressed in; each variant keeps its own parameter below
				for (ResourceLocation member : choosingEntry.members()) {
					CreatureOrderType variant = CreatureOrders.type(member);
					if (variant == null) {
						continue;
					}
					AbstractWidget choice = choice(font, variantName(variant), variant == type,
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
			else if (needsChoices(type.param())) {
				addChoices(font, widgets, ids, type);
			}
			else if (type.param() != OrderParamKind.MODE) {
				widgets.add(button(font, Component.translatable(TEXT + "give"), () -> give(ids, type, OrderParam.NONE)));
			}
			else if (type.id().equals(CoreOrders.STANCE.getId())) {
				ResourceLocation typeId = type.id();
				for (Stance stance : Stance.values()) {
					if (stance != Stance.NATURAL) {
						widgets.add(choice(font, Component.translatable(stance.translationKey()),
								chosen(picked, row -> stance.id().equals(modeOf(row, typeId))),
								() -> give(ids, type, OrderParam.mode(stance.id()))));
					}
				}
			}
			else {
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
			widgets.add(button(font, Component.translatable(TEXT + "back"), this::stopChoosing));
			return widgets;
		}
		// an order and its variants are one entry under the parent's name (Timed return and its touch returns)
		for (OrderVariants.Entry entry : OrderVariants.fillable(common(picked),
				type -> OrderVariants.panelCanFill(type, maxTicks(type, minecraft), true))) {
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

	// the targets and the places the server offers this order: the aimed being first, the aimed block, then Here or
	// without a target; until they come, a word that they are being checked
	private void addChoices(Font font, List<AbstractWidget> widgets, List<UUID> ids, CreatureOrderType type) {
		TrFollowerRosterPacket.Choices choices = choicesFor(type, ids);
		if (choices == null) {
			widgets.add(inactive(button(font, Component.translatable(TEXT + "checking"), () -> {})));
			return;
		}
		int before = widgets.size();
		Aimed aimed = ClientFollowerRoster.aimed();
		for (Aimed target : choices.targets()) {
			Component label = aimed != null && aimed.id().equals(target.id())
					? Component.translatable(TEXT + "aimed", target.name()) : target.name();
			widgets.add(button(font, label, () -> choose(ids, type, OrderParam.entity(target.id()))));
		}
		OrderParam place = choices.aimedPlace();
		BlockPos pos = place != null ? place.blockPos() : null;
		if (pos != null) {
			widgets.add(button(font, Component.translatable(TEXT + "aimed_destination", pos.getX(), pos.getY(), pos.getZ()),
					() -> choose(ids, type, place)));
		}
		if (choices.defaultAvailable()) {
			widgets.add(button(font, Component.translatable(TEXT + defaultKey(type.param())),
					() -> choose(ids, type, OrderParam.NONE)));
		}
		if (widgets.size() == before) {
			boolean hiding = type.param() == OrderParamKind.HIDING_PLACE;
			AbstractWidget none = inactive(button(font, Component.translatable(TEXT + (hiding ? "no_place" : "no_targets")),
					() -> {}));
			if (hiding) {
				hover(none, Component.translatable(TEXT + "no_hiding_place"));
			}
			widgets.add(none);
		}
	}

	/** The default choice's word: without a target for an order that may have one, else the player's own place. */
	static String defaultKey(OrderParamKind kind) {
		return kind == OrderParamKind.OPTIONAL_ENTITY ? "without_target" : "here";
	}

	private static AbstractWidget inactive(AbstractWidget widget) {
		widget.active = false;
		return widget;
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

	// an entry's tooltip: its variants by their short names, and that the parent itself is set before birth when the
	// panel does not offer it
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
		Component variants = Component.translatable(TEXT + "variants", names);
		CreatureOrderType parent = CreatureOrders.type(entry.id());
		if (parent == null || !parentAtBirth(entry)) {
			return variants;
		}
		return Component.empty().append(variants).append("\n")
				.append(Component.translatable(TEXT + "variants.parent_at_birth", parent.name()));
	}

	/** A grouped entry whose parent order the panel does not offer (plain Timed Return: given before birth only). */
	static boolean parentAtBirth(OrderVariants.Entry entry) {
		return entry.grouped() && !entry.members().contains(entry.id());
	}

	private void pickEntry(OrderVariants.Entry entry, Minecraft minecraft) {
		CreatureOrderType first = CreatureOrders.type(entry.first());
		if (first != null) {
			choosingEntry = entry;
			choosing = first;
			ticks = OrderVariants.defaultTicks(maxTicks(first, minecraft));
			changed.run();
			askChoices();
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
			askChoices();
		}
	}

	private void askChoices() {
		if (choosing != null && needsChoices(choosing.param())) {
			ask.run();
		}
	}

	private void pick(List<UUID> ids, CreatureOrderType type, Minecraft minecraft) {
		if (needsChoices(type.param()) || type.param() == OrderParamKind.MODE || type.param() == OrderParamKind.TICKS) {
			choosing = type;
			choosingEntry = null;
			ticks = OrderVariants.defaultTicks(maxTicks(type, minecraft));
			changed.run();
			askChoices();
		}
		else {
			give(ids, type, OrderParam.NONE);
		}
	}

	// a target or a place the server offered: it checks it again against the aim the panel opened with
	private void choose(List<UUID> ids, CreatureOrderType type, OrderParam param) {
		send(ClFollowerPanelPacket.pickOrder(ids, type.id(), param, aimedBlock));
		stopChoosing();
	}

	private void give(List<UUID> ids, CreatureOrderType type, OrderParam param) {
		send(ClFollowerPanelPacket.order(ids, type.id(), param));
		stopChoosing();
	}

	static List<UUID> ids(List<FollowerRow> rows) {
		return rows.stream().map(FollowerRow::id).limit(CreatureOrders.MAX_CREATURES_PER_ORDER).toList();
	}

	/** Asks the server for something the player pressed. */
	static void send(ClFollowerPanelPacket packet) {
		ClientFollowerRoster.dropNotice();
		PacketDistributor.sendToServer(packet);
	}

	/** Vanilla's button, as the Hamon windows' controls. */
	static AbstractWidget button(Font font, Component label, Runnable press) {
		return Button.builder(label, pressed -> press.run()).bounds(0, 0, font.width(label) + 12, HEIGHT).build();
	}

	/** One of a set of choices: greyed while it is in force. */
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
				y += HEIGHT + 2;
			}
			if (place) {
				widget.setPosition(cursor, y);
				add.accept(widget);
			}
			cursor += widget.getWidth() + 3;
		}
		return y - top + HEIGHT;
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
		Component marker = Component.translatable(TEXT + "mode_default").withStyle(ChatFormatting.GRAY);
		return description != null ? Component.empty().append(description).append("\n").append(marker) : marker;
	}

	/** A button's tooltip, vanilla's. */
	static Tooltip tip(Component text) {
		return Tooltip.create(text);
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
