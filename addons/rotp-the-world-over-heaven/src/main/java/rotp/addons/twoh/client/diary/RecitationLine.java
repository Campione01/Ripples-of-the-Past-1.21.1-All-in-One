package rotp.addons.twoh.client.diary;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwHud;
import rotp.addons.twoh.item.DioDiaryItem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * The action bar while DIO reads the fourteen phrases (final acceptance G6-D5): the seconds the hold still needs and
 * that letting go cancels; when he lets go, that the rite is off, The World is back and nothing was spent. Read from
 * the diary's use as the server admitted it (ADDENDUM-56: the client starts no hold of its own, the synced use flag
 * does), so a refused rite shows nothing. The count is written once a second, so a line of the server's (The World
 * surrendered) still shows until the next second; the ascension's own line comes after the hold.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class RecitationLine {
    static final String READING = "message.rotp_twoh.ascension.reading";
    static final String LET_GO = "message.rotp_twoh.ascension.let_go";
    /** A use shorter than this is a tap that opens the book ({@code DioDiaryItem.releaseUsing}), not a rite let go. */
    static final int TAP = 10;

    private static int held = -1;
    private static int left;
    private static int shown = -1;

    private RecitationLine() {}

    /** The whole seconds the hold still needs, counted up: 396 ticks read 20, the last tick reads 1. */
    static int secondsLeft(int remainingTicks) {
        return remainingTicks <= 0 ? 0 : (remainingTicks + 19) / 20;
    }

    /** A hold that ended with ticks still to go while the use key is up: he let go (not a tap, not the server). */
    static boolean letGo(int heldTicks, int remainingTicks, boolean useKeyDown) {
        return heldTicks >= TAP && remainingTicks > 0 && !useKeyDown;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player != null && player.isUsingItem() && player.getUseItem().getItem() instanceof DioDiaryItem) {
            held = player.getTicksUsingItem();
            left = player.getUseItemRemainingTicks();
            int seconds = secondsLeft(left);
            if (seconds > 0 && seconds != shown) {
                shown = seconds;
                OwHud.say(Component.translatable(READING, seconds), false);
            }
            return;
        }
        if (held >= 0 && letGo(held, left, minecraft.options.keyUse.isDown())) {
            OwHud.say(Component.translatable(LET_GO), false);
        }
        held = -1;
        shown = -1;
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        held = -1;
        shown = -1;
    }
}
