package rotp.addons.twoh.client.overwrite.page;

import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import rotp.addons.twoh.client.overwrite.MarkToggle;
import rotp.addons.twoh.client.overwrite.OwPrefs;
import rotp.addons.twoh.client.overwrite.OwPrefs.Pref;
import rotp.addons.twoh.client.overwrite.OwRequests;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * His own choices on the Quick Write tab (audit C8): first whether his fists leave marks, then time stop and Heaven
 * running on into overtime by themselves. A tick sends all three at once (OwPrefs, MarkToggle).
 */
public final class PrefsPanel {
    private static final int ROW_H = 16;
    private static final int FOLD_H = 13;
    // the marks switch, which was a skill-bar slot; the server keeps it
    private static final String MARKS = "gui.rotp_twoh.prefs.marks_enabled";
    private static boolean installed;

    private PrefsPanel() {}

    static int height() {
        return FOLD_H + rowKeys().size() * ROW_H;
    }

    /** The rows from the top: the marks switch first (R775), then OwPrefs' choices in their order. */
    public static List<String> rowKeys() {
        return Stream.concat(Stream.of(MARKS), Arrays.stream(Pref.values()).map(PrefsPanel::key)).toList();
    }

    private static String key(Pref pref) {
        return "gui.rotp_twoh.prefs." + pref.name().toLowerCase(Locale.ROOT);
    }

    /** Draws the panel with its top at {@code y}; returns its height. */
    static int draw(GuiGraphics g, PositionPicker.Page ui, int x, int y, int w) {
        ensure();
        PageDraw.fold(g, x, y + 2, w, Component.translatable("gui.rotp_twoh.prefs.title"), -1, true);
        int at = y + FOLD_H;
        OwPrefs.Values values = OwPrefs.values();
        for (String key : rowKeys()) {
            Pref pref = Arrays.stream(Pref.values()).filter(each -> key(each).equals(key)).findFirst().orElse(null);
            boolean on = pref != null ? values.get(pref) : MarkToggle.enabled();
            boolean over = ui.hover(x, at, w, ROW_H - 1);
            PageDraw.tickBox(g, x, at + 2, on, over);
            Component name = Component.translatable(key);
            PageDraw.fitText(g, name, x + 16, at + 4, w - 16, INK);
            ui.note(g, x, at, w, ROW_H - 1, PageDraw.width(name) > w - 16 ? name : null);
            ui.hit(x, at, w, ROW_H - 1, () -> {
                if (pref != null) {
                    OwPrefs.set(pref, !on);
                }
                else {
                    OwRequests.marks(!on);
                }
                ui.sound();
            });
            at += ROW_H;
        }
        return height();
    }

    /** overwrite_prefs_state: the server's own values, for the world and player he is in now. */
    public static void serverState(boolean autoOvertime, boolean autoRealmOvertime) {
        OwPrefs.fromServer(ownerKey(), new OwPrefs.Values(autoOvertime, autoRealmOvertime));
    }

    /** The values' file once, and the world and player they belong to now. */
    private static void ensure() {
        OwPrefs.owner(ownerKey());
    }

    /** The world and player he is in now; the values' file is installed the first time. */
    private static String ownerKey() {
        Minecraft minecraft = Minecraft.getInstance();
        if (!installed) {
            installed = true;
            Path file = minecraft.gameDirectory.toPath().resolve("config").resolve("rotp_twoh")
                    .resolve("overwrite-prefs.json");
            OwPrefs.install(OwPrefs.file(file));
        }
        String world = minecraft.getSingleplayerServer() != null
                ? "sp:" + minecraft.getSingleplayerServer().getWorldData().getLevelName()
                : minecraft.getCurrentServer() != null ? "mp:" + minecraft.getCurrentServer().ip : "?";
        return world + "|" + (minecraft.player != null ? minecraft.player.getUUID() : "");
    }
}
