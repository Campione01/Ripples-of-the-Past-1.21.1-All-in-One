package rotp.addons.sbrextras.client.plate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.sbrextras.plate.NumberPlate;
import rotp.addons.sbrextras.plate.PlateFeature;
import rotp.addons.sbrextras.plate.RaceRoster.Result;
import rotp.addons.sbrextras.plate.RaceTransfer;
import rotp.addons.sbrextras.plate.RaceTransfer.Action;
import rotp.addons.sbrextras.plate.RaceTransfer.Row;
import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.hamonkit.HamonThemes;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.config.client.screen.PaperKit;

/**
 * The save's race book in the 1.16 Hamon window: every registered number with its rider's face, searchable, with the
 * rider's own actions on the chosen row. The server decides every action and answers with a fresh view; this window only
 * shows and asks.
 */
public final class RaceRosterScreen extends Screen {
    static final String TEXT = "gui.rotp_sbr_extras.race.";
    private static final int PITCH = RaceRosterLayout.PITCH;
    private static final int SLOT = RaceRosterLayout.SLOT;
    private static final int FACE = RaceRosterLayout.FACE;
    private static final int GAP = RaceRosterLayout.GAP;
    private static final int CONTROL = RaceRosterLayout.CONTROL;
    private static final ResourceLocation TEXT_FIELD = ResourceLocation.withDefaultNamespace("widget/text_field");
    private static final ResourceLocation TEXT_FIELD_FOCUSED = ResourceLocation.withDefaultNamespace("widget/text_field_highlighted");
    /** The core's 1.16 lifeform window art, for the clear cross as Gold Experience's picker draws it. */
    private static final ResourceLocation LIFEFORM_CHOOSE = ResourceLocation.fromNamespaceAndPath("jojo_ripples",
            "textures/gui/lifeform_choose.png");

    private RaceTransfer.View view;
    private final List<Row> shown = new ArrayList<>();
    private final HoverTip hover = new HoverTip(0x100010, 0x5000FF, 0xFFFFFF);
    private final ScrollGrip grip = new ScrollGrip(new ScrollGrip.Target() {
        @Override
        public double amount() {
            return scroll;
        }

        @Override
        public double max() {
            return maxScroll();
        }

        @Override
        public double viewport() {
            return layout.viewport();
        }

        @Override
        public void scrollTo(double amount) {
            scroll = Mth.clamp(amount, 0.0D, maxScroll());
        }
    }, HamonLayout.MIN_THUMB);
    @Nullable private String selected;
    @Nullable private String confirmRelease;
    @Nullable private UUID recipient;
    private String searchText = "";
    private HamonTheme theme;
    private RaceRosterLayout layout = RaceRosterLayout.forScreen(0, 0, false);
    private double scroll;
    private boolean opened;
    @Nullable private EditBox search;
    @Nullable private Button enter;
    @Nullable private Button offer;
    @Nullable private Button pickRecipient;
    @Nullable private Button accept;
    @Nullable private Button release;

    public RaceRosterScreen(RaceTransfer.View view) {
        super(Component.translatable(TEXT + "title"));
        this.view = view;
        selected = view.number();
    }

    /** A new answer from the server: the chosen row stays chosen while it still exists. */
    void update(RaceTransfer.View next) {
        view = next;
        confirmRelease = null;
        if (selected != null && next.rows().stream().noneMatch(row -> row.number().equals(selected))) {
            selected = null;
        }
        filter();
    }

    static void request(Action action, InteractionHand hand, String number, Optional<UUID> receiver) {
        PacketDistributor.sendToServer(new RaceTransfer.Request(action, hand, number, receiver));
    }

    @Override
    protected void init() {
        theme = HamonThemes.neutral();
        layout = RaceRosterLayout.forScreen(width, height, false);
        int left = layout.left();
        search = new EditBox(font, left + 4, layout.searchY() + 6, layout.width() - 18, 12, Component.translatable(TEXT + "search"));
        search.setBordered(false);
        search.setMaxLength(32);
        search.setHint(Component.translatable(TEXT + "search").withStyle(ChatFormatting.DARK_GRAY));
        search.setValue(searchText);
        search.setResponder(this::searched);
        addRenderableWidget(search);
        offer = button(layout.thirdX(0), layout.upperY(), layout.thirdWidth(0), Component.translatable(TEXT + "offer"), this::offer);
        pickRecipient = button(layout.thirdX(1), layout.upperY(), layout.thirdWidth(1), Component.empty(), this::nextRecipient);
        accept = button(layout.thirdX(2), layout.upperY(), layout.thirdWidth(2), Component.translatable(TEXT + "confirm"),
                this::accept);
        int back = Math.max(60, font.width(CommonComponents.GUI_DONE) + 16);
        int refresh = Math.max(60, font.width(Component.translatable(TEXT + "refresh")) + 16);
        int rest = layout.width() - back - refresh - 2 * GAP;
        int lowerY = layout.lowerY();
        enter = button(left, lowerY, rest / 2, Component.translatable(TEXT + "enter"), this::enter);
        release = button(left + rest / 2 + GAP, lowerY, rest - rest / 2 - GAP, Component.translatable(TEXT + "reclaim"),
                this::release);
        button(left + rest + GAP, lowerY, refresh, Component.translatable(TEXT + "refresh"),
                () -> request(Action.VIEW, plateHand(), "", Optional.empty()));
        button(left + layout.width() - back, lowerY, back, CommonComponents.GUI_DONE, this::onClose);
        filter();
        if (!opened) {
            opened = true;
            showSelected();
        }
    }

    // the window opens on the number of the plate used, which is where an offer for that plate waits
    private void showSelected() {
        for (int i = 0; i < shown.size(); i++) {
            if (shown.get(i).number().equals(selected)) {
                scroll = Mth.clamp(i * PITCH - (layout.viewport() - PITCH) / 2.0D, 0.0D, maxScroll());
                return;
            }
        }
    }

    private Button button(int x, int y, int width, Component message, Runnable press) {
        return addRenderableWidget(Button.builder(message, pressed -> press.run()).bounds(x, y, width, CONTROL).build());
    }

    private void searched(String value) {
        searchText = value;
        scroll = 0.0D;
        filter();
    }

    private void filter() {
        shown.clear();
        String query = searchText.trim().toLowerCase(Locale.ROOT);
        for (Row row : view.rows()) {
            if (query.isEmpty() || row.number().contains(query)
                    || name(row.holder()).getString().toLowerCase(Locale.ROOT).contains(query)) {
                shown.add(row);
            }
        }
        // The buttons act on the selected row. A row the search hides is no longer selected.
        if (selected != null && shown.stream().noneMatch(row -> row.number().equals(selected))) {
            selected = null;
            confirmRelease = null;
        }
        scroll = Mth.clamp(scroll, 0.0D, maxScroll());
    }

    private double maxScroll() {
        return layout.maxScroll(shown.size());
    }

    @Nullable
    private static UUID self() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null ? mc.player.getUUID() : null;
    }

    private static Component name(UUID id) {
        var connection = Minecraft.getInstance().getConnection();
        PlayerInfo info = connection != null ? connection.getPlayerInfo(id) : null;
        return info != null ? Component.literal(info.getProfile().getName()) : Component.translatable(TEXT + "offline");
    }

    @Nullable
    private Row selectedRow() {
        if (selected == null) return null;
        for (Row row : view.rows()) {
            if (row.number().equals(selected)) return row;
        }
        return null;
    }

    /** The hand the answer named if it still holds a plate, else whichever hand does. */
    private InteractionHand plateHand() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.getItemInHand(view.hand()).is(PlateFeature.ITEM.get())) return view.hand();
        for (InteractionHand hand : InteractionHand.values()) {
            if (mc.player.getItemInHand(hand).is(PlateFeature.ITEM.get())) return hand;
        }
        return view.hand();
    }

    @Nullable
    private ItemStack heldPlate() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return null;
        ItemStack stack = mc.player.getItemInHand(plateHand());
        return stack.is(PlateFeature.ITEM.get()) ? stack : null;
    }

    private List<UUID> recipients() {
        List<UUID> ids = new ArrayList<>();
        var connection = Minecraft.getInstance().getConnection();
        UUID self = self();
        if (connection != null) {
            for (PlayerInfo info : connection.getOnlinePlayers()) {
                UUID id = info.getProfile().getId();
                if (!id.equals(self)) ids.add(id);
            }
        }
        ids.sort((a, b) -> name(a).getString().compareToIgnoreCase(name(b).getString()));
        return ids;
    }

    private void nextRecipient() {
        List<UUID> ids = recipients();
        if (ids.isEmpty()) {
            recipient = null;
            return;
        }
        int at = recipient == null ? -1 : ids.indexOf(recipient);
        recipient = ids.get((at + 1) % ids.size());
    }

    private void enter() {
        request(Action.ENTER, plateHand(), "", Optional.empty());
    }

    private void offer() {
        Row row = selectedRow();
        if (row != null && recipient != null) request(Action.OFFER, plateHand(), row.number(), Optional.of(recipient));
    }

    private void accept() {
        Row row = selectedRow();
        if (row != null) request(Action.CONFIRM, plateHand(), row.number(), Optional.empty());
    }

    // The first press asks; the second, on the same number, releases it.
    private void release() {
        Row row = selectedRow();
        if (row == null) return;
        if (!row.number().equals(confirmRelease)) {
            confirmRelease = row.number();
            return;
        }
        confirmRelease = null;
        request(Action.RECLAIM, plateHand(), row.number(), Optional.empty());
    }

    private void updateButtons() {
        Row row = selectedRow();
        UUID self = self();
        boolean mine = row != null && row.holder().equals(self);
        List<UUID> ids = recipients();
        if (recipient != null && !ids.contains(recipient)) recipient = null;
        if (recipient == null && !ids.isEmpty()) recipient = ids.get(0);
        ItemStack plate = heldPlate();
        if (enter != null) enter.active = plate != null;
        if (offer != null) offer.active = mine && recipient != null;
        if (pickRecipient != null) {
            pickRecipient.active = mine && ids.size() > 1;
            pickRecipient.setMessage(recipient == null ? Component.translatable(TEXT + "receiver_none")
                    : Component.translatable(TEXT + "receiver_pick", name(recipient)));
        }
        if (accept != null) {
            accept.active = row != null && row.receiver().isPresent() && row.receiver().get().equals(self)
                    && plate != null && NumberPlate.get(plate).number().equals(row.number())
                    && NumberPlate.get(plate).registration().isPresent();
        }
        if (release != null) {
            boolean recover = row != null && !mine && view.owner();
            release.active = mine || recover;
            release.setMessage(Component.translatable(TEXT + (recover ? "recover" : "reclaim")));
        }
    }

    /** One line under the list: the pending question, else the server's last refusal. What was done the list shows. */
    @Nullable
    private Component status() {
        if (confirmRelease != null) return Component.translatable(TEXT + "confirm_reclaim", confirmRelease);
        Result result = view.result();
        return switch (result) {
            case VIEW, ENTERED, OFFERED, TRANSFERRED, RECLAIMED -> null;
            case DUPLICATE, NEED_PLATE, NOT_HOLDER, NOT_OFFERED, MISSING ->
                    Component.translatable(TEXT + result.name().toLowerCase(Locale.ROOT), view.number());
        };
    }

    @Override
    public void tick() {
        super.tick();
        updateButtons();
    }

    // -- drawing: the inside, the page, then the frame and the title; the widgets over them

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        HamonWindow.inside(graphics, theme, layout.inside());
        renderPage(graphics, mouseX, mouseY);
        HamonWindow.frame(graphics, theme, layout.window());
        HamonWindow.title(graphics, font, title, layout.window());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        updateButtons();
        super.render(graphics, mouseX, mouseY, partialTick);
        offerHint(offer, "offer", mouseX, mouseY);
        offerHint(accept, "confirm", mouseX, mouseY);
        Row row = selectedRow();
        if (row != null && !row.holder().equals(self()) && view.owner()) offerHint(release, "recover", mouseX, mouseY);
        hover.render(graphics, font, mouseX, mouseY);
    }

    private void renderPage(GuiGraphics graphics, int mouseX, int mouseY) {
        int left = layout.left();
        renderSearch(graphics, mouseX, mouseY);
        int top = layout.listTop();
        int bottom = layout.listBottom();
        int over = grip.held() ? -1 : layout.rowAt(mouseX, mouseY, scroll, shown.size());
        UUID self = self();
        graphics.enableScissor(left, top, layout.rowRight(), bottom);
        for (int i = 0; i < shown.size(); i++) {
            int y = top + i * PITCH - (int) Math.round(scroll);
            if (y + PITCH > top && y < bottom) renderRow(graphics, shown.get(i), y, i == over, self, mouseX, mouseY);
        }
        graphics.disableScissor();
        grip.bar(layout.scrollX(), top, HamonLayout.SCROLL_BAR_WIDTH, layout.viewport()).area(left, top, layout.rowRight(), bottom);
        grip.renderHamon(graphics, theme);
        renderStatus(graphics, mouseX, mouseY);
    }

    // vanilla's text field drawn whole, the borderless field inside it, and 1.16's clear cross once something is typed
    private void renderSearch(GuiGraphics graphics, int mouseX, int mouseY) {
        if (search == null) return;
        graphics.blitSprite(search.isFocused() ? TEXT_FIELD_FOCUSED : TEXT_FIELD, layout.left(), layout.searchY(), layout.width(),
                CONTROL);
        if (!search.getValue().isEmpty()) {
            RenderSystem.enableBlend();
            graphics.blit(LIFEFORM_CHOOSE, clearX(), layout.searchY() + 6, 40, overClear(mouseX, mouseY) ? 120 : 112, 8, 7, 128, 128);
            RenderSystem.disableBlend();
        }
    }

    private int clearX() {
        return layout.left() + layout.width() - 12;
    }

    private boolean overClear(double mouseX, double mouseY) {
        return search != null && !search.getValue().isEmpty() && mouseX >= clearX() && mouseX < clearX() + 8
                && mouseY >= layout.searchY() + 6 && mouseY < layout.searchY() + 13;
    }

    // the rider's face in a slot (gold for the chosen number), lit under the face while the mouse is on it (the ring's
    // fill would wash the face out), the number and the rider, and an offer waiting under them
    private void renderRow(GuiGraphics graphics, Row row, int y, boolean over, @Nullable UUID self, int mouseX, int mouseY) {
        int x = layout.left();
        boolean chosen = row.number().equals(selected);
        HamonWindow.slot(graphics, theme, x, y, chosen ? HamonWindow.Slot.CHOSEN : HamonWindow.Slot.OPEN);
        if (over) HamonWindow.slotHover(graphics, theme, x, y);
        face(graphics, row.holder(), x + (SLOT - FACE) / 2, y + (SLOT - FACE) / 2);
        int textX = x + SLOT + GAP;
        int room = layout.rowRight() - textX;
        Component pending = row.receiver().map(id -> Component.translatable(TEXT + "pending", name(id))).orElse(null);
        int lineY = pending == null ? y + (SLOT - 8) / 2 : y + 4;
        int ink = chosen ? theme.heading : theme.text;
        HamonWindow.text(graphics, font, theme, Component.literal(row.number()).withStyle(ChatFormatting.BOLD), textX, lineY, ink);
        Component rider = name(row.holder());
        int nameX = textX + font.width("000") + 8;
        String riderText = PaperKit.oneLine(font, rider.getString(), layout.rowRight() - nameX);
        HamonWindow.text(graphics, font, theme, Component.literal(riderText), nameX, lineY,
                chosen || row.holder().equals(self) ? ink : theme.soft);
        if (pending != null) {
            HamonWindow.text(graphics, font, theme, Component.literal(PaperKit.oneLine(font, pending.getString(), room)), textX,
                    y + 15, theme.wait);
        }
        if (over) {
            hover.offer(row.number(), x, y, layout.rowRight() - x, PITCH, mouseX, mouseY, () -> {
                List<Component> lines = new ArrayList<>();
                lines.add(Component.literal(row.number()).withStyle(ChatFormatting.BOLD));
                lines.add(rider);
                if (pending != null) lines.add(pending);
                return lines;
            });
        }
    }

    private void renderStatus(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = layout.left();
        int y = layout.statusY();
        Component status = status();
        if (status != null) {
            String line = PaperKit.oneLine(font, status.getString(), layout.width());
            HamonWindow.text(graphics, font, theme, Component.literal(line), x, y, theme.bad);
            hover.offer(status, x, y - 2, font.width(line), 12, mouseX, mouseY, () -> List.of(status));
            return;
        }
        ItemStack plate = heldPlate();
        if (plate != null) {
            HamonWindow.text(graphics, font, theme, Component.translatable(TEXT + "held", NumberPlate.get(plate).number()), x, y,
                    theme.soft);
        }
    }

    private void offerHint(@Nullable Button button, String key, int mouseX, int mouseY) {
        if (button != null) hover.offer(button, mouseX, mouseY, () -> List.of(Component.translatable(TEXT + key + ".hint")));
    }

    private static void face(GuiGraphics graphics, UUID id, int x, int y) {
        var connection = Minecraft.getInstance().getConnection();
        PlayerInfo info = connection != null ? connection.getPlayerInfo(id) : null;
        PlayerFaceRenderer.draw(graphics, info != null ? info.getSkin() : DefaultPlayerSkin.get(id), x, y, FACE);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        hover.cancel();
        if (button == 0 && overClear(mouseX, mouseY)) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            search.setValue("");
            return true;
        }
        if (grip.mouseClicked(mouseX, mouseY, button)) return true;
        int index = button == 0 ? layout.rowAt(mouseX, mouseY, scroll, shown.size()) : -1;
        if (index >= 0) {
            String number = shown.get(index).number();
            if (!number.equals(selected)) confirmRelease = null;
            selected = number;
            setFocused(null);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        hover.cancel();
        return grip.mouseDragged(mouseY, button) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        boolean released = grip.mouseReleased(button);
        return super.mouseReleased(mouseX, mouseY, button) || released;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        hover.cancel();
        scroll = Mth.clamp(scroll - scrollY * PITCH, 0.0D, maxScroll());
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (grip.pageKey(keyCode, search == null || !search.isFocused())) return true;
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
