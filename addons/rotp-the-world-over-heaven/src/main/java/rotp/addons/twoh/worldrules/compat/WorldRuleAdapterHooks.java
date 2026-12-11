package rotp.addons.twoh.worldrules.compat;

import com.mojang.logging.LogUtils;
import net.neoforged.fml.ModList;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.io.IOException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class WorldRuleAdapterHooks {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final String WEATHER_STORAGE_KEY = "weathers";
    static final String STORAGE_OWNER = "net/minecraft/world/level/storage/DimensionDataStorage";
    static final String STORAGE_DESC =
            "(Lnet/minecraft/world/level/saveddata/SavedData$Factory;Ljava/lang/String;)"
                    + "Lnet/minecraft/world/level/saveddata/SavedData;";

    private WorldRuleAdapterHooks() {}

    static Hook method(String mod, String owner, String name, String descriptor, boolean isStatic) {
        return new Hook(mod, owner, name, descriptor, isStatic ? Opcodes.ACC_STATIC : 0,
                isStatic ? 0 : Opcodes.ACC_STATIC, false, false);
    }

    static Hook field(String mod, String owner, String name, String descriptor, boolean staticFinal) {
        return new Hook(mod, owner, name, descriptor, staticFinal ? Opcodes.ACC_STATIC | Opcodes.ACC_FINAL : 0,
                staticFinal ? 0 : Opcodes.ACC_STATIC, true, false);
    }

    record Hook(String mod, String owner, String name, String descriptor, int required, int excluded,
            boolean field, boolean weatherStorage) {
        Hook checkWeatherStorage() {
            return new Hook(mod, owner, name, descriptor, required, excluded, field, true);
        }

        String label() {
            return owner + "#" + name + descriptor;
        }

        boolean matches(int access) {
            int expected = required | Opcodes.ACC_PUBLIC;
            return (access & expected) == expected && (access & excluded) == 0;
        }
    }

    interface ClassBytes {
        @Nullable byte[] read(Hook hook) throws IOException;
    }

    static void verify(List<Hook> hooks, ClassBytes classBytes) {
        Map<String, ClassNode> classes = new HashMap<>();
        for (Hook hook : hooks) {
            ClassNode owner = classes.get(hook.owner());
            if (owner == null) {
                owner = read(hook, classBytes);
                classes.put(hook.owner(), owner);
            }
            if (!hook.owner().equals(owner.name) || (owner.access & Opcodes.ACC_PUBLIC) == 0) {
                throw new HookFailure(hook, "public class " + hook.owner());
            }
            if (hook.field()) {
                if (owner.fields.stream().noneMatch(field -> field.name.equals(hook.name())
                        && field.desc.equals(hook.descriptor()) && hook.matches(field.access))) {
                    throw new HookFailure(hook, "missing field or access flags");
                }
                continue;
            }
            MethodNode method = owner.methods.stream().filter(candidate -> candidate.name.equals(hook.name())
                    && candidate.desc.equals(hook.descriptor()) && hook.matches(candidate.access))
                    .findFirst().orElseThrow(() -> new HookFailure(hook, "missing method or access flags"));
            if (hook.weatherStorage()) {
                String problem = weatherStorageProblem(method);
                if (problem != null) {
                    throw new HookFailure(hook, problem);
                }
            }
        }
    }

    private static ClassNode read(Hook hook, ClassBytes classBytes) {
        try {
            byte[] bytes = classBytes.read(hook);
            if (bytes == null) {
                throw new HookFailure(hook, "class " + hook.owner());
            }
            ClassNode owner = new ClassNode(Opcodes.ASM9);
            new ClassReader(bytes).accept(owner, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return owner;
        }
        catch (IOException | IllegalArgumentException | IndexOutOfBoundsException e) {
            throw new HookFailure(hook, "unreadable class " + hook.owner(), e);
        }
    }

    @Nullable
    private static String weatherStorageProblem(MethodNode method) {
        boolean key = false;
        boolean factory = false;
        boolean lookup = false;
        for (AbstractInsnNode instruction : method.instructions) {
            if (instruction instanceof LdcInsnNode ldc && WEATHER_STORAGE_KEY.equals(ldc.cst)) {
                key = true;
            }
            if (instruction instanceof MethodInsnNode call) {
                if (call.getOpcode() == Opcodes.INVOKESTATIC && "cn/leolezury/eternalstarlight/common/weather/Weathers".equals(call.owner)
                        && "factory".equals(call.name)
                        && "(Lnet/minecraft/server/level/ServerLevel;)Lnet/minecraft/world/level/saveddata/SavedData$Factory;"
                                .equals(call.desc)) {
                    factory = true;
                }
                if (call.getOpcode() == Opcodes.INVOKEVIRTUAL && STORAGE_OWNER.equals(call.owner)
                        && "computeIfAbsent".equals(call.name) && STORAGE_DESC.equals(call.desc)) {
                    lookup = true;
                }
            }
        }
        if (!key) {
            return "missing SavedData key " + WEATHER_STORAGE_KEY;
        }
        if (!factory) {
            return "missing Weathers.factory call";
        }
        return lookup ? null : "missing DimensionDataStorage.computeIfAbsent call";
    }

    @Nullable
    static byte[] classBytes(ModList mods, Hook hook) throws IOException {
        var file = mods.getModFileById(hook.mod());
        if (file == null) {
            return null;
        }
        Path path = file.getFile().findResource(hook.owner() + ".class");
        return path != null && Files.isRegularFile(path) ? Files.readAllBytes(path) : null;
    }

    static final class Branch {
        private final String name;
        private final String optionalMod;
        private final List<Hook> hooks;
        private boolean checked;
        private boolean failureReported;
        @Nullable
        private Bindings bindings;

        Branch(String name, String optionalMod, List<Hook> hooks) {
            this.name = name;
            this.optionalMod = optionalMod;
            this.hooks = List.copyOf(hooks);
        }

        @Nullable
        synchronized Bindings bindings() {
            if (checked) {
                return bindings;
            }
            ModList mods = ModList.get();
            return mods == null ? null : preflight(mods.isLoaded(optionalMod), hook -> classBytes(mods, hook),
                    WorldRuleAdapterHooks.class.getClassLoader());
        }

        @Nullable
        synchronized Bindings preflight(boolean present, ClassBytes classBytes, ClassLoader loader) {
            if (checked) {
                return bindings;
            }
            checked = true;
            if (present) {
                try {
                    verify(hooks, classBytes);
                    bindings = new Bindings(hooks, loader);
                }
                catch (HookFailure failure) {
                    disable(failure);
                }
            }
            return bindings;
        }

        synchronized void disable(HookFailure failure) {
            if (!failureReported) {
                bindings = null;
                failureReported = true;
                LOGGER.warn("[rotp_twoh] hook unavailable: {} -> {} ({})",
                        name, failure.hook.label(), failure.getMessage());
            }
        }

    }

    static final class Bindings {
        private final Map<Hook, MethodHandle> handles = new HashMap<>();

        Bindings(List<Hook> hooks) {
            this(hooks, WorldRuleAdapterHooks.class.getClassLoader());
        }

        Bindings(List<Hook> hooks, ClassLoader loader) {
            for (Hook hook : hooks) {
                handles.put(hook, bind(hook, loader));
            }
        }

        private static MethodHandle bind(Hook hook, ClassLoader loader) {
            try {
                var lookup = MethodHandles.publicLookup();
                Class<?> owner = Class.forName(hook.owner().replace('/', '.'), false, loader);
                boolean isStatic = (hook.required() & Opcodes.ACC_STATIC) != 0;
                if (hook.field()) {
                    Class<?> type = MethodType.fromMethodDescriptorString("()" + hook.descriptor(), loader)
                            .returnType();
                    return isStatic ? lookup.findStaticGetter(owner, hook.name(), type)
                            : lookup.findGetter(owner, hook.name(), type);
                }
                MethodType type = MethodType.fromMethodDescriptorString(hook.descriptor(), loader);
                return isStatic ? lookup.findStatic(owner, hook.name(), type)
                        : lookup.findVirtual(owner, hook.name(), type);
            }
            catch (ReflectiveOperationException | LinkageError | IllegalArgumentException | TypeNotPresentException e) {
                throw new HookFailure(hook, "public member could not be linked", e);
            }
        }

        Object call(Hook hook, Object... arguments) {
            try {
                return handles.get(hook).invokeWithArguments(arguments);
            }
            catch (Throwable failure) {
                if (failure instanceof VirtualMachineError fatal) {
                    throw fatal;
                }
                if (failure instanceof ThreadDeath fatal) {
                    throw fatal;
                }
                throw new HookFailure(hook, "invocation failed (" + failure.getClass().getSimpleName() + ")", failure);
            }
        }

        boolean acceptsReceiver(Hook hook, @Nullable Object receiver) {
            return handles.get(hook).type().parameterType(0).isInstance(receiver);
        }
    }

    static final class HookFailure extends IllegalStateException {
        private final Hook hook;

        HookFailure(Hook hook, String message) {
            this(hook, message, null);
        }

        HookFailure(Hook hook, String message, @Nullable Throwable cause) {
            super(message, cause);
            this.hook = hook;
        }
    }
}
