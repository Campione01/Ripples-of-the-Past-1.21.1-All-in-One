package rotp.addons.anubis.client.fx;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.AnubisVoice;
import rotp.addons.anubis.sound.AnubisSounds;
import rotp.addons.anubis.taming.TamingVoice;

/** With each of the few lines the sword says to this player goes a voice in their head: that somebody speaks, not what. */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID, value = Dist.CLIENT)
final class Whisper {
    private static final Set<String> ITS_LINES = Stream.concat(Arrays.stream(AnubisVoice.values()).map(AnubisVoice::key),
            Arrays.stream(TamingVoice.values()).map(TamingVoice::key)).collect(Collectors.toUnmodifiableSet());

    @Nullable
    private static SoundInstance last;

    private Whisper() {}

    /** After everybody who may want to keep the line from the screen. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onLine(ClientChatReceivedEvent.System event) {
        if (!event.isOverlay() || !(event.getMessage().getContents() instanceof TranslatableContents line) || !ITS_LINES.contains(line.getKey())) {
            return;
        }
        SoundManager sounds = Minecraft.getInstance().getSoundManager();
        if (last != null) {
            // It has one voice.
            sounds.stop(last);
        }
        RandomSource random = SoundInstance.createUnseededRandom();
        last = new SimpleSoundInstance(AnubisSounds.WHISPER.getId(), SoundSource.VOICE, 1, Mth.randomBetween(random, 0.95F, 1.01F), random, false, 0,
                SoundInstance.Attenuation.NONE, 0, 0, 0, true);
        sounds.play(last);
    }
}
