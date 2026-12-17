package rotp.core.gametest;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import rotp.core.core.JojoMod;
import rotp.core.customobjects.EntityStandVisibility;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class GoldExperienceRosterFixtures {
    static final String BIOME = "rotp_pf12_fixture:biome_creature";
    static final String MARKED = "rotp_pf12_fixture:marked_creature";
    static final String UNCLASSIFIED = "rotp_pf12_fixture:unclassified";
    static final String MISC = "rotp_pf12_fixture:misc";
    static final String STAND_PART = "rotp_pf12_fixture:stand_part";
    static final List<String> HELPERS = List.of(
            "highwaystar:highway_star_sole",
            "rotp_d4c:summoned_player",
            "rotp_d4c:summon_kick",
            "rotp_d4c:annihilation_clone",
            "rotp_d4c:annihilation_player_clone",
            "rotp_sp:henchman",
            "rotp_sp:henchman2",
            "scary_monsters:dinosaur",
            "rotp_zkq:sheer_heart",
            "rotp_zkq8:sheer_heart");

    private static final Map<ResourceLocation, EntityType<Rabbit>> TYPES = new LinkedHashMap<>();

    private GoldExperienceRosterFixtures() {}

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        if (!testsEnabled() || !event.getRegistryKey().equals(Registries.ENTITY_TYPE)) {
            return;
        }
        // Each helper stand-in passes the ordinary-creature checks if its exclusion tag is omitted.
        for (String helper : HELPERS) {
            if (!ModList.get().isLoaded(ResourceLocation.parse(helper).getNamespace())) {
                registerRabbit(helper, Rabbit::new, MobCategory.CREATURE);
            }
        }
        registerRabbit(BIOME, Rabbit::new, MobCategory.CREATURE);
        registerRabbit(MARKED, Rabbit::new, MobCategory.CREATURE);
        registerRabbit(UNCLASSIFIED, Rabbit::new, MobCategory.CREATURE);
        registerRabbit(MISC, Rabbit::new, MobCategory.MISC);
        registerRabbit(STAND_PART, StandPart::new, MobCategory.CREATURE);
        event.register(Registries.ENTITY_TYPE, registry -> TYPES.forEach(registry::register));
    }

    private static void registerRabbit(String id, EntityType.EntityFactory<Rabbit> factory, MobCategory category) {
        TYPES.put(ResourceLocation.parse(id), EntityType.Builder.of(factory, category)
                .sized(0.4F, 0.5F).build(id));
    }

    @SubscribeEvent
    public static void attributes(EntityAttributeCreationEvent event) {
        TYPES.values().forEach(type -> event.put(type, Rabbit.createAttributes().build()));
    }

    // The fixture pack's biome modifier lists biome_creature, and NeoForge logs an error for a listed type with no
    // placement. Always true is what a type without one gets, so no test changes.
    @SubscribeEvent
    public static void placements(RegisterSpawnPlacementsEvent event) {
        TYPES.values().forEach(type -> event.register(type, SpawnPlacementTypes.NO_RESTRICTIONS,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (entityType, level, spawnType, pos, random) -> true,
                RegisterSpawnPlacementsEvent.Operation.REPLACE));
    }

    @SubscribeEvent
    public static void pack(AddPackFindersEvent event) {
        if (testsEnabled()) {
            event.addPackFinders(JojoMod.resLoc("pf12-fixtures"), PackType.SERVER_DATA,
                    Component.literal("Gold Experience GameTest fixtures"), PackSource.BUILT_IN, true, Pack.Position.TOP);
        }
    }

    private static boolean testsEnabled() {
        return Boolean.getBoolean("neoforge.gameTestServer")
                && System.getProperty("neoforge.enabledGameTestNamespaces", "").equals(JojoMod.MOD_ID);
    }

    private static final class StandPart extends Rabbit implements EntityStandVisibility {
        private StandPart(EntityType<? extends Rabbit> type, Level level) {
            super(type, level);
        }

        @Override
        public boolean onlyVisibleToStandUsers() {
            return false;
        }
    }
}
