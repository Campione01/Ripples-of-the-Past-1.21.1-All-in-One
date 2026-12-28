package rotp.addons.yellowtemperance.client;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import rotp.addons.yellowtemperance.YellowTemperanceAddon;
import rotp.addons.yellowtemperance.disguise.DisguiseMode;
import rotp.addons.yellowtemperance.disguise.DisguisePolicy;
import rotp.addons.yellowtemperance.entity.YellowTemperanceControllerEntity;
import rotp.addons.yellowtemperance.network.DisguiseSelectionPayload;
import rotp.core.api.client.hud.HidesModHud;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands.goldexperience.client.LifeformPortrait;
import rotp.core.util.mc.entitysubtype.EntitySubtype;
import rotp.core.util.mc.entitysubtype.EntityTypeToInstance;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.util.mod.LogOnce;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Yellow Temperance's disguise picker in its 1.16 art: fmcui_bg.png's slots with the creature's head icon, the
 * Stand's icon or the player's face in each, the name on hover. Entity Disguise sets the creatures under their mod's
 * name; the Stands come by name, with the switch between beside and on oneself under them; both have a search (names,
 * or {@code mod:}). Player Disguise is 1.16's: a typed name the server looks up, the search helper beside it, Apply
 * and Remove under, with the players online between.
 */
public final class DisguiseSelectionScreen extends Screen implements HidesModHud {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation SLOTS = YellowTemperanceAddon.id("textures/gui/fmcui_bg.png");
    private static final ResourceLocation HELPER_ON = YellowTemperanceAddon.id("textures/gui/search_helper_on.png");
    private static final ResourceLocation HELPER_OFF = YellowTemperanceAddon.id("textures/gui/search_helper_off.png");
    private static final ResourceLocation SCROLLER = ResourceLocation.withDefaultNamespace("widget/scroller");
    private static final ResourceLocation SCROLLER_BACKGROUND =
            ResourceLocation.withDefaultNamespace("widget/scroller_background");
    private static final int ATLAS = 128;
    private static final int HOVER_U = 24;
    private static final int ICON = 16;
    private static final int ICON_INSET = 4;
    private static final int HOVER_Z = 200;
    private static final int FIELD_Y = 10;
    private static final int FIELD_HEIGHT = 18;
    private static final int GRID_TOP = 36;
    private static final int GRID_BELOW = 30;
    private static final int APPLY_WIDTH = 200;
    /** 1.16's search helper at its own 22 pixels, and the name field as tall beside it. */
    private static final int HELPER = 22;
    private static final int HELPER_GAP = 3;
    /** 1.16's Apply and Remove: 90 wide, 20 apart. */
    private static final int PAIR_WIDTH = 90;
    private static final int PAIR_GAP = 20;
    private static final int MIN_THUMB = 32;
    private static final int NAME_LENGTH = 16;
    private static final int SEARCH_LENGTH = 80;

    private final DisguiseMode mode;
    private final DisguisePicker picker = new DisguisePicker();
    private final Map<String, EntityType<?>> types = new HashMap<>();
    private final Map<String, PlayerInfo> players = new HashMap<>();
    private final Map<String, GuiIcon> stands = new HashMap<>();
    private final Map<EntityType<?>, Optional<ResourceLocation>> icons = new HashMap<>();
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
    private DisguiseGrid grid = DisguiseGrid.of(0, 0, 0, List.of(), false);
    private EditBox field;
    private ChoiceGrid choices;
    @Nullable private Button apply;
    private double scroll;
    private long localExpiry = -1L;
    private boolean standSelf;
    private List<String> completions = List.of();
    private int completion = -1;
    private boolean completing;

    private DisguiseSelectionScreen(DisguiseMode mode) {
        // for the narrator alone, the skill's own name; nothing on the page repeats it
        super(Component.translatable("rotp_yellowtemperance.ability." + skill(mode)));
        this.mode = mode;
    }

    private static String skill(DisguiseMode mode) {
        return switch (mode) {
            case PLAYER -> YellowTemperanceAddon.DISGUISE_PLAYER_NAME;
            case STAND, STAND_SELF -> YellowTemperanceAddon.DISGUISE_STAND_NAME;
            case ENTITY, NONE -> YellowTemperanceAddon.DISGUISE_NAME;
        };
    }

    public static void open(DisguiseMode mode) {
        Minecraft minecraft = Minecraft.getInstance();
        if (mode != DisguiseMode.NONE
                && minecraft.screen == null) {
            minecraft.setScreen(new DisguiseSelectionScreen(mode));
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
                    + YellowTemperanceControllerEntity.SELECTION_WINDOW_TICKS;
        }
        picker.load(loadChoices(), order(), mode != DisguiseMode.STAND);

        boolean byName = mode == DisguiseMode.PLAYER;
        String key = byName ? "rotp_yellowtemperance.disguise.name" : "rotp_yellowtemperance.disguise.search";
        int fieldWidth = Math.min(260, Math.max(120, width - 40));
        int fieldX = (width - fieldWidth - (byName ? HELPER_GAP + HELPER : 0)) / 2;
        field = new EditBox(font, fieldX, FIELD_Y, fieldWidth, byName ? HELPER : FIELD_HEIGHT,
                Component.translatable(key));
        field.setMaxLength(byName ? NAME_LENGTH : SEARCH_LENGTH);
        field.setValue(picker.searchText());
        field.setHint(Component.translatable(key).withStyle(ChatFormatting.DARK_GRAY));
        field.setResponder(this::typed);
        addRenderableWidget(field);
        setInitialFocus(field);
        choices = addWidget(new ChoiceGrid());
        apply = null;
        if (byName) {
            addRenderableWidget(new SearchHelperButton(fieldX + fieldWidth + HELPER_GAP, FIELD_Y));
            apply = addRenderableWidget(Button.builder(Component.translatable("rotp_yellowtemperance.disguise.apply"),
                    button -> applyTyped()).bounds(width / 2 - PAIR_GAP / 2 - PAIR_WIDTH, height - 24, PAIR_WIDTH, 20)
                    .build());
            // opening the picker took his own disguise off: Remove leaves him without one
            addRenderableWidget(Button.builder(Component.translatable("rotp_yellowtemperance.disguise.remove"),
                    button -> onClose()).bounds(width / 2 + PAIR_GAP / 2, height - 24, PAIR_WIDTH, 20).build());
        }
        if (mode == DisguiseMode.STAND) {
            addRenderableWidget(Button.builder(standTargetLabel(), button -> {
                standSelf = !standSelf;
                button.setMessage(standTargetLabel());
            }).bounds((width - APPLY_WIDTH) / 2, height - 24, APPLY_WIDTH, 20).build());
        }
        relayout();
    }

    private Component standTargetLabel() {
        return Component.translatable(
                standSelf
                        ? "rotp_yellowtemperance.disguise.stand_target.self"
                        : "rotp_yellowtemperance.disguise.stand_target.beside");
    }

    private List<DisguisePicker.Choice> loadChoices() {
        List<DisguisePicker.Choice> choices = new ArrayList<>();
        types.clear();
        players.clear();
        stands.clear();
        switch (mode) {
            case ENTITY -> {
                for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
                    if (DisguisePolicy.isAllowedEntity(type, minecraft.level)) {
                        String id = EntityType.getKey(type).toString();
                        choices.add(new DisguisePicker.Choice(type.getDescription().getString(), id, id));
                        types.put(id, type);
                    }
                }
            }
            case PLAYER -> {
                var connection = minecraft.getConnection();
                if (connection != null) {
                    for (PlayerInfo info : connection.getOnlinePlayers()) {
                        String value = info.getProfile().getId().toString();
                        choices.add(new DisguisePicker.Choice(info.getProfile().getName(), value, null));
                        players.put(value, info);
                    }
                }
            }
            case STAND -> {
                StandSkinsLoader skins = StandSkinsLoader.getInstance();
                JojoRegistries.DEFAULT_STANDS_REG.entrySet().forEach(entry -> {
                    ResourceLocation id = entry.getKey().location();
                    if (DisguisePolicy.isAllowedStand(id, entry.getValue())
                            && !id.equals(YellowTemperanceAddon.id("yellow_temperance"))) {
                        StandType type = entry.getValue();
                        choices.add(new DisguisePicker.Choice(
                                type.name.get().getString(), id.toString(), id.toString()));
                        StandSkin skin = skins != null ? skins.getDefaultSkin(id) : null;
                        if (skin != null && skin.getStandIcon() != null) {
                            stands.put(id.toString(), skin.getStandIcon());
                        }
                    }
                });
            }
            case STAND_SELF, NONE -> {
            }
        }
        return choices;
    }

    private Comparator<String> order() {
        String code = minecraft != null ? minecraft.getLanguageManager().getSelected() : "en_us";
        Collator collator = Collator.getInstance(Locale.forLanguageTag(code.replace('_', '-')));
        collator.setStrength(Collator.PRIMARY);
        return collator::compare;
    }

    private void typed(String value) {
        picker.search(value);
        if (!completing) {
            completion = -1;
        }
        scroll = 0;
        relayout();
    }

    private void relayout() {
        grid = DisguiseGrid.of(width, GRID_TOP, height - GRID_BELOW, picker.groupSizes(),
                mode == DisguiseMode.ENTITY);
        choices.setRectangle(grid.gridWidth(), grid.viewport(), grid.left(), grid.top());
        choices.active = !picker.shown().isEmpty();
        choices.cursor = new DisguiseGrid.Slot(0, 0);
        scroll = Mth.clamp(scroll, 0, grid.maxScroll());
        grip.bar(grid.barX(), grid.top(), DisguiseGrid.BAR_WIDTH, grid.viewport())
                .area(grid.left(), grid.top(), grid.left() + grid.gridWidth(), grid.bottom());
        if (apply != null) {
            apply.active = DisguisePicker.typedName(field.getValue()) != null;
        }
    }

    /** 1.16: the typed name goes to the server, which looks the player up; the search helper decides how it shows. */
    private void applyTyped() {
        String name = DisguisePicker.typedName(field.getValue());
        if (name != null) {
            PacketDistributor.sendToServer(DisguiseSelectionPayload.playerName(name));
            onClose();
        }
    }

    /** 1.16: Tab put the names of the players online that match the field into it, one after another. */
    private boolean complete() {
        if (completion < 0) {
            completions = picker.shown().stream().map(DisguisePicker.Choice::name).toList();
        }
        if (completions.isEmpty()) {
            return false;
        }
        completion = (completion + 1) % completions.size();
        completing = true;
        field.setValue(completions.get(completion));
        completing = false;
        return true;
    }

    private void select(DisguisePicker.Choice choice) {
        if (mode == DisguiseMode.PLAYER) {
            var connection = minecraft.getConnection();
            PlayerInfo info = players.get(choice.value());
            if (connection == null || info == null || connection.getPlayerInfo(info.getProfile().getId()) != info) {
                refreshPlayers();
                return;
            }
        }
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
                        ? YellowTemperanceAddon.controller(minecraft.player)
                        : null;
        if (minecraft == null
                || minecraft.level == null
                || minecraft.level.getGameTime() > localExpiry
                || controller == null) {
            onClose();
        }
        else if (mode == DisguiseMode.PLAYER) {
            refreshPlayers();
        }
    }

    private void refreshPlayers() {
        var connection = minecraft.getConnection();
        if (connection == null ? players.isEmpty() : connection.getOnlinePlayers().size() == players.size()
                && players.values().stream().allMatch(info -> connection.getPlayerInfo(info.getProfile().getId()) == info)) {
            return;
        }
        releaseGridFocus();
        picker.load(loadChoices(), order(), true);
        completion = -1;
        completions = List.of();
        relayout();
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
        boolean keyboard = choices.isFocused();
        DisguiseGrid.Slot hovered = keyboard ? choices.cursor : grip.held() ? null : grid.at(mouseX, mouseY, scrolled);
        List<DisguisePicker.Group> groups = picker.groups();
        // the face of the player the field names, as Tab fills it in
        DisguisePicker.Choice named = mode == DisguiseMode.PLAYER && !keyboard ? picker.online(field.getValue()) : null;
        graphics.enableScissor(grid.left(), grid.top(), grid.left() + grid.gridWidth(), grid.bottom());
        grid.visitVisible(scrolled, (group, y) -> heading(graphics, groups.get(group).modName(), y),
                (group, index, y) -> {
                    var choice = groups.get(group).choices().get(index);
                    slot(graphics, choice, grid.slotX(index), y,
                            hovered != null && hovered.group() == group && hovered.index() == index
                                    || choice == named, partialTick);
                });
        graphics.disableScissor();
        renderBar(graphics);
        if (hovered != null) {
            List<String> lines = DisguisePicker.tooltip(groups.get(hovered.group()).choices().get(hovered.index()));
            List<Component> tooltip = new ArrayList<>(lines.size());
            for (int i = 0; i < lines.size(); i++) {
                tooltip.add(i == 0 ? Component.literal(lines.get(i))
                        : Component.literal(lines.get(i)).withStyle(ChatFormatting.GRAY));
            }
            int x = keyboard ? grid.slotX(hovered.index()) + DisguiseGrid.SLOT / 2 : mouseX;
            int y = keyboard ? grid.slotY(hovered.group(), hovered.index(), scrolled) : mouseY;
            graphics.renderComponentTooltip(font, tooltip, x, y);
        }
    }

    private void heading(GuiGraphics graphics, String modName, int y) {
        String shown = font.plainSubstrByWidth(modName, grid.gridWidth() - 8);
        int left = grid.left();
        graphics.drawString(font, shown, left, y + 2, 0xFFAAAAAA);
        graphics.fill(left + font.width(shown) + 4, y + 6, left + grid.gridWidth(), y + 7, 0x60FFFFFF);
    }

    /** 1.16's form and Stand buttons: the slot, the picture 4 pixels in, the light frame over both under the mouse. */
    private void slot(GuiGraphics graphics, DisguisePicker.Choice choice, int x, int y, boolean lit,
            float partialTick) {
        int size = DisguiseGrid.SLOT;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        graphics.blit(SLOTS, x, y, 0, 0, size, size, ATLAS, ATLAS);
        RenderSystem.disableBlend();
        PlayerInfo info = players.get(choice.value());
        EntityType<?> type = types.get(choice.value());
        GuiIcon stand = stands.get(choice.value());
        if (stand != null) {
            RenderSystem.enableBlend();
            stand.render(graphics.pose(), x + ICON_INSET, y + ICON_INSET, ICON, ICON, 0xFFFFFFFF);
            RenderSystem.disableBlend();
        }
        else if (info != null) {
            PlayerFaceRenderer.draw(graphics, info.getSkin(), x + ICON_INSET, y + ICON_INSET, ICON);
        }
        else if (type != null) {
            creature(graphics, type, x + ICON_INSET, y + ICON_INSET, partialTick);
        }
        else {
            String name = choice.name().isBlank() ? choice.value() : choice.name();
            String initial = name.substring(0, name.offsetByCodePoints(0, 1));
            graphics.drawCenteredString(font, initial, x + size / 2, y + (size - font.lineHeight) / 2, 0xFFFFFF);
        }
        if (lit) {
            graphics.pose().pushPose();
            // over the egg or the creature, which are drawn in front of the slot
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
    private DisguisePicker.Choice choiceAt(double mouseX, double mouseY) {
        DisguiseGrid.Slot slot = grid.at(mouseX, mouseY, (int) Math.round(scroll));
        return slot != null ? choice(slot) : null;
    }

    private DisguisePicker.Choice choice(DisguiseGrid.Slot slot) {
        return picker.groups().get(slot.group()).choices().get(slot.index());
    }

    private void releaseGridFocus() {
        if (choices != null && choices.isFocused()) {
            clearFocus();
        }
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        releaseGridFocus();
        super.mouseMoved(mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (ScrollGrip.clicked(mouseX, mouseY, button, grip)) {
            releaseGridFocus();
            return true;
        }
        DisguisePicker.Choice choice = button == 0 ? choiceAt(mouseX, mouseY) : null;
        if (choice != null) {
            select(choice);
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
            releaseGridFocus();
            scroll = Mth.clamp(scroll - scrollY * DisguiseGrid.PITCH, 0, grid.maxScroll());
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (mode == DisguiseMode.PLAYER && field != null && field.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_TAB && modifiers == 0 && complete()) {
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                applyTyped();
                return true;
            }
        }
        if (!choices.isFocused() && grip.pageKey(keyCode, field == null || !field.isFocused())) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // The grid is one tab stop. Mouse clicks still use the drawn slots, never a gap or a heading.
    private final class ChoiceGrid extends AbstractButton {
        private DisguiseGrid.Slot cursor;

        private ChoiceGrid() {
            super(0, 0, 0, 0, Component.empty());
        }

        @Override
        protected boolean isValidClickButton(int button) {
            return false;
        }

        @Override
        public void setFocused(boolean focused) {
            super.setFocused(focused);
            if (focused && active) {
                reveal(cursor);
            }
        }

        private void reveal(DisguiseGrid.Slot next) {
            cursor = next;
            scroll = grid.reveal(cursor, (int) Math.round(scroll));
            setMessage(Component.literal(choice(cursor).name()));
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!active) {
                return false;
            }
            int page = Math.max(1, grid.viewport() / DisguiseGrid.PITCH);
            DisguiseGrid.Slot next = switch (keyCode) {
                case GLFW.GLFW_KEY_LEFT -> grid.move(cursor, -1, 0);
                case GLFW.GLFW_KEY_RIGHT -> grid.move(cursor, 1, 0);
                case GLFW.GLFW_KEY_UP -> grid.move(cursor, 0, -1);
                case GLFW.GLFW_KEY_DOWN -> grid.move(cursor, 0, 1);
                case GLFW.GLFW_KEY_PAGE_UP -> grid.move(cursor, 0, -page);
                case GLFW.GLFW_KEY_PAGE_DOWN -> grid.move(cursor, 0, page);
                case GLFW.GLFW_KEY_HOME -> new DisguiseGrid.Slot(0, 0);
                case GLFW.GLFW_KEY_END -> grid.last();
                default -> null;
            };
            if (next == null) {
                return super.keyPressed(keyCode, scanCode, modifiers);
            }
            reveal(next);
            return true;
        }

        @Override
        public void onPress() {
            select(choice(cursor));
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    /** 1.16's search helper beside the name: its tick or its empty box; on hover its name and whether it is on. */
    private final class SearchHelperButton extends AbstractButton {
        private boolean shownOn;

        private SearchHelperButton(int x, int y) {
            super(x, y, HELPER, HELPER, Component.empty());
            show(on());
        }

        private boolean on() {
            return minecraft == null || minecraft.player == null
                    || minecraft.player.getData(YellowTemperanceAddon.SEARCH_HELPER);
        }

        private void show(boolean on) {
            shownOn = on;
            setMessage(DisguisePicker.searchHelperTip(on));
            setTooltip(Tooltip.create(DisguisePicker.searchHelperTip(on)));
        }

        @Override
        public void onPress() {
            boolean next = !on();
            // shown at once, as 1.16 set it on its side first; the server keeps it and sends it back
            if (minecraft != null && minecraft.player != null) {
                minecraft.player.setData(YellowTemperanceAddon.SEARCH_HELPER, next);
            }
            PacketDistributor.sendToServer(DisguiseSelectionPayload.searchHelper(next));
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            boolean on = on();
            if (on != shownOn) {
                show(on);
            }
            RenderSystem.enableBlend();
            graphics.blit(on ? HELPER_ON : HELPER_OFF, getX(), getY(), 0, 0, HELPER, HELPER, HELPER, HELPER);
            RenderSystem.disableBlend();
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
