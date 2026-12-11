package rotp.addons.madeinheaven.client.sky;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import rotp.core.api.client.render.ClientStarField;
import rotp.core.api.client.render.ClientStarFieldQuery;
import rotp.core.api.client.render.ClientStarFields;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.state.UniverseClientState;
import rotp.addons.madeinheaven.state.UniverseView;

/**
 * The new universe's sky (DESIGN E.2, DECISIONS rounds 3 and 4): from the first cut on, the core's star mesh is the
 * universe's own catalogue, built by StarCatalogGenerator from the sky seed every client got in UniverseStatePayload;
 * the first universe keeps vanilla's stars. The catalogue is made once per seed, and the core rebuilds its mesh only
 * when the key, that seed, changes. It shows without shaders; a shader pack with its own stars keeps them.
 */
public final class NewUniverseStarField implements ClientStarField {
    @Nullable private static volatile NewUniverseStarField current;

    private final long seed;
    private final List<Star> stars;

    private NewUniverseStarField(long seed) {
        this.seed = seed;
        List<Star> drawn = new ArrayList<>();
        for (StarCatalogGenerator.Star star : StarCatalogGenerator.generate(seed).stars()) {
            drawn.add(new Star(star.x(), star.y(), star.z(), star.size(), star.roll(), star.argb()));
        }
        stars = List.copyOf(drawn);
    }

    /** Only on a core with the star-field hook; the caller checks RotpAddonApi's feature first. */
    public static void register() {
        ClientStarFields.register(MadeInHeavenAddon.id("new_universe_sky"), NewUniverseStarField::field);
    }

    @Nullable
    static ClientStarField field(ClientStarFieldQuery query) {
        UniverseView universe = UniverseClientState.get();
        if (universe.epoch() <= 0 || universe.skySeed() == 0L) {
            return null;
        }
        NewUniverseStarField field = current;
        if (field == null || field.seed != universe.skySeed()) {
            field = new NewUniverseStarField(universe.skySeed());
            current = field;
        }
        return field;
    }

    @Override
    public long key() {
        return seed;
    }

    @Override
    public List<Star> stars() {
        return stars;
    }
}
