package rotp.addons.sbrextras.bear;

import java.util.function.Supplier;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemConditionType;
import net.neoforged.neoforge.event.LootTableLoadEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.ExtrasConfig.Chance;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.FeatureState;

enum BearLoot implements LootItemCondition {
    INSTANCE;

    static final DeferredRegister<LootItemConditionType> CONDITIONS =
            DeferredRegister.create(Registries.LOOT_CONDITION_TYPE, ExtrasAddon.MOD_ID);
    private static final Supplier<LootItemConditionType> TYPE = CONDITIONS.register("plains_bear",
            () -> new LootItemConditionType(MapCodec.unit(INSTANCE)));

    static void onLootTableLoad(LootTableLoadEvent event) {
        if (event.getKey().equals(BuiltInLootTables.VILLAGE_PLAINS_HOUSE)) {
            event.getTable().addPool(LootPool.lootPool()
                    .name(ExtrasAddon.id("plains_bear").toString())
                    .when(() -> INSTANCE)
                    .add(LootItem.lootTableItem(BearFeature.KUMA_CHAN.get()))
                    .build());
        }
    }

    @Override
    public LootItemConditionType getType() {
        return TYPE.get();
    }

    @Override
    public boolean test(LootContext context) {
        FeatureState state = FeatureState.get(context.getLevel());
        return !state.allowsNew(Feature.CAMP) && state.allowsNew(Feature.TEDDY_BEAR)
                && context.getRandom().nextDouble() < state.chance(Chance.PLAINS_BEAR);
    }
}
