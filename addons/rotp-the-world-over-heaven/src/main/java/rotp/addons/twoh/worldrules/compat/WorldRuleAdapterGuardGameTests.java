package rotp.addons.twoh.worldrules.compat;

import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodNode;
import rotp.addons.twoh.worldrules.compat.WorldRuleAdapterHooks.Branch;
import rotp.addons.twoh.worldrules.compat.WorldRuleAdapterHooks.Hook;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

@GameTestHolder("rotp_twoh")
@PrefixGameTestTemplate(false)
public final class WorldRuleAdapterGuardGameTests {
    private static final String SEASON_WARNING = "[rotp_twoh] hook unavailable: ecliptic_season_set -> "
            + "com/teamtea/eclipticseasons/common/core/solar/SolarDataManager#setSolarTermsDay(I)V "
            + "(missing method or access flags)";
    private static final String WEATHER_WARNING = "[rotp_twoh] hook unavailable: starlight_weather_set -> "
            + "cn/leolezury/eternalstarlight/common/weather/Weathers#setActiveWeather"
            + "(Lcn/leolezury/eternalstarlight/common/weather/AbstractWeather;I)V (missing method or access flags)";

    private WorldRuleAdapterGuardGameTests() {}

    @GameTest(template = "empty", batch = "twoh_worldrule_adapters")
    public static void twohAdapterGuardWarnsOnlyForBrokenBranch(GameTestHelper helper) {
        List<Hook> seasonHooks = WorldRuleAdapters.SEASON_HOOKS;
        List<Hook> weatherHooks = WorldRuleAdapters.WEATHER_HOOKS;
        Map<String, byte[]> season = fixture(seasonHooks);
        Map<String, byte[]> weather = fixture(weatherHooks);
        Hook solarSetter = hook(seasonHooks, "setSolarTermsDay");
        Hook weatherSetter = hook(weatherHooks, "setActiveWeather");
        var dimension = fixtureStarlightDimension();
        var logger = (Logger) LogManager.getLogger(WorldRuleAdapterHooks.class);
        var warnings = new Warnings();
        warnings.start();
        logger.addAppender(warnings);
        try {
            Branch workingSeason = WorldRuleAdapters.newSeasonBranch();
            Branch workingWeather = WorldRuleAdapters.newWeatherBranch();
            var seasonNop = new FixtureLoader(mutate(season, solarSetter,
                    node -> member(node, solarSetter).instructions.insert(new InsnNode(Opcodes.NOP))));
            var weatherNop = new FixtureLoader(mutate(weather, weatherSetter,
                    node -> member(node, weatherSetter).instructions.insert(new InsnNode(Opcodes.NOP))));
            helper.assertTrue(preflight(workingSeason, seasonNop) && preflight(workingWeather, weatherNop)
                            && seasonNop.definitions > 0 && weatherNop.definitions > 0,
                    "Both valid fixtures must pass the bytecode guard and bind all members after a NOP insertion");
            helper.assertTrue(WorldRuleAdapters.seasonAvailable(helper.getLevel(), workingSeason)
                            && WorldRuleAdapters.weatherAvailable(dimension, workingWeather),
                    "Both guarded fixtures must reach public availability queries");

            Branch absentSeason = WorldRuleAdapters.newSeasonBranch();
            Branch absentWeather = WorldRuleAdapters.newWeatherBranch();
            helper.assertTrue(absent(absentSeason) && absent(absentWeather)
                            && !WorldRuleAdapters.seasonAvailable(helper.getLevel(), absentSeason)
                            && !WorldRuleAdapters.weatherAvailable(dimension, absentWeather)
                            && warnings.messages.isEmpty(),
                    "Absent and compatible fixtures must be silent, with absent branches unavailable");

            Branch brokenSeason = WorldRuleAdapters.newSeasonBranch();
            var seasonMissing = new FixtureLoader(mutate(season, solarSetter,
                    node -> node.methods.remove(member(node, solarSetter))));
            helper.assertTrue(!preflight(brokenSeason, seasonMissing) && seasonMissing.definitions == 0
                            && !WorldRuleAdapters.seasonAvailable(helper.getLevel(), brokenSeason)
                            && !preflight(brokenSeason, seasonMissing)
                            && WorldRuleAdapters.weatherAvailable(dimension, workingWeather),
                    "A missing Ecliptic setter must disable only Ecliptic before linking any classes");
            helper.assertTrue(warnings.messages.equals(List.of(SEASON_WARNING)),
                    "Ecliptic must emit exactly one WARN, got " + warnings.messages);

            Branch brokenWeather = WorldRuleAdapters.newWeatherBranch();
            var weatherMissing = new FixtureLoader(mutate(weather, weatherSetter,
                    node -> node.methods.remove(member(node, weatherSetter))));
            helper.assertTrue(!preflight(brokenWeather, weatherMissing) && weatherMissing.definitions == 0
                            && !WorldRuleAdapters.weatherAvailable(dimension, brokenWeather)
                            && !preflight(brokenWeather, weatherMissing)
                            && WorldRuleAdapters.seasonAvailable(helper.getLevel(), workingSeason),
                    "A missing Starlight setter must disable only Starlight before linking any classes");
            helper.assertTrue(warnings.messages.equals(List.of(SEASON_WARNING, WEATHER_WARNING)),
                    "Each broken adapter must emit its exact single WARN, got " + warnings.messages);
        }
        finally {
            logger.removeAppender(warnings);
            warnings.stop();
        }
        helper.succeed();
    }

    private static boolean absent(Branch branch) {
        return branch.preflight(false, ignored -> {
            throw new AssertionError("Absent host was inspected");
        }, WorldRuleAdapterGuardGameTests.class.getClassLoader()) == null;
    }

    private static boolean preflight(Branch branch, FixtureLoader loader) {
        return branch.preflight(true, hook -> loader.classes.get(hook.owner()), loader) != null;
    }

    private static Hook hook(List<Hook> hooks, String name) {
        return hooks.stream().filter(candidate -> candidate.name().equals(name)).findFirst().orElseThrow();
    }

    private static MethodNode member(ClassNode node, Hook hook) {
        return node.methods.stream().filter(method -> method.name.equals(hook.name())
                && method.desc.equals(hook.descriptor())).findFirst().orElseThrow();
    }

    private static Map<String, byte[]> mutate(Map<String, byte[]> original, Hook hook, Consumer<ClassNode> mutation) {
        var mutant = new HashMap<>(original);
        var node = new ClassNode(Opcodes.ASM9);
        new ClassReader(original.get(hook.owner())).accept(node, 0);
        mutation.accept(node);
        var writer = new ClassWriter(0);
        node.accept(writer);
        mutant.put(hook.owner(), writer.toByteArray());
        return mutant;
    }

    private static Map<String, byte[]> fixture(List<Hook> hooks) {
        Map<String, ClassWriter> writers = new HashMap<>();
        for (Hook hook : hooks) {
            ClassWriter writer = writers.computeIfAbsent(hook.owner(), WorldRuleAdapterGuardGameTests::fixtureClass);
            int access = Opcodes.ACC_PUBLIC | hook.required();
            if (hook.field()) {
                writer.visitField(access, hook.name(), hook.descriptor(), null, null).visitEnd();
                if (hook.name().equals("STARLIGHT_KEY")) {
                    MethodVisitor init = body(writer, Opcodes.ACC_STATIC, "<clinit>", "()V");
                    init.visitMethodInsn(Opcodes.INVOKESTATIC, Type.getInternalName(WorldRuleAdapterGuardGameTests.class),
                            "fixtureStarlightDimension", "()Lnet/minecraft/resources/ResourceKey;", false);
                    init.visitFieldInsn(Opcodes.PUTSTATIC, hook.owner(), hook.name(), hook.descriptor());
                    init.visitInsn(Opcodes.RETURN);
                    end(init);
                }
            }
            else {
                MethodVisitor method = body(writer, access, hook.name(), hook.descriptor());
                fixtureMethod(method, hook, hooks);
                end(method);
            }
        }
        Map<String, byte[]> classes = new HashMap<>();
        writers.forEach((name, writer) -> {
            writer.visitEnd();
            classes.put(name, writer.toByteArray());
        });
        return classes;
    }

    private static ClassWriter fixtureClass(String owner) {
        var writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V21, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, owner, null, "java/lang/Object", null);
        MethodVisitor init = body(writer, Opcodes.ACC_PUBLIC, "<init>", "()V");
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        init.visitInsn(Opcodes.RETURN);
        end(init);
        return writer;
    }

    private static MethodVisitor body(ClassWriter writer, int access, String name, String descriptor) {
        MethodVisitor method = writer.visitMethod(access, name, descriptor, null, null);
        method.visitCode();
        return method;
    }

    private static void end(MethodVisitor method) {
        method.visitMaxs(0, 0);
        method.visitEnd();
    }

    private static void fixtureMethod(MethodVisitor method, Hook hook, List<Hook> hooks) {
        if (hook.name().equals("getSaveDataLazy")) {
            String manager = hook(hooks, "getSolarTermsDay").owner();
            method.visitTypeInsn(Opcodes.NEW, manager);
            method.visitInsn(Opcodes.DUP);
            method.visitMethodInsn(Opcodes.INVOKESPECIAL, manager, "<init>", "()V", false);
            method.visitMethodInsn(Opcodes.INVOKESTATIC, "java/util/Optional", "of",
                    "(Ljava/lang/Object;)Ljava/util/Optional;", false);
            method.visitInsn(Opcodes.ARETURN);
            return;
        }
        if (hook.weatherStorage()) {
            Hook factory = hook(hooks, "factory");
            method.visitVarInsn(Opcodes.ALOAD, 0);
            method.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "net/minecraft/server/level/ServerLevel", "getDataStorage",
                    "()L" + WorldRuleAdapterHooks.STORAGE_OWNER + ";", false);
            method.visitVarInsn(Opcodes.ALOAD, 0);
            method.visitMethodInsn(Opcodes.INVOKESTATIC, factory.owner(), factory.name(), factory.descriptor(), false);
            method.visitLdcInsn(WorldRuleAdapterHooks.WEATHER_STORAGE_KEY);
            method.visitMethodInsn(Opcodes.INVOKEVIRTUAL, WorldRuleAdapterHooks.STORAGE_OWNER,
                    "computeIfAbsent", WorldRuleAdapterHooks.STORAGE_DESC, false);
            method.visitTypeInsn(Opcodes.CHECKCAST, Type.getReturnType(hook.descriptor()).getInternalName());
            method.visitInsn(Opcodes.ARETURN);
            return;
        }
        switch (Type.getReturnType(hook.descriptor()).getSort()) {
            case Type.VOID -> method.visitInsn(Opcodes.RETURN);
            case Type.BOOLEAN, Type.INT -> {
                boolean positive = hook.name().equals("isValidDimension") || hook.name().equals("getSolarTermLastingDays");
                method.visitInsn(positive ? Opcodes.ICONST_1 : Opcodes.ICONST_0);
                method.visitInsn(Opcodes.IRETURN);
            }
            default -> {
                method.visitInsn(Opcodes.ACONST_NULL);
                method.visitInsn(Opcodes.ARETURN);
            }
        }
    }

    // The fixture class loader calls this to initialize its public dimension field.
    public static ResourceKey<Level> fixtureStarlightDimension() {
        return ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("eternal_starlight", "starlight"));
    }

    private static final class FixtureLoader extends ClassLoader {
        private final Map<String, byte[]> classes;
        private int definitions;

        FixtureLoader(Map<String, byte[]> classes) {
            super(WorldRuleAdapterGuardGameTests.class.getClassLoader());
            this.classes = classes;
        }

        @Override
        protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            byte[] bytes = classes.get(name.replace('.', '/'));
            if (bytes == null) {
                return super.loadClass(name, resolve);
            }
            Class<?> loaded = findLoadedClass(name);
            if (loaded == null) {
                loaded = defineClass(name, bytes, 0, bytes.length);
                definitions++;
            }
            if (resolve) {
                resolveClass(loaded);
            }
            return loaded;
        }
    }

    private static final class Warnings extends AbstractAppender {
        private final List<String> messages = new ArrayList<>();

        Warnings() {
            super("twoh-world-rule-guard-test", null, null, false, Property.EMPTY_ARRAY);
        }

        @Override
        public void append(LogEvent event) {
            if (event.getLevel() == org.apache.logging.log4j.Level.WARN) {
                messages.add(event.getMessage().getFormattedMessage());
            }
        }
    }
}
