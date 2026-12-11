package rotp.addons.twoh.client.diary;

import rotp.addons.twoh.item.DioDiaryItem;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;

/**
 * Right-clicking the diary on this client. A reader of either path gets the book, showing his own path; anyone else
 * hears line 52 and reads the lock message on the action bar, and the book stays shut (VOICE-CONTRACT rows 40 and 48,
 * diary brief 2). The server may ask for the book too (ADDENDUM-56, {@link #openAsked}).
 */
public final class DiaryOpener {
    private static final int LOCKED_LINE_COOLDOWN = 200;
    private static long lockedLineTime = Long.MIN_VALUE;

    private DiaryOpener() {}

    public static void open(Player player, InteractionHand hand) {
        Minecraft minecraft = Minecraft.getInstance();
        if (player == null || player != minecraft.player || minecraft.level == null) {
            return;
        }
        DiaryPath path = DiaryBackend.path(player);
        if (!path.opens()) {
            player.displayClientMessage(Component.translatable("message.rotp_twoh.diary_locked"), true);
            long now = minecraft.level.getGameTime();
            if (lockedLineTime == Long.MIN_VALUE || now - lockedLineTime >= LOCKED_LINE_COOLDOWN
                    || now < lockedLineTime) {
                if (DiaryVoice.locked()) {
                    lockedLineTime = now;
                }
            }
            return;
        }
        if (minecraft.screen instanceof DiaryScreen open && open.hand() == hand) {
            return;
        }
        minecraft.setScreen(new DiaryScreen(hand, player.getItemInHand(hand).getItem(), path));
    }

    /**
     * The server asked for the book (it refused the rite for a reason the page shows): open it only while that hand
     * still holds the diary and no other screen is up (the backend's TWOH-A56 wiring; an open diary just reads the new
     * snapshot).
     */
    public static void openAsked(InteractionHand hand) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.screen != null && !(minecraft.screen instanceof DiaryScreen)) {
            return;
        }
        if (minecraft.player.getItemInHand(hand).getItem() instanceof DioDiaryItem) {
            open(minecraft.player, hand);
        }
    }

    /** Logging out: the lock line's timer and the server's diary snapshots go. */
    public static void reset() {
        lockedLineTime = Long.MIN_VALUE;
        DiaryState.reset();
    }
}
