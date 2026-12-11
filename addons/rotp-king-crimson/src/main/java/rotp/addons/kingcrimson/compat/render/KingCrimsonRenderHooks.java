package rotp.addons.kingcrimson.compat.render;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import com.mojang.logging.LogUtils;
import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.slf4j.Logger;

public final class KingCrimsonRenderHooks {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String IRIS_BRANCH = "iris-void-depth";
    private static final String IRIS_PIPELINE = "net/irisshaders/iris/pipeline/IrisRenderingPipeline";
    private static final String IRIS_FINALIZE = "finalizeLevelRendering()V";
    private static final String IRIS_COMPOSITE = "net/irisshaders/iris/pipeline/CompositeRenderer";
    private static final String AR_BRANCH = "accelerated-rendering-diagnostics";
    private static final String AR_FEATURES = "com/github/argon4w/acceleratedrendering/features/";
    public static final String AR_ENTITY = AR_FEATURES + "entities/AcceleratedEntityRenderingFeature";
    public static final String AR_ITEM = AR_FEATURES + "items/AcceleratedItemRenderingFeature";
    public static final String AR_TEXT = AR_FEATURES + "text/AcceleratedTextRenderingFeature";
    public static final String AR_STACK = "PIPELINE_CONTROLLER_STACK";
    public static final String AR_ACCELERATED = "shouldUseAcceleratedPipeline";
    private static final String STACK_DESC = "Ljava/util/Deque;";
    private static final String ACCELERATED_DESC = "()Z";

    private KingCrimsonRenderHooks() {}

    public static boolean irisCompositeAvailable() {
        return IrisComposite.AVAILABLE;
    }

    public static AcceleratedStackOwners acceleratedStackOwners() {
        return AcceleratedDiagnostics.STACK_OWNERS;
    }

    public static void reportAcceleratedReadFailure(Throwable failure) {
        unavailable(LOGGER::warn, AR_BRANCH, AR_ENTITY, AR_ACCELERATED + ACCELERATED_DESC,
                "could not link or read diagnostics: " + failure.getClass().getSimpleName());
    }

    static boolean checkIris(HostClasses host, Consumer<String> warn) {
        if (host == null) return false;
        ClassNode node = read(host, IRIS_PIPELINE);
        if (node == null) {
            return unavailable(warn, IRIS_BRANCH, IRIS_PIPELINE, IRIS_FINALIZE, "class " + IRIS_PIPELINE);
        }
        MethodNode finalizeLevel = method(node, "finalizeLevelRendering", "()V");
        if (finalizeLevel == null) {
            return unavailable(warn, IRIS_BRANCH, IRIS_PIPELINE, IRIS_FINALIZE, "missing method " + IRIS_FINALIZE);
        }
        if ((finalizeLevel.access & (Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC)) != Opcodes.ACC_PUBLIC) {
            return unavailable(warn, IRIS_BRANCH, IRIS_PIPELINE, IRIS_FINALIZE, "method must be public and non-static");
        }
        // The HEAD injection rewrites depth before this method submits the world composites.
        for (var instruction : finalizeLevel.instructions) {
            if (instruction instanceof MethodInsnNode call && call.owner.equals(IRIS_COMPOSITE)
                    && call.name.equals("renderAll") && call.desc.equals("()V")) {
                return true;
            }
        }
        return unavailable(warn, IRIS_BRANCH, IRIS_PIPELINE, IRIS_FINALIZE,
                "missing anchor INVOKE " + IRIS_COMPOSITE + "#renderAll()V");
    }

    static AcceleratedStackOwners checkAcceleratedRendering(HostClasses host, Consumer<String> warn) {
        if (host == null) return null;
        var owners = new ArrayList<String>(3);
        for (String owner : List.of(AR_ENTITY, AR_ITEM, AR_TEXT)) {
            ClassNode feature = read(host, owner);
            if (feature == null) {
                unavailable(warn, AR_BRANCH, owner, "", "class " + owner);
                return null;
            }
            StackField field = findStack(host, feature, new HashSet<>());
            if (field == null || (field.access() & Opcodes.ACC_STATIC) == 0) {
                unavailable(warn, AR_BRANCH, owner, AR_STACK + STACK_DESC,
                        "missing static field " + AR_STACK + ":" + STACK_DESC);
                return null;
            }
            if (owner.equals(AR_ENTITY)) {
                MethodNode accelerated = method(feature, AR_ACCELERATED, ACCELERATED_DESC);
                if (accelerated == null || (accelerated.access & Opcodes.ACC_STATIC) == 0) {
                    unavailable(warn, AR_BRANCH, owner, AR_ACCELERATED + ACCELERATED_DESC,
                            "missing static method " + AR_ACCELERATED + ACCELERATED_DESC);
                    return null;
                }
            }
            owners.add(field.owner());
        }
        return new AcceleratedStackOwners(owners.get(0), owners.get(1), owners.get(2));
    }

    private static StackField findStack(HostClasses host, ClassNode node, Set<String> seen) {
        if (node == null || !seen.add(node.name)) return null;
        for (var field : node.fields) {
            if (field.name.equals(AR_STACK) && field.desc.equals(STACK_DESC)) {
                return new StackField(node.name, field.access);
            }
        }
        for (String parent : node.interfaces) {
            StackField field = findStack(host, read(host, parent), seen);
            if (field != null) return field;
        }
        return node.superName == null ? null : findStack(host, read(host, node.superName), seen);
    }

    private static MethodNode method(ClassNode node, String name, String desc) {
        for (MethodNode method : node.methods) {
            if (method.name.equals(name) && method.desc.equals(desc)) return method;
        }
        return null;
    }

    private static ClassNode read(HostClasses host, String owner) {
        try (InputStream input = host.open(owner + ".class")) {
            if (input == null) return null;
            ClassNode node = new ClassNode();
            new ClassReader(input).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return owner.equals(node.name) ? node : null;
        } catch (IOException | RuntimeException | LinkageError failure) {
            return null;
        }
    }

    private static HostClasses loadedHost(String modId) {
        LoadingModList mods = LoadingModList.get();
        if (mods == null) return null;
        var info = mods.getModFileById(modId);
        // Read the selected mod file directly, before Mixin or the class loader can transform its bytes.
        return info == null ? null : entry -> Files.newInputStream(info.getFile().findResource(entry));
    }

    private static boolean unavailable(Consumer<String> warn, String branch, String owner, String symbol, String reason) {
        String target = symbol.isEmpty() ? owner : owner + "#" + symbol;
        warn.accept("[rotp_kingcrimson] hook unavailable: " + branch + " -> " + target + " (" + reason + ")");
        return false;
    }

    @FunctionalInterface
    interface HostClasses {
        InputStream open(String entry) throws IOException;
    }

    public record AcceleratedStackOwners(String entity, String item, String text) {}

    private record StackField(String owner, int access) {}

    private static final class IrisComposite {
        private static final boolean AVAILABLE = checkIris(loadedHost("iris"), LOGGER::warn);
    }

    private static final class AcceleratedDiagnostics {
        private static final AcceleratedStackOwners STACK_OWNERS =
                checkAcceleratedRendering(loadedHost("acceleratedrendering"), LOGGER::warn);
    }
}
