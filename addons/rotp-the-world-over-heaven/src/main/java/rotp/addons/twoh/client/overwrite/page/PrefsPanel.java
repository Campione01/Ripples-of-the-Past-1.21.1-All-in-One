package rotp.addons.twoh.client.overwrite.page;

import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_FAINT;

import java.nio.file.Path;
import java.util.Locale;

import rotp.addons.twoh.client.overwrite.MarkToggle;
import rotp.addons.twoh.client.overwrite.OwPrefs;
import rotp.addons.twoh.client.overwrite.OwPrefs.Pref;
import rotp.addons.twoh.client.overwrite.OwRequests;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * His own choices on the Quick Write tab (audit C8): time stop and Heaven running on into overtime by themselves,
 * Heaven's laws written as permanent by the quick wheel and Over Heaven, and whether his fists leave marks. A tick
 * sends all four at once (OwPrefs, MarkToggle).
 */
public final class PrefsPanel {
    private static final int ROW_H = 16;
    private static final int FOLD_H = 13;
    private static final int NOTE_H = 11;
    private static boolean installed;

    private PrefsPanel() {}

    static int height() {
        return FOLD_H + (Pref.values().length + 1) * ROW_H + NOTE_H;
    }

    /** Draws the panel with its top at {@code y}; returns its height. */
    static int draw(GuiGraphics g, PositionPicker.Page ui, int x, int y, int w) {
        ensure();
        PageDraw.fold(g, x, y + 2, w, Component.translatable("gui.rotp_twoh.prefs.title"), -1, true);
        int at = y + FOLD_H;
        OwPrefs.Values values = OwPrefs.values();
        for (Pref pref : Pref.values()) {
            String key = "gui.rotp_twoh.prefs." + pref.name().toLowerCase(Locale.ROOT);
            boolean on = values.get(pref);
            boolean over = ui.hover(x, at, w, ROW_H - 1);
            PageDraw.tickBox(g, x, at + 2, on, over);
            PageDraw.fitText(g, Component.translatable(key), x + 16, at + 4, w - 16, INK);
            ui.note(g, x, at, w, ROW_H - 1, Component.translatable(key + ".desc"));
            ui.hit(x, at, w, ROW_H - 1, () -> {
                OwPrefs.set(pref, !on);
                ui.sound();
            });
            at += ROW_H;
        }
        // the fourth box (decision 10): the marks switch, which was a skill-bar slot; the server keeps it
        boolean marks = MarkToggle.enabled();
        PageDraw.tickBox(g, x, at + 2, marks, ui.hover(x, at, w, ROW_H - 1));
        PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.prefs.marks_enabled"), x + 16, at + 4, w - 16, INK);
        ui.note(g, x, at, w, ROW_H - 1, Component.translatable("gui.rotp_twoh.prefs.marks_enabled.desc"));
        ui.hit(x, at, w, ROW_H - 1, () -> {
            OwRequests.marks(!marks);
            ui.sound();
        });
        at += ROW_H;
        if (!OwPrefs.confirmed()) {
            PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.prefs.unconfirmed"), x, at + 1, w, INK_FAINT);
        }
        return height();
    }

    /** overwrite_prefs_state: the server's own values, for the world and player he is in now. */
    public static void serverState(boolean autoOvertime, boolean autoRealmOvertime, boolean realmPermanent) {
        OwPrefs.fromServer(ownerKey(), new OwPrefs.Values(autoOvertime, autoRealmOvertime, realmPermanent));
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
