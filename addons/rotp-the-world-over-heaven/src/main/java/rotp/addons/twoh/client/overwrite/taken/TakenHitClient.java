package rotp.addons.twoh.client.overwrite.taken;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.TwohClientState;
import rotp.addons.twoh.client.TwohStands;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.overwrite.taken.TakenHitPayload;
import rotp.addons.twoh.overwrite.taken.TakenHitPressPayload;

/** What this client knows of its player's last blow. */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class TakenHitClient {
    private TakenHitClient() {}

    /** For one view, or for those of the same row; also while no blow waits, for one can come. */
    public static TakenHitEntry entry() {
        return new TakenHitEntry(TakenHitClient::offer, id -> PacketDistributor.sendToServer(new TakenHitPressPayload(id)));
    }

    @Nullable
    private static TakenHitEntry.Offer offer() {
        var shown = TakenHitPayload.shown();
        var minecraft = Minecraft.getInstance();
        if (shown == null || minecraft.level == null || OwState.twohDisabled() || !TwohStands.isTwoh(minecraft.player)) return null;
        int ticksLeft = shown.ticksLeft(minecraft.level.getGameTime());
        if (ticksLeft <= 0) return null;
        return new TakenHitEntry.Offer(shown.hit(), ticksLeft, TwohClientState.souls(),
                OwState.charge() == null && !shown.hit().paused());
    }

    /** A server tells only holders of the Stand about their blows, so what the last one said ends with it. */
    @SubscribeEvent
    static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
        TakenHitPayload.forget();
    }
}
