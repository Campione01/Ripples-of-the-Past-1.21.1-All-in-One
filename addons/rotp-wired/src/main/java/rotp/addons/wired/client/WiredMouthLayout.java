package rotp.addons.wired.client;

/** Where the winch setting's page puts its parts, in GUI pixels. No game classes, so a plain test reads it. */
public record WiredMouthLayout(Rect window, Rect jaw, Rect mouth, Rect note, Rect done) {
    public static final int WIDTH = 280;
    public static final int HEIGHT = 200;
    public static final int HEADER = 26;
    public static final int CARD_WIDTH = 124;
    public static final int CARD_HEIGHT = 112;
    public static final int LABEL_HEIGHT = 14;
    public static final int NOTE_LINES = 2;
    public static final int DONE_WIDTH = 90;
    public static final int DONE_HEIGHT = 18;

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
    }

    public static WiredMouthLayout of(int screenWidth, int screenHeight) {
        int x = (screenWidth - WIDTH) / 2;
        int y = (screenHeight - HEIGHT) / 2;
        Rect window = new Rect(x, y, WIDTH, HEIGHT);
        int gap = WIDTH - 2 * CARD_WIDTH - 2 * 12;
        int cardY = y + HEADER + 4;
        Rect jaw = new Rect(x + 12, cardY, CARD_WIDTH, CARD_HEIGHT);
        Rect mouth = new Rect(x + 12 + CARD_WIDTH + gap, cardY, CARD_WIDTH, CARD_HEIGHT);
        Rect note = new Rect(x + 12, cardY + CARD_HEIGHT + 4, WIDTH - 24, NOTE_LINES * 10);
        Rect done = new Rect(x + (WIDTH - DONE_WIDTH) / 2, y + HEIGHT - DONE_HEIGHT - 8, DONE_WIDTH, DONE_HEIGHT);
        return new WiredMouthLayout(window, jaw, mouth, note, done);
    }

    /** The card's label line, at its foot. */
    public static Rect label(Rect card) {
        return new Rect(card.x + 2, card.y + card.h - LABEL_HEIGHT, card.w - 4, LABEL_HEIGHT);
    }
}
