package rotp.core.client.ui.screen.follower;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.core.api.creature.FollowerRow;
import rotp.core.api.creature.OrderView;
import rotp.core.client.creature.ClientFollowerRoster;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.hamonkit.HamonThemes;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.core.JojoRegistries;
import rotp.core.network.c2s.ClFollowerPanelPacket;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.creature.FollowerMenu;
import rotp.core.subsystems.creature.WornSlotEntry;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * A follower's own page (a profile with CommanderProfile.Builder#creaturePage: a dinosaur's): the creature itself on the
 * left with the slots of what it wears under it, its backpack (when it has one and its owner is near) above his inventory,
 * and on the right its settings, its orders (a countdown only for orders with a time; × cancels one) and the orders it may
 * take now. The creature and the page are Hamon windows; the backpack and the inventory keep vanilla's chest panel and its
 * item slots. It asks the server for the creature's row while open; the server checks all it asks.
 */
public class FollowerPanelScreen extends AbstractContainerScreen<FollowerMenu> {
	private static final String TEXT = FollowerControls.TEXT;
	/** Vanilla's chest panel: its rows of slots, then the inventory's part from v 126. */
	private static final ResourceLocation CHEST = ResourceLocation.withDefaultNamespace("textures/gui/container/generic_54.png");
	private static final int CHEST_TOP = 17;
	private static final int CHEST_INVENTORY_V = 126;
	static final int CHEST_INVENTORY = 96;
	// vanilla's label colour on its panels
	private static final int LABEL = 0x404040;
	private static final int LABEL_SOFT = 0x707070;
	private static final int SIDE = 156;
	private static final int MIN_SIDE = 110;
	private static final int PREVIEW = 56;
	private static final int GAP = 4;
	// a screen too narrow for the creature keeps its window as a strip for the worn slots, and the page gives way for it
	private static final int WORN_STRIP = HamonLayout.INSIDE_LEFT + HamonLayout.ITEM_SLOT + HamonLayout.INSIDE_RIGHT;
	private static final int MIN_SIDE_WORN = 90;
	// two slots side by side share their outline
	private static final int WORN_PITCH = HamonLayout.ITEM_SLOT - 2;
	// the Stand row: its head (16) beside two lines, and the gap to the buttons
	private static final int STAND_ROW = 22;
	// the buttons this far in from the page's inside, and the answer's line under them, over the frame's foot
	private static final int PAD = 2;
	private static final int FOOT = 23;
	private static final int ASK_TICKS = 20;
	private static final long NOTICE_MILLIS = 4000;
	private final FollowerControls controls = new FollowerControls(this::rebuildWidgets, this::ask);
	private final HoverTip hoverTip = HoverTip.vanilla();
	private final List<AbstractWidget> pageWidgets = new ArrayList<>();
	private HamonTheme theme = HamonThemes.neutral();
	@Nullable private FollowerRow row;
	private String controlsKey = "";
	private int seenVersion = -1;
	private int seenNotice;
	private long noticeUntil;
	private int ticks;
	// when the row came: a gene copy's time is counted on from it
	private int rowTicks;
	private boolean standRow;
	private int sideHeight;
	private boolean previewShown = true;
	private int side = SIDE;
	private final FollowerScrollArea sideArea = new FollowerScrollArea();
	// the cancel buttons of orders with a time, by the order they cancel: their seconds count down in place
	private final Map<AbstractWidget, ResourceLocation> timedCancels = new IdentityHashMap<>();

	public FollowerPanelScreen(FollowerMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title);
		imageWidth = 176;
		imageHeight = 18 + menu.backpackSlots() / FollowerMenu.ROW * 18 + 14 + 76 + 6;
		inventoryLabelY = imageHeight - 94;
	}

	@Override
	protected void init() {
		super.init();
		theme = HamonThemes.current();
		List<Slot> worn = menu.wornSlots();
		int[] across = across(width, imageWidth, !worn.isEmpty());
		previewShown = across[0] == 1;
		side = across[1];
		int lead = previewShown ? PREVIEW + GAP : worn.isEmpty() ? 0 : WORN_STRIP + GAP;
		leftPos = Math.max(0, (width - lead - imageWidth - GAP - side) / 2) + lead;
		for (int i = 0; i < worn.size(); i++) {
			int[] box = wornBox(i, worn.size(), previewShown, imageHeight);
			worn.get(i).x = box[0] + 2;
			worn.get(i).y = box[1] + 2;
		}
		if (seenVersion < 0) {
			ClientFollowerRoster.clear();
			seenVersion = ClientFollowerRoster.version();
			seenNotice = ClientFollowerRoster.noticeVersion();
			controls.open(minecraft.player);
			ask();
		}
		buildPage();
	}

	@Nullable
	private Entity creature() {
		return minecraft != null && minecraft.player != null ? menu.creature(minecraft.player) : null;
	}

	private void ask() {
		PacketDistributor.sendToServer(controls.browse(false, List.of(menu.creatureUuid())));
	}

	private int sideX() {
		return leftPos + imageWidth + GAP;
	}

	private Box sideWindow() {
		return new Box(sideX(), topPos, side, sideHeight);
	}

	/** The creature's window: its picture over what it wears, or on a narrow screen only the strip of the worn slots. */
	private Box previewWindow() {
		int width = previewShown ? PREVIEW : WORN_STRIP;
		return new Box(leftPos - GAP - width, topPos, width, imageHeight);
	}

	private boolean previewWindowShown() {
		return previewShown || !menu.wornSlots().isEmpty();
	}

	/**
	 * The page across a screen this wide: {1 with the creature's preview / 0 without, the right page's width}. On a narrow
	 * screen the preview goes first (all but the strip of the worn slots, when there are any), then the right page narrows
	 * down to its least.
	 */
	static int[] across(int screenWidth, int imageWidth, boolean worn) {
		int room = screenWidth - 8;
		if (PREVIEW + GAP + imageWidth + GAP + SIDE <= room) {
			return new int[] { 1, SIDE };
		}
		int strip = worn ? WORN_STRIP + GAP : 0;
		return new int[] { 0, Mth.clamp(room - strip - imageWidth - GAP, worn ? MIN_SIDE_WORN : MIN_SIDE, SIDE) };
	}

	/**
	 * Where a worn slot's box is, {x, y} from the container's corner: at the foot of the creature's window, two to a line and
	 * in its middle, or one over the other in the narrow strip.
	 */
	static int[] wornBox(int index, int count, boolean preview, int imageHeight) {
		int columns = preview ? 2 : 1;
		int row = index / columns;
		int rows = (count + columns - 1) / columns;
		int inRow = Math.min(columns, count - row * columns);
		Box inside = new Box(-GAP - (preview ? PREVIEW : WORN_STRIP), 0, preview ? PREVIEW : WORN_STRIP, imageHeight).inside();
		int width = (inRow - 1) * WORN_PITCH + HamonLayout.ITEM_SLOT;
		int height = (rows - 1) * WORN_PITCH + HamonLayout.ITEM_SLOT;
		return new int[] { inside.x() + (inside.width() - width) / 2 + index % columns * WORN_PITCH,
				inside.bottom() - 1 - height + row * WORN_PITCH };
	}

	/**
	 * Where the chest panel's inventory part goes, from the panel's top, under {@code rows} rows of backpack: a pixel
	 * lower than on vanilla's chest, as the menu puts the inventory (its first slot 14 into the part, the hole 13).
	 */
	static int inventoryPanelY(int rows) {
		return CHEST_TOP + rows * 18 + 1;
	}

	/** How tall the right page may grow: to the screen's foot, never shorter than the container. */
	static int sideRoom(int screenHeight, int topPos, int imageHeight) {
		return Math.max(imageHeight, screenHeight - topPos - 4);
	}

	// the right-hand page: built again whenever what its buttons depend on changes
	private void buildPage() {
		pageWidgets.clear();
		timedCancels.clear();
		sideArea.clear();
		sideHeight = imageHeight;
		List<FollowerRow> rows = row != null && row.loaded() ? List.of(row) : List.of();
		controlsKey = controls.key(rows);
		standRow = hasStandRow();
		if (rows.isEmpty()) {
			sideArea.place(sideX(), topPos, sideX(), topPos, 0);
			return;
		}
		Box inside = sideWindow().inside();
		int x = inside.x() + PAD;
		int right = inside.right() - PAD - FollowerScrollArea.BAR_ROOM;
		int top = inside.y() + 4 + (standRow ? STAND_ROW : 0);
		int y = top;
		y += place(controls.settings(font, rows), x, y, right);
		List<AbstractWidget> cancels = new ArrayList<>();
		for (OrderView order : row.orders()) {
			AbstractWidget cancel = FollowerControls.button(font, cancelText(order, 0),
					() -> FollowerControls.send(ClFollowerPanelPacket.cancel(List.of(row.id()), order.id())));
			if (!order.isUnlimited()) {
				timedCancels.put(cancel, order.id());
			}
			cancels.add(cancel);
		}
		y += place(cancels, x, y, right);
		y += place(controls.orders(font, minecraft, rows), x, y, right);
		// room under the buttons for the answer; past the screen's foot the buttons scroll
		sideHeight = Mth.clamp(y - topPos + FOOT, imageHeight, sideRoom(height, topPos, imageHeight));
		sideArea.place(x, top, right, topPos + sideHeight - FOOT, y - top);
	}

	private static Component cancelText(OrderView order, long elapsedTicks) {
		return Component.empty().append(FollowerControls.orderText(order, elapsedTicks)).append(" ×");
	}

	private int place(List<AbstractWidget> widgets, int x, int y, int right) {
		int height = FollowerControls.flow(widgets, x, y, right, true, widget -> {
			addRenderableWidget(widget);
			pageWidgets.add(widget);
			sideArea.add(widget);
		});
		return height > 0 ? height + 5 : 0;
	}

	// the seconds of each timed order's cancel, from the row the server last sent
	private void refreshTimedCancels() {
		if (row == null || timedCancels.isEmpty()) {
			return;
		}
		timedCancels.forEach((button, orderId) -> {
			for (OrderView order : row.orders()) {
				if (order.id().equals(orderId)) {
					button.setMessage(cancelText(order, ticks - rowTicks));
				}
			}
		});
	}

	@Override
	protected void containerTick() {
		super.containerTick();
		ticks++;
		if (ticks % ASK_TICKS == 0) {
			ask();
		}
		if (seenVersion != ClientFollowerRoster.version()) {
			seenVersion = ClientFollowerRoster.version();
			row = ClientFollowerRoster.row(menu.creatureUuid());
			rowTicks = ticks;
			List<FollowerRow> rows = row != null && row.loaded() ? List.of(row) : List.of();
			if (!controls.key(rows).equals(controlsKey) || hasStandRow() != standRow) {
				rebuildWidgets();
			}
		}
		if (seenNotice != ClientFollowerRoster.noticeVersion()) {
			seenNotice = ClientFollowerRoster.noticeVersion();
			noticeUntil = Util.getMillis() + NOTICE_MILLIS;
		}
		refreshTimedCancels();
	}

	private boolean hasStandRow() {
		return row != null && row.loaded() && FollowerStandLine.of(row, 0) != null;
	}

	@Override
	public void removed() {
		controls.close();
		ClientFollowerRoster.clear();
		super.removed();
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		sideArea.render(graphics, theme);
		renderTooltip(graphics, mouseX, mouseY);
		if (menu.getCarried().isEmpty() && hoveredSlot instanceof WornSlotEntry worn && !worn.hasItem()
				&& !worn.name().getString().isEmpty()) {
			graphics.renderTooltip(font, worn.name(), mouseX, mouseY);
		}
		controls.offerHoverTips(hoverTip, children(), mouseX, mouseY);
		hoverTip.render(graphics, font, mouseX, mouseY);
	}

	// a click that misses a worn slot is still on the panel: the item in hand is not thrown away
	@Override
	protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top, int button) {
		return super.hasClickedOutside(mouseX, mouseY, left, top, button) && !(previewWindowShown() && over(previewWindow(), mouseX, mouseY));
	}

	private static boolean over(Box box, double mouseX, double mouseY) {
		return mouseX >= box.x() && mouseX < box.right() && mouseY >= box.y() && mouseY < box.bottom();
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		hoverTip.cancel();
		return sideArea.mouseClicked(mouseX, mouseY, button) || super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		hoverTip.cancel();
		return sideArea.mouseScrolled(mouseX, mouseY, scrollY) || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		hoverTip.cancel();
		return sideArea.mouseDragged(mouseY, button) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		boolean released = sideArea.mouseReleased(button);
		return super.mouseReleased(mouseX, mouseY, button) || released;
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		return ScrollGrip.keyPressed(keyCode, null, sideArea.grip()) || super.keyPressed(keyCode, scanCode, modifiers);
	}

	// the creature and the page in Hamon windows, the backpack and the inventory on vanilla's chest panel: its rows of
	// slots, one plain row of it, then its inventory part
	@Override
	protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
		if (previewWindowShown()) {
			Box preview = previewWindow();
			HamonWindow.inside(graphics, theme, preview.inside());
			HamonWindow.frame(graphics, theme, preview);
			for (Slot worn : menu.wornSlots()) {
				HamonWindow.itemSlot(graphics, theme, leftPos + worn.x - 2, topPos + worn.y - 2);
			}
		}
		Box page = sideWindow();
		HamonWindow.inside(graphics, theme, page.inside());
		HamonWindow.frame(graphics, theme, page);
		HamonWindow.title(graphics, font, Component.translatable(TEXT + "page"), page);
		int rows = menu.backpackSlots() / FollowerMenu.ROW;
		int inventoryY = topPos + inventoryPanelY(rows);
		RenderSystem.enableBlend();
		graphics.blit(CHEST, leftPos, topPos, 0, 0, imageWidth, CHEST_TOP + rows * 18);
		graphics.blit(CHEST, leftPos, inventoryY - 1, 0, CHEST_TOP - 1, imageWidth, 1);
		graphics.blit(CHEST, leftPos, inventoryY, 0, CHEST_INVENTORY_V, imageWidth, CHEST_INVENTORY);
		RenderSystem.disableBlend();
		if (previewShown && creature() instanceof LivingEntity living) {
			Box well = previewWindow().inside();
			int foot = menu.wornSlots().isEmpty() ? well.bottom() : topPos + menu.wornSlots().getFirst().y - 3;
			int scale = (int) Math.max(8, Math.min(30, 36 / Math.max(0.5F, Math.max(living.getBbWidth(), living.getBbHeight()))));
			InventoryScreen.renderEntityInInventoryFollowsMouse(graphics, well.x(), well.y() + 2, well.right(),
					Math.min(foot, well.y() + 2 + PREVIEW + 24), scale, 0.0625F, mouseX, mouseY, living);
		}
	}

	@Override
	protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
		graphics.drawString(font, PaperKit.oneLine(font, title.getString(), imageWidth - 60), titleLabelX, titleLabelY, LABEL,
				false);
		if (creature() instanceof LivingEntity living) {
			Component health = Component.literal(String.format("%.0f / %.0f", living.getHealth(), living.getMaxHealth()));
			graphics.drawString(font, health, imageWidth - 8 - font.width(health), titleLabelY, LABEL, false);
		}
		graphics.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, LABEL, false);
		if (menu.backpackSlots() == 0) {
			Component none = Component.translatable(TEXT + (row != null && row.backpack() > 0 ? "backpack_far" : "no_backpack"));
			String shown = PaperKit.oneLine(font, none.getString(), imageWidth - 24 - font.width(playerInventoryTitle));
			graphics.drawString(font, shown, imageWidth - 8 - font.width(shown), inventoryLabelY, LABEL_SOFT, false);
		}
		// the page's inside, where this pose puts it
		Box inside = sideWindow().inside();
		int x = inside.x() - leftPos + PAD;
		int y = inside.y() - topPos;
		FollowerStandLine stand = standRow && row != null ? FollowerStandLine.of(row, ticks - rowTicks) : null;
		if (stand != null) {
			renderStandRow(graphics, stand, x, y + 3);
		}
		Component notice = ClientFollowerRoster.notice();
		if (notice != null && Util.getMillis() < noticeUntil) {
			String shown = PaperKit.oneLine(font, notice.getString(), inside.width() - 2 * PAD);
			HamonWindow.text(graphics, font, theme, Component.literal(shown), x, inside.bottom() - topPos - 11,
					ClientFollowerRoster.noticeRefused() ? theme.bad : theme.good);
		}
		else if (row == null) {
			HamonWindow.text(graphics, font, theme, Component.translatable(TEXT + "loading"), x, y + 4, theme.soft);
		}
	}

	// the Stand's own head, its name, and under it a copy's time and points or the Stand's Resolve
	private void renderStandRow(GuiGraphics graphics, FollowerStandLine stand, int x, int y) {
		StandSkinsLoader skins = StandSkinsLoader.getInstance();
		StandSkin skin = skins != null ? skins.getDefaultSkin(stand.standId()) : null;
		if (skin != null) {
			RenderSystem.enableBlend();
			skin.getStandIcon().render(graphics.pose(), x, y + 1);
		}
		StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(stand.standId());
		String name = type != null ? type.name.get().getString() : stand.standId().toString();
		int width = side - 18 - 2 * PAD - 20;
		HamonWindow.text(graphics, font, theme, Component.literal(PaperKit.oneLine(font, name, width)), x + 20, y, theme.text);
		HamonWindow.text(graphics, font, theme, Component.literal(PaperKit.oneLine(font, stand.detail().getString(), width)),
				x + 20, y + 9, theme.soft);
	}
}
