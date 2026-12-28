package rotp.addons.sugarmountain.client;

import java.util.List;

import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;

/**
 * Where the spring's prompt puts its parts in the 1.16 Hamon window (330 x 290 where there is room, never under
 * 230 x 227), in GUI pixels: the question or the offer, the two items, the warning, the sunset line and the buttons at
 * the bottom. The parts above the buttons are one block, centred, its gaps growing with the room. A trial's item is its
 * slot and its name under it; a trade's is its slot and its role. No game classes, so a plain test reads it.
 */
public record SpringLayout(Rect window, Rect inside, Rect text, Rect first, Rect second, Rect warning, Rect ledger,
        List<Rect> buttons) {
    public static final int TEXT_LINES = 2;
    public static final int WARNING_LINES = 3;
    public static final int NAME_LINES = 2;
    public static final int LINE = 10;
    public static final int SLOT = HamonLayout.SLOT;
    /** An item's words start this far below its card's top, under the slot. */
    public static final int NAME_TOP = SLOT + 4;
    public static final int CARD_WIDTH = 120;
    public static final int BUTTON_WIDTH = 90;
    public static final int BUTTON_HEIGHT = 20;
    public static final int SIDE = 8;
    public static final int TOP = 6;
    public static final int BOTTOM = 6;
    public static final int GAP = 8;
    public static final int MAX_GAP = 24;
    public static final int CARD_GAP = 40;

    public record Rect(int x, int y, int w, int h) {
        public boolean contains(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }

        public boolean inside(Rect outer) {
            return x >= outer.x && y >= outer.y && x + w <= outer.x + outer.w && y + h <= outer.y + outer.h;
        }

        public boolean overlaps(Rect other) {
            return x < other.x + other.w && other.x < x + w && y < other.y + other.h && other.y < y + h;
        }

        public int right() {
            return x + w;
        }

        public int bottom() {
            return y + h;
        }

        static Rect of(Box box) {
            return new Rect(box.x(), box.y(), box.width(), box.height());
        }
    }

    /** The trial's prompt has one button (later), the trade's two (accept, decline). */
    public static SpringLayout of(int screenWidth, int screenHeight, boolean trade) {
        Box box = HamonLayout.window(screenWidth, screenHeight);
        Rect window = Rect.of(box);
        Rect inside = Rect.of(box.inside());
        int left = inside.x + SIDE;
        int width = inside.w - 2 * SIDE;
        int buttonY = inside.bottom() - BOTTOM - BUTTON_HEIGHT;
        int cardHeight = NAME_TOP + (trade ? 1 : NAME_LINES) * LINE;
        int fixed = TEXT_LINES * LINE + cardHeight + WARNING_LINES * LINE + 4 + LINE;
        int room = buttonY - GAP - inside.y - TOP;
        int gap = Math.max(GAP, Math.min(MAX_GAP, GAP + (room - fixed - 2 * GAP) / 4));
        int top = inside.y + TOP + Math.max(0, (room - fixed - 2 * gap) / 2);

        Rect text = new Rect(left, top, width, TEXT_LINES * LINE);
        int cardWidth = Math.min(CARD_WIDTH, (width - 2 * GAP) / 2);
        int cardGap = Math.min(CARD_GAP, width - 2 * cardWidth);
        int cardX = left + (width - 2 * cardWidth - cardGap) / 2;
        int cardY = text.bottom() + gap;
        Rect first = new Rect(cardX, cardY, cardWidth, cardHeight);
        Rect second = new Rect(cardX + cardWidth + cardGap, cardY, cardWidth, cardHeight);
        Rect warning = new Rect(left, first.bottom() + gap, width, WARNING_LINES * LINE);
        Rect ledger = new Rect(left, warning.bottom() + 4, width, LINE);
        List<Rect> buttons;
        if (trade) {
            int x = left + (width - 2 * BUTTON_WIDTH - GAP) / 2;
            buttons = List.of(new Rect(x, buttonY, BUTTON_WIDTH, BUTTON_HEIGHT),
                    new Rect(x + BUTTON_WIDTH + GAP, buttonY, BUTTON_WIDTH, BUTTON_HEIGHT));
        }
        else {
            buttons = List.of(new Rect(left + (width - BUTTON_WIDTH) / 2, buttonY, BUTTON_WIDTH, BUTTON_HEIGHT));
        }
        return new SpringLayout(window, inside, text, first, second, warning, ledger, buttons);
    }

    /** Where an item's slot sits in its card: centred at the top. */
    public static int slotX(Rect card) {
        return card.x + (card.w - SLOT) / 2;
    }

    /** Ticks until sunset as m:ss, never below zero. */
    public static String clock(long ticks) {
        long seconds = Math.max(0, ticks) / 20;
        return seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
    }
}
