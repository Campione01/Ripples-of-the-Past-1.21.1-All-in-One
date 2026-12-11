package rotp.addons.twoh.client.overwrite.page;

import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;

import com.mojang.logging.LogUtils;

import org.slf4j.Logger;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.loading.FMLPaths;

/**
 * A sweep for text the page cuts (the coordinator's 640 x 400 gate, 2026-12-02): with
 * {@code -Drotp_twoh.fitAudit=true}, or an empty file {@code config/rotp_twoh-fit-audit} in the game folder, every
 * one-line text the Truth Page shortens with dots is logged once per language, with its width and the room it had, so
 * a walk through the tabs in each language lists every cut line. Off, it costs one field read. Public: the time-flow
 * tab cuts its rows with its own helper and reports here too.
 */
public final class FitAudit {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final boolean ON = Boolean.getBoolean("rotp_twoh.fitAudit")
            || Files.isRegularFile(FMLPaths.CONFIGDIR.get().resolve("rotp_twoh-fit-audit"));
    private static final Set<String> SEEN = new HashSet<>();

    private FitAudit() {}

    public static void cut(Component text, int width, int room) {
        if (!ON) {
            return;
        }
        String language = Minecraft.getInstance().options.languageCode;
        String shown = text.getString();
        if (SEEN.add(language + '|' + room + '|' + shown)) {
            LOGGER.info("[fit-audit] {} cut {} > {}: {}", language, width, room, shown);
        }
    }
}
