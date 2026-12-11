package rotp.addons.tusk.client;

import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.network.TuskExecutionVoicePayload;
import rotp.addons.tusk.network.TuskRecallVisualPayload;
import rotp.addons.tusk.network.TuskSelectActPayload;

public final class TuskClientHooks {
    public static Runnable openActScreen = TuskClientHooks::selectNextAct;
    public static int lastSummonedEntityId = -1;
    public static int lastSummonedAct = -1;
    public static Runnable onActSummoned = () -> {};
    public static TuskRecallVisualPayload lastRecallVisual;
    public static Consumer<TuskRecallVisualPayload> onRecallVisual = payload -> {};
    public static BiConsumer<UUID, Long> onSpinVisual = (victim, startedAt) -> {};

    public static Consumer<TuskExecutionVoicePayload> onExecutionVoice = payload -> {};
    public static Consumer<UUID> onStopExecutionVoice = playback -> {};

    private TuskClientHooks() {}

    public static void actSummoned(int entityId, int act) {
        lastSummonedEntityId = entityId;
        lastSummonedAct = act;
        onActSummoned.run();
    }

    public static void recallVisual(TuskRecallVisualPayload payload) {
        lastRecallVisual = payload;
        onRecallVisual.accept(payload);
    }

    public static void executionVoice(TuskExecutionVoicePayload payload) {
        onExecutionVoice.accept(payload);
    }

    public static void stopExecutionVoice(UUID playback) {
        onStopExecutionVoice.accept(playback);
    }

    /** The spin start store is InfiniteSpinVisuals' alone; this only hands the packet on. */
    public static void spinVisual(UUID victim, long startedAt) {
        onSpinVisual.accept(victim, startedAt);
    }

    private static void selectNextAct() {
        Player player = Minecraft.getInstance().player;
        if (player == null || !TuskAddon.isTuskUser(player)) {
            return;
        }
        var state = TuskAddon.state(player);
        int next = state.getAct();
        do {
            next = next == TuskAddon.ACT_4 ? TuskAddon.ACT_1 : next + 1;
        } while (next != state.getAct() && !state.evolution().canChooseAct(next));
        if (next != state.getAct()) {
            PacketDistributor.sendToServer(new TuskSelectActPayload(next));
        }
    }
}
