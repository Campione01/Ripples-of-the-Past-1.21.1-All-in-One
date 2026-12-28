package rotp.addons.ger.client.evolution;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.core.api.RotpAddonApi;
import rotp.core.api.client.animation.AddonPlayerAnimations;
import rotp.core.api.client.animation.AddonStandAnimations;
import rotp.core.api.client.render.StandMaterialTintPolicies;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

/** The evolution's client hooks into the core (DESIGN-ger-evo.md 7.4, 8). */
public final class GerEvolutionClientSetup {
    private GerEvolutionClientSetup() {}

    public static void registerClientPolicies() {
        if (!RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_ADDON_STAND_ANIMATIONS_V1)) {
            throw new IllegalStateException(
                    "Gold Experience Requiem requires the core's add-on Stand animations (addon_stand_animations_v1).");
        }
        AddonStandAnimations.register(GoldExperienceRequiemAddon.id("evolution"), GerEvolutionClient::animation);
        // the shell has burst: Gold Experience is not drawn until the server takes it away
        StandMaterialTintPolicies.register(GoldExperienceRequiemAddon.id("evolution_shattered"),
                query -> GerEvolutionClient.hidden(query.stand()) ? argb -> argb & 0x00FFFFFF : null);
        AddonPlayerAnimations.register(GoldExperienceRequiemAddon.id("evolution"), GerEvolutionClient::userAnimation);
        EvolutionBody.register();
    }

    public static void registerShaders(RegisterShadersEvent event) {
        EvolutionLight.registerShader(event);
        EvolutionPicture.reload();
    }
}
