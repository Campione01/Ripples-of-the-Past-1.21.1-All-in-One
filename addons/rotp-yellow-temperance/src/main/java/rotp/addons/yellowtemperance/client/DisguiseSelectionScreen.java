package rotp.addons.yellowtemperance.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import rotp.addons.yellowtemperance.YellowTemperanceAddon;
import rotp.addons.yellowtemperance.disguise.DisguiseMode;
import rotp.addons.yellowtemperance.disguise.DisguisePolicy;
import rotp.addons.yellowtemperance.entity.YellowTemperanceControllerEntity;
import rotp.addons.yellowtemperance.network.DisguiseSelectionPayload;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.standpower.type.StandType;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.neoforged.neoforge.network.PacketDistributor;

public final class DisguiseSelectionScreen extends Screen {
    private static final int BUTTON_HEIGHT = 22;
    private static final int BUTTON_GAP = 4;
    private static final int MAX_COLUMNS = 4;
    private static final int ICON_COLUMN = 22;
    private static final int BAR_WIDTH = 4;

    private final DisguiseMode mode;
    private final DisguisePicker picker = new DisguisePicker();
    private final List<ChoiceButton> choiceButtons = new ArrayList<>();
    private final Map<String, EntityType<?>> entityIcons = new HashMap<>();
    private final Map<String, PlayerInfo> playerIcons = new HashMap<>();
    private final Map<String, GuiIcon> standIcons = new HashMap<>();
    private EditBox searchBox;
    private int columns;
    private int rows;
    private int gridLeft;
    private int gridTop;
    private int gridWidth;
    private int buttonWidth;
    private long localExpiry = -1L;
    private boolean standSelf;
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

    private DisguiseSelectionScreen(DisguiseMode mode) {
        super(Component.translatable(
                "rotp_yellowtemperance.disguise.title."
                        + mode.name().toLowerCase(Locale.ROOT)));
        this.mode = mode;
    }

    public static void open(DisguiseMode mode) {
        Minecraft minecraft = Minecraft.getInstance();
        if (mode != DisguiseMode.NONE
                && minecraft.screen == null) {
            minecraft.setScreen(
                    new DisguiseSelectionScreen(mode));
        }
    }

    @Override
    protected void init() {
        super.init();
        if (minecraft == null || minecraft.level == null) {
            onClose();
            return;
        }
        // the selection window runs from the opening, not from the last resize
        if (localExpiry < 0L) {
            localExpiry = minecraft.level.getGameTime()
                    + YellowTemperanceControllerEntity
                            .SELECTION_WINDOW_TICKS;
        }
        choiceButtons.clear();
        picker.load(loadChoices());

        int searchWidth = Math.min(
                260, Math.max(120, width - 40));
        searchBox = new EditBox(
                font,
                (width - searchWidth) / 2,
                28,
                searchWidth,
                18,
                Component.translatable(
                        "rotp_yellowtemperance.disguise.search"));
        searchBox.setMaxLength(80);
        searchBox.setValue(picker.searchText());
        searchBox.setHint(Component.translatable("rotp_yellowtemperance.disguise.search")
                .withStyle(ChatFormatting.DARK_GRAY));
        searchBox.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
                Component.translatable("rotp_yellowtemperance.disguise.search.tip")));
        searchBox.setResponder(value -> {
            picker.search(value);
            updateButtons();
        });
        addRenderableWidget(searchBox);
        setInitialFocus(searchBox);

        gridTop = 54;
        gridWidth = Math.min(
                620, Math.max(120, width - 30));
        columns = Mth.clamp(gridWidth / 145, 1, MAX_COLUMNS);
        rows = Math.max(
                1,
                (height - gridTop - 30)
                        / (BUTTON_HEIGHT + BUTTON_GAP));
        buttonWidth = (gridWidth
                - (columns - 1) * BUTTON_GAP) / columns;
        gridWidth = buttonWidth * columns
                + (columns - 1) * BUTTON_GAP;
        gridLeft = (width - gridWidth) / 2;

        int visibleSlots = columns * rows;
        for (int slot = 0; slot < visibleSlots; slot++) {
            int column = slot % columns;
            int row = slot / columns;
            choiceButtons.add(addRenderableWidget(new ChoiceButton(
                    gridLeft + column * (buttonWidth + BUTTON_GAP),
                    gridTop + row * (BUTTON_HEIGHT + BUTTON_GAP),
                    slot)));
        }
        if (mode == DisguiseMode.STAND) {
            addRenderableWidget(
                    Button.builder(
                                    standTargetLabel(),
                                    button -> {
                                        standSelf = !standSelf;
                                        button.setMessage(
                                                standTargetLabel());
                                    })
                            .pos((width - 200) / 2, height - 24)
                            .size(200, 20)
                            .build());
        }
        picker.scrollTo(picker.scrollRow(), columns, rows);
        updateButtons();
    }

    private Component standTargetLabel() {
        return Component.translatable(
                standSelf
                        ? "rotp_yellowtemperance.disguise.stand_target.self"
                        : "rotp_yellowtemperance.disguise.stand_target.beside");
    }

    private List<DisguisePicker.Choice> loadChoices() {
        List<DisguisePicker.Choice> choices = new ArrayList<>();
        entityIcons.clear();
        playerIcons.clear();
        standIcons.clear();
        switch (mode) {
            case ENTITY -> {
                for (EntityType<?> type :
                        BuiltInRegistries.ENTITY_TYPE) {
                    if (DisguisePolicy.isAllowedEntity(
                            type, minecraft.level)) {
                        ResourceLocation id = EntityType.getKey(type);
                        choices.add(new DisguisePicker.Choice(
                                type.getDescription().getString(),
                                id.toString(), id.toString()));
                        entityIcons.put(id.toString(), type);
                    }
                }
            }
            case PLAYER -> {
                var connection = minecraft.getConnection();
                if (connection != null) {
                    connection.getOnlinePlayers().forEach(info -> {
                        String value = info.getProfile().getId().toString();
                        choices.add(new DisguisePicker.Choice(
                                info.getProfile().getName(), value, null));
                        playerIcons.put(value, info);
                    });
                }
            }
            case STAND -> {
                StandSkinsLoader skins = StandSkinsLoader.getInstance();
                JojoRegistries.DEFAULT_STANDS_REG
                        .entrySet().forEach(entry -> {
                            ResourceLocation id =
                                    entry.getKey().location();
                            if (DisguisePolicy.isAllowedStand(
                                            id, entry.getValue())
                                    && !id.equals(
                                            YellowTemperanceAddon.id(
                                                    "yellow_temperance"))) {
                                StandType type = entry.getValue();
                                choices.add(new DisguisePicker.Choice(
                                        type.name.get().getString(), id.toString(), id.toString()));
                                StandSkin skin = skins != null ? skins.getDefaultSkin(id) : null;
                                if (skin != null && skin.getStandIcon() != null) {
                                    standIcons.put(id.toString(), skin.getStandIcon());
                                }
                            }
                        });
            }
            case STAND_SELF, NONE -> {
            }
        }
        return choices;
    }

    private void updateButtons() {
        List<DisguisePicker.Choice> shown = picker.shown();
        int firstChoice = picker.scrollRow() * columns;
        for (ChoiceButton button : choiceButtons) {
            int choiceIndex = firstChoice + button.slot;
            button.choice = choiceIndex < shown.size() ? shown.get(choiceIndex) : null;
            button.visible = button.choice != null;
            button.active = button.choice != null;
            button.setMessage(button.choice != null
                    ? Component.literal(button.choice.name())
                    : Component.empty());
        }
    }

    private void select(DisguisePicker.Choice choice) {
        PacketDistributor.sendToServer(
                new DisguiseSelectionPayload(
                        (standSelf ? DisguiseMode.STAND_SELF : mode).id(),
                        choice.value()));
        onClose();
    }

    @Override
    public void tick() {
        super.tick();
        // A disguise already on is no reason to close: the Stand disguise goes on top of it,
        // and the server has not yet taken the old one off when an entity or player screen opens.
        YellowTemperanceControllerEntity controller =
                minecraft != null && minecraft.player != null
                        ? YellowTemperanceAddon.controller(
                                minecraft.player)
                        : null;
        if (minecraft == null
                || minecraft.level == null
                || minecraft.level.getGameTime() > localExpiry
                || controller == null) {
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
                            "rotp_yellowtemperance.disguise.empty"),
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

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** A choice's button: its icon in a column of its own, the name after it. */
    private final class ChoiceButton extends Button {
        private final int slot;
        private DisguisePicker.Choice choice;

        private ChoiceButton(int x, int y, int slot) {
            super(x, y, buttonWidth, BUTTON_HEIGHT, Component.empty(), ignored -> {}, DEFAULT_NARRATION);
            this.slot = slot;
        }

        @Override
        public void onPress() {
            if (choice != null) {
                select(choice);
            }
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            super.renderWidget(graphics, mouseX, mouseY, partialTick);
            if (choice == null) {
                return;
            }
            int x = getX() + 3;
            int y = getY() + (getHeight() - 16) / 2;
            PlayerInfo info = playerIcons.get(choice.value());
            GuiIcon stand = standIcons.get(choice.value());
            EntityType<?> type = entityIcons.get(choice.value());
            SpawnEggItem egg = type != null ? SpawnEggItem.byId(type) : null;
            if (stand != null) {
                RenderSystem.enableBlend();
                stand.render(graphics.pose(), x, y, 16, 16, 0xFFFFFFFF);
            }
            else if (info != null) {
                PlayerFaceRenderer.draw(graphics, info.getSkin().texture(), x, y, 16);
            }
            else if (egg != null) {
                graphics.renderItem(new ItemStack(egg), x, y);
            }
            else {
                String initial = choice.name().isEmpty() ? "?"
                        : choice.name().substring(0, 1).toUpperCase(Locale.ROOT);
                graphics.drawCenteredString(font, initial, x + 8, y + 4, 0xFFFFFF);
            }
        }

        @Override
        public void renderString(GuiGraphics graphics, Font font, int color) {
            renderScrollingString(graphics, font, getMessage(), getX() + ICON_COLUMN, getY(),
                    getX() + getWidth() - 3, getY() + getHeight(), color);
        }
    }
}
