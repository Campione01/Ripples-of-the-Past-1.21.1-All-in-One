package rotp.addons.rokakaka;

import java.util.function.Supplier;

import net.minecraft.core.registries.Registries;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemConditionType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.LootTableLoadEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Guaranteed supplies use ordinary loot pools. Each optional item has a single independent draw. */
enum SiteLoot implements LootItemCondition, StringRepresentable {
    PIT("shipwreckPitChance", 0.01),
    SHED("shedThirdTapeChance", 0.5),
    CRATE("crateSecondTapeChance", 0.5),
    CABINET("labSecondVialChance", 0.5),
    GROVE_PIT("grovePitChance", 1.0),
    LAB_THIRD_VIAL("labThirdVialChance", 0.5);

    private static final DeferredRegister<LootItemConditionType> CONDITIONS =
            DeferredRegister.create(Registries.LOOT_CONDITION_TYPE, RokakakaAddon.MOD_ID);
    private static final Supplier<LootItemConditionType> TYPE = CONDITIONS.register("site_loot",
            () -> new LootItemConditionType(StringRepresentable.fromEnum(SiteLoot::values).fieldOf("roll")));

    static ModConfigSpec.BooleanValue shipwreckEnabled;
    static ModConfigSpec.DoubleValue extraFruitChance;
    private final String name;
    private final double initialChance;
    ModConfigSpec.DoubleValue chance;

    SiteLoot(String name, double initialChance) {
        this.name = name;
        this.initialChance = initialChance;
    }

    static void configure(ModConfigSpec.Builder builder) {
        builder.push("supplies");
        shipwreckEnabled = builder.comment("Allow a pit in a shipwreck supply chest.")
                .define("shipwreckPitEnabled", true);
        for (SiteLoot roll : values()) {
            roll.chance = builder.defineInRange(roll.name, roll.initialChance, 0.0, 1.0);
        }
        extraFruitChance = builder.comment("Chance that a mature tree in a new grove starts with two fruits.")
                .worldRestart().defineInRange("groveSecondFruitChance", 0.5, 0.0, 1.0);
        builder.pop();
    }

    static void register(IEventBus bus) {
        CONDITIONS.register(bus);
        NeoForge.EVENT_BUS.addListener(SiteLoot::shipwreck);
    }

    private static void shipwreck(LootTableLoadEvent event) {
        if (BuiltInLootTables.SHIPWRECK_SUPPLY.equals(event.getKey())) {
            event.getTable().addPool(LootPool.lootPool().name(RokakakaAddon.id("shipwreck_pit").toString())
                    .when(() -> PIT).add(LootItem.lootTableItem(Content.item("rokakaka_pit"))).build());
        }
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    @Override
    public LootItemConditionType getType() {
        return TYPE.get();
    }

    @Override
    public boolean test(LootContext context) {
        return (this != PIT || shipwreckEnabled.get()) && context.getRandom().nextDouble() < chance.get();
    }
}
