package rotp.addons.kingcrimson.client.epitaph;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipView;
import rotp.addons.kingcrimson.epitaph.human.ForcedWalk;

/**
 * The full prediction's hint on the action bar, while the local player is walked by his own prediction: the vanilla
 * overlay lasts 60 ticks, so it is said again every 40, and fades on its own after the walk ends.
 */
@OnlyIn(Dist.CLIENT)
public final class EpitaphFixedFutureHint {
    private static int walkedTicks;

    private EpitaphFixedFutureHint() {}

    public static void tick() {
        if (!ForcedWalk.localPlayerWalked || !EpitaphClientSession.isOwn()) {
            walkedTicks = 0;
            return;
        }
        if (walkedTicks++ % EpitaphClipView.HINT_PERIOD_TICKS == 0) {
            Minecraft.getInstance().gui.setOverlayMessage(Component.translatable("rotp_kingcrimson.message.epitaph_fixed_future"), false);
        }
    }
}
