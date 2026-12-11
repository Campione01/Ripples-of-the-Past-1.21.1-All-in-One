package rotp.addons.madeinheaven.client;

import javax.annotation.Nullable;

import rotp.core.api.client.render.LivingEntityMaterialTint;
import rotp.core.api.client.render.LivingEntityMaterialTintPolicies;
import rotp.core.api.client.render.LivingEntityMaterialTintQuery;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.state.UniversePlayerData;
import net.minecraft.world.entity.player.Player;

/**
 * The dopamine tint (DESIGN E.1): a player who died during the acceleration and was reborn in the new universe is
 * drawn warm, by the core's living-tint path, on every client that sees him (the UNIVERSE_PLAYER attachment's synced
 * reborn mark), for the rest of that universe; the next cut clears the mark. The tint covers the model, his armour
 * and layers; first-person hands are drawn outside that call.
 */
public final class DopamineTint {
    private DopamineTint() {}

    static void register() {
        LivingEntityMaterialTintPolicies.register(MadeInHeavenAddon.id("dopamine_tint"), DopamineTint::tint);
    }

    @Nullable
    static LivingEntityMaterialTint tint(LivingEntityMaterialTintQuery query) {
        if (!(query.entity() instanceof Player player)) {
            return null;
        }
        UniversePlayerData universe = player.getExistingDataOrNull(MadeInHeavenAddon.UNIVERSE_PLAYER);
        if (universe == null || !universe.reborn()) {
            return null;
        }
        float age = player.tickCount + query.partialTick();
        return argb -> DopamineTintRules.transform(argb, age);
    }
}
