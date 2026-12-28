package rotp.addons.sbrextras.camp;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.core.Holder;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.FeatureState;

public final class CampPlacement {
    private CampPlacement() {}

    /** Use a dimension-local set for both chunk generation and explorer map lookups. */
    public static List<Holder<StructureSet>> apply(List<Holder<StructureSet>> sets) {
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return sets;
        }
        for (int i = 0; i < sets.size(); i++) {
            var holder = sets.get(i);
            if (holder.is(ExtrasAddon.id("camps"))) {
                var result = new ArrayList<>(sets);
                result.set(i, Holder.direct(configure(holder.value(), FeatureState.get(server))));
                return List.copyOf(result);
            }
        }
        return sets;
    }

    public static StructureSet configure(StructureSet source, FeatureState state) {
        var camps = state.camps();
        var weights = Map.of(
                ExtrasAddon.id("villager_camp"), camps.villager(),
                ExtrasAddon.id("bandit_camp"), camps.bandit(),
                ExtrasAddon.id("abandoned_villager_camp"), camps.abandonedVillager(),
                ExtrasAddon.id("abandoned_bandit_camp"), camps.abandonedBandit());
        var entries = source.structures().stream().map(entry -> {
            var id = entry.structure().unwrapKey().orElseThrow().location();
            return StructureSet.entry(entry.structure(), weights.getOrDefault(id, entry.weight()));
        }).toList();
        return new StructureSet(entries, new RandomSpreadStructurePlacement(
                camps.spacing(), camps.separation(), RandomSpreadType.LINEAR, 1587342091));
    }
}
