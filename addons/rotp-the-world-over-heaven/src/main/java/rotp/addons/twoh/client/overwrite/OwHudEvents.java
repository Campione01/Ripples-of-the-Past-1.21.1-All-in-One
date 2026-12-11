package rotp.addons.twoh.client.overwrite;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.hud.Armament;
import rotp.addons.twoh.client.hud.CorpseLines;
import rotp.addons.twoh.client.hud.CorpsePower;
import rotp.addons.twoh.client.overwrite.race.RaceStore;

import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/**
 * The vanilla-way HUD's hooks: where vanilla's boss bars end this frame (ours go under them), the action-bar lines each
 * tick, and the reset on logout. The layer itself is registered with the rest of ours ({@code TwohClient}).
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class OwHudEvents {
    private OwHudEvents() {}

    @SubscribeEvent
    public static void onRenderGuiPre(RenderGuiEvent.Pre event) {
        OwBossBars.frameStarted();
    }

    /** Vanilla moves on by the increment whether or not a mod cancelled the bar, so a cancelled one counts too. */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onBossBar(CustomizeGuiOverlayEvent.BossEventProgress event) {
        OwBossBars.vanillaBar(event.getY(), event.getIncrement());
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        OwHud.tick();
        RealmSize.tick(System.currentTimeMillis());
        Component pull = CorpseLines.due(Util.getMillis());
        if (pull != null) {
            OwHud.say(pull, false);
        }
    }

    /** The corpse's pull (rotp-d4c's action-bar line) waits while a line about the parts held is on (pass H1-D11). */
    @SubscribeEvent
    public static void onSystemChat(ClientChatReceivedEvent.System event) {
        if (event.isOverlay() && CorpseLines.holdBack(event.getMessage(), Util.getMillis())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        OwHudState.reset();
        CorpsePower.reset();
        CorpseLines.reset();
        Armament.reset();
        CorpseLimitText.reset();
        WorldModel.reset();
        RealmSize.reset();
        RaceStore.reset();
        OwItems.reset();
        MarkToggle.reset();
    }
}
