package rotp.core.gametest;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.AbstractPackResources;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.tags.TagLoader;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.JojoMod;

@GameTestHolder("rotp_pf12_pack")
@PrefixGameTestTemplate(false)
public final class GoldExperiencePackedExclusionsGameTests {
    private static final String JAR_MANIFEST = "ROTP_PF12B_TAG_JARS";
    private static final String CORE_PACK = "pf12b-core";
    private static final String TAG_DIRECTORY = Registries.tagsDirPath(Registries.ENTITY_TYPE);
    private static final ResourceLocation TAG = JojoMod.resLoc("gold_experience_excluded");
    private static final ResourceLocation TAG_FILE = FileToIdConverter.json(TAG_DIRECTORY).idToFile(TAG);

    // The reviewed entity registrations are independent of the data in the input JARs.
    private static final Set<ResourceLocation> CORE_IDS = ids("jojo_ripples", "character", "hamon_master",
            "hungry_zombie", "mannequin", "rps_kid", "soul", "afterimage", "ge_lifeform",
            "mr_president_key_marker", "phantom_carrier");
    private static final Map<String, Set<ResourceLocation>> ADDON_IDS = Map.ofEntries(
            Map.entry("rotp-bad-company", ids("rotp_zbc", "bad_soldier", "bad_tank", "bad_helicopter")),
            Map.entry("rotp-burning-down-the-house", ids("burningdownthehouse", "ghost_object")),
            Map.entry("rotp-civil-war", ids("rotp_civilwar", "materialized_sin", "materialized_item")),
            Map.entry("rotp-d4c", ids("rotp_d4c", "summoned_player", "summon_kick", "annihilation_clone",
                    "annihilation_player_clone", "flag", "summon_kick_flag", "corpse_remains")),
            Map.entry("rotp-echoes", ids("rotp_echoes", "tail_needle")),
            Map.entry("rotp-green-day", ids("rotp_zgd", "shooting_arm")),
            Map.entry("rotp-harvest", ids("rotp_harvest", "harvest")),
            Map.entry("rotp-highway-star", ids("highwaystar", "highway_star_sole", "highway_star_room")),
            Map.entry("rotp-killer-queen", ids("rotp_zkq", "sheer_heart", "killer_queen_guard")),
            Map.entry("rotp-killer-queen-lion", ids("rotp_zkq8", "sheer_heart")),
            Map.entry("rotp-lonesome-me", ids("rotp_lonesomeme", "rope_arm")),
            Map.entry("rotp-scary-monsters", ids("scary_monsters", "dinosaur", "flying_dinosaur", "aquatic_dinosaur")),
            Map.entry("rotp-speedwagon", ids("rotp_sp", "henchman", "henchman2", "instructor")),
            Map.entry("rotp-spin", ids("rotp_spin", "spin_master")),
            Map.entry("rotp-sticky-fingers", ids("rotp_stfn", "stfn_extended_punch", "player_head",
                    "player_arm", "player_leg")),
            Map.entry("rotp-the-fool", ids("rotp_the_fool", "sand_clone")),
            Map.entry("rotp-ticket-to-ride", ids("rotp_ttr", "dpm")),
            Map.entry("rotp-ultimate-lifeform", ids("rotp_ul", "ultimate_rabbit", "ultimate_phantom")),
            Map.entry("rotp-weather-report", ids("rotp_wr", "fuga_summoner")),
            Map.entry("rotp-wonder-of-u", ids("rotp_wou", "car_projectile")));
    private static final Set<ResourceLocation> ALL_ADDON_IDS = ADDON_IDS.values().stream()
            .flatMap(Set::stream).collect(Collectors.toUnmodifiableSet());

    private GoldExperiencePackedExclusionsGameTests() {}

    @GameTest(template = "empty")
    public static void gePackedExclusionsLoadFromAddonJars(GameTestHelper helper) throws IOException {
        var entries = loadEntries(helper);
        var byPack = entries.stream().collect(Collectors.groupingBy(TagLoader.EntryWithSource::source));
        assertPackEntries(helper, byPack.getOrDefault(CORE_PACK, List.of()), CORE_IDS, CORE_PACK);
        for (var addon : new TreeMap<>(ADDON_IDS).entrySet()) {
            assertPackEntries(helper, byPack.getOrDefault(addon.getKey(), List.of()), addon.getValue(), addon.getKey());
        }

        var expected = new HashSet<>(CORE_IDS);
        expected.addAll(ALL_ADDON_IDS);
        assertMembers(helper, buildTag(entries, ALL_ADDON_IDS), expected, "Merged exclusions with all IDs registered");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void gePackedExclusionsSurviveMissingAddonRegistration(GameTestHelper helper) throws IOException {
        var entries = loadEntries(helper);
        for (ResourceLocation missing : new TreeSet<>(ALL_ADDON_IDS)) {
            var registeredAddons = new HashSet<>(ALL_ADDON_IDS);
            registeredAddons.remove(missing);
            var expected = new HashSet<>(CORE_IDS);
            expected.addAll(registeredAddons);

            var resolved = buildTag(entries, registeredAddons);
            assertMembers(helper, resolved, expected, "Merged exclusions with " + missing + " unregistered");
        }
        helper.succeed();
    }

    private static List<TagLoader.EntryWithSource> loadEntries(GameTestHelper helper) throws IOException {
        Map<String, Path> addonJars = addonJars(helper);
        var coreStack = helper.getLevel().getServer().getResourceManager().getResourceStack(TAG_FILE);
        helper.assertTrue(coreStack.size() == 1, "Expected one core exclusion resource, found "
                + coreStack.stream().map(Resource::sourcePackId).toList());

        List<PackResources> packs = new ArrayList<>();
        packs.add(new CoreTagPack(coreStack.getFirst()));
        addonJars.forEach((module, jar) -> packs.add(new FilePackResources.FileResourcesSupplier(jar)
                .openPrimary(packLocation(module))));
        try (var resources = new MultiPackResourceManager(PackType.SERVER_DATA, packs)) {
            return new TagLoader<ResourceLocation>(Optional::of, TAG_DIRECTORY)
                    .load(resources).getOrDefault(TAG, List.of());
        }
    }

    private static Map<String, Path> addonJars(GameTestHelper helper) throws IOException {
        String manifest = System.getenv(JAR_MANIFEST);
        helper.assertTrue(manifest != null && !manifest.isBlank(),
                "Set " + JAR_MANIFEST + " to a UTF-8 manifest of module<TAB>absolute runtime JAR paths");
        Map<String, Path> jars = new TreeMap<>();
        for (String line : Files.readAllLines(Path.of(manifest))) {
            if (line.isBlank()) {
                continue;
            }
            String[] fields = line.split("\t", -1);
            helper.assertTrue(fields.length == 2 && ADDON_IDS.containsKey(fields[0]),
                    "Invalid PF12b JAR manifest row: " + line);
            Path jar = Path.of(fields[1]);
            helper.assertTrue(jar.isAbsolute() && Files.isRegularFile(jar) && jar.toString().endsWith(".jar"),
                    "Expected an absolute runtime JAR path for " + fields[0] + ": " + jar);
            helper.assertTrue(jars.putIfAbsent(fields[0], jar) == null,
                    "Duplicate PF12b manifest module: " + fields[0]);
        }
        var missing = new TreeSet<>(ADDON_IDS.keySet());
        missing.removeAll(jars.keySet());
        helper.assertTrue(missing.isEmpty(), "PF12b manifest omits modules: " + missing);
        return jars;
    }

    private static void assertPackEntries(GameTestHelper helper, List<TagLoader.EntryWithSource> entries,
            Set<ResourceLocation> expected, String pack) {
        var actual = new HashSet<ResourceLocation>();
        for (var entry : entries) {
            helper.assertTrue(!entry.remove() && !entry.entry().isTag(), "Invalid exclusion in " + pack + ": " + entry);
            helper.assertTrue(actual.add(entry.entry().getId()), "Duplicate exclusion in " + pack + ": " + entry);
        }
        assertMembers(helper, actual, expected, "Packed exclusions in " + pack);
    }

    private static Collection<ResourceLocation> buildTag(List<TagLoader.EntryWithSource> entries,
            Set<ResourceLocation> registeredAddons) {
        // Supply the reviewed add-on IDs without starting the add-ons or installing the fixture tag pack.
        var loader = new TagLoader<ResourceLocation>(id -> registeredAddons.contains(id)
                || (CORE_IDS.contains(id) && BuiltInRegistries.ENTITY_TYPE.containsKey(id))
                ? Optional.of(id) : Optional.empty(), TAG_DIRECTORY);
        return loader.build(Map.of(TAG, entries)).getOrDefault(TAG, List.of());
    }

    private static void assertMembers(GameTestHelper helper, Collection<ResourceLocation> actual,
            Set<ResourceLocation> expected, String description) {
        var missing = new TreeSet<>(expected);
        missing.removeAll(actual);
        var unexpected = new TreeSet<>(actual);
        unexpected.removeAll(expected);
        helper.assertTrue(missing.isEmpty() && unexpected.isEmpty(),
                description + " lost " + missing + " and unexpectedly included " + unexpected);
    }

    private static Set<ResourceLocation> ids(String namespace, String... paths) {
        var ids = new HashSet<ResourceLocation>();
        for (String path : paths) {
            ids.add(ResourceLocation.fromNamespaceAndPath(namespace, path));
        }
        return Set.copyOf(ids);
    }

    private static PackLocationInfo packLocation(String id) {
        return new PackLocationInfo(id, Component.literal(id), PackSource.DEFAULT, Optional.empty());
    }

    private static final class CoreTagPack extends AbstractPackResources {
        private final Resource tag;

        private CoreTagPack(Resource tag) {
            super(packLocation(CORE_PACK));
            this.tag = tag;
        }

        @Override
        public IoSupplier<InputStream> getRootResource(String... elements) {
            return null;
        }

        @Override
        public IoSupplier<InputStream> getResource(PackType type, ResourceLocation location) {
            return type == PackType.SERVER_DATA && location.equals(TAG_FILE) ? tag::open : null;
        }

        @Override
        public void listResources(PackType type, String namespace, String path, ResourceOutput output) {
            if (type == PackType.SERVER_DATA && namespace.equals(TAG_FILE.getNamespace()) && path.equals(TAG_DIRECTORY)) {
                output.accept(TAG_FILE, tag::open);
            }
        }

        @Override
        public Set<String> getNamespaces(PackType type) {
            return type == PackType.SERVER_DATA ? Set.of(TAG_FILE.getNamespace()) : Set.of();
        }

        @Override
        public void close() {}
    }
}
