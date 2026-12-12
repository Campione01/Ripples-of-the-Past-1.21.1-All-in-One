package rotp.addons.whitesnake.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.mojang.blaze3d.systems.RenderSystem;

import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.powersystem.standpower.StandPower;

import rotp.addons.whitesnake.WhitesnakeAddon;
import rotp.addons.whitesnake.disguise.DisguiseTypePolicy;
import rotp.addons.whitesnake.entity.WhitesnakeEntity;
import rotp.addons.whitesnake.network.DisguiseSelectionPayload;
import rotp.addons.whitesnake.network.OpenDisguiseSelectionPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.neoforged.neoforge.network.PacketDistributor;

public final class DisguiseSelectionScreen extends Screen {
    private static final ResourceLocation BUTTON_ATLAS =
            WhitesnakeAddon.id("textures/gui/fmcui_bg.png");
    private static final int BUTTON_HEIGHT = 24;
    private static final int BUTTON_GAP = 4;
    private static final int MAX_COLUMNS = 4;
    private static final int DONOR_BUTTON_SIZE = 24;
    private static final int DONOR_HOVER_U = 24;
    private static final int DONOR_ATLAS_SIZE = 128;
    // the donor frame's 24 pixels and a gap: the name starts after them
    private static final int ICON_COLUMN = DONOR_BUTTON_SIZE + 4;
    private static final int BAR_WIDTH = 4;

    private final DisguisePicker picker = new DisguisePicker();
    private final Map<String, EntityType<?>> types = new HashMap<>();
    private final List<ChoiceButton> choiceButtons = new ArrayList<>();

    private EditBox searchBox;
    private int columns;
    private int rows;
    private int gridLeft;
    private int gridTop;
    private int gridWidth;
    private int buttonWidth;
    private long localExpiry;
    private final UUID sessionId;
    private final long sessionExpiryGameTick;
    private final ScrollGrip grip = new ScrollGrip(new ScrollGrip.Target() {
        @Override
        public double amount() {
            return picker.scrollRow();
        }

        @Override
        public double max() {
            return picker.maxScrollRow(columns, rows);
        }

        @Override
        public double viewport() {
            return rows;
        }

        @Override
        public void scrollTo(double amount) {
            picker.scrollTo((int) Math.round(amount), columns, rows);
            updateButtons();
        }
    }, 8);

    public DisguiseSelectionScreen(
            OpenDisguiseSelectionPayload payload) {
        super(Component.translatable(
                "rotp_whitesnake.disguise.title"));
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
                28,
                searchWidth,
                18,
                Component.translatable(
                        "rotp_whitesnake.disguise.search"));
        searchBox.setMaxLength(80);
        searchBox.setValue(picker.searchText());
        searchBox.setHint(Component.translatable("rotp_whitesnake.disguise.search")
                .withStyle(ChatFormatting.DARK_GRAY));
        searchBox.setTooltip(Tooltip.create(
                Component.translatable("rotp_whitesnake.disguise.search.tip")));
        searchBox.setResponder(value -> {
            picker.search(value);
            updateButtons();
        });
        addRenderableWidget(searchBox);
        setInitialFocus(searchBox);

        gridTop = 54;
        gridWidth = Math.min(620, Math.max(120, width - 30));
        columns = Mth.clamp(gridWidth / 145, 1, MAX_COLUMNS);
        rows = Math.max(
                1,
                (height - gridTop - 30)
                        / (BUTTON_HEIGHT + BUTTON_GAP));
        buttonWidth = (gridWidth
                - (columns - 1) * BUTTON_GAP)
                / columns;
        gridWidth = buttonWidth * columns
                + (columns - 1) * BUTTON_GAP;
        gridLeft = (width - gridWidth) / 2;

        choiceButtons.clear();
        int visibleSlots = columns * rows;
        for (int slot = 0; slot < visibleSlots; slot++) {
            int column = slot % columns;
            int row = slot / columns;
            choiceButtons.add(addRenderableWidget(new ChoiceButton(
                    gridLeft + column * (buttonWidth + BUTTON_GAP),
                    gridTop + row * (BUTTON_HEIGHT + BUTTON_GAP),
                    slot)));
        }
        picker.scrollTo(picker.scrollRow(), columns, rows);
        updateButtons();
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
        picker.load(choices);
    }

    private void updateButtons() {
        List<DisguisePicker.Choice> shown = picker.shown();
        int firstChoice = picker.scrollRow() * columns;
        for (ChoiceButton button : choiceButtons) {
            int choiceIndex = firstChoice + button.slot;
            DisguisePicker.Choice choice = choiceIndex < shown.size() ? shown.get(choiceIndex) : null;
            button.type = choice != null ? types.get(choice.value()) : null;
            button.choice = button.type != null ? choice : null;
            button.visible = button.choice != null;
            button.active = button.choice != null;
            button.setMessage(button.choice != null
                    ? Component.literal(button.choice.name())
                    : Component.empty());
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

    @Override
    public boolean mouseScrolled(
            double mouseX,
            double mouseY,
            double scrollX,
            double scrollY) {
        if (scrollY != 0.0D) {
            int before = picker.scrollRow();
            picker.scrollTo(before + (scrollY > 0.0D ? -1 : 1), columns, rows);
            if (picker.scrollRow() != before) {
                updateButtons();
                return true;
            }
        }
        return super.mouseScrolled(
                mouseX, mouseY, scrollX, scrollY);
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
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (grip.pageKey(keyCode, searchBox == null || !searchBox.isFocused())) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float partialTick) {
        // Screen.render draws the background itself in 1.21; calling it here as well blurred and dimmed the world twice
        super.render(graphics, mouseX, mouseY, partialTick);
        // after super.render, whose background pass would otherwise blur the title
        graphics.drawCenteredString(
                font, title, width / 2, 10, 0xFFFFFF);
        int trackHeight = rows * (BUTTON_HEIGHT + BUTTON_GAP) - BUTTON_GAP;
        int trackX = Math.min(width - BAR_WIDTH - 1, gridLeft + gridWidth + 4);
        grip.bar(trackX, gridTop, BAR_WIDTH, trackHeight)
                .area(gridLeft, gridTop, trackX + BAR_WIDTH, gridTop + trackHeight)
                .renderThin(graphics, 0x80606060, grip.held() ? 0xFFFFFFFF : 0xFFC0C0C0);

        if (picker.shown().isEmpty()) {
            graphics.drawCenteredString(
                    font,
                    Component.translatable(
                            "rotp_whitesnake.disguise.empty"),
                    width / 2,
                    gridTop + 8,
                    0xA0A0A0);
        }
        for (ChoiceButton button : choiceButtons) {
            if (button.choice != null && button.isHovered()) {
                List<String> lines = DisguisePicker.tooltip(button.choice);
                List<Component> tooltip = new ArrayList<>(lines.size());
                for (int i = 0; i < lines.size(); i++) {
                    tooltip.add(i == 0 ? Component.literal(lines.get(i))
                            : Component.literal(lines.get(i)).withStyle(ChatFormatting.GRAY));
                }
                graphics.renderComponentTooltip(font, tooltip, mouseX, mouseY);
                break;
            }
        }
    }

    private void renderIcon(
            GuiGraphics graphics,
            Button button,
            EntityType<?> type) {
        // 1.16 FormButton enabled blending for its frame (fmcui_bg.png is semi-transparent); a plain blit does not
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        graphics.blit(
                BUTTON_ATLAS,
                button.getX(),
                button.getY(),
                button.isHoveredOrFocused()
                        ? DONOR_HOVER_U
                        : 0,
                0,
                DONOR_BUTTON_SIZE,
                DONOR_BUTTON_SIZE,
                DONOR_ATLAS_SIZE,
                DONOR_ATLAS_SIZE);
        RenderSystem.disableBlend();
        SpawnEggItem spawnEgg = SpawnEggItem.byId(type);
        if (spawnEgg != null) {
            graphics.renderItem(
                    new ItemStack(spawnEgg),
                    button.getX() + 4,
                    button.getY() + 4);
            return;
        }

        int left = button.getX() + 5;
        int top = button.getY() + 5;
        graphics.fill(left, top, left + 14, top + 14, 0xFF505050);
        String name = type.getDescription().getString();
        String initial = name.isEmpty()
                ? "?"
                : name.substring(0, 1).toUpperCase(Locale.ROOT);
        graphics.drawCenteredString(
                font, initial, left + 7, top + 3, 0xFFFFFF);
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

    /** A form's button: the donor frame with its icon in a column of its own, the name after it. */
    private final class ChoiceButton extends Button {
        private final int slot;
        private DisguisePicker.Choice choice;
        private EntityType<?> type;

        private ChoiceButton(int x, int y, int slot) {
            super(x, y, buttonWidth, BUTTON_HEIGHT, Component.empty(), ignored -> {}, DEFAULT_NARRATION);
            this.slot = slot;
        }

        @Override
        public void onPress() {
            if (type != null) {
                select(type);
            }
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            super.renderWidget(graphics, mouseX, mouseY, partialTick);
            if (type != null) {
                renderIcon(graphics, this, type);
            }
        }

        @Override
        public void renderString(GuiGraphics graphics, Font font, int color) {
            renderScrollingString(graphics, font, getMessage(), getX() + ICON_COLUMN, getY(),
                    getX() + getWidth() - 3, getY() + getHeight(), color);
        }
    }
}
