package rotp.addons.scarymonsters.object;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.PoiTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Saddleable;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.ObserverBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import rotp.addons.scarymonsters.kind.SourceClass;

/**
 * The source classes of a conversion's source (owner 2026-11-25, design 0.6.1): data first - the tags
 * {@code scary_monsters:source_class/<class>} on blocks, items and entity types, which datapacks extend for other mods'
 * furniture - then the rules below for what no tag names. A source may have several classes. Asked once per
 * conversion, never per tick.
 */
public final class SourceClasses {
    /** The words in an id that make a block or an entity a seat (other mods' chairs, stools, sofas). */
    private static final List<String> SEAT_WORDS = List.of("seat", "chair", "stool", "sofa", "bench", "cushion", "couch");
    private static final Map<SourceClass, TagKey<Block>> BLOCKS = new EnumMap<>(SourceClass.class);
    private static final TagKey<Block> LIGHT_SOURCES =
            TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("scary_monsters", "light_sources"));
    private static final List<String> LIGHT_WORDS = List.of("lamp", "lantern", "light");
    private static final int MODDED_LIGHT = 10;
    private static final Map<SourceClass, TagKey<Item>> ITEMS = new EnumMap<>(SourceClass.class);
    private static final Map<SourceClass, TagKey<EntityType<?>>> ENTITIES = new EnumMap<>(SourceClass.class);

    static {
        for (SourceClass sourceClass : SourceClass.values()) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("scary_monsters", "source_class/" + sourceClass.id());
            BLOCKS.put(sourceClass, TagKey.create(Registries.BLOCK, id));
            ITEMS.put(sourceClass, TagKey.create(Registries.ITEM, id));
            ENTITIES.put(sourceClass, TagKey.create(Registries.ENTITY_TYPE, id));
        }
    }

    private SourceClasses() {}

    /** A placed block, with its block entity. */
    public static Set<SourceClass> ofBlock(Level level, BlockPos pos, BlockState state) {
        Set<SourceClass> classes = ofState(state);
        BlockEntity entity = level.getBlockEntity(pos);
        // A block sealed by another add-on answers no machine, but it is still a container.
        if (entity instanceof Container || entity != null
                && level.getCapability(Capabilities.ItemHandler.BLOCK, pos, state, entity, null) != null) {
            classes.add(SourceClass.CONTAINER);
        }
        return classes;
    }

    /** A carried item: its own tags, then its block's (default state). */
    public static Set<SourceClass> ofItem(ItemStack stack) {
        Set<SourceClass> classes = EnumSet.noneOf(SourceClass.class);
        for (SourceClass sourceClass : SourceClass.values()) {
            if (stack.is(ITEMS.get(sourceClass))) classes.add(sourceClass);
        }
        if (stack.getItem() instanceof BlockItem item) {
            BlockState state = item.getBlock().defaultBlockState();
            Set<SourceClass> placed = ofState(state);
            // a carried chest or shulker box counts as a container only while it holds something
            placed.remove(SourceClass.CONTAINER);
            classes.addAll(placed);
        }
        if (ObjectSources.carriesItems(stack)) classes.add(SourceClass.CONTAINER);
        return classes;
    }

    public static Set<SourceClass> ofEntity(Entity entity) {
        Set<SourceClass> classes = EnumSet.noneOf(SourceClass.class);
        for (SourceClass sourceClass : SourceClass.values()) {
            if (entity.getType().is(ENTITIES.get(sourceClass))) classes.add(sourceClass);
        }
        if (entity instanceof AbstractMinecart || entity instanceof Boat) classes.add(SourceClass.VEHICLE);
        if (entity instanceof Container) classes.add(SourceClass.CONTAINER);
        if (entity instanceof AbstractHorse || entity instanceof Saddleable) classes.add(SourceClass.MOUNT);
        if (entity instanceof HangingEntity) classes.add(SourceClass.DECORATION);
        if (entity instanceof ArmorStand) classes.add(SourceClass.MANNEQUIN);
        if (seatName(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()))) classes.add(SourceClass.SEAT);
        return classes;
    }

    /**
     * The coordinator's light rule (2026-11-25): a block in {@code scary_monsters:light_sources}, or another mod's block
     * whose id names a lamp, lantern or light and that gives at least light 10 in some state; never a furnace or a
     * campfire, which are forge_spino's classes however they glow.
     */
    public static boolean light(ResourceLocation id, Block block, boolean tagged, int maxEmission) {
        if (block instanceof AbstractFurnaceBlock || block instanceof CampfireBlock) return false;
        if (tagged) return true;
        if ("minecraft".equals(id.getNamespace()) || maxEmission < MODDED_LIGHT) return false;
        String path = id.getPath().toLowerCase(Locale.ROOT);
        for (String word : LIGHT_WORDS) {
            if (path.contains(word)) return true;
        }
        return false;
    }

    /** Whether an id names a seat: a word of {@link #SEAT_WORDS} in its path. */
    public static boolean seatName(ResourceLocation id) {
        String path = id.getPath().toLowerCase(Locale.ROOT);
        for (String word : SEAT_WORDS) {
            if (path.contains(word)) return true;
        }
        return false;
    }

    private static int maxEmission(Block block) {
        int most = 0;
        for (BlockState each : block.getStateDefinition().getPossibleStates()) most = Math.max(most, each.getLightEmission());
        return most;
    }

    private static Set<SourceClass> ofState(BlockState state) {
        Set<SourceClass> classes = EnumSet.noneOf(SourceClass.class);
        for (SourceClass sourceClass : SourceClass.values()) {
            if (sourceClass != SourceClass.LIGHT && state.is(BLOCKS.get(sourceClass))) classes.add(sourceClass);
        }
        Block block = state.getBlock();
        if (block instanceof BedBlock || state.is(BlockTags.BEDS)) classes.add(SourceClass.SLEEPABLE);
        if (light(BuiltInRegistries.BLOCK.getKey(block), block, state.is(LIGHT_SOURCES), maxEmission(block))) {
            classes.add(SourceClass.LIGHT);
        }
        if (block instanceof AbstractFurnaceBlock || block instanceof CampfireBlock) classes.add(SourceClass.FIRE);
        if (state.isSignalSource() || block instanceof DiodeBlock || block instanceof ObserverBlock
                || block instanceof DispenserBlock || block instanceof RedstoneLampBlock) {
            classes.add(SourceClass.REDSTONE);
        }
        if (state.is(BlockTags.SAPLINGS) || state.is(BlockTags.FLOWERS) || block instanceof BushBlock) {
            classes.add(SourceClass.PLANT);
        }
        if (block instanceof CraftingTableBlock || block instanceof AnvilBlock
                || PoiTypes.forState(state).filter(type -> type.is(PoiTypeTags.ACQUIRABLE_JOB_SITE)).isPresent()) {
            classes.add(SourceClass.WORKSTATION);
        }
        if (block instanceof BannerBlock || block instanceof SignBlock) classes.add(SourceClass.DECORATION);
        if (seatName(BuiltInRegistries.BLOCK.getKey(block))) classes.add(SourceClass.SEAT);
        return classes;
    }
}
