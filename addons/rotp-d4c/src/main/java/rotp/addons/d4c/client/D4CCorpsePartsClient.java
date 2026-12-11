package rotp.addons.d4c.client;

import java.lang.ref.WeakReference;

import net.minecraft.world.entity.player.Player;

public final class D4CCorpsePartsClient {
    private static WeakReference<Player> holder = new WeakReference<>(null);
    private static int mask;

    private D4CCorpsePartsClient() {}

    public static void apply(Player player, int absorbedMask) {
        holder = new WeakReference<>(player);
        mask = absorbedMask;
    }

    /** Bits use the order of D4CSaintCorpse.parts(). */
    public static int absorbedMask(Player player) {
        return player != null && holder.get() == player ? mask : 0;
    }
}
