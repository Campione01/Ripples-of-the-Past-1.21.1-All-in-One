package rotp.addons.kingcrimson.client.epitaph;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.kingcrimson.epitaph.human.ForcedWalk;

/**
 * The full prediction's line on the action bar, once as the local player begins to be walked by his own prediction: his
 * keys do nothing then, and nothing else on the screen says why.
 */
@OnlyIn(Dist.CLIENT)
public final class EpitaphFixedFutureHint {
    private static boolean walked;

    private EpitaphFixedFutureHint() {}

    public static void tick() {
        boolean before = walked;
        walked = ForcedWalk.localPlayerWalked && EpitaphClientSession.isOwn();
        if (walked && !before) {
            Minecraft.getInstance().gui.setOverlayMessage(Component.translatable("rotp_kingcrimson.message.epitaph_fixed_future"), false);
        }
    }
}
