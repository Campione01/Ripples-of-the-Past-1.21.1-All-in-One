package rotp.addons.twoh.client.overwrite.page;

import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_SOFT;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.HoldTime;
import rotp.addons.twoh.client.overwrite.OwPrefs;
import rotp.addons.twoh.client.overwrite.OwRequests;
import rotp.addons.twoh.net.OverwriteWire.HoldKey;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.core.config.client.screen.PaperKit;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * How long a process or a held world rule runs before it stops by itself (GO P4), or a written state lasts: a box on
 * the item's row, empty for until stopped or for as long as his parts allow. A value counts once Enter, Escape or a
 * click elsewhere confirms it, held to the longest there is; it is then sent once as his setting for that item, and the
 * next cast or pin carries it without waiting for the server's echo.
 */
final class HoldField {
    /** The row: the box and the gap under it. */
    static final int HEIGHT = PaperKit.CONTROL_HEIGHT + 4;
    private static final int BOX_W = 80;
    static final String LABEL = "gui.rotp_twoh.hold";

    @Nullable
    private PageField field;
    /** The item the box shows; another item starts the box from its own value. */
    @Nullable
    private HoldKey item;
    @Nullable
    private IntConsumer confirm;
    /** The value the box started from, or last confirmed. */
    private int start;
    /** The longest the item can be set to last, in seconds; -1 for no such end. */
    private int longest = -1;
    /** The box had the keyboard when last drawn: losing it in any way confirms what it holds. */
    private boolean editing;
    /** Values confirmed on this page that the server's table does not say yet. */
    private final Map<HoldKey, Integer> sent = new HashMap<>();

    void initFields(Font font, Consumer<PageField> add) {
        // a resize builds the box again: what the old one held counts, as when it loses the keyboard
        stopTyping();
        field = PageField.value(font, Component.translatable(LABEL));
        field.setMaxLength(HoldTime.MAX_DIGITS);
        field.setFilter(HoldTime::digits);
        field.visible = false;
        item = null;
        editing = false;
        add.accept(field);
    }

    void beginFrame() {
        if (field != null) {
            field.visible = false;
        }
    }

    /** A box the frame did not draw lets go of the keyboard, confirming what it held. */
    void endFrame() {
        if (field != null && !field.visible) {
            stopTyping();
        }
    }

    boolean typing() {
        return field != null && field.visible && field.isFocused();
    }

    boolean over(double mouseX, double mouseY) {
        return field != null && field.visible && field.isMouseOver(mouseX, mouseY);
    }

    void stopTyping() {
        if (field != null && (field.isFocused() || editing)) {
            field.setFocused(false);
            editing = false;
            commit();
        }
    }

    private void commit() {
        if (field == null) {
            return;
        }
        int seconds = HoldTime.within(HoldTime.parse(field.getValue()), longest);
        field.setValue(HoldTime.text(seconds));
        if (seconds != start && confirm != null) {
            start = seconds;
            confirm.accept(seconds);
        }
    }

    /** His setting for an item: what he confirmed here until the server's table says the same, else the table's. */
    int seconds(HoldKey key) {
        int server = OwPrefs.holdSeconds(key);
        Integer mine = sent.get(key);
        if (mine == null) {
            return server;
        }
        if (mine == server) {
            sent.remove(key);
        }
        return mine;
    }

    /** A confirmed setting: kept here at once, sent once. */
    void send(SessionNonce nonce, HoldKey key, int seconds) {
        sent.put(key, seconds);
        OwRequests.setHold(nonce, key, seconds);
    }

    /**
     * The row at {@code y}: its name and the box from {@code boxX}. {@code setting} is the item's value now, {@code
     * most} the longest it can be set to last on this target in seconds (-1 for no such end), {@code onConfirm} takes the
     * value he confirms; {@code state} for a written state instead of something that runs. Returns the row's height.
     */
    int draw(GuiGraphics g, HoldKey key, boolean state, int most, int setting, IntConsumer onConfirm, int x, int boxX,
            int y, int w, int mouseX, int mouseY, float partialTick) {
        PageDraw.text(g, Component.translatable(LABEL), x, y + 5, INK_SOFT);
        if (field == null) {
            return HEIGHT;
        }
        field.setHint(Component.translatable(state ? "gui.rotp_twoh.hold.longest" : "gui.rotp_twoh.hold.until_stopped"));
        if (editing && !field.isFocused()) {
            // the keyboard went to another box
            stopTyping();
        }
        int seconds = HoldTime.within(setting, most);
        if (!key.equals(item)) {
            // a box still typing for the item before confirms for that item
            stopTyping();
            item = key;
            start = seconds;
            field.setValue(HoldTime.text(seconds));
        }
        else if (!field.isFocused() && seconds != start) {
            start = seconds;
            field.setValue(HoldTime.text(seconds));
        }
        confirm = onConfirm;
        longest = most;
        field.visible = true;
        field.place(boxX, y, Math.max(24, Math.min(BOX_W, x + w - boxX)), PaperKit.CONTROL_HEIGHT);
        field.render(g, mouseX, mouseY, partialTick);
        editing = field.isFocused();
        return HEIGHT;
    }
}
