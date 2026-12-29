package rotp.addons.kingcrimson.compat.voxy;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import com.mojang.logging.LogUtils;

/**
 * A Voxy update can keep every anchor and still change what the patched text relies on. A program that then fails to compile
 * or link is handed back to Voxy's original compile after restoring every source. A shader pack's far look is joined first
 * (KcVoxyShaderPatch.join). The traversal's optional prefetch uses the same path. If either fails, retry the patch alone.
 */
final class KcVoxyCompileGuard {
    private static final ThreadLocal<Boolean> INSIDE = ThreadLocal.withInitial(() -> false);
    /** Debug runs only (-Drotp.kcvoxy.dump=<folder>): every patched program's text as it goes to the driver. */
    private static final String DUMP = System.getProperty("rotp.kcvoxy.dump");
    private static int dumped;
    private static volatile Method compile;

    private KcVoxyCompileGuard() {}

    /** Null when the call should run as it is; otherwise the program it compiled. */
    static Object compile(Object builder, Map<Object, String> sources) {
        if (INSIDE.get() || !KcVoxyShaderPatch.patchedAny()) {
            return null;
        }
        Map<Object, String> restored = new HashMap<>();
        Map<Object, String> unjoined = new HashMap<>();
        Map<Object, String> joined = new HashMap<>();
        for (Map.Entry<Object, String> entry : sources.entrySet()) {
            String original = entry.getValue() == null ? null : KcVoxyShaderPatch.unpatch(entry.getValue());
            if (original != null) {
                restored.put(entry.getKey(), original);
                unjoined.put(entry.getKey(), entry.getValue());
            }
        }
        if (restored.isEmpty()) {
            return null;
        }
        if (!KcVoxyStatus.usable() || !KcVoxyShaderPatch.approved()) {
            sources.putAll(restored);
            return null;
        }
        try {
            Method method = compile;
            if (method == null || !method.getDeclaringClass().isInstance(builder)) {
                method = builder.getClass().getMethod("compile");
                if (!method.canAccess(builder)) {
                    throw new IllegalAccessException(method.toString());
                }
                compile = method;
            }
            boolean prefetch = false;
            for (Map.Entry<Object, String> entry : unjoined.entrySet()) {
                String optional = KcVoxyShaderPatch.prefetch(entry.getValue());
                if (optional != null) prefetch = true;
                else optional = KcVoxyShaderPatch.join(entry.getValue());
                if (optional != null) {
                    joined.put(entry.getKey(), optional);
                }
            }
            INSIDE.set(true);
            if (!joined.isEmpty()) {
                sources.putAll(joined);
                if (DUMP != null) {
                    dump(sources);
                }
                try {
                    return invoke(method, builder);
                } catch (RuntimeException failure) {
                    sources.putAll(unjoined);
                    if (prefetch) KcVoxyShaderPatch.disablePrefetch("compile failed: " + failure.getMessage());
                    else KcVoxyStatus.unavailable(problem(KcVoxyHostHooks.LOOK, "pack shader compile failed: " + failure.getMessage()));
                }
            }
            return invoke(method, builder);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            KcVoxyShaderPatch.reject(problem(KcVoxyHostHooks.FAR, "patched shader compile failed: " + failure));
            return null;
        } finally {
            try {
                sources.putAll(KcVoxyStatus.usable() ? unjoined : restored);
            } finally {
                INSIDE.remove();
            }
        }
    }

    private static KcVoxyHostHooks.Problem problem(String branch, String detail) {
        return new KcVoxyHostHooks.Problem(branch, KcVoxyHostHooks.BUILDER, "compile", KcVoxyHostHooks.COMPILE, detail);
    }

    private static void dump(Map<Object, String> sources) {
        try {
            java.nio.file.Path folder = java.nio.file.Path.of(DUMP);
            java.nio.file.Files.createDirectories(folder);
            int program = ++dumped;
            for (Map.Entry<Object, String> entry : sources.entrySet()) {
                java.nio.file.Files.writeString(folder.resolve(String.format("%03d-%s.glsl", program, entry.getKey())), entry.getValue());
            }
        } catch (java.io.IOException | RuntimeException failure) {
            LogUtils.getLogger().info("King Crimson Voxy far terrain: dump failed: {}", failure.toString());
        }
    }

    private static Object invoke(Method method, Object builder) throws IllegalAccessException {
        try {
            Object program = Objects.requireNonNull(method.invoke(builder), "Voxy returned no program");
            KcVoxyShaderPatch.compiledPatch();
            return program;
        } catch (InvocationTargetException wrapped) {
            if (wrapped.getCause() instanceof RuntimeException failure) {
                throw failure;
            }
            if (wrapped.getCause() instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException(wrapped.getCause());
        }
    }
}
