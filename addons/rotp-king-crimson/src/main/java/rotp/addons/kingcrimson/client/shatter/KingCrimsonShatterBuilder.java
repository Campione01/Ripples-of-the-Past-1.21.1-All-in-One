package rotp.addons.kingcrimson.client.shatter;

import java.util.function.BooleanSupplier;

import rotp.addons.kingcrimson.shatter.KingCrimsonShatterPlan;
import rotp.addons.kingcrimson.shatter.KingCrimsonShatterPlateLight;
import rotp.core.client.cosmos.CosmosPlateBuilder;
import rotp.core.client.cosmos.CosmosPlateLevels;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * King Crimson's way of turning the real terrain around the user into the plates of its plan: the core's plate builder, with the
 * emissive levels of a pack that declares the void, the wind of crests, and the loose blocks unless a diagnostic run turns them off.
 */
@OnlyIn(Dist.CLIENT)
final class KingCrimsonShatterBuilder {
    /** The pack's emissive law, as King Crimson's pack hook reads its plate levels (10001 to 10096, and 10200 on). */
    static final CosmosPlateLevels LEVELS = new CosmosPlateLevels() {
        @Override
        public float radiance(int argb) {
            return KingCrimsonShatterPlateLight.radiance(argb);
        }

        @Override
        public int code(float radiance, int lightEmission) {
            return KingCrimsonShatterPlateLight.code(radiance, lightEmission);
        }
    };

    private KingCrimsonShatterBuilder() {}

    static CosmosPlateBuilder create(
            ClientLevel level,
            KingCrimsonShatterPlan plan,
            int originY,
            int range,
            long seed,
            BooleanSupplier cancelled) {
        return new CosmosPlateBuilder(level, plan, originY, range, seed, cancelled, LEVELS,
                (built, ground, extrasSeed) -> KingCrimsonShatterWind.build(plan, ground::groundAt, extrasSeed),
                KingCrimsonShatterDiagnostics.looseBlocksOn());
    }
}
