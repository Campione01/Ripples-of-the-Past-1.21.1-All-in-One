package rotp.addons.heavensdoor.client;

import java.util.List;

import org.lwjgl.glfw.GLFW;

import rotp.addons.heavensdoor.HeavensDoorAddon;
import rotp.addons.heavensdoor.network.BookCommand;
import rotp.addons.heavensdoor.network.BookCommandIntentPayload;
import rotp.addons.heavensdoor.network.BookPlayerOption;
import rotp.addons.heavensdoor.network.OpenBookSnapshotPayload;
import rotp.addons.heavensdoor.state.BookStateRules;
import rotp.core.api.client.hud.HidesModHud;
import rotp.core.client.ui.utils.ScrollGrip;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.CommonInputs;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The players the book's target may no longer attack, as 1.16 showed them: a grid of head buttons
 * (selection_grid_button.png), nine to a row and centred, the name in the tooltip, the title over the grid. A taller
 * screen shows more rows; past that the grid scrolls. The arrow keys move a lit frame over the heads and Enter or Space
 * picks the one under it, as 1.16's head buttons took the keyboard. Escape goes back to the book.
 */
public final class HeavensDoorPlayerSelectionScreen extends Screen implements HidesModHud {
    private static final ResourceLocation BUTTON = HeavensDoorAddon.id("textures/gui/selection_grid_button.png");
    private static final ResourceLocation SCROLLER = ResourceLocation.withDefaultNamespace("widget/scroller");
    private static final ResourceLocation SCROLLER_BACKGROUND =
            ResourceLocation.withDefaultNamespace("widget/scroller_background");
    private static final int FACE = 16;
    private static final int MIN_THUMB = 32;

    private final OpenBookSnapshotPayload snapshot;
    private final Screen book;
    private final List<BookPlayerOption> options;
    private final ScrollGrip grip = new ScrollGrip(new ScrollGrip.Target() {
        @Override
        public double amount() {
            return scroll;
        }

        @Override
        public double max() {
            return grid.maxScroll();
        }

        @Override
        public double viewport() {
            return grid.viewport();
        }

        @Override
        public void scrollTo(double amount) {
            scroll = Mth.clamp(amount, 0, grid.maxScroll());
        }
    }, MIN_THUMB);
    private HeavensDoorPickerMath.Grid grid = new HeavensDoorPickerMath.Grid(0, 0, 0);
    private double scroll;
    private int focused = -1;
    private boolean intentSent;

    /** @param book the open book, which Escape returns to with its session still open */
    public HeavensDoorPlayerSelectionScreen(
            OpenBookSnapshotPayload snapshot, Screen book) {
        super(Component.translatable(
                "gui.rotp_hd.player_selection.title"));
        this.snapshot = snapshot;
        this.book = book;
        this.options = snapshot.playerOptions();
    }

    @Override
    protected void init() {
        super.init();
        grid = new HeavensDoorPickerMath.Grid(width, height, options.size());
        scroll = Mth.clamp(scroll, 0, grid.maxScroll());
        grip.bar(grid.barX(), grid.y(), HeavensDoorPickerMath.BAR_WIDTH, grid.viewport())
                .area(grid.x(), grid.y(), grid.x() + HeavensDoorPickerMath.GRID_WIDTH, grid.y() + grid.viewport());
    }

    @Override
    public void tick() {
        super.tick();
        if (minecraft == null
                || minecraft.player == null
                || minecraft.level == null) {
            onClose();
            return;
        }
        Entity entity = minecraft.level.getEntity(
                snapshot.entityId());
        LivingEntity target = entity instanceof LivingEntity living ? living : null;
        if (!HeavensDoorAddon.isHeavensDoorUser(minecraft.player)
                || !BookScreenSessionRules.shouldRemainOpen(
                minecraft.level.getGameTime(),
                snapshot.sessionExpiresAt(),
                target != null,
                target != null && target.isAlive(),
                target != null ? minecraft.player.distanceToSqr(target) : Double.POSITIVE_INFINITY,
                BookStateRules.actionRange(minecraft.player))) {
            closeSession();
        }
    }

    // 1.16 darkened the world without blurring it
    @Override
    protected void renderBlurredBackground(float partialTick) {}

    @Override
    protected void renderMenuBackground(GuiGraphics graphics) {
        renderTransparentBackground(graphics);
    }

    @Override
    public void render(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(
                font, title, width / 2, grid.titleY(), 0xFFFFFF);
        if (options.isEmpty()) {
            return;
        }
        int hovered = grip.held() ? -1 : grid.indexAt(mouseX, mouseY, scroll);
        graphics.enableScissor(grid.x(), grid.y(), grid.x() + HeavensDoorPickerMath.GRID_WIDTH,
                grid.y() + grid.viewport());
        for (int index = 0; index < options.size(); index++) {
            if (grid.shows(index, scroll)) {
                head(graphics, options.get(index), grid.cellX(index), grid.cellY(index, scroll),
                        index == hovered || index == focused);
            }
        }
        graphics.disableScissor();
        renderBar(graphics);
        if (hovered >= 0) {
            graphics.renderTooltip(font, Component.literal(options.get(hovered).displayName()), mouseX, mouseY);
        }
        else if (grid.shows(focused, scroll)) {
            graphics.renderTooltip(font, Component.literal(options.get(focused).displayName()),
                    grid.cellX(focused) + HeavensDoorPickerMath.CELL, grid.cellY(focused, scroll));
        }
    }

    /** 1.16's PlayerButton: the slot, the face 4 pixels in, the light frame over it under the mouse. */
    private void head(GuiGraphics graphics, BookPlayerOption option, int x, int y, boolean lit) {
        int cell = HeavensDoorPickerMath.CELL;
        RenderSystem.enableBlend();
        graphics.blit(BUTTON, x, y, 0, 0, cell, cell, 48, 48);
        PlayerFaceRenderer.draw(graphics, skin(option.displayName()), x + 4, y + 4, FACE);
        if (lit) {
            RenderSystem.enableBlend();
            graphics.blit(BUTTON, x, y, 0, cell, cell, cell, 48, 48);
        }
        RenderSystem.disableBlend();
    }

    private PlayerSkin skin(String name) {
        PlayerInfo info = minecraft != null && minecraft.getConnection() != null
                ? minecraft.getConnection().getPlayerInfo(name) : null;
        return info != null ? info.getSkin() : DefaultPlayerSkin.get(UUIDUtil.createOfflinePlayerUUID(name));
    }

    private void renderBar(GuiGraphics graphics) {
        if (!grip.scrolls()) {
            return;
        }
        int x = grid.barX();
        int width = HeavensDoorPickerMath.BAR_WIDTH;
        RenderSystem.enableBlend();
        graphics.blitSprite(SCROLLER_BACKGROUND, x, grid.y(), width, grid.viewport());
        graphics.blitSprite(SCROLLER, x, grip.thumbY(), width, grip.thumb());
        RenderSystem.disableBlend();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (ScrollGrip.clicked(mouseX, mouseY, button, grip)) {
            return true;
        }
        int index = button == 0 ? grid.indexAt(mouseX, mouseY, scroll) : -1;
        if (index >= 0) {
            select(options.get(index));
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return ScrollGrip.dragged(mouseY, button, grip) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return ScrollGrip.released(button, grip) | super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (grid.maxScroll() > 0 && scrollY != 0) {
            scroll = HeavensDoorPickerMath.wheel(scroll, scrollY, grid.maxScroll());
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        int across = keyCode == GLFW.GLFW_KEY_RIGHT ? 1 : keyCode == GLFW.GLFW_KEY_LEFT ? -1 : 0;
        int down = keyCode == GLFW.GLFW_KEY_DOWN ? 1 : keyCode == GLFW.GLFW_KEY_UP ? -1 : 0;
        if ((across != 0 || down != 0) && !options.isEmpty()) {
            focused = HeavensDoorPickerMath.step(focused, across, down, options.size());
            scroll = grid.reveal(focused, scroll);
            return true;
        }
        if (CommonInputs.selected(keyCode) && focused >= 0 && focused < options.size()) {
            select(options.get(focused));
            return true;
        }
        return ScrollGrip.keyPressed(keyCode, grip) || super.keyPressed(keyCode, scanCode, modifiers);
    }

    // The heads are drawn, not widgets: the narrator reads the one the keys are on.
    @Override
    protected void updateNarrationState(NarrationElementOutput output) {
        super.updateNarrationState(output);
        if (focused >= 0 && focused < options.size()) {
            NarrationElementOutput head = output.nest();
            head.add(NarratedElementType.TITLE, Component.literal(options.get(focused).displayName()));
            head.add(NarratedElementType.POSITION,
                    Component.translatable("narrator.position.screen", focused + 1, options.size()));
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** Escape goes back to the book, whose session stays open; the book itself ends it. */
    @Override
    public void onClose() {
        if (minecraft != null && !intentSent) {
            minecraft.setScreen(book);
            return;
        }
        super.onClose();
    }

    private void closeSession() {
        if (!intentSent) {
            intentSent = true;
            PacketDistributor.sendToServer(
                    new BookCommandIntentPayload(
                            snapshot.sessionNonce(),
                            BookCommand.CLOSE));
        }
        super.onClose();
    }

    public void closeFromServer(int entityId) {
        if (snapshot.entityId() == entityId) {
            intentSent = true;
            super.onClose();
        }
    }

    private void select(BookPlayerOption option) {
        if (intentSent) {
            return;
        }
        intentSent = true;
        PacketDistributor.sendToServer(
                new BookCommandIntentPayload(
                        snapshot.sessionNonce(),
                        BookCommand.CANNOT_ATTACK_SELECTED_PLAYER,
                        option.optionId()));
        super.onClose();
    }
}
