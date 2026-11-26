package rotp.core.mechanics.explorer_map_creation.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.IntConsumer;

import org.lwjgl.glfw.GLFW;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapDecorationType;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.core.JojoMod;
import rotp.core.mechanics.explorer_map_creation.ClExplorerMapDataPacket;
import rotp.core.mechanics.explorer_map_creation.ExplorerMapMenu;
import rotp.core.mechanics.explorer_map_creation.ExplorerMapRules;

/** The explorer map mode of the cartography table: the destination's X and Z, its icon and the map's name. */
public class ExplorerMapScreen extends AbstractContainerScreen<ExplorerMapMenu> {
	private static final ResourceLocation BACKGROUND = JojoMod.resLoc("textures/gui/container/cartography_table2.png");
	private static final ResourceLocation NAME_FIELD = JojoMod.resLoc("textures/gui/container/cartography_table2_name_field.png");
	private static final int ICON = 16;
	private static final int ICONS_IN_ROW = 5;
	private static final int ICON_ROWS_SHOWN = 3;
	// the vanilla scroller in the free strip right of the icon grid (x 122..128 of the table)
	private static final ResourceLocation SCROLLER = ResourceLocation.withDefaultNamespace("widget/scroller");
	private static final ResourceLocation SCROLLER_BACKGROUND = ResourceLocation.withDefaultNamespace("widget/scroller_background");
	private static final int BAR_X = 122;
	private static final int BAR_WIDTH = 6;

	private final List<IconChoice> choices = new ArrayList<>();
	private IconChoice chosenButton;
	private EditBox nameField;
	private EditBox xField;
	private EditBox zField;
	private boolean choosing;
	private int firstRow;
	private final ScrollGrip grip = new ScrollGrip(new ScrollGrip.Target() {
		@Override
		public double amount() {
			return firstRow * ICON;
		}

		@Override
		public double max() {
			return Math.max(0, iconRows() - ICON_ROWS_SHOWN) * ICON;
		}

		@Override
		public double viewport() {
			return ICON_ROWS_SHOWN * ICON;
		}

		@Override
		public void scrollTo(double amount) {
			firstRow = Math.max(0, Math.min(iconRows() - ICON_ROWS_SHOWN, (int) Math.round(amount / ICON)));
		}
	}, 8);

	public ExplorerMapScreen(ExplorerMapMenu menu, Inventory playerInventory, Component title) {
		super(menu, playerInventory, title);
		this.titleLabelY -= 2;
	}

	@Override
	protected void init() {
		super.init();
		for (Button button : ExplorerMapModeButtons.create(this, true)) {
			addRenderableWidget(button);
		}
		choices.clear();
		minecraft.level.registryAccess().registryOrThrow(Registries.MAP_DECORATION_TYPE).holders()
				.filter(ExplorerMapRules::canMark)
				.forEach(holder -> choices.add(addRenderableWidget(new IconChoice(holder, button -> choose(holder)))));
		chosenButton = addRenderableWidget(new IconChoice(menu.icon, button -> choosing = !choosing));
		chosenButton.setPosition(leftPos + 27, topPos + 41);

		xField = numberField(leftPos + 57, topPos + 34, "X", menu.posX, value -> {
			if (menu.setTargetPosX(ExplorerMapRules.clampToBorder(value, minecraft.level.getWorldBorder(), true))) {
				PacketDistributor.sendToServer(ClExplorerMapDataPacket.posX(menu.posX));
			}
		});
		zField = numberField(leftPos + 57, topPos + 50, "Z", menu.posZ, value -> {
			if (menu.setTargetPosZ(ExplorerMapRules.clampToBorder(value, minecraft.level.getWorldBorder(), false))) {
				PacketDistributor.sendToServer(ClExplorerMapDataPacket.posZ(menu.posZ));
			}
		});
		nameField = new EditBox(font, leftPos + 39, topPos + 18, 103, 12, CommonComponents.EMPTY);
		nameField.setTextColor(-1);
		nameField.setTextColorUneditable(-1);
		nameField.setBordered(false);
		nameField.setMaxLength(ExplorerMapRules.NAME_MAX);
		nameField.setValue(menu.itemName);
		nameField.setResponder(name -> {
			if (menu.setMapItemName(name)) {
				PacketDistributor.sendToServer(ClExplorerMapDataPacket.name(menu.itemName));
			}
		});
		addRenderableWidget(nameField);
	}

	private EditBox numberField(int x, int y, String name, int value, IntConsumer onValue) {
		EditBox field = new EditBox(font, x, y, 70, 14, Component.literal(name));
		field.setFilter(text -> text.matches("-?\\d{0,8}"));
		field.setValue(String.valueOf(value));
		field.setResponder(text -> {
			try {
				onValue.accept(Integer.parseInt(text));
			}
			catch (NumberFormatException notYet) {
				// "" or "-" while typing
			}
		});
		return addRenderableWidget(field);
	}

	private void choose(Holder<MapDecorationType> icon) {
		if (menu.setTargetIcon(icon)) {
			chosenButton.icon = icon;
			PacketDistributor.sendToServer(ClExplorerMapDataPacket.icon(icon));
		}
		choosing = false;
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		chosenButton.visible = !choosing;
		xField.visible = !choosing;
		zField.visible = !choosing;
		nameField.visible = !choosing;
		firstRow = Math.max(0, Math.min(firstRow, iconRows() - ICON_ROWS_SHOWN));
		for (int i = 0; i < choices.size(); i++) {
			int row = i / ICONS_IN_ROW - firstRow;
			IconChoice choice = choices.get(i);
			choice.visible = choosing && row >= 0 && row < ICON_ROWS_SHOWN;
			choice.setPosition(leftPos + 40 + i % ICONS_IN_ROW * ICON, topPos + 15 + row * ICON);
		}
		if (choosing) {
			grip.bar(leftPos + BAR_X, topPos + 15, BAR_WIDTH, ICON_ROWS_SHOWN * ICON)
					.area(leftPos + 40, topPos + 15, leftPos + BAR_X + BAR_WIDTH, topPos + 15 + ICON_ROWS_SHOWN * ICON);
		}
		else {
			grip.bar(0, 0, 0, 0);
		}
		super.render(graphics, mouseX, mouseY, partialTick);
		if (grip.scrolls()) {
			graphics.blitSprite(SCROLLER_BACKGROUND, leftPos + BAR_X, topPos + 15, BAR_WIDTH, ICON_ROWS_SHOWN * ICON);
			graphics.blitSprite(SCROLLER, leftPos + BAR_X, grip.thumbY(), BAR_WIDTH, grip.thumb());
		}
		renderTooltip(graphics, mouseX, mouseY);
	}

	private int iconRows() {
		return (choices.size() + ICONS_IN_ROW - 1) / ICONS_IN_ROW;
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		return grip.mouseClicked(mouseX, mouseY, button) || super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		return grip.mouseDragged(mouseY, button) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		boolean released = grip.mouseReleased(button);
		return super.mouseReleased(mouseX, mouseY, button) || released;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (choosing && scrollY != 0) {
			firstRow += scrollY > 0 ? -1 : 1;
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
		graphics.blit(BACKGROUND, leftPos, topPos, 0, 0, imageWidth, imageHeight);
		if (nameField.visible) {
			graphics.blit(NAME_FIELD, leftPos + 36, topPos + 14, 0, 0, 110, 16, 110, 16);
		}
	}

	@Override
	protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
		super.renderLabels(graphics, mouseX, mouseY);
		if (xField.visible) {
			graphics.drawString(font, "X", xField.getX() - leftPos - 9, xField.getY() - topPos + 3, 0x404040, false);
			graphics.drawString(font, "Z", zField.getX() - leftPos - 9, zField.getY() - topPos + 3, 0x404040, false);
		}
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			minecraft.player.closeContainer();
			return true;
		}
		if (choosing && grip.pageKey(keyCode, true)) {
			return true;
		}
		// typing in a field must not drop items or close the screen with the inventory key
		for (EditBox field : List.of(nameField, xField, zField)) {
			if (field.isFocused() && field.visible && (field.keyPressed(keyCode, scanCode, modifiers) || field.canConsumeInput())) {
				return true;
			}
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	/** A map icon as a button: its sprite from the map icons, or the whole texture for an icon this mod draws itself. */
	static class IconChoice extends Button {
		Holder<MapDecorationType> icon;

		IconChoice(Holder<MapDecorationType> icon, Button.OnPress onPress) {
			super(0, 0, ICON, ICON, CommonComponents.EMPTY, onPress, Button.DEFAULT_NARRATION);
			this.icon = icon;
			icon.unwrapKey().ifPresent(key -> setTooltip(Tooltip.create(Component.literal(key.location().toString()))));
		}

		@Override
		protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
			drawIcon(graphics, icon, getX(), getY());
			if (isHoveredOrFocused()) {
				graphics.fill(getX(), getY(), getX() + ICON, getY() + ICON, 0x80FFFFFF);
			}
		}
	}

	static void drawIcon(GuiGraphics graphics, Holder<MapDecorationType> icon, int x, int y) {
		TextureAtlasSprite sprite = Minecraft.getInstance().getMapDecorationTextures()
				.get(new MapDecoration(icon, (byte) 0, (byte) 0, (byte) 0, Optional.empty()));
		if (sprite.contents().name().equals(MissingTextureAtlasSprite.getLocation())) {
			// the pillarman temple and the meteorite have their own renderer and textures/map/<name>.png
			ResourceLocation asset = icon.value().assetId();
			graphics.blit(asset.withPath("textures/map/" + asset.getPath() + ".png"), x, y, 0, 0, ICON, ICON, ICON, ICON);
		}
		else {
			graphics.blit(x, y, 0, ICON, ICON, sprite);
		}
	}
}
