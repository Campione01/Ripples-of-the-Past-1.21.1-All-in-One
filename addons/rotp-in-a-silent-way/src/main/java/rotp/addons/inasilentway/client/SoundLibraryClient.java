package rotp.addons.inasilentway.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.inasilentway.InASilentWayAddon;
import rotp.addons.inasilentway.SoundBank;
import rotp.addons.inasilentway.SoundKind;
import rotp.core.event.RipplesAbilityKeyPressEvent;

/** Slot 1's press opens the Sound Library; the choice made there reaches the server by SoundBank.Select. */
@EventBusSubscriber(modid = InASilentWayAddon.MOD_ID, value = Dist.CLIENT)
public final class SoundLibraryClient {
    static final String ABILITY = "wae_screen";

    private SoundLibraryClient() {}

    @SubscribeEvent
    public static void press(RipplesAbilityKeyPressEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (event.isBufferedReplay() || event.getEntity() != minecraft.player || !event.getEntity().level().isClientSide()
                || event.getAbility() == null || !ABILITY.equals(event.getAbility().name())
                || !InASilentWayAddon.isUser(minecraft.player) || minecraft.screen != null) {
            return;
        }
        minecraft.setScreen(new SoundLibraryScreen(SoundBank.get(minecraft.player).selected()));
    }

    /** The panel closed on {@code chosen}, or on a cancel (null). */
    static void close(SoundKind chosen) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        int ask = SoundLibraryPick.ask(chosen != null ? chosen.ordinal() : SoundLibraryPick.NOTHING,
                SoundBank.get(player).selected().ordinal());
        if (ask != SoundLibraryPick.NOTHING) {
            PacketDistributor.sendToServer(new SoundBank.Select(SoundKind.values()[ask]));
        }
    }
}
