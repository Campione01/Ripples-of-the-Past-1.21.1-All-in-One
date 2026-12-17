package rotp.core.gametest;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.type.NoSummonStandType;

@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class LifeClassifierFixtures {

	static final String STAND_MOD = "c11_stand_fixture";
	static final String OTHER_MOD = "c11_fixture";
	static final String SCARY = "scary_monsters";
	private static final Map<ResourceLocation, EntityType<?>> TYPES = new LinkedHashMap<>();
	private static final Map<EntityType<? extends Mob>, Supplier<AttributeSupplier.Builder>> ATTRIBUTES = new LinkedHashMap<>();

	static EntityType<Wolf> OWNED_HELPER;
	static EntityType<Rabbit> MONSTER_HELPER;
	static EntityType<Rabbit> CREATURE_HELPER;
	static EntityType<Rabbit> EGG;
	static EntityType<Rabbit> BIOME;
	static EntityType<Rabbit> STRUCTURE;
	static EntityType<Rabbit> ORDINARY_TAG;
	static EntityType<Rabbit> DECLARED;
	static EntityType<Rabbit> COMMON_SUMMON;
	static EntityType<Rabbit> MOD_SUMMON;
	static EntityType<Rabbit> UNDEAD_SUMMON;
	static EntityType<Rabbit> OTHER_MONSTER;
	static EntityType<Rabbit> MISC;
	static EntityType<IronGolem> GOLEM;
	static EntityType<Rabbit> RELOAD;
	static EntityType<Rabbit> DATA_STAND_HELPER;

	private LifeClassifierFixtures() {}

	static ResourceLocation scary(String path) {
		return ResourceLocation.fromNamespaceAndPath(SCARY, path);
	}

	private static EntityType<Rabbit> rabbit(String namespace, String path, MobCategory category) {
		return type(namespace, path, Rabbit::new, category, Rabbit::createAttributes);
	}

	private static <T extends Mob> EntityType<T> type(String namespace, String path, EntityType.EntityFactory<T> factory,
			MobCategory category, Supplier<AttributeSupplier.Builder> attributes) {
		ResourceLocation id = ResourceLocation.fromNamespaceAndPath(namespace, path);
		EntityType<T> type = EntityType.Builder.of(factory, category).sized(0.6F, 0.8F).build(id.toString());
		TYPES.put(id, type);
		ATTRIBUTES.put(type, attributes);
		return type;
	}

	private static void buildTypes() {
		OWNED_HELPER = type(STAND_MOD, "owned_helper", Wolf::new, MobCategory.MISC, Wolf::createAttributes);
		MONSTER_HELPER = rabbit(STAND_MOD, "monster_helper", MobCategory.MONSTER);
		CREATURE_HELPER = rabbit(STAND_MOD, "creature_helper", MobCategory.CREATURE);
		EGG = rabbit(STAND_MOD, "egg", MobCategory.MONSTER);
		BIOME = rabbit(STAND_MOD, "biome", MobCategory.MONSTER);
		STRUCTURE = rabbit(STAND_MOD, "structure", MobCategory.MONSTER);
		ORDINARY_TAG = rabbit(STAND_MOD, "ordinary_tag", MobCategory.MONSTER);
		DECLARED = rabbit(STAND_MOD, "declared", MobCategory.MONSTER);
		COMMON_SUMMON = rabbit(STAND_MOD, "common_summon", MobCategory.MONSTER);
		MOD_SUMMON = rabbit(OTHER_MOD, "mod_summon", MobCategory.CREATURE);
		UNDEAD_SUMMON = rabbit(OTHER_MOD, "undead_summon", MobCategory.MISC);
		OTHER_MONSTER = rabbit(OTHER_MOD, "monster", MobCategory.MONSTER);
		MISC = rabbit(OTHER_MOD, "misc", MobCategory.MISC);
		GOLEM = type(OTHER_MOD, "golem", IronGolem::new, MobCategory.MISC, IronGolem::createAttributes);
		RELOAD = rabbit(OTHER_MOD, "reload", MobCategory.MONSTER);
		DATA_STAND_HELPER = rabbit("c11_datapack", "helper", MobCategory.MONSTER);
	}

	@SubscribeEvent
	public static void register(RegisterEvent event) {
		if (!enabled()) {
			return;
		}
		if (event.getRegistryKey().equals(Registries.ENTITY_TYPE)) {
			buildTypes();
			if (!ModList.get().isLoaded(SCARY)) {
				// GoldExperienceRosterFixtures supplies the land dinosaur.
				rabbit(SCARY, "flying_dinosaur", MobCategory.MONSTER);
				rabbit(SCARY, "aquatic_dinosaur", MobCategory.MONSTER);
			}
			event.register(Registries.ENTITY_TYPE, registry -> TYPES.forEach(registry::register));
		}
		if (event.getRegistryKey().equals(Registries.ITEM)) {
			event.register(Registries.ITEM, registry -> {
				registry.register(ResourceLocation.fromNamespaceAndPath(STAND_MOD, "fixture_egg"),
						new DeferredSpawnEggItem(() -> EGG, 0, 0, new Item.Properties()));
				registry.register(ResourceLocation.fromNamespaceAndPath(STAND_MOD, "common_summon_egg"),
						new DeferredSpawnEggItem(() -> COMMON_SUMMON, 0, 0, new Item.Properties()));
			});
		}
		if (event.getRegistryKey().equals(JojoRegistries.DEFAULT_STANDS_REG_KEY)) {
			event.register(JojoRegistries.DEFAULT_STANDS_REG_KEY, registry -> {
				ResourceLocation stand = ResourceLocation.fromNamespaceAndPath(STAND_MOD, "test_stand");
				registry.register(stand, testStand(stand));
				if (!ModList.get().isLoaded(SCARY)) {
					ResourceLocation scaryStand = scary("c11_test_stand");
					registry.register(scaryStand, testStand(scaryStand));
				}
			});
		}
	}

	private static NoSummonStandType testStand(ResourceLocation id) {
		return new NoSummonStandType(new StandStats(0, 0, 0, 0, 0, 0), new MovesetBuilder(), id);
	}

	@SubscribeEvent
	public static void attributes(EntityAttributeCreationEvent event) {
		if (enabled()) {
			ATTRIBUTES.forEach((type, attributes) -> event.put(type, attributes.get().build()));
		}
	}

	// The biome modifier of the fixture pack lists some of these types, and NeoForge logs an error for a listed type
	// with no placement. Always true is what a type without one gets, so no test changes.
	@SubscribeEvent
	public static void placements(RegisterSpawnPlacementsEvent event) {
		if (enabled()) {
			ATTRIBUTES.keySet().forEach(type -> place(event, type));
		}
	}

	private static <T extends Mob> void place(RegisterSpawnPlacementsEvent event, EntityType<T> type) {
		event.register(type, SpawnPlacementTypes.NO_RESTRICTIONS, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				(entityType, level, spawnType, pos, random) -> true, RegisterSpawnPlacementsEvent.Operation.REPLACE);
	}

	@SubscribeEvent
	public static void pack(AddPackFindersEvent event) {
		if (enabled()) {
			event.addPackFinders(JojoMod.resLoc("c11-fixtures"), PackType.SERVER_DATA,
					Component.literal("C11 GameTest fixtures"), PackSource.BUILT_IN, true, Pack.Position.TOP);
			event.addPackFinders(JojoMod.resLoc("c11-reload-fixtures"), PackType.SERVER_DATA,
					Component.literal("C11 GameTest reload fixtures"), PackSource.BUILT_IN, false, Pack.Position.TOP);
		}
	}

	private static boolean enabled() {
		return Boolean.getBoolean("neoforge.gameTestServer")
				&& JojoMod.MOD_ID.equals(System.getProperty("neoforge.enabledGameTestNamespaces"));
	}
}
