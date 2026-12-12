package rotp.addons.maidinheaven.compat.tlm.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.github.tartaricacid.touhoulittlemaid.client.gui.entity.maid.AbstractMaidContainerGui;
import com.mojang.blaze3d.platform.InputConstants;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.backpack.DiscBackpack;
import rotp.addons.maidinheaven.compat.tlm.MihBackpackMenu;
import rotp.addons.maidinheaven.config.MihConfig;
import rotp.addons.maidinheaven.network.MihBackpackFilterPayload;
import rotp.addons.maidinheaven.ops.MihMaids;
import rotp.addons.whitesnake.disc.StandDiscAuthorityData;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.client.ui.utils.ScrollPaging;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Her disc backpack page in TLM's look: the deposit slot and a search field (names in the player's language, and
 * {@code mod:} as on the core's lists) above six rows drawn as TLM's task list, each a khaki row with the Stand's head
 * in its own cell, Swap (換碟) and Take out; a brown track with a grey thumb at the side scrolls them (drag, click the
 * track, the wheel, Page Up / Page Down / Home / End). While she carries Love Train, the row of the disc her Ticket to
 * Ride stands on is read-only: darkened as TLM darkens a task she cannot take, with a padlock in place of the buttons.
 * Use is off, with the reason under the mouse, where the server would refuse it (MihPageRules); a refusal the server
 * sends shows over the last row for a moment. A row the server lets move up has a small Move to front button before
 * Swap, and a disc whose Stand she takes up when the page closes has a green mark after its name.
 */
public final class MihBackpackScreen extends AbstractMaidContainerGui<MihBackpackMenu> {
    private static final String KEY = MaidInHeavenAddon.MOD_ID + ".backpack.";
    static final int CARD_X = MihBackpackMenu.CONTENT_X;
    static final int CARD_Y = MihBackpackMenu.CONTENT_Y;
    static final int DEPOSIT_X = MihBackpackMenu.DEPOSIT_X - 1;
    static final int DEPOSIT_Y = MihBackpackMenu.DEPOSIT_Y - 1;
    static final int SEARCH_X = CARD_X + 28;
    static final int SEARCH_Y = DEPOSIT_Y;
    static final int SEARCH_WIDTH = MihPageRules.SEARCH_WIDTH;
    static final int SEARCH_HEIGHT = 18;
    static final int LIST_X = CARD_X + 6;
    static final int LIST_Y = MihBackpackMenu.ROW_Y - 1;
    static final int ROW_WIDTH = MihPageRules.ROW_WIDTH;
    static final int ROW_HEIGHT = MihBackpackMenu.ROW_HEIGHT;
    static final int ICON_CELL = ROW_HEIGHT;
    static final int TRACK_X = LIST_X + ROW_WIDTH + 1;
    static final int TRACK_WIDTH = 8;
    static final int LIST_HEIGHT = MihBackpackMenu.ROWS * ROW_HEIGHT;
    static final int BUTTON_WIDTH = MihPageRules.BUTTON_WIDTH;
    static final int BUTTON_HEIGHT = 14;
    static final int TAKE_X = MihPageRules.TAKE_X;
    static final int SWAP_X = MihPageRules.SWAP_X;
    static final int NAME_X = ICON_CELL + 4;
    static final int MIN_THUMB = 10;
    /** Darker as TLM's task list shows a task she cannot take (TaskButton). */
    static final int LOCKED_SHADE = 0x80000000;
    static final int EMPTY_TEXT = 0xFFE0CA9F;
    /** The equip mark: TLM's green for a task she can take, dark enough for the khaki row. */
    static final int EQUIP_MARK = 0xFF2E7D32;
    static final String EQUIP_GLYPH = "✔";
    /** How long an asked row waits for the server's answer before the screen shows the server's row again. */
    static final int ANSWER_TICKS = 10;

    private final List<MihButton> swaps = new ArrayList<>();
    private final List<MihButton> takes = new ArrayList<>();
    private final List<MihButton> fronts = new ArrayList<>();
    private final ScrollGrip grip = new ScrollGrip(new ListScroll(), MIN_THUMB);
    private EditBox search;
    private String searchText = "";
    private String sentSearch = "";
    private int requested = -1;
    private int requestTicks;

    public MihBackpackScreen(MihBackpackMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    protected void initAdditionWidgets() {
        super.initAdditionWidgets();
        MihUi.listenForNotices();
        MihUi.clearNotice();
        swaps.clear();
        takes.clear();
        fronts.clear();
        search = new EditBox(font, leftPos + SEARCH_X + MihPageRules.SEARCH_TEXT_X, topPos + SEARCH_Y + 5,
                MihPageRules.searchFieldWidth(font.width(count())), 9,
                Component.translatable(KEY + "search"));
        search.setBordered(false);
        search.setMaxLength(64);
        search.setTextColor(MihUi.TEXT_LIGHT);
        search.setHint(Component.translatable(KEY + "search").withColor(MihUi.TEXT_HINT));
        search.setValue(searchText);
        search.setResponder(this::searchChanged);
        addRenderableWidget(search);
        for (int row = 0; row < MihBackpackMenu.ROWS; row++) {
            int rowY = topPos + LIST_Y + row * ROW_HEIGHT + (ROW_HEIGHT - BUTTON_HEIGHT) / 2;
            int swapId = MihBackpackMenu.SWAP + row;
            int takeId = MihBackpackMenu.TAKE_OUT + row;
            int frontId = MihBackpackMenu.PRIORITIZE + row;
            fronts.add(addRenderableWidget(new MihButton(leftPos + LIST_X + MihPageRules.FRONT_X, rowY,
                    MihPageRules.FRONT_WIDTH, BUTTON_HEIGHT, Component.literal("▲"), pressed -> click(frontId))));
            swaps.add(addRenderableWidget(new MihButton(leftPos + LIST_X + SWAP_X, rowY, BUTTON_WIDTH, BUTTON_HEIGHT,
                    Component.translatable(KEY + "swap"), pressed -> click(swapId))));
            takes.add(addRenderableWidget(new MihButton(leftPos + LIST_X + TAKE_X, rowY, BUTTON_WIDTH, BUTTON_HEIGHT,
                    Component.translatable(KEY + "take_out"), pressed -> click(takeId))));
        }
        addRenderableWidget(new MihDiscTab(leftPos, topPos, true, pressed -> {}));
        updateRows();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        updateRows();
    }

    private void updateRows() {
        if (search == null) {
            return;
        }
        // the asked row stands in for the server's until it answers (or clamps it), so the thumb does not jump back
        if (requested >= 0 && !grip.held() && (requested == menu.first() || --requestTicks <= 0)) {
            requested = -1;
        }
        search.setWidth(MihPageRules.searchFieldWidth(font.width(count())));
        boolean ownerHasStand = MihMaids.hasStand(minecraft.player);
        Component maidRefusal = menu.useRefusal();
        String maidRefusalKey = maidRefusal != null && maidRefusal.getContents() instanceof TranslatableContents contents
                ? contents.getKey() : null;
        for (int row = 0; row < MihBackpackMenu.ROWS; row++) {
            ItemStack disc = menu.shown(row);
            boolean present = !disc.isEmpty();
            boolean locked = present && menu.rowLocked(row);
            Optional<StandDiscAuthorityData> bound = StandDiscAuthorityData.get(disc);
            boolean boundElsewhere = bound.isPresent() && !bound.get().ownerId().equals(minecraft.player.getUUID());
            MihButton swap = swaps.get(row);
            swap.visible = present && !locked;
            String refusal = MihPageRules.useRefusal(maidRefusalKey, ownerHasStand, boundElsewhere);
            swap.active = swap.visible && refusal == null;
            swap.setTooltip(Tooltip.create(Component.translatable(refusal != null ? refusal : KEY + "swap.tooltip")));
            MihButton take = takes.get(row);
            take.visible = present && !locked;
            take.active = take.visible;
            take.setTooltip(Tooltip.create(Component.translatable(KEY + "take_out.tooltip")));
            MihButton front = fronts.get(row);
            front.visible = present && !locked && menu.rowCanPrioritize(row);
            front.active = front.visible;
            front.setTooltip(Tooltip.create(Component.translatable(KEY + "prioritize")));
        }
    }

    private void click(int button) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button);
        }
    }

    // ---- search ----

    private void searchChanged(String text) {
        searchText = text;
        if (text.equals(sentSearch)) {
            return;
        }
        sentSearch = text;
        SearchQuery query = SearchQuery.parse(text);
        List<ResourceLocation> ids = new ArrayList<>();
        if (!query.isEmpty()) {
            for (StandType type : JojoRegistries.DEFAULT_STANDS_REG) {
                String id = type.getId().toString();
                if (query.matchesId(type.name.get().getString(), id, SearchQuery.modName(SearchQuery.namespace(id)))
                        && ids.size() < MihBackpackFilterPayload.MAX_IDS) {
                    ids.add(type.getId());
                }
            }
        }
        requested = -1;
        PacketDistributor.sendToServer(new MihBackpackFilterPayload(menu.containerId, !query.isEmpty(), ids));
    }

    // ---- scrolling: the first row, asked of the server ----

    /** The list as the core's scroll bar sees it: rows, a page of {@link MihBackpackMenu#ROWS}. */
    private final class ListScroll implements ScrollGrip.Target {
        @Override
        public double amount() {
            return requested >= 0 ? requested : menu.first();
        }

        @Override
        public double max() {
            return Math.max(0, menu.viewSize() - MihBackpackMenu.ROWS);
        }

        @Override
        public double viewport() {
            return MihBackpackMenu.ROWS;
        }

        @Override
        public void scrollTo(double amount) {
            scrollToRow((int) Math.round(amount));
        }
    }

    private void scrollToRow(int row) {
        int to = Math.max(0, Math.min(row, Math.max(0, menu.viewSize() - MihBackpackMenu.ROWS)));
        if (to != (requested >= 0 ? requested : menu.first())) {
            requested = to;
            requestTicks = ANSWER_TICKS;
            click(MihBackpackMenu.SCROLL_TO + to);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (search != null && search.isFocused() && !search.isMouseOver(mouseX, mouseY)) {
            search.setFocused(false);
        }
        if (ScrollGrip.clicked(mouseX, mouseY, button, grip)) {
            return true;
        }
        if (search != null && button == 0 && !search.isMouseOver(mouseX, mouseY)
                && over(mouseX, mouseY, leftPos + SEARCH_X, topPos + SEARCH_Y, SEARCH_WIDTH, SEARCH_HEIGHT)) {
            // the magnifier and the count are the field's too: a click there starts typing
            setFocused(search);
            search.setFocused(true);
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
        if (ScrollGrip.released(button, grip)) {
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (grip.over(mouseX, mouseY) && scrollY != 0) {
            scrollToRow((requested >= 0 ? requested : menu.first()) - (int) Math.signum(scrollY));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == InputConstants.KEY_ESCAPE) {
            return super.keyPressed(key, scanCode, modifiers);
        }
        boolean typing = search != null && search.isFocused() && search.canConsumeInput();
        boolean homeOrEnd = key == ScrollPaging.KEY_HOME || key == ScrollPaging.KEY_END;
        if (ScrollPaging.isPagingKey(key) && !(typing && homeOrEnd) && grip.pageKey(key, !typing)) {
            return true;
        }
        if (typing) {
            // every other key belongs to the field: the inventory key must not close the page while she types
            search.keyPressed(key, scanCode, modifiers);
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    // ---- drawing ----

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        super.renderBg(graphics, partialTick, mouseX, mouseY);
        MihUi.sprite(graphics, MihUi.SLOT, leftPos + DEPOSIT_X, topPos + DEPOSIT_Y, MihUi.SLOT_SIZE, MihUi.SLOT_SIZE);
        MihUi.sprite(graphics, MihUi.WELL, leftPos + SEARCH_X, topPos + SEARCH_Y, SEARCH_WIDTH, SEARCH_HEIGHT);
        MihUi.sprite(graphics, MihUi.SEARCH, leftPos + SEARCH_X + 4, topPos + SEARCH_Y + (SEARCH_HEIGHT
                - MihUi.SEARCH_SIZE) / 2, MihUi.SEARCH_SIZE, MihUi.SEARCH_SIZE);
        int x = leftPos + LIST_X;
        for (int row = 0; row < MihBackpackMenu.ROWS; row++) {
            int y = topPos + LIST_Y + row * ROW_HEIGHT;
            if (menu.shown(row).isEmpty()) {
                MihUi.sprite(graphics, MihUi.LIST_CELL, x, y, ROW_WIDTH, ROW_HEIGHT);
                continue;
            }
            boolean hovered = !menu.rowLocked(row) && overRowName(row, mouseX, mouseY);
            ResourceLocation face = hovered ? MihUi.VALUE_HOVER : MihUi.ROW;
            MihUi.sprite(graphics, face, x, y, ICON_CELL, ROW_HEIGHT);
            MihUi.sprite(graphics, face, x + ICON_CELL, y, ROW_WIDTH - ICON_CELL, ROW_HEIGHT);
        }
        MihUi.sprite(graphics, MihUi.LIST_CELL, leftPos + TRACK_X, topPos + LIST_Y, TRACK_WIDTH, LIST_HEIGHT);
    }

    @Override
    protected void renderAddition(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderAddition(graphics, mouseX, mouseY, partialTick);
        renderCount(graphics);
        int x = leftPos + LIST_X;
        for (int row = 0; row < MihBackpackMenu.ROWS; row++) {
            ItemStack disc = menu.shown(row);
            if (!disc.isEmpty()) {
                renderRow(graphics, row, disc, x, topPos + LIST_Y + row * ROW_HEIGHT, mouseX, mouseY);
            }
        }
        if (menu.viewSize() == 0) {
            Component empty = Component.translatable(KEY + (menu.total() == 0 ? "empty" : "no_match"));
            MihUi.line(graphics, font, empty, x + 4, topPos + LIST_Y, x + ROW_WIDTH - 4,
                    topPos + LIST_Y + ROW_HEIGHT * 2, EMPTY_TEXT, false, true);
        }
        renderThumb(graphics, mouseX, mouseY);
        Component notice = MihUi.notice();
        if (notice != null) {
            int y = topPos + LIST_Y + (MihBackpackMenu.ROWS - 1) * ROW_HEIGHT;
            MihUi.sprite(graphics, MihUi.ROW, x, y, ROW_WIDTH, ROW_HEIGHT);
            MihUi.line(graphics, font, notice, x + 4, y, x + ROW_WIDTH - 4, y + ROW_HEIGHT, MihUi.TEXT_REFUSAL, false,
                    true);
        }
        if (menu.getCarried().isEmpty() && depositEmpty() && over(mouseX, mouseY, leftPos + DEPOSIT_X,
                topPos + DEPOSIT_Y, MihUi.SLOT_SIZE, MihUi.SLOT_SIZE)) {
            setTooltipForNextRenderPass(depositTooltip());
        }
    }

    /** What the slot takes, and for a Stand-less maid how she gets a Stand of her own. */
    private Component depositTooltip() {
        Component deposit = Component.translatable(KEY + "deposit");
        if (MihMaids.hasStand(getMaid()) || !MihConfig.ownerGift()) {
            return deposit;
        }
        return deposit.copy().append("\n").append(Component.translatable(KEY + "gift_hint").withStyle(ChatFormatting.GRAY));
    }

    private boolean depositEmpty() {
        return menu.slots.get(menu.slots.size() - 1).getItem().isEmpty();
    }

    private Component count() {
        return menu.viewSize() == menu.total()
                ? Component.translatable(KEY + "count", menu.total())
                : Component.translatable(KEY + "count.filtered", menu.viewSize(), menu.total());
    }

    private void renderCount(GuiGraphics graphics) {
        Component count = count();
        int right = leftPos + SEARCH_X + SEARCH_WIDTH - MihPageRules.SEARCH_COUNT_GAP;
        graphics.drawString(font, count, right - font.width(count), topPos + SEARCH_Y + 5, MihUi.TEXT_HINT, false);
    }

    /** One disc: its Stand's head in the row's own cell, its name, and Swap / Take out or the padlock. */
    private void renderRow(GuiGraphics graphics, int row, ItemStack disc, int x, int y, int mouseX, int mouseY) {
        StandInstance stand = DiscBackpack.standOf(disc);
        boolean known = stand != null && stand.standExists();
        if (known) {
            MihUi.standHead(graphics, stand, x + 1, y + 1);
        }
        Component name = known ? MihUi.standName(stand, Component.empty())
                : Component.translatable(KEY + "missing").withStyle(ChatFormatting.STRIKETHROUGH);
        if (StandDiscAuthorityData.get(disc).isPresent()) {
            name = Component.translatable(KEY + "bound_name", name);
        }
        boolean locked = menu.rowLocked(row);
        boolean hovered = !locked && overRowName(row, mouseX, mouseY);
        boolean equips = menu.rowWillEquip(row);
        int nameWidth = locked ? MihPageRules.lockedNameWidth(NAME_X) - (equips ? MihPageRules.MARK_WIDTH + 2 : 0)
                : MihPageRules.nameWidth(NAME_X, menu.rowCanPrioritize(row), equips);
        FormattedCharSequence shownName = MihUi.clip(font, name, nameWidth);
        int textY = y + (ROW_HEIGHT - 9) / 2 + 1;
        graphics.drawString(font, shownName, x + NAME_X, textY, hovered ? MihUi.TEXT_LIGHT : MihUi.TEXT_ROW, hovered);
        if (equips) {
            int markX = x + NAME_X + font.width(shownName) + 2;
            graphics.drawString(font, EQUIP_GLYPH, markX, textY, EQUIP_MARK, false);
            if (over(mouseX, mouseY, markX - 1, y, MihPageRules.MARK_WIDTH + 2, ROW_HEIGHT)) {
                setTooltipForNextRenderPass(Component.translatable(KEY + "will_equip"));
            }
        }
        if (locked) {
            graphics.fill(x + ICON_CELL, y, x + ROW_WIDTH, y + ROW_HEIGHT, LOCKED_SHADE);
            int lockX = x + MihPageRules.LOCK_X;
            MihUi.sprite(graphics, MihUi.LOCK, lockX, y + (ROW_HEIGHT - MihUi.LOCK_SIZE) / 2, MihUi.LOCK_SIZE,
                    MihUi.LOCK_SIZE);
            if (over(mouseX, mouseY, x + ICON_CELL, y, ROW_WIDTH - ICON_CELL, ROW_HEIGHT)) {
                setTooltipForNextRenderPass(lockedTooltip());
            }
        }
        if (over(mouseX, mouseY, x, y, ICON_CELL, ROW_HEIGHT) || hovered) {
            graphics.renderTooltip(font, disc, mouseX, mouseY);
        }
    }

    /** The row's head cell and name, not its buttons. */
    private boolean overRowName(int row, double mouseX, double mouseY) {
        return over(mouseX, mouseY, leftPos + LIST_X, topPos + LIST_Y + row * ROW_HEIGHT, SWAP_X - 1, ROW_HEIGHT);
    }

    private void renderThumb(GuiGraphics graphics, int mouseX, int mouseY) {
        grip.bar(leftPos + TRACK_X, topPos + LIST_Y, TRACK_WIDTH, LIST_HEIGHT)
                .area(leftPos + LIST_X, topPos + LIST_Y, leftPos + TRACK_X, topPos + LIST_Y + LIST_HEIGHT);
        if (!grip.scrolls()) {
            return;
        }
        boolean lit = grip.held() || grip.overBar(mouseX, mouseY);
        MihUi.sprite(graphics, lit ? MihUi.BUTTON_HOVER : MihUi.BUTTON, leftPos + TRACK_X, grip.thumbY(), TRACK_WIDTH,
                grip.thumb());
    }

    private static boolean over(double mouseX, double mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    /** Why the row is read-only: she is Love Train's vessel, and the disc stays until it ends. */
    static Component lockedTooltip() {
        return Component.translatable(KEY + "vessel.tooltip").append("\n")
                .append(Component.translatable(MaidInHeavenAddon.MOD_ID + ".refuse.vessel_disc")
                        .withStyle(ChatFormatting.GRAY));
    }
}
