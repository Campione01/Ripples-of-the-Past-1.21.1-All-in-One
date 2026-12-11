package rotp.addons.twoh.client.diary;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.core.client.sound.ClientVoiceLineManager;
import rotp.core.config.client.ClientModSettings;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;

/**
 * The diary's voice lines, played on this client by the local player through the core's voice line manager, so the
 * core's voice setting and its one-line-at-a-time rule apply (VOICE-CONTRACT rows 36, 37, 40, 46 to 48). A page's own
 * notes play in order the first time it is shown in a session; a page turn or closing the book stops them; a sentence
 * right-clicked plays its line at once (diary v4: no speaker buttons). The server's progress cues join the same queue,
 * with the book open or shut, and a page turn does not stop them.
 */
public final class DiaryVoice {
    public static final int NOTES = DiaryNotes.NOTES;
    private static final String NOTE_PREFIX = "twoh.voice.diary_note_";
    private static final VoiceQueue QUEUE = new VoiceQueue();
    private static final Set<Integer> PAGES_HEARD = new HashSet<>();
    private static final Map<Integer, Playing> PLAYING = new HashMap<>();
    private static boolean introHeard;
    private static boolean friendHeard;
    /** Whether the note being started now is a cue's, read when the sound engine reports it. */
    private static boolean startingCue;

    private record Playing(SoundInstance sound, boolean cue) {}

    private DiaryVoice() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(TheWorldOverHeavenAddon.MOD_ID, path);
    }

    private static boolean voicesOn() {
        return ClientModSettings.getSettingsReadOnly().characterVoiceLines;
    }

    private static boolean play(ResourceLocation event, boolean interrupt) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return false;
        }
        return BuiltInRegistries.SOUND_EVENT.getOptional(event)
                .map(sound -> ClientVoiceLineManager.playVoiceLine(minecraft.player, sound, SoundSource.VOICE, 1.0F,
                        1.0F, interrupt))
                .orElse(false);
    }

    private static ResourceLocation note(int n) {
        return id(NOTE_PREFIX + n);
    }

    /** Row 36: an empty diary opened by an Over Heaven reader. An empty diary has no identity yet, so once per session. */
    static void intro() {
        if (!introHeard && voicesOn()) {
            introHeard = play(id("twoh.voice.diary_intro"), false);
        }
    }

    /** Row 48: the first diary a Whitesnake-path reader opens in a session greets him with note 2, the friend. */
    static void friend() {
        if (!friendHeard && voicesOn()) {
            friendHeard = play(note(2), false);
        }
    }

    /** Row 40: someone on neither path tried to open the diary. */
    static boolean locked() {
        return play(id("twoh.voice.diary_locked"), false);
    }

    /** Row 37: a notes page shown for the first time this session queues the reader's own notes on it, in order. */
    static void pageShown(int page, List<Integer> ownNotes) {
        if (!voicesOn() || !PAGES_HEARD.add(page)) {
            return;
        }
        QUEUE.page(ownNotes, speaking());
    }

    /** Rows 46 and 47: the server's progress cue. The book need not be open; nothing is shown with it. */
    public static void cue(List<Integer> notes) {
        if (voicesOn()) {
            QUEUE.cue(notes, speaking());
        }
    }

    /** A sentence right-clicked: its line now, cutting off whatever the diary was saying; queued cues follow it. */
    static void line(int n) {
        stopAll();
        QUEUE.dropPage();
        startingCue = false;
        play(note(n), true);
    }

    /** A page turn or the book closing: the page's notes stop, a cue goes on. */
    static void stop() {
        QUEUE.dropPage();
        SoundManager sounds = Minecraft.getInstance().getSoundManager();
        PLAYING.values().removeIf(p -> {
            if (!p.cue()) {
                sounds.stop(p.sound());
                return true;
            }
            return false;
        });
    }

    private static void stopAll() {
        SoundManager sounds = Minecraft.getInstance().getSoundManager();
        PLAYING.values().forEach(p -> sounds.stop(p.sound()));
        PLAYING.clear();
    }

    private static boolean speaking() {
        SoundManager sounds = Minecraft.getInstance().getSoundManager();
        PLAYING.values().removeIf(p -> !sounds.isActive(p.sound()));
        return !PLAYING.isEmpty();
    }

    /** Each client tick: the next queued note starts once the one before it has finished. */
    public static void tick() {
        VoiceQueue.Entry next = QUEUE.peek();
        if (next == null) {
            return;
        }
        if (!voicesOn()) {
            QUEUE.clear();
            return;
        }
        // without cutting in, the core turns a line down while the player's last one still plays
        startingCue = next.cue();
        if (play(note(next.note()), QUEUE.cutsIn())) {
            QUEUE.started();
        }
        startingCue = false;
    }

    /** From the sound engine's play event: keeps the instance of a note, to show which one is playing. */
    public static void onSoundPlayed(SoundInstance sound) {
        if (sound == null) {
            return;
        }
        ResourceLocation location = sound.getLocation();
        if (location.getNamespace().equals(TheWorldOverHeavenAddon.MOD_ID) && location.getPath().startsWith(NOTE_PREFIX)) {
            try {
                PLAYING.put(Integer.parseInt(location.getPath().substring(NOTE_PREFIX.length())),
                        new Playing(sound, startingCue));
            }
            catch (NumberFormatException ignored) {
                // not one of the ten notes
            }
        }
    }

    public static void reset() {
        QUEUE.clear();
        PAGES_HEARD.clear();
        PLAYING.clear();
        introHeard = false;
        friendHeard = false;
        startingCue = false;
    }
}
