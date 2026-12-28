package rotp.addons.rokakaka;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

final class Content {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, RokakakaAddon.MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, RokakakaAddon.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, RokakakaAddon.MOD_ID);
    private static final Map<String, Supplier<Block>> blocks = new LinkedHashMap<>();
    private static final Map<String, Supplier<Item>> items = new LinkedHashMap<>();
    static final Supplier<BlockEntityType<PlantEntity>> PLANT_ENTITY = BLOCK_ENTITIES.register("plant",
            () -> BlockEntityType.Builder.of(PlantEntity::new, block("rokakaka_sapling"), block("rokakaka_tree_lower"),
                    block("potted_rokakaka"), block("grafted_orchard_branch"), block("wall_eyes_burial_soil")).build(null));

    static void register(IEventBus bus) {
        for (String path : List.of("rokakaka_sapling", "rokakaka_tree_lower", "rokakaka_tree_upper",
                "grafted_orchard_branch", "potted_rokakaka", "cultivation_pot", "wall_eyes_ridge",
                "wall_eyes_soil", "wall_eyes_burial_soil", "higashikata_shrine_stone")) {
            blocks.put(path, BLOCKS.register(path, () -> PlantBlock.create(path, properties(path))));
        }
        for (String path : List.of("rokakaka_fruit", "new_rokakaka_fruit", "mutated_rokakaka_branch", "rokakaka_6251_vial")) {
            items.put(path, ITEMS.register(path, () -> new ExchangeItem(path, new Item.Properties().rarity(Rarity.EPIC))));
        }
        add("rokakaka_pit", () -> new net.minecraft.world.item.ItemNameBlockItem(block("rokakaka_sapling"), new Item.Properties().rarity(Rarity.EPIC)));
        add("potted_rokakaka", () -> new BlockItem(block("potted_rokakaka"), new Item.Properties().rarity(Rarity.EPIC)));
        add("cultivation_pot", () -> new BlockItem(block("cultivation_pot"), new Item.Properties()));
        add("rokakaka_branch", () -> new Item(new Item.Properties().rarity(Rarity.EPIC)));
        add("grafting_tape", () -> new Item(new Item.Properties()));
        add("appraiser_loupe", () -> new Item(new Item.Properties().stacksTo(1)));
        add("fused_citrus", () -> new Item(new Item.Properties()));
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        bus.addListener(Content::creative);
    }

    private static BlockBehaviour.Properties properties(String path) {
        var p = BlockBehaviour.Properties.of();
        return switch (path) {
            case "wall_eyes_soil", "wall_eyes_burial_soil" -> p.strength(0.6F).sound(SoundType.GRAVEL);
            case "wall_eyes_ridge" -> p.strength(2F, 6F).sound(SoundType.PACKED_MUD);
            case "higashikata_shrine_stone" -> p.strength(2F, 6F).sound(SoundType.STONE);
            case "potted_rokakaka", "cultivation_pot" -> p.strength(0.5F).sound(SoundType.DECORATED_POT);
            default -> p.strength(0.3F).sound(SoundType.CHERRY_WOOD);
        };
    }

    private static void add(String name, Supplier<Item> factory) {
        items.put(name, ITEMS.register(name, factory));
    }

    static Item item(String path) { return items.get(path).get(); }
    static Block block(String path) { return blocks.get(path).get(); }

    private static void creative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) {
            items.values().forEach(item -> event.accept(item.get()));
        }
    }
}
