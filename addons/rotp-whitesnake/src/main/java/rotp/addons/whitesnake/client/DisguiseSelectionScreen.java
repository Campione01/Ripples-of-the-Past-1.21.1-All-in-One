package rotp.addons.whitesnake.client;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;

import rotp.core.api.client.hud.HidesModHud;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.impl.stands.goldexperience.client.LifeformPortrait;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.mc.entitysubtype.EntitySubtype;
import rotp.core.util.mc.entitysubtype.EntityTypeToInstance;
import rotp.core.util.mod.LogOnce;

import rotp.addons.whitesnake.WhitesnakeAddon;
import rotp.addons.whitesnake.disguise.DisguiseTypePolicy;
import rotp.addons.whitesnake.entity.WhitesnakeEntity;
import rotp.addons.whitesnake.network.DisguiseSelectionPayload;
import rotp.addons.whitesnake.network.OpenDisguiseSelectionPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Whitesnake's disguise picker in its 1.16 art: fmcui_bg.png's slots with the creature's head icon in each, the name
 * on hover, the creatures under their mod's name, with a search (names, or {@code mod:}).
 */
public final class DisguiseSelectionScreen extends Screen implements HidesModHud {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation SLOTS =
            WhitesnakeAddon.id("textures/gui/fmcui_bg.png");
    private static final ResourceLocation SCROLLER = ResourceLocation.withDefaultNamespace("widget/scroller");
    private static final ResourceLocation SCROLLER_BACKGROUND =
            ResourceLocation.withDefaultNamespace("widget/scroller_background");
    private static final int ATLAS = 128;
    private static final int HOVER_U = 24;
    private static final int ICON = 16;
    private static final int ICON_INSET = 4;
    private static final int HOVER_Z = 200;
    private static final int GRID_TOP = 36;
    private static final int GRID_BELOW = 30;
    private static final int MIN_THUMB = 32;

    private final DisguisePicker picker = new DisguisePicker();
    private final Map<String, EntityType<?>> types = new HashMap<>();
    private final Map<EntityType<?>, Optional<ResourceLocation>> icons = new HashMap<>();
    private final UUID sessionId;
    private final long sessionExpiryGameTick;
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
    private DisguiseGrid grid = DisguiseGrid.of(0, 0, 0, List.of(), true);
    private EditBox searchBox;
    private GridButton gridButton;
    private DisguiseGrid.Slot cursor;
    private double scroll;
    private long localExpiry;

    public DisguiseSelectionScreen(
            OpenDisguiseSelectionPayload payload) {
        // for the narrator alone, the skill's own name; nothing on the page repeats it
        super(Component.translatable(
                "rotp_whitesnake.ability.disguise"));
        sessionId = payload.sessionId();
        sessionExpiryGameTick = payload.expiryGameTick();
    }

    public static void open(OpenDisguiseSelectionPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!(minecraft.screen instanceof DisguiseSelectionScreen screen)
                || !screen.hasSession(payload.sessionId())) {
            minecraft.setScreen(new DisguiseSelectionScreen(payload));
        }
    }

    public boolean hasSession(UUID candidateSessionId) {
        return sessionId.equals(candidateSessionId);
    }

    public UUID sessionId() {
        return sessionId;
    }

    @Override
    protected void init() {
        super.init();
        if (minecraft == null || minecraft.level == null) {
            onClose();
            return;
        }
        localExpiry = sessionExpiryGameTick;
        loadChoices();

        int searchWidth = Math.min(260, Math.max(120, width - 40));
        searchBox = new EditBox(
                font,
                (width - searchWidth) / 2,
                10,
                searchWidth,
                18,
                Component.translatable(
                        "rotp_whitesnake.disguise.search"));
        searchBox.setMaxLength(80);
        searchBox.setValue(picker.searchText());
        searchBox.setHint(Component.translatable("rotp_whitesnake.disguise.search")
                .withStyle(ChatFormatting.DARK_GRAY));
        searchBox.setResponder(value -> {
            picker.search(value);
            scroll = 0;
            relayout();
        });
        addRenderableWidget(searchBox);
        gridButton = addWidget(new GridButton());
        setInitialFocus(searchBox);
        relayout();
    }

    private void loadChoices() {
        if (minecraft == null || minecraft.level == null) {
            return;
        }
        List<DisguisePicker.Choice> choices = new ArrayList<>();
        types.clear();
        for (EntityType<?> type : DisguiseTypePolicy.collectAllowed(minecraft.level)) {
            String id = EntityType.getKey(type).toString();
            choices.add(new DisguisePicker.Choice(type.getDescription().getString(), id, id));
            types.put(id, type);
        }
        picker.load(choices, order());
    }

    private Comparator<String> order() {
        String code = minecraft != null ? minecraft.getLanguageManager().getSelected() : "en_us";
        Collator collator = Collator.getInstance(Locale.forLanguageTag(code.replace('_', '-')));
        collator.setStrength(Collator.PRIMARY);
        return collator::compare;
    }

    private void relayout() {
        grid = DisguiseGrid.of(width, GRID_TOP, height - GRID_BELOW, picker.groupSizes(), true);
        scroll = Mth.clamp(scroll, 0, grid.maxScroll());
        gridButton.setRectangle(grid.gridWidth(), grid.viewport(), grid.left(), grid.top());
        gridButton.active = !picker.shown().isEmpty();
        cursor = new DisguiseGrid.Slot(0, 0);
        if (gridButton.active) gridButton.setMessage(Component.literal(choice().name()));
        grip.bar(grid.barX(), grid.top(), DisguiseGrid.BAR_WIDTH, grid.viewport())
                .area(grid.left(), grid.top(), grid.left() + grid.gridWidth(), grid.bottom());
    }

    private DisguisePicker.Choice choice() {
        return picker.groups().get(cursor.group()).choices().get(cursor.index());
    }

    private final class GridButton extends AbstractButton {
        GridButton() {
            super(0, GRID_TOP, 0, 0, Component.empty());
        }

        @Override
        public boolean mouseClicked(double x, double y, int button) {
            return false; // The screen hit-tests slots, including gaps and headings.
        }

        @Override
        public void setFocused(boolean focused) {
            super.setFocused(focused);
            if (focused && active) reveal();
        }

        private void reveal() {
            scroll = grid.reveal(cursor, (int) Math.round(scroll));
            setMessage(Component.literal(choice().name()));
        }

        @Override
        public void onPress() {
            select(types.get(choice().value()));
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }

        @Override
        public boolean keyPressed(int key, int scanCode, int modifiers) {
            int dx = 0;
            int dy = 0;
            int steps = 1;
            switch (key) {
                case GLFW.GLFW_KEY_LEFT -> dx = -1;
                case GLFW.GLFW_KEY_RIGHT -> dx = 1;
                case GLFW.GLFW_KEY_UP -> dy = -1;
                case GLFW.GLFW_KEY_DOWN -> dy = 1;
                case GLFW.GLFW_KEY_HOME -> cursor = new DisguiseGrid.Slot(0, 0);
                case GLFW.GLFW_KEY_END -> {
                    int last = grid.groups().size() - 1;
                    cursor = new DisguiseGrid.Slot(last, grid.groups().get(last) - 1);
                }
                case GLFW.GLFW_KEY_PAGE_UP, GLFW.GLFW_KEY_PAGE_DOWN -> {
                    dy = key == GLFW.GLFW_KEY_PAGE_UP ? -1 : 1;
                    steps = Math.max(1, grid.viewport() / DisguiseGrid.PITCH);
                }
                default -> { return super.keyPressed(key, scanCode, modifiers); }
            }
            for (int i = 0; i < steps; i++) cursor = grid.move(cursor, dx, dy);
            reveal();
            return true;
        }
    }

    private void select(EntityType<?> type) {
        PacketDistributor.sendToServer(
                new DisguiseSelectionPayload(
                        sessionId, EntityType.getKey(type)));
        onClose();
    }

    @Override
    public void tick() {
        super.tick();
        WhitesnakeEntity whitesnake = currentWhitesnake();
        if (minecraft == null
                || minecraft.level == null
                || minecraft.level.getGameTime() > localExpiry
                || whitesnake == null
                || whitesnake.isDisguised()) {
            onClose();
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
        if (picker.shown().isEmpty()) {
            return;
        }
        int scrolled = (int) Math.round(scroll);
        boolean keyboard = gridButton.isFocused() && minecraft.getLastInputType().isKeyboard();
        DisguiseGrid.Slot hovered = keyboard ? cursor : grip.held() ? null : grid.at(mouseX, mouseY, scrolled);
        List<DisguisePicker.Group> groups = picker.groups();
        graphics.enableScissor(grid.left(), grid.top(), grid.left() + grid.gridWidth(), grid.bottom());
        for (int group = 0; group < groups.size(); group++) {
            List<DisguisePicker.Choice> choices = groups.get(group).choices();
            int headingY = grid.headingY(group, scrolled);
            if (headingY >= grid.bottom()) break;
            if (headingY + DisguiseGrid.HEADING > grid.top()) {
                heading(graphics, groups.get(group).modName(), headingY);
            }
            int first = Math.max(0, (grid.top() - headingY - DisguiseGrid.HEADING) / DisguiseGrid.PITCH) * grid.columns();
            for (int index = first; index < choices.size(); index++) {
                int y = grid.slotY(group, index, scrolled);
                if (y >= grid.bottom()) break;
                if (y + DisguiseGrid.SLOT > grid.top()) {
                    slot(graphics, types.get(choices.get(index).value()), grid.slotX(index), y,
                            hovered != null && hovered.group() == group && hovered.index() == index, partialTick);
                }
            }
        }
        graphics.disableScissor();
        renderBar(graphics);
        if (hovered != null) {
            List<String> lines = DisguisePicker.tooltip(groups.get(hovered.group()).choices().get(hovered.index()));
            List<Component> tooltip = new ArrayList<>(lines.size());
            for (int i = 0; i < lines.size(); i++) {
                tooltip.add(i == 0 ? Component.literal(lines.get(i))
                        : Component.literal(lines.get(i)).withStyle(ChatFormatting.GRAY));
            }
            graphics.renderComponentTooltip(font, tooltip, keyboard ? grid.slotX(cursor.index()) + DisguiseGrid.SLOT : mouseX,
                    keyboard ? grid.slotY(cursor.group(), cursor.index(), scrolled) : mouseY);
        }
    }

    private void heading(GuiGraphics graphics, String modName, int y) {
        String shown = font.plainSubstrByWidth(modName, grid.gridWidth() - 8);
        int left = grid.left();
        graphics.drawString(font, shown, left, y + 2, 0xFFAAAAAA);
        graphics.fill(left + font.width(shown) + 4, y + 6, left + grid.gridWidth(), y + 7, 0x60FFFFFF);
    }

    /** 1.16's FormButton: the slot, the picture 4 pixels in, the light frame over both under the mouse. */
    private void slot(GuiGraphics graphics, @Nullable EntityType<?> type, int x, int y, boolean lit,
            float partialTick) {
        int size = DisguiseGrid.SLOT;
        // fmcui_bg.png is semi-transparent, and 1.16 drew it blended
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        graphics.blit(SLOTS, x, y, 0, 0, size, size, ATLAS, ATLAS);
        RenderSystem.disableBlend();
        if (type != null) {
            creature(graphics, type, x + ICON_INSET, y + ICON_INSET, partialTick);
        }
        if (lit) {
            graphics.pose().pushPose();
            // over the creature, which is drawn in front of the slot
            graphics.pose().translate(0, 0, HOVER_Z);
            RenderSystem.enableBlend();
            graphics.blit(SLOTS, x, y, HOVER_U, 0, size, size, ATLAS, ATLAS);
            RenderSystem.disableBlend();
            graphics.pose().popPose();
        }
    }

    /** Its head icon, as 1.16 showed it; a creature without one is drawn small, else its egg or its letters. */
    private void creature(GuiGraphics graphics, EntityType<?> type, int x, int y, float partialTick) {
        Optional<ResourceLocation> icon = icons.computeIfAbsent(type, this::headIcon);
        if (icon.isPresent()) {
            RenderSystem.enableBlend();
            graphics.blit(icon.get(), x, y, 0, 0, ICON, ICON, ICON, ICON);
            RenderSystem.disableBlend();
            return;
        }
        LifeformPortrait.render(graphics, null, EntityType.getKey(type), x, y, ICON, false, partialTick);
    }

    /** The core's head icon of a creature: its texture's path with entity_icon for entity, where the core looks too. */
    private Optional<ResourceLocation> headIcon(EntityType<?> type) {
        if (minecraft == null || minecraft.level == null) {
            return Optional.empty();
        }
        Entity entity = EntityTypeToInstance.getEntityInstance(EntitySubtype.base(type), minecraft.level);
        if (entity == null) {
            return Optional.empty();
        }
        ResourceLocation texture;
        try {
            texture = minecraft.getEntityRenderDispatcher().getRenderer(entity).getTextureLocation(entity);
        }
        catch (RuntimeException unrenderable) {
            LogOnce.debug(LOGGER, type, "{} has no head icon", EntityType.getKey(type), unrenderable);
            return Optional.empty();
        }
        String path = texture != null ? texture.getPath() : "";
        if (!path.contains("/entity/")) {
            return Optional.empty();
        }
        path = path.contains("/model/entity/")
                ? path.replace("/model/entity/", "/entity_icon/")
                : path.replace("/entity/", "/entity_icon/");
        ResourceLocation icon = ResourceLocation.fromNamespaceAndPath(texture.getNamespace(), path);
        return minecraft.getResourceManager().getResource(icon).isPresent() ? Optional.of(icon) : Optional.empty();
    }

    private void renderBar(GuiGraphics graphics) {
        if (!grip.scrolls()) {
            return;
        }
        RenderSystem.enableBlend();
        graphics.blitSprite(SCROLLER_BACKGROUND, grid.barX(), grid.top(), DisguiseGrid.BAR_WIDTH, grid.viewport());
        graphics.blitSprite(SCROLLER, grid.barX(), grip.thumbY(), DisguiseGrid.BAR_WIDTH, grip.thumb());
        RenderSystem.disableBlend();
    }

    @Nullable
    private EntityType<?> typeAt(double mouseX, double mouseY) {
        DisguiseGrid.Slot slot = grid.at(mouseX, mouseY, (int) Math.round(scroll));
        return slot != null ? types.get(picker.groups().get(slot.group()).choices().get(slot.index()).value()) : null;
    }

    @Override
    public boolean mouseScrolled(
            double mouseX,
            double mouseY,
            double scrollX,
            double scrollY) {
        if (grid.maxScroll() > 0 && scrollY != 0.0D) {
            if (gridButton.isFocused()) clearFocus();
            scroll = Mth.clamp(scroll - scrollY * DisguiseGrid.PITCH, 0, grid.maxScroll());
            return true;
        }
        return super.mouseScrolled(
                mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (grip.mouseClicked(mouseX, mouseY, button)) {
            if (gridButton.isFocused()) clearFocus();
            return true;
        }
        EntityType<?> type = button == 0 ? typeAt(mouseX, mouseY) : null;
        if (type != null) {
            select(type);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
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
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!gridButton.isFocused() && grip.pageKey(keyCode, searchBox == null || !searchBox.isFocused())) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private WhitesnakeEntity currentWhitesnake() {
        if (minecraft == null
                || minecraft.player == null
                || !WhitesnakeAddon.isActiveWhitesnakeUser(
                        minecraft.player, "disguise")) {
            return null;
        }
        StandPower power = StandPower.get(minecraft.player);
        return power != null
                        && power.getSummonedStandEntity()
                                instanceof WhitesnakeEntity whitesnake
                ? whitesnake
                : null;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
