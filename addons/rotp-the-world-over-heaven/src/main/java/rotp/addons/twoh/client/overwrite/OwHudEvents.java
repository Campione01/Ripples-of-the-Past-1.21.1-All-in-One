package rotp.addons.twoh.client.overwrite;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.hud.Armament;
import rotp.addons.twoh.client.hud.CorpsePower;
import rotp.addons.twoh.client.overwrite.past.KnownPast;
import rotp.addons.twoh.client.overwrite.race.RaceStore;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * The vanilla-way HUD's hooks: the action-bar lines each tick, and the reset on logout. The layer itself is registered
 * with the rest of ours ({@code TwohClient}).
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class OwHudEvents {
    private OwHudEvents() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        OwHud.tick();
        RealmSize.tick(System.currentTimeMillis());
    }

    /** A Restore's answer reaches My Overwrites too: the open page covers the action bar and the chat. */
    @SubscribeEvent
    public static void onSystemChat(ClientChatReceivedEvent.System event) {
        RestoreOutcomes.heard(event.getMessage(), gameTime());
    }

    private static long gameTime() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null ? minecraft.level.getGameTime() : 0;
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        OwHudState.reset();
        CorpsePower.reset();
        Armament.reset();
        CorpseLimitText.reset();
        WorldModel.reset();
        RealmSize.reset();
        RaceStore.reset();
        OwItems.reset();
        KnownPast.reset();
        MarkToggle.reset();
        RestoreOutcomes.reset();
    }
}
