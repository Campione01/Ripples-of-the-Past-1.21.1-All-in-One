package rotp.addons.twoh.client.canonfx.overwrite.lasting;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.overwrite.real.AuraFlames;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxItem;

/**
 * The realistic picture of something of the overwriting that lasts. While {@link #ready} is false today's picture is
 * shown. What lets the Stand's aura stand on a body says so in {@link #stands} and calls {@link AuraFlames#stand} for it in
 * the same frame's {@link #collect}; the aura itself is then left to that one flame.
 */
@OnlyIn(Dist.CLIENT)
public abstract class LastingItem implements RealFxItem {
    private final RealFx.Item item;

    LastingItem(RealFx.Item item) {
        this.item = item;
    }

    @Override
    public final RealFx.Item item() {
        return item;
    }

    @Override
    public boolean ready() {
        return false;
    }

    @Override
    public boolean active() {
        return false;
    }

    /** Whether it lets the flame stand on this body in this frame; false for one that never does. */
    public boolean stands(int entityId, float partial) {
        return false;
    }

    static float smooth(float x) {
        float k = Math.clamp(x, 0.0F, 1.0F);
        return k * k * (3.0F - 2.0F * k);
    }
}
