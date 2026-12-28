package rotp.addons.sugarmountain.client;

import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import rotp.addons.sugarmountain.SpringPackets;
import rotp.addons.sugarmountain.SugarMountainAddon;

/**
 * Receives the spring's snapshots and opens its prompt for a question or an offer, when no other screen is open. One the
 * player closed stays closed until the server asks again; one another screen took the place of comes back after it.
 */
@EventBusSubscriber(modid = SugarMountainAddon.MOD_ID, value = Dist.CLIENT)
public final class SpringClient {
    @Nullable private static SpringView latest;
    @Nullable private static String closedTrial;
    @Nullable private static String closedPact;

    private SpringClient() {}

    /** The last snapshot meant for this player, for the sunset HUD. */
    @Nullable
    static SpringView latest() {
        return latest;
    }

    @EventBusSubscriber(modid = SugarMountainAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        private Registration() {}

        @SubscribeEvent
        public static void setup(FMLClientSetupEvent event) {
            SpringPackets.installClientHandler(SpringClient::receive);
        }
    }

    static void receive(SpringPackets.Snapshot snapshot) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null) {
            return;
        }
        SpringView view = SpringView.read(snapshot.view(), minecraft.level.registryAccess(), minecraft.level.getGameTime());
        if (view == null || !view.owner().equals(player.getUUID())
                || !view.dimension().equals(minecraft.level.dimension().location().toString())) {
            return;
        }
        latest = view;
        if (!view.trial() || snapshot.view().getBoolean(SpringPackets.ASK)) {
            closedTrial = null;
        }
        if (view.pact() == null) {
            closedPact = null;
        }
        if (minecraft.screen instanceof SpringScreen screen) {
            screen.update(view);
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (latest == null || minecraft.player == null || minecraft.screen != null) {
            return;
        }
        String next = toOpen(latest, closedTrial, closedPact);
        if (next != null) {
            minecraft.setScreen(new SpringScreen(latest, !next.equals(latest.trialSignature())));
        }
    }

    /** The prompt was answered, put off, or is no longer the server's: it does not open again by itself. */
    static void closed(SpringView view, boolean trade) {
        if (trade) {
            closedPact = view.pact().signature();
        }
        else {
            closedTrial = view.trialSignature();
        }
    }

    /** The signature of the prompt to open now: the trial before a trade, neither when the player closed it. */
    @Nullable
    static String toOpen(SpringView view, @Nullable String closedTrial, @Nullable String closedPact) {
        if (view.trial() && !Objects.equals(view.trialSignature(), closedTrial)) {
            return view.trialSignature();
        }
        if (view.pact() != null && !Objects.equals(view.pact().signature(), closedPact)) {
            return view.pact().signature();
        }
        return null;
    }

    @SubscribeEvent
    public static void leave(ClientPlayerNetworkEvent.LoggingOut event) {
        latest = null;
        closedTrial = null;
        closedPact = null;
    }
}
