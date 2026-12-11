package rotp.addons.maidinheaven.client;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.config.MihClientConfig;
import rotp.addons.maidinheaven.monologue.MonologuePacer;
import rotp.addons.maidinheaven.monologue.MonologuePacer.Cue;
import rotp.addons.maidinheaven.monologue.MonologueParser;
import rotp.addons.maidinheaven.monologue.MonologueParser.Script;
import rotp.addons.maidinheaven.monologue.OggLength;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.entity.Entity;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Plays a maid's monologue on this client: her lines in the local chat as "<her name> line", timed by the wall clock so
 * they stay with the voice when ticks lag, and her voice at her when this player turned it on (off by default). The
 * lines come from config/rotp_maid_in_heaven/monologue.txt when present, else the bundled file, else three lang lines.
 * A new trigger while her monologue plays is ignored.
 */
public final class MonologuePlayer {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation LINES = MaidInHeavenAddon.id("monologue/lines.txt");
    private static final ResourceLocation VOICE = MaidInHeavenAddon.id("sounds/monologue.ogg");
    private static final int FALLBACK_LINES = 3;
    private static final Map<Integer, Playback> PLAYING = new HashMap<>();
    private static final Set<String> WARNED = new HashSet<>();
    @Nullable
    private static OggLength.Info voice;
    private static boolean voiceRead;

    private static final class Playback {
        private final int maidId;
        private final Component fallbackName;
        private final long startMs;
        private final List<Cue> cues;
        private int next;

        private Playback(int maidId, Component fallbackName, long startMs, List<Cue> cues) {
            this.maidId = maidId;
            this.fallbackName = fallbackName;
            this.startMs = startMs;
            this.cues = cues;
        }
    }

    private MonologuePlayer() {}

    public static void start(int maidId, Component fallbackName) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || PLAYING.containsKey(maidId)) {
            return;
        }
        long voiceMs = -1L;
        boolean speak = MihClientConfig.voiceEnabled();
        if (speak) {
            OggLength.Info info = voiceInfo();
            voiceMs = info != null ? info.millis() : -1L;
        }
        List<Cue> cues = MonologuePacer.schedule(script(), MihClientConfig.pacing(), voiceMs);
        if (cues.isEmpty()) {
            return;
        }
        PLAYING.put(maidId, new Playback(maidId, fallbackName, Util.getMillis(), cues));
        Entity maid = minecraft.level.getEntity(maidId);
        if (speak && maid != null) {
            minecraft.getSoundManager().play(new MonologueVoiceSound(maid, MihClientConfig.voiceVolume()));
        }
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        if (PLAYING.isEmpty()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        long now = Util.getMillis();
        for (Iterator<Playback> it = PLAYING.values().iterator(); it.hasNext(); ) {
            Playback playback = it.next();
            while (playback.next < playback.cues.size()
                    && playback.cues.get(playback.next).atMs() <= now - playback.startMs) {
                say(minecraft, playback, playback.cues.get(playback.next++).text());
            }
            if (playback.next >= playback.cues.size()) {
                it.remove();
            }
        }
    }

    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        PLAYING.clear();
    }

    public static ResourceManagerReloadListener reloadListener() {
        return manager -> {
            voice = null;
            voiceRead = false;
        };
    }

    private static void say(Minecraft minecraft, Playback playback, String line) {
        Entity maid = minecraft.level != null ? minecraft.level.getEntity(playback.maidId) : null;
        Component name = maid != null ? maid.getDisplayName() : playback.fallbackName;
        minecraft.gui.getChat().addMessage(Component.translatable("chat.type.text", name, Component.literal(line)));
    }

    private static Script script() {
        Path override = FMLPaths.CONFIGDIR.get().resolve(MaidInHeavenAddon.MOD_ID).resolve("monologue.txt");
        if (Files.isRegularFile(override)) {
            try {
                if (Files.size(override) <= MonologueParser.MAX_BYTES) {
                    Script script = parse(Files.readString(override, StandardCharsets.UTF_8), override.toString());
                    if (!script.isEmpty()) {
                        return script;
                    }
                }
                else {
                    warnOnce(override.toString(), "is larger than " + MonologueParser.MAX_BYTES + " bytes");
                }
            }
            catch (IOException | RuntimeException exception) {
                warnOnce(override.toString(), "could not be read: " + exception);
            }
        }
        Optional<Resource> bundled = Minecraft.getInstance().getResourceManager().getResource(LINES);
        if (bundled.isPresent()) {
            try (InputStream stream = bundled.get().open()) {
                byte[] bytes = stream.readNBytes(MonologueParser.MAX_BYTES);
                Script script = parse(new String(bytes, StandardCharsets.UTF_8), LINES.toString());
                if (!script.isEmpty()) {
                    return script;
                }
            }
            catch (IOException | RuntimeException exception) {
                warnOnce(LINES.toString(), "could not be read: " + exception);
            }
        }
        List<String> lines = new ArrayList<>();
        for (int i = 1; i <= FALLBACK_LINES; i++) {
            lines.add(I18n.get(MaidInHeavenAddon.MOD_ID + ".monologue.fallback." + i));
        }
        return MonologueParser.parse(String.join("\n", lines));
    }

    private static Script parse(String text, String source) {
        Script script = MonologueParser.parse(text);
        if (!script.problems().isEmpty()) {
            warnOnce(source, String.join("; ", script.problems()));
        }
        return script;
    }

    @Nullable
    private static OggLength.Info voiceInfo() {
        if (!voiceRead) {
            voiceRead = true;
            Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(VOICE);
            if (resource.isPresent()) {
                try (InputStream stream = resource.get().open()) {
                    voice = OggLength.read(stream).orElse(null);
                }
                catch (IOException exception) {
                    voice = null;
                }
            }
            if (voice == null) {
                warnOnce(VOICE.toString(), "has no readable Ogg Vorbis length; lines go at reading pace");
            }
            else if (!voice.mono()) {
                warnOnce(VOICE.toString(), "is not mono, so it plays flat instead of at the maid");
            }
        }
        return voice;
    }

    private static void warnOnce(String source, String problem) {
        if (WARNED.add(source + problem)) {
            LOGGER.warn("Maid in Heaven monologue {} {}", source, problem);
        }
    }
}
