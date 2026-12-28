package rotp.addons.twoh.worldrules.compat;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.Util;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.LoggerChunkProgressListener;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodNode;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Handler;
import rotp.addons.twoh.worldrules.compat.WorldRuleAdapterHooks.Bindings;
import rotp.addons.twoh.worldrules.compat.WorldRuleAdapterHooks.Hook;
import rotp.addons.twoh.worldrules.compat.WorldRuleAdapterHooks.HookFailure;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

@GameTestHolder("rotp_twoh")
@PrefixGameTestTemplate(false)
public final class WorldRuleAdapterGameTests {
    private static final String BATCH = "twoh_worldrule_adapters";

    private WorldRuleAdapterGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void twohAdapterSignaturesAndCalendar(GameTestHelper helper) throws IOException {
        helper.assertTrue(WorldRuleAdapters.seasonDay(171, 7, 6) == 210,
                "Season selection must stay in the same solar year");
        helper.assertTrue(WorldRuleAdapters.seasonDay(Integer.MAX_VALUE, Integer.MAX_VALUE, 6) == -1
                        && WorldRuleAdapters.seasonDay(50, 0, 6) == -1
                        && WorldRuleAdapters.seasonDay(-1, 7, 6) == -1,
                "Season selection must reject overflow and invalid calendar data");

        Hook clock = hook(WorldRuleAdapters.SEASON_HOOKS, "isHeld");
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, clock.owner(), null, "java/lang/Object", null);
        var method = writer.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, clock.name(), clock.descriptor(),
                null, null);
        method.visitCode();
        method.visitInsn(Opcodes.ICONST_0);
        method.visitInsn(Opcodes.IRETURN);
        method.visitMaxs(1, 1);
        method.visitEnd();
        writer.visitEnd();
        byte[] original = writer.toByteArray();
        verify(clock, original);
        verify(clock, mutate(original, node -> target(node, clock).instructions.insert(new InsnNode(Opcodes.NOP))));
        assertMissing(helper, clock, mutate(original, node -> node.methods.remove(target(node, clock))), "method");
        assertMissing(helper, clock, mutate(original, node -> target(node, clock).access = Opcodes.ACC_STATIC), "access");
        assertMissing(helper, clock, null, "class");

        Hook weatherData = hook(WorldRuleAdapters.WEATHER_HOOKS, "getOrCreateWeathers");
        boolean starlight = ModList.get().isLoaded(weatherData.mod());
        helper.assertTrue(starlight || !Boolean.getBoolean("rotp.twoh.gametest.requireIntegrationHosts"),
                "The weather signature test needs Eternal Starlight");
        if (starlight) {
            byte[] real = WorldRuleAdapterHooks.classBytes(ModList.get(), weatherData);
            helper.assertTrue(real != null, "Loaded host weather lookup class must be readable");
            verify(weatherData, real);
            verify(weatherData, mutate(real, node ->
                    target(node, weatherData).instructions.insert(new InsnNode(Opcodes.NOP))));
            assertMissing(helper, weatherData, mutate(real, node -> {
                for (var instruction : target(node, weatherData).instructions) {
                    if (instruction instanceof LdcInsnNode literal
                            && WorldRuleAdapterHooks.WEATHER_STORAGE_KEY.equals(literal.cst)) {
                        literal.cst = "alternate_weather_data";
                    }
                }
            }), "SavedData key");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void twohEclipticAdapterUsesHostCalendar(GameTestHelper helper) throws IOException {
        ServerLevel level = helper.getLevel();
        Handler handler = Handler.ECLIPTIC_SEASON_SET;
        List<Hook> hooks = WorldRuleAdapters.SEASON_HOOKS;
        Hook clock = hook(hooks, "isHeld");
        if (!ModList.get().isLoaded("eclipticseasons") || WorldRuleAdapterHooks.classBytes(ModList.get(), clock) == null) {
            helper.assertFalse(Boolean.getBoolean("rotp.twoh.gametest.requireIntegrationHosts"),
                    "The calendar test needs Ecliptic Seasons and the core daily clock");
            assertUnavailable(helper, level, handler, "ecliptic_spring");
            helper.succeed();
            return;
        }

        helper.assertTrue(WorldRuleAdapters.installed(handler), "Ecliptic host and core hooks must bind");
        helper.assertTrue(WorldRuleAdapters.available(level, handler), "The fixture must have an initialized solar calendar");
        helper.assertTrue(WorldRuleAdapters.prepare(level, handler, "sunrise") == null,
                "Vanilla time choices must not reach the season setter");
        Bindings api = new Bindings(hooks);
        Object solar = ((Optional<?>) api.call(hook(hooks, "getSaveDataLazy"), level)).orElseThrow();
        Hook day = hook(hooks, "getSolarTermsDay");
        int original = (int) api.call(day, solar);
        int termDays = (int) api.call(hook(hooks, "getSolarTermLastingDays"), solar);
        String[] choices = { "ecliptic_spring", "ecliptic_summer", "ecliptic_autumn", "ecliptic_winter" };
        String[] terms = { "BEGINNING_OF_SPRING", "BEGINNING_OF_SUMMER", "BEGINNING_OF_AUTUMN", "BEGINNING_OF_WINTER" };
        try {
            for (int i = 0; i < choices.length; i++) {
                int before = (int) api.call(day, solar);
                int ordinal = ((Enum<?>) api.call(hook(hooks, terms[i]))).ordinal();
                long yearDays = (long) termDays * 24;
                long expected = (before / yearDays) * yearDays + (long) ordinal * termDays;
                Runnable commit = WorldRuleAdapters.prepare(level, handler, choices[i]);
                helper.assertTrue(commit != null && (int) api.call(day, solar) == before,
                        "Preparing a season choice must leave the solar day unchanged");
                commit.run();
                helper.assertTrue((int) api.call(day, solar) == expected,
                        "The host must retain the selected start term of the current year");
            }
        }
        finally {
            api.call(hook(hooks, "setSolarTermsDay"), solar, original);
            api.call(hook(hooks, "sendAndUpdate"), solar, level);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void twohStarlightAdapterUsesHostWeather(GameTestHelper helper) throws IOException {
        Handler handler = Handler.STARLIGHT_WEATHER_SET;
        ServerLevel overworld = helper.getLevel().getServer().overworld();
        if (!ModList.get().isLoaded("eternal_starlight")) {
            helper.assertFalse(Boolean.getBoolean("rotp.twoh.gametest.requireIntegrationHosts"),
                    "The weather test needs Eternal Starlight");
            assertUnavailable(helper, overworld, handler, "starlight_aurora");
            helper.succeed();
            return;
        }

        helper.assertTrue(WorldRuleAdapters.installed(handler), "Starlight host hooks must bind");
        helper.assertTrue(!WorldRuleAdapters.available(overworld, handler)
                        && WorldRuleAdapters.prepare(overworld, handler, "starlight_aurora") == null,
                "Starlight weather must refuse the Overworld");
        ServerLevel level = starlightFixtureLevel(overworld);
        List<Hook> hooks = WorldRuleAdapters.WEATHER_HOOKS;
        Bindings api = new Bindings(hooks);
        var factory = (SavedData.Factory<?>) api.call(hook(hooks, "factory"), level);
        var before = level.getDataStorage().get(factory, WorldRuleAdapterHooks.WEATHER_STORAGE_KEY);
        Hook activeWeather = hook(hooks, "getActiveWeather");
        helper.assertTrue(before == null || ((Optional<?>) api.call(activeWeather, before)).isEmpty(),
                "The fixture must begin without active Starlight weather");
        helper.assertTrue(WorldRuleAdapters.available(level, handler)
                        && WorldRuleAdapters.prepare(level, handler, "rain") == null
                        && level.getDataStorage().get(factory, WorldRuleAdapterHooks.WEATHER_STORAGE_KEY) == before,
                "Starlight page checks must leave SavedData unchanged and expose only supported choices");

        String[] choices = { "starlight_meteor_shower", "starlight_aurora" };
        String[] entries = { "METEOR_SHOWER", "AURORA" };
        for (int i = 0; i < choices.length; i++) {
            var existing = level.getDataStorage().get(factory, WorldRuleAdapterHooks.WEATHER_STORAGE_KEY);
            Runnable commit = WorldRuleAdapters.prepare(level, handler, choices[i]);
            helper.assertTrue(commit != null
                            && level.getDataStorage().get(factory, WorldRuleAdapterHooks.WEATHER_STORAGE_KEY) == existing
                            && (existing == null || ((Optional<?>) api.call(activeWeather, existing)).isEmpty()),
                    "Preparing a weather choice must leave the weather state unchanged");
            commit.run();
            var data = level.getDataStorage().get(factory, WorldRuleAdapterHooks.WEATHER_STORAGE_KEY);
            Object active = ((Optional<?>) api.call(activeWeather, data)).orElseThrow();
            try {
                Object expected = api.call(hook(hooks, "get"), api.call(hook(hooks, entries[i])));
                Object properties = api.call(hook(hooks, "weatherProperties"), expected);
                IntProvider provider = (IntProvider) api.call(hook(hooks, "duration"), properties);
                int duration = (int) api.call(hook(hooks, "currentDuration"), active);
                helper.assertTrue(api.call(hook(hooks, "getWeather"), active) == expected
                                && duration >= provider.getMinValue() && duration <= provider.getMaxValue(),
                        "Starlight must activate the selected weather for a duration allowed by its provider");
                helper.assertTrue(WorldRuleAdapters.prepare(level, handler, choices[1 - i]) == null
                                && ((Optional<?>) api.call(activeWeather, data)).orElseThrow() == active
                                && (int) api.call(hook(hooks, "currentDuration"), active) == duration,
                        "Busy weather must be refused without replacing or extending the active weather");
            }
            finally {
                api.call(hook(hooks, "stop"), active);
                data.setDirty();
            }
        }
        helper.succeed();
    }

    @SuppressWarnings("deprecation")
    private static ServerLevel starlightFixtureLevel(ServerLevel source) throws IOException {
        var server = source.getServer();
        var id = ResourceLocation.fromNamespaceAndPath("eternal_starlight", "starlight");
        var dimension = ResourceKey.create(Registries.DIMENSION, id);
        ServerLevel existing = server.getLevel(dimension);
        if (existing != null) {
            return existing;
        }
        if (!(server instanceof GameTestServer)) {
            throw new IllegalStateException("Missing the Starlight datapack dimension");
        }
        // The vanilla GameTest server bakes the flat preset without mod datapack dimensions.
        var stemPath = id.withPrefix("dimension/").withSuffix(".json");
        LevelStem stem;
        try (var reader = server.getResourceManager().openAsReader(stemPath)) {
            var ops = RegistryOps.create(JsonOps.INSTANCE, server.registryAccess());
            stem = LevelStem.CODEC.parse(ops, JsonParser.parseReader(reader)).getOrThrow();
        }
        var storage = LevelStorageSource.createDefault(server.getWorldPath(LevelResource.ROOT)
                .resolve("twoh-starlight-fixture")).createAccess("starlight");
        var world = server.getWorldData();
        var level = new ServerLevel(server, Util.backgroundExecutor(), storage,
                new DerivedLevelData(world, world.overworldData()), dimension, stem,
                LoggerChunkProgressListener.createCompleted(), false, 0L, List.of(), false,
                source.getRandomSequences());
        server.forgeGetWorldMap().put(dimension, level);
        server.markWorldsDirty();
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
            if (event.getServer() == server) {
                try {
                    storage.close();
                }
                catch (IOException failure) {
                    throw new UncheckedIOException(failure);
                }
            }
        });
        return level;
    }

    private static void assertUnavailable(GameTestHelper helper, ServerLevel level, Handler handler, String option) {
        helper.assertTrue(!WorldRuleAdapters.installed(handler) && !WorldRuleAdapters.available(level, handler)
                        && WorldRuleAdapters.prepare(level, handler, option) == null,
                "A missing host or required hook must disable only its adapter");
    }

    private static Hook hook(List<Hook> hooks, String name) {
        return hooks.stream().filter(hook -> hook.name().equals(name)).findFirst().orElseThrow();
    }

    private static void verify(Hook hook, byte[] bytes) {
        WorldRuleAdapterHooks.verify(List.of(hook), ignored -> bytes);
    }

    private static void assertMissing(GameTestHelper helper, Hook hook, byte[] bytes, String reason) {
        try {
            verify(hook, bytes);
        }
        catch (HookFailure error) {
            helper.assertTrue(error.getMessage().contains(reason), "Unexpected adapter refusal: " + error);
            return;
        }
        helper.fail("The mutated " + hook.label() + " was accepted");
    }

    private static MethodNode target(ClassNode node, Hook hook) {
        return node.methods.stream().filter(method -> method.name.equals(hook.name())
                && method.desc.equals(hook.descriptor())).findFirst().orElseThrow();
    }

    private static byte[] mutate(byte[] original, Consumer<ClassNode> change) {
        ClassNode node = new ClassNode(Opcodes.ASM9);
        new ClassReader(original).accept(node, 0);
        change.accept(node);
        ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        return writer.toByteArray();
    }
}
