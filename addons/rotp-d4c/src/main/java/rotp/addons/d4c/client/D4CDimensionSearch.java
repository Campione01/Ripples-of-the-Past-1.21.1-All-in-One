package rotp.addons.d4c.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import rotp.addons.d4c.travel.D4CDimensionRules;
import rotp.core.client.ui.utils.SearchQuery;
import net.minecraft.resources.ResourceLocation;

/**
 * The dimension list's search, kept free of client classes so the module's tests can check it: by the rule of the Gold
 * Experience window's search, a dimension is found by the name its row shows and by its id, and with {@code mod:} by
 * its id's namespace and by the name of the mod it comes from (a parallel world's: its source dimension's mod).
 */
public final class D4CDimensionSearch {
    private D4CDimensionSearch() {}

    /** The targets the search keeps, in the order the server sent them. */
    public static List<ResourceLocation> kept(List<ResourceLocation> targets, SearchQuery query,
            Function<ResourceLocation, String> shownName, Function<String, String> modName) {
        if (query.isEmpty()) {
            return targets;
        }
        List<ResourceLocation> kept = new ArrayList<>();
        for (ResourceLocation target : targets) {
            String id = target.toString();
            if (query.matchesId(shownName.apply(target), id, modName.apply(D4CDimensionRules.sourceNamespace(id)))) {
                kept.add(target);
            }
        }
        return List.copyOf(kept);
    }
}
