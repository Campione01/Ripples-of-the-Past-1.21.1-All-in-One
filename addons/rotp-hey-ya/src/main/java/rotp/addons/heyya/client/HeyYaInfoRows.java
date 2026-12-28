package rotp.addons.heyya.client;

import java.util.List;
import java.util.Locale;

/** The Miracle Save rows of the Stand info block, from the server's values. No game classes, so a plain test reads it. */
public final class HeyYaInfoRows {
    public static final String PREFIX = "rotp_heyya.info.";
    public static final String TITLE_KEY = "rotp_heyya.configuration.miracleSave";
    public static final String SECONDS_KEY = PREFIX + "seconds";
    public static final List<String> ROWS = List.of("health", "protection", "cooldown");
    public static final List<String> CONFIG = List.of("healthPercent", "invulnerabilityTicks", "cooldownTicks");
    public static final int TITLE_HEIGHT = 11;
    public static final int LINE_HEIGHT = 10;

    public record Row(String name, String value, boolean seconds) {
        public String labelKey() {
            return PREFIX + name;
        }

        public String configKey() {
            return TITLE_KEY + "." + CONFIG.get(ROWS.indexOf(name));
        }
    }

    private HeyYaInfoRows() {}

    public static List<Row> rows(int healthPercent, int invulnerabilityTicks, int cooldownTicks) {
        return List.of(new Row("health", healthPercent + "%", false),
                new Row("protection", seconds(invulnerabilityTicks), true),
                new Row("cooldown", seconds(cooldownTicks), true));
    }

    /** Ticks as seconds: whole seconds plain, anything else to one decimal. */
    public static String seconds(int ticks) {
        if (ticks % 20 == 0) {
            return Integer.toString(ticks / 20);
        }
        return String.format(Locale.ROOT, "%.1f", ticks / 20.0);
    }

    public static int height() {
        return TITLE_HEIGHT + ROWS.size() * LINE_HEIGHT;
    }

    /** The row under a point this far below the block's top: -1 for the title, -2 for none. */
    public static int rowAt(int dy) {
        if (dy < 0) {
            return -2;
        }
        if (dy < TITLE_HEIGHT) {
            return -1;
        }
        int row = (dy - TITLE_HEIGHT) / LINE_HEIGHT;
        return row < ROWS.size() ? row : -2;
    }
}
