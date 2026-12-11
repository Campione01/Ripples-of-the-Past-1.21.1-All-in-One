package rotp.addons.twoh.client.canonfx.fog.screen;

import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.extensions.common.IClientMobEffectExtensions;

/**
 * The client side of the dark fog's marker effect ({@code rotp_twoh:dark_fog}, ADDENDUM-54 section 3): it is only the
 * screen fog's cue, renewed every tick the fog touches the player, so it shows nowhere. The server hides its HUD icon;
 * the inventory's effect list asks NeoForge, whose default lists every effect, icon or not (and the marker has none).
 */
@OnlyIn(Dist.CLIENT)
public final class HiddenMarker implements IClientMobEffectExtensions {
    public static final HiddenMarker INSTANCE = new HiddenMarker();

    private HiddenMarker() {}

    @Override
    public boolean isVisibleInInventory(MobEffectInstance instance) {
        return false;
    }

    @Override
    public boolean isVisibleInGui(MobEffectInstance instance) {
        return false;
    }
}
