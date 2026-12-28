package rotp.addons.khnum.client;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import rotp.addons.khnum.KhnumAddon;
import rotp.addons.khnum.disguise.DisguiseMode;
import rotp.addons.khnum.disguise.DisguisePolicy;
import rotp.addons.khnum.disguise.KhnumDisguiseState;
import rotp.addons.khnum.entity.KhnumControllerEntity;
import rotp.addons.khnum.network.DisguiseSelectionPayload;
import rotp.core.api.client.hud.HidesModHud;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.impl.stands.goldexperience.client.LifeformPortrait;
import rotp.core.util.mc.entitysubtype.EntitySubtype;
import rotp.core.util.mc.entitysubtype.EntityTypeToInstance;
import rotp.core.util.mod.LogOnce;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.narration.NarratedElementType;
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
 * Khnum's disguise picker in its 1.16 art: fmcui_bg.png's slots with the creature's head icon or the player's face in
 * each, the name on hover. Entity Disguise sets the creatures under their mod's name, with a search (names, or
 * {@code mod:}); Player Disguise takes a typed name, as 1.16 did, with the players online under it.
 */
public final class DisguiseSelectionScreen extends Screen implements HidesModHud {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation SLOTS = KhnumAddon.id("textures/gui/fmcui_bg.png");
    private static final ResourceLocation SCROLLER = ResourceLocation.withDefaultNamespace("widget/scroller");
    private static final ResourceLocation SCROLLER_BACKGROUND =
            ResourceLocation.withDefaultNamespace("widget/scroller_background");
    private static final int ATLAS = 128;
    private static final int HOVER_U = 24;
    private static final int ICON = 16;
    private static final int ICON_INSET = 4;
    private static final int HOVER_Z = 200;
    private static final int REFUSED_COLOR = 0xFF5555;
    private static final int GRID_BELOW = 30;
    private static final int APPLY_WIDTH = 200;
    private static final int MIN_THUMB = 32;
    private static final int NAME_LENGTH = 16;
    private static final int SEARCH_LENGTH = 80;

    private final DisguiseMode mode;
    private final DisguisePicker picker = new DisguisePicker();
    private final Map<String, EntityType<?>> types = new HashMap<>();
    private final Map<String, PlayerInfo> players = new HashMap<>();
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
    /** The slot the arrow keys are on; Enter picks it. Typing in the field goes back to the field. */
    @Nullable private DisguiseGrid.Slot lit;
    private EditBox field;
    @Nullable private Button apply;
    private double scroll;
    private long localExpiry = -1L;
    private List<String> completions = List.of();
    private int completion = -1;
    private boolean completing;

    private DisguiseSelectionScreen(DisguiseMode mode) {
        // for the narrator alone, the skill's own name; nothing on the page repeats it
        super(Component.translatable("rotp_khnum.ability."
                + (mode == DisguiseMode.PLAYER ? KhnumAddon.DISGUISE_PLAYER_NAME : KhnumAddon.DISGUISE_NAME)));
        this.mode = mode;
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
                    + KhnumControllerEntity.SELECTION_WINDOW_TICKS;
        }
        picker.load(loadChoices(), order());

        boolean byName = mode == DisguiseMode.PLAYER;
        String key = byName ? "rotp_khnum.disguise.name" : "rotp_khnum.disguise.search";
        int fieldWidth = Math.min(260, Math.max(120, width - 40));
        field = new EditBox(font, (width - fieldWidth) / 2, DisguiseGrid.FIELD_Y, fieldWidth, DisguiseGrid.FIELD_HEIGHT,
                Component.translatable(key));
        field.setMaxLength(byName ? NAME_LENGTH : SEARCH_LENGTH);
        field.setValue(picker.searchText());
        field.setHint(Component.translatable(key).withStyle(ChatFormatting.DARK_GRAY));
        field.setResponder(this::typed);
        addRenderableWidget(field);
        setInitialFocus(field);
        apply = byName
                ? addRenderableWidget(Button.builder(Component.translatable("rotp_khnum.disguise.apply"),
                        button -> applyTyped()).bounds((width - APPLY_WIDTH) / 2, height - 24, APPLY_WIDTH, 20).build())
                : null;
        relayout();
    }

    private List<DisguisePicker.Choice> loadChoices() {
        List<DisguisePicker.Choice> choices = new ArrayList<>();
        types.clear();
        players.clear();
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
            case NONE -> {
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
        lit = null;
        if (!completing) {
            completion = -1;
        }
        scroll = 0;
        relayout();
    }

    private void relayout() {
        grid = DisguiseGrid.of(width, DisguiseGrid.GRID_TOP, height - GRID_BELOW, picker.groupSizes(),
                mode == DisguiseMode.ENTITY);
        scroll = Mth.clamp(scroll, 0, grid.maxScroll());
        // the players online are read again with each layout
        if (lit != null && (lit.group() >= picker.groups().size()
                || lit.index() >= picker.groups().get(lit.group()).choices().size())) {
            lit = null;
        }
        grip.bar(grid.barX(), grid.top(), DisguiseGrid.BAR_WIDTH, grid.viewport())
                .area(grid.left(), grid.top(), grid.left() + grid.gridWidth(), grid.bottom());
        if (apply != null) {
            apply.active = picker.request(field.getValue()) != null;
        }
    }

    /**
     * The typed name goes to the server, which gives it to the player online with it, or looks up its skin and keeps
     * the name with the default skin when it finds none.
     */
    private void applyTyped() {
        DisguiseSelectionPayload request = picker.request(field.getValue());
        if (request != null) {
            PacketDistributor.sendToServer(request);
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
        PacketDistributor.sendToServer(DisguisePicker.request(mode, choice));
        onClose();
    }

    @Override
    public void tick() {
        super.tick();
        KhnumControllerEntity controller =
                minecraft != null && minecraft.player != null
                        ? KhnumAddon.controller(minecraft.player)
                        : null;
        if (minecraft == null
                || minecraft.level == null
                || minecraft.level.getGameTime() > localExpiry
                || controller == null
                || KhnumDisguiseState.of(minecraft.player).mode() == mode) {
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
        renderRefusal(graphics);
        if (!picker.shown().isEmpty()) {
            renderChoices(graphics, mouseX, mouseY, partialTick);
        }
    }

    private void renderChoices(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int scrolled = (int) Math.round(scroll);
        DisguiseGrid.Slot hovered = grip.held() ? null : grid.at(mouseX, mouseY, scrolled);
        List<DisguisePicker.Group> groups = picker.groups();
        graphics.enableScissor(grid.left(), grid.top(), grid.left() + grid.gridWidth(), grid.bottom());
        int groupY = grid.top() - scrolled;
        for (int group = 0; group < groups.size() && groupY < grid.bottom(); group++) {
            List<DisguisePicker.Choice> choices = groups.get(group).choices();
            if (grid.headings() && groupY + DisguiseGrid.HEADING > grid.top()) {
                heading(graphics, groups.get(group).modName(), groupY);
            }
            int firstY = groupY + (grid.headings() ? DisguiseGrid.HEADING : 0);
            groupY = firstY + grid.rows(group) * DisguiseGrid.PITCH + DisguiseGrid.GROUP_GAP;
            int firstRow = Math.max(0, (grid.top() - firstY) / DisguiseGrid.PITCH);
            for (int index = firstRow * grid.columns(); index < choices.size(); index++) {
                int y = firstY + index / grid.columns() * DisguiseGrid.PITCH;
                if (y >= grid.bottom()) {
                    break;
                }
                if (y + DisguiseGrid.SLOT > grid.top()) {
                    DisguiseGrid.Slot at = new DisguiseGrid.Slot(group, index);
                    slot(graphics, choices.get(index), grid.slotX(index), y,
                            at.equals(hovered) || at.equals(lit), partialTick);
                }
            }
        }
        graphics.disableScissor();
        renderBar(graphics);
        if (hovered != null) {
            graphics.renderComponentTooltip(font, tooltip(groups.get(hovered.group()).choices().get(hovered.index())),
                    mouseX, mouseY);
        }
        else if (lit != null) {
            graphics.renderComponentTooltip(font, tooltip(groups.get(lit.group()).choices().get(lit.index())),
                    grid.slotX(lit.index()) + DisguiseGrid.SLOT, grid.slotY(lit.group(), lit.index(), scrolled));
        }
    }

    private static List<Component> tooltip(DisguisePicker.Choice choice) {
        List<String> lines = DisguisePicker.tooltip(choice);
        List<Component> tooltip = new ArrayList<>(lines.size());
        for (int i = 0; i < lines.size(); i++) {
            tooltip.add(i == 0 ? Component.literal(lines.get(i))
                    : Component.literal(lines.get(i)).withStyle(ChatFormatting.GRAY));
        }
        return tooltip;
    }

    /** One line under the field, clear of the grid: why the name typed is refused. */
    private void renderRefusal(GuiGraphics graphics) {
        if (mode == DisguiseMode.PLAYER && picker.refuses(field.getValue())) {
            String text = Component.translatable("rotp_khnum.disguise.name.invalid").getString();
            graphics.drawCenteredString(font, font.plainSubstrByWidth(text, width - 16), width / 2, DisguiseGrid.REFUSAL_Y,
                    REFUSED_COLOR);
        }
    }

    private void heading(GuiGraphics graphics, String modName, int y) {
        String shown = font.plainSubstrByWidth(modName, grid.gridWidth() - 8);
        int left = grid.left();
        graphics.drawString(font, shown, left, y + 2, 0xFFAAAAAA);
        graphics.fill(left + font.width(shown) + 4, y + 6, left + grid.gridWidth(), y + 7, 0x60FFFFFF);
    }

    /** 1.16's FormButton: the slot, the picture 4 pixels in, the light frame over both under the mouse. */
    private void slot(GuiGraphics graphics, DisguisePicker.Choice choice, int x, int y, boolean lit,
            float partialTick) {
        int size = DisguiseGrid.SLOT;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        graphics.blit(SLOTS, x, y, 0, 0, size, size, ATLAS, ATLAS);
        RenderSystem.disableBlend();
        PlayerInfo info = players.get(choice.value());
        EntityType<?> type = types.get(choice.value());
        if (info != null) {
            PlayerFaceRenderer.draw(graphics, info.getSkin(), x + ICON_INSET, y + ICON_INSET, ICON);
        }
        else if (type != null) {
            creature(graphics, type, x + ICON_INSET, y + ICON_INSET, partialTick);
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
        return slot != null ? picker.groups().get(slot.group()).choices().get(slot.index()) : null;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (ScrollGrip.clicked(mouseX, mouseY, button, grip)) {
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
            scroll = Mth.clamp(scroll - scrollY * DisguiseGrid.PITCH, 0, grid.maxScroll());
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // Down lights the first slot; then the arrows walk the slots, and Up from the top row goes back to the field
        int across = lit == null ? 0 : keyCode == GLFW.GLFW_KEY_RIGHT ? 1 : keyCode == GLFW.GLFW_KEY_LEFT ? -1 : 0;
        int down = keyCode == GLFW.GLFW_KEY_DOWN ? 1 : keyCode == GLFW.GLFW_KEY_UP && lit != null ? -1 : 0;
        if ((across != 0 || down != 0) && !picker.shown().isEmpty()) {
            DisguiseGrid.Slot next = grid.step(lit, across, down);
            lit = down < 0 && Objects.equals(next, lit) ? null : next;
            if (lit != null) {
                scroll = grid.reveal(lit, (int) Math.round(scroll));
            }
            return true;
        }
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && lit != null) {
            select(picker.groups().get(lit.group()).choices().get(lit.index()));
            return true;
        }
        if (mode == DisguiseMode.PLAYER && field != null && field.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_TAB && complete()) {
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                applyTyped();
                return true;
            }
        }
        if (grip.pageKey(keyCode, field == null || !field.isFocused())) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    // The slots are drawn, not widgets: the narrator reads the one the keys are on.
    @Override
    protected void updateNarrationState(NarrationElementOutput output) {
        super.updateNarrationState(output);
        if (lit != null) {
            NarrationElementOutput slot = output.nest();
            slot.add(NarratedElementType.TITLE,
                    Component.literal(picker.groups().get(lit.group()).choices().get(lit.index()).name()));
            slot.add(NarratedElementType.POSITION,
                    Component.translatable("narrator.position.screen", grid.position(lit), picker.shown().size()));
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
