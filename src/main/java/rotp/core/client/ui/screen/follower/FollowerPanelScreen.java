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
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.network.c2s.ClFollowerPanelPacket;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.creature.FollowerMenu;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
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
 * left, its backpack (when it has one and its owner is near) above his inventory, and on the right its settings, its
 * orders (a countdown only for orders with a time; × cancels one) and the orders it may take now. It asks the server for
 * the creature's row while open; the server checks all it asks.
 */
public class FollowerPanelScreen extends AbstractContainerScreen<FollowerMenu> {
	private static final String TEXT = FollowerControls.TEXT;
	/** The skill hotbar's slot, cut for paper. */
	public static final ResourceLocation SLOT = JojoMod.resLoc("jojo_ripples/paper_style/slot");
	private static final int SIDE = 156;
	private static final int MIN_SIDE = 110;
	private static final int PREVIEW = 56;
	private static final int GAP = 4;
	// the Stand row: its head (16) beside two lines, and the gap to the buttons
	private static final int STAND_ROW = 22;
	private static final int ASK_TICKS = 20;
	private static final long NOTICE_MILLIS = 4000;
	private final FollowerControls controls = new FollowerControls(this::rebuildWidgets, this::ask);
	private final HoverTip hoverTip = HoverTip.onPaper();
	private final List<AbstractWidget> pageWidgets = new ArrayList<>();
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
		int[] across = across(width, imageWidth);
		previewShown = across[0] == 1;
		side = across[1];
		int lead = previewShown ? PREVIEW + GAP : 0;
		leftPos = Math.max(0, (width - lead - imageWidth - GAP - side) / 2) + lead;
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

	/**
	 * The page across a screen this wide: {1 with the creature's preview / 0 without, the right page's width}. On a narrow
	 * screen the preview goes first, then the right page narrows down to its least.
	 */
	static int[] across(int screenWidth, int imageWidth) {
		int room = screenWidth - 8;
		if (PREVIEW + GAP + imageWidth + GAP + SIDE <= room) {
			return new int[] { 1, SIDE };
		}
		return new int[] { 0, Mth.clamp(room - imageWidth - GAP, MIN_SIDE, SIDE) };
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
		int x = sideX() + 7;
		int right = sideX() + side - 7 - FollowerScrollArea.BAR_ROOM;
		int top = topPos + 18 + (standRow ? STAND_ROW : 0);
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
		sideHeight = Mth.clamp(y - topPos + 16, imageHeight, sideRoom(height, topPos, imageHeight));
		sideArea.place(x, top, right, topPos + sideHeight - 16, y - top);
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
		sideArea.render(graphics, mouseX, mouseY);
		renderTooltip(graphics, mouseX, mouseY);
		controls.offerHoverTips(hoverTip, children(), mouseX, mouseY);
		hoverTip.render(graphics, font, mouseX, mouseY);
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

	// the buttons' tooltips on paper, as on the overall panel (their words are in ink: FollowerControls#tip)
	@Override
	public void setTooltipForNextRenderPass(Tooltip tooltip, ClientTooltipPositioner positioner, boolean override) {
		super.setTooltipForNextRenderPass(tooltip, positioner, override);
		FollowerTooltips.paper();
	}

	@Override
	protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
		int previewX = leftPos - GAP - PREVIEW;
		if (previewShown) {
			graphics.blitSprite(PaperKit.WINDOW, previewX, topPos, PREVIEW, imageHeight);
		}
		graphics.blitSprite(PaperKit.WINDOW, leftPos, topPos, imageWidth, imageHeight);
		graphics.blitSprite(PaperKit.WINDOW, sideX(), topPos, side, sideHeight);
		RenderSystem.enableBlend();
		for (Slot slot : menu.slots) {
			graphics.blitSprite(SLOT, leftPos + slot.x - 1, topPos + slot.y - 1, 18, 18);
		}
		if (previewShown && creature() instanceof LivingEntity living) {
			int scale = (int) Math.max(8, Math.min(30, 36 / Math.max(0.5F, Math.max(living.getBbWidth(), living.getBbHeight()))));
			InventoryScreen.renderEntityInInventoryFollowsMouse(graphics, previewX + 4, topPos + 8, previewX + PREVIEW - 4,
					topPos + 8 + PREVIEW + 24, scale, 0.0625F, mouseX, mouseY, living);
		}
	}

	@Override
	protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
		PaperKit.text(graphics, font, Component.literal(PaperKit.oneLine(font, title.getString(), imageWidth - 60)),
				titleLabelX, titleLabelY, PaperKit.INK);
		if (creature() instanceof LivingEntity living) {
			Component health = Component.literal(String.format("%.0f / %.0f", living.getHealth(), living.getMaxHealth()));
			PaperKit.text(graphics, font, health, imageWidth - 8 - font.width(health), titleLabelY, PaperKit.INK_SOFT);
		}
		PaperKit.text(graphics, font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, PaperKit.INK);
		if (menu.backpackSlots() == 0) {
			Component none = Component.translatable(TEXT + (row != null && row.backpack() > 0 ? "backpack_far" : "no_backpack"));
			String shown = PaperKit.oneLine(font, none.getString(), imageWidth - 24 - font.width(playerInventoryTitle));
			PaperKit.text(graphics, font, Component.literal(shown), imageWidth - 8 - font.width(shown), inventoryLabelY,
					PaperKit.INK_FAINT);
		}
		int sideX = imageWidth + GAP + 7;
		PaperKit.text(graphics, font, Component.translatable(TEXT + "page"), sideX, titleLabelY, PaperKit.INK);
		FollowerStandLine stand = standRow && row != null ? FollowerStandLine.of(row, ticks - rowTicks) : null;
		if (stand != null) {
			renderStandRow(graphics, stand, sideX, 18);
		}
		Component notice = ClientFollowerRoster.notice();
		if (notice != null && Util.getMillis() < noticeUntil) {
			String shown = PaperKit.oneLine(font, notice.getString(), side - 14);
			PaperKit.text(graphics, font, Component.literal(shown), sideX, sideHeight - 14,
					ClientFollowerRoster.noticeRefused() ? PaperKit.ERROR : PaperKit.ON);
		}
		else if (row == null) {
			PaperKit.text(graphics, font, Component.translatable(TEXT + "loading"), sideX, 20, PaperKit.INK_SOFT);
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
		int width = side - 14 - 20;
		PaperKit.text(graphics, font, Component.literal(PaperKit.oneLine(font, name, width)), x + 20, y, PaperKit.INK);
		PaperKit.text(graphics, font, Component.literal(PaperKit.oneLine(font, stand.detail().getString(), width)), x + 20,
				y + 9, PaperKit.INK_SOFT);
	}
}
