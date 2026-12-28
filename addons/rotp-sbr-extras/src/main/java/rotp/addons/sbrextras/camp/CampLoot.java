package rotp.addons.sbrextras.camp;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemConditionType;
import rotp.addons.sbrextras.ExtrasConfig.Chance;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.FeatureState;

/** Evaluated by the container's first roll, even if the start predates a settings change. */
enum CampLoot implements LootItemCondition {
    MAP("camp_map", Feature.CAMP),
    GUNS("camp_guns", Feature.GUNS),
    BEAR("camp_bear", Feature.TEDDY_BEAR);

    final String id;
    private final Feature feature;
    private final LootItemConditionType type = new LootItemConditionType(MapCodec.unit(this));

    CampLoot(String id, Feature feature) {
        this.id = id;
        this.feature = feature;
    }

    @Override
    public LootItemConditionType getType() {
        return type;
    }

    @Override
    public boolean test(LootContext context) {
        FeatureState state = FeatureState.get(context.getLevel());
        if (!state.allowsNew(feature)) {
            return false;
        }
        if (this != BEAR) {
            return true;
        }
        double chance = state.chance(Chance.CAMP_BEAR);
        // Preserve the original single weighted draw (19 empty, 1 bear) for seeded loot.
        return chance == Chance.CAMP_BEAR.defaultChance
                ? context.getRandom().nextInt(20) == 19
                : context.getRandom().nextDouble() < chance;
    }
}
