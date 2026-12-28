package rotp.addons.spin.cholla;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.config.ChollaConfig;
import rotp.core.api.hamon.HamonBlockContactEvent;

public final class ChollaContent {
    private static final String NAME = "cholla_cactus";
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(SpinAddon.MOD_ID);
    private static final DeferredRegister<RecipeSerializer<?>> RECIPES =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, SpinAddon.MOD_ID);
    public static final DeferredHolder<RecipeSerializer<?>, ChollaBreakdownRecipe.Serializer> BREAKDOWN =
            RECIPES.register("cholla_breakdown", ChollaBreakdownRecipe.Serializer::new);
    public static final DeferredHolder<Item, ChollaNeedleItem> NEEDLE_ITEM =
            SpinAddon.ITEMS.register("cholla_needle", () -> new ChollaNeedleItem(new Item.Properties()));
    private static final DeferredRegister<BlockEntityType<?>> PLANTS =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, SpinAddon.MOD_ID);
    public static final DeferredBlock<ChollaBlock> CACTUS = BLOCKS.registerBlock(NAME, ChollaBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.PLANT).noOcclusion().strength(0.4F)
                    .sound(SoundType.GRASS).pushReaction(PushReaction.DESTROY));
    public static final DeferredBlock<FlowerPotBlock> POTTED = BLOCKS.register("potted_cholla_cactus",
            () -> new FlowerPotBlock(() -> (FlowerPotBlock) Blocks.FLOWER_POT, CACTUS,
                    BlockBehaviour.Properties.ofFullCopy(Blocks.FLOWER_POT)));
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ChollaBlockEntity>> PLANT =
            PLANTS.register(NAME, () -> BlockEntityType.Builder.of(ChollaBlockEntity::new, CACTUS.get()).build(null));
    public static final DeferredHolder<EntityType<?>, EntityType<ChollaNeedleEntity>> NEEDLE =
            SpinAddon.ENTITIES.register("cholla_needle", key -> EntityType.Builder
                    .<ChollaNeedleEntity>of(ChollaNeedleEntity::new, MobCategory.MISC)
                    .sized(0.15F, 0.15F).clientTrackingRange(8).updateInterval(1).build(key.toString()));
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<ChollaField>> FIELD =
            SpinAddon.ATTACHMENTS.register("cholla_field", () -> AttachmentType.builder(ChollaField::new).build());

    private ChollaContent() {}

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        PLANTS.register(bus);
        RECIPES.register(bus);
        SpinAddon.ITEMS.register(NAME, () -> new BlockItem(CACTUS.get(), new Item.Properties()));
        ChollaPatchFeature.register(bus);
        bus.addListener(ChollaContent::pots);
    }

    private static void pots(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            ((FlowerPotBlock) Blocks.FLOWER_POT).addPlant(SpinAddon.id(NAME), POTTED);
            HamonBlockContactEvent.registerLivingPlant(CACTUS.get(), () -> ChollaConfig.HAMON.get());
        });
    }
}
