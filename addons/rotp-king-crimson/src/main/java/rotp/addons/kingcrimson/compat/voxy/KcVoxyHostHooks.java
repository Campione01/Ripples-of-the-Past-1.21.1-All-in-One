package rotp.addons.kingcrimson.compat.voxy;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

import com.google.gson.Gson;
import com.google.gson.annotations.SerializedName;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/** Reads the selected mods' class files before any mixins in a dependent group are selected. */
final class KcVoxyHostHooks {
    static final String FAR = "far-terrain";
    static final String TIMING = "render-timing";
    static final String PROBE = "depth-probe";
    static final String SHELL = "far-shell-depth";
    static final String COMBINED = "far-combined-depth";
    static final String PIPELINE = "me/cortex/voxy/client/core/IrisVoxyRenderPipeline";
    static final String SYSTEM = "me/cortex/voxy/client/core/IGetVoxyRenderSystem";
    static final String AFTER_OPAQUE = "(Lme/cortex/voxy/client/core/rendering/Viewport;I)V";
    static final String LOOK = "shader-pack-look";
    static final String LOADER = "me/cortex/voxy/client/core/gl/shader/ShaderLoader";
    static final String PARSE = "(Ljava/lang/String;)Ljava/lang/String;";
    static final String BUILDER = "me/cortex/voxy/client/core/gl/shader/Shader$Builder";
    static final String COMPILE = "()Lme/cortex/voxy/client/core/gl/shader/Shader;";
    static final String RENDER = "me/cortex/voxy/client/core/VoxyRenderSystem";
    static final String OPAQUE = "(Lme/cortex/voxy/client/core/rendering/Viewport;)V";
    static final String SODIUM = "net/caffeinemc/mods/sodium/client/render/chunk/DefaultChunkRenderer";
    static final String FRUSTUM = "net/caffeinemc/mods/sodium/client/render/viewport/frustum/SimpleFrustum";
    static final String IRIS = "net/irisshaders/iris/uniforms/CapturedRenderingState";
    static final String MATERIAL = "net/irisshaders/iris/shaderpack/materialmap/WorldRenderingSettings";
    static final String ENTITY_IDS = "()Lit/unimi/dsi/fastutil/objects/Object2IntFunction;";
    static final String OBSERVER = "rotp/core/api/client/render/ObserverWorldRenderPolicies";
    private static final String SUPPRESSES = "(Lrotp/core/api/client/render/ObserverWorldRenderPolicyProvider$Pass;)Z";
    private static final String MANIFEST = "/META-INF/hooks/rotp_kingcrimson.json";
    /** The mods the far terrain needs, besides King Crimson and the core. */
    static final List<String> HOSTS = List.of("voxy", "sodium");
    /** The separate add-on this support came from: it carries the same mixins. */
    static final String SEPARATE_ADDON = "rotp_kingcrimson_voxy";
    static final String SEPARATE_WARNING = "[rotp_kingcrimson] the separate King Crimson Voxy add-on ("
            + SEPARATE_ADDON + ") is installed, so King Crimson's own Voxy support stays off: remove that jar";
    private static final Map<String, Integer> ACCESS = Map.of("public", Opcodes.ACC_PUBLIC,
            "protected", Opcodes.ACC_PROTECTED, "private", Opcodes.ACC_PRIVATE,
            "static", Opcodes.ACC_STATIC, "final", Opcodes.ACC_FINAL);
    private static final Map<String, String> FAR_MIXINS = Map.of(
            "VoxyShaderLoaderMixin", LOADER, "VoxyShaderBuilderMixin", BUILDER,
            "SodiumChunkRendererMixin", SODIUM, "ObserverPoliciesMixin", OBSERVER,
            "VoxyDrawClampMixin", "me/cortex/voxy/client/core/rendering/section/backend/mdic/MDICSectionRenderer");

    private KcVoxyHostHooks() {}

    @FunctionalInterface
    interface Source {
        byte[] read(String modId, String entry) throws IOException;
    }

    record Routes(boolean installed, boolean far, boolean timing, boolean probe, boolean shell, boolean irisEntity, boolean combined,
            boolean chargeView) {
        static final Routes ABSENT = new Routes(false, false, false, false, false, false, false, false);

        boolean applies(String target, String mixin) {
            if (mixin.equals("SodiumFrustumMixin")) {
                return chargeView && FRUSTUM.equals(target);
            }
            if (mixin.equals("IrisEntityIdMixin")) {
                return irisEntity && IRIS.equals(target);
            }
            if (mixin.equals("IrisVoxyOpaqueMixin")) {
                return shell && PIPELINE.equals(target);
            }
            if (mixin.equals("VoxyRenderCountMixin")) {
                return timing && RENDER.equals(target);
            }
            return far && target.equals(FAR_MIXINS.get(mixin));
        }
    }

    record Problem(String branch, String owner, String method, String desc, String detail) {
        String message() {
            return "[rotp_kingcrimson] hook unavailable: " + branch + " -> " + owner
                    + (method == null ? "" : "#" + method + desc) + " (" + detail.replace('\r', ' ').replace('\n', ' ') + ")";
        }
    }

    /**
     * The routes the mixin plugin selects, from what the loader lists: {@code loaded} answers by mod id without loading
     * any class of the mod.
     */
    static Routes decide(boolean client, Predicate<String> loaded, boolean trace, boolean probe, Source source,
            Consumer<Problem> warn, Consumer<String> separate) {
        if (!client) {
            return Routes.ABSENT;
        }
        if (loaded.test(SEPARATE_ADDON)) {
            separate.accept(SEPARATE_WARNING);
            return Routes.ABSENT;
        }
        if (!HOSTS.stream().allMatch(loaded)) {
            return Routes.ABSENT;
        }
        return stage(loaded.test("iris"), trace, probe, source, warn);
    }

    static Routes stage(boolean iris, boolean trace, boolean probe, Source source, Consumer<Problem> warn) {
        Manifest manifest;
        try (InputStream stream = KcVoxyHostHooks.class.getResourceAsStream(MANIFEST)) {
            if (stream == null) {
                throw new IOException("missing bundled hook manifest");
            }
            manifest = new Gson().fromJson(new InputStreamReader(stream, StandardCharsets.UTF_8), Manifest.class);
            if (manifest.schema != 1) {
                throw new IOException("unsupported bundled hook manifest schema " + manifest.schema);
            }
        } catch (IOException | RuntimeException failure) {
            warn.accept(new Problem(FAR, LOADER, "parse", PARSE, failure.toString()));
            return new Routes(true, false, false, false, false, false, false, false);
        }

        ClassFiles files = new ClassFiles(source);
        boolean far = check(FAR, manifest, iris, files, warn);
        if (far && findMethod(files.get("jojo_ripples", OBSERVER), "suppresses", SUPPRESSES) == null) {
            warn.accept(new Problem(FAR, OBSERVER, "suppresses", SUPPRESSES, "observer terrain policy method"));
            far = false;
        }
        boolean timing = (trace || probe) && check(TIMING, manifest, iris, files, warn);
        boolean depth = probe && timing && check(PROBE, manifest, iris, files, warn);
        boolean shell = far && iris && check(SHELL, manifest, iris, files, warn);
        boolean combined = shell && check(COMBINED, manifest, iris, files, warn);
        boolean chargeView = far && check("far-charge-view", manifest, iris, files, warn);
        return new Routes(true, far, timing && (trace || depth), depth, shell, far && iris, combined, chargeView);
    }

    private static boolean check(String branch, Manifest manifest, boolean iris, ClassFiles files, Consumer<Problem> warn) {
        for (Host host : manifest.hosts) {
            for (Hook hook : host.hooks) {
                if (!branch.equals(hook.branch) || (hook.requiresIris && !iris)) {
                    continue;
                }
                Problem problem = hook.problem(host.modId, files);
                if (problem != null) {
                    warn.accept(problem);
                    return false;
                }
            }
        }
        return true;
    }

    private record Manifest(int schema, List<Host> hosts) {}
    private record Host(String modId, List<Hook> hooks) {}

    private record Hook(String branch, boolean requiresIris, String kind, @SerializedName("class") String owner, String method, String desc,
            List<Anchor> anchors, List<Member> members, List<String> supertypes) {
        private Problem problem(String modId, ClassFiles files) {
            ClassNode target = files.get(modId, owner);
            if (target == null) {
                return missing("class " + owner);
            }
            if (supertypes != null) {
                for (String type : supertypes) {
                    if (!files.hasSupertype(modId, target, type, new HashSet<>())) {
                        return missing("supertype " + type + " of class " + owner);
                    }
                }
            }
            MethodNode code = method == null ? null : findMethod(target, method, desc);
            if (method != null && code == null) {
                return missing("method " + method + desc);
            }
            if (kind.equals("mixin") && (code == null || code.instructions.size() == 0)) {
                return missing("method body");
            }
            int exit = owner.equals(LOADER) ? Opcodes.ARETURN
                    : (branch.equals(TIMING) || branch.equals(SHELL) && owner.equals(PIPELINE)) ? Opcodes.RETURN : -1;
            if (exit != -1 && firstOpcode(code, exit) == null) {
                return missing("RETURN injection point");
            }
            if (anchors != null) {
                for (Anchor anchor : anchors) {
                    if (!anchor.present(code)) {
                        return missing("anchor " + anchor.type + " " + anchor.owner + "#" + anchor.name + anchor.desc);
                    }
                }
            }
            if (members != null) {
                for (Member member : members) {
                    String problem = member.problem(files.get(modId, member.owner));
                    if (problem != null) {
                        return missing(problem);
                    }
                }
            }
            return null;
        }

        private Problem missing(String detail) {
            return new Problem(branch, owner, method, desc, detail);
        }
    }

    private static AbstractInsnNode firstOpcode(MethodNode method, int opcode) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn.getOpcode() == opcode) {
                return insn;
            }
        }
        return null;
    }

    private record Anchor(String type, String owner, String name, String desc) {
        boolean present(MethodNode method) {
            for (AbstractInsnNode insn : method.instructions) {
                if (type.equals("INVOKE") && insn instanceof MethodInsnNode call
                        && owner.equals(call.owner) && name.equals(call.name) && desc.equals(call.desc)) {
                    return true;
                }
                if (type.equals("FIELD") && insn instanceof FieldInsnNode field
                        && owner.equals(field.owner) && name.equals(field.name) && desc.equals(field.desc)) {
                    return true;
                }
            }
            return false;
        }
    }

    private record Member(String kind, String owner, String name, String desc, List<String> access) {
        String problem(ClassNode target) {
            String label = kind + " " + owner + "#" + name + desc;
            if (target == null) {
                return "class " + owner;
            }
            if (kind.equals("field")) {
                for (var field : target.fields) {
                    if (field.name.equals(name) && field.desc.equals(desc)) {
                        return accessProblem(label, field.access);
                    }
                }
            } else {
                MethodNode method = findMethod(target, name, desc);
                if (method != null) {
                    return accessProblem(label, method.access);
                }
            }
            return "missing " + label;
        }

        private String accessProblem(String label, int flags) {
            if (access == null) {
                return null;
            }
            for (String rule : access) {
                boolean forbidden = rule.startsWith("!");
                int mask = ACCESS.get(forbidden ? rule.substring(1) : rule);
                if (((flags & mask) != 0) == forbidden) {
                    return label + " access requires " + rule;
                }
            }
            return null;
        }
    }

    private static MethodNode findMethod(ClassNode target, String name, String desc) {
        if (target != null) {
            for (MethodNode candidate : target.methods) {
                if (candidate.name.equals(name) && candidate.desc.equals(desc)) {
                    return candidate;
                }
            }
        }
        return null;
    }

    private static final class ClassFiles {
        private final Source source;
        private final Map<Entry, Optional<ClassNode>> classes = new HashMap<>();

        private ClassFiles(Source source) {
            this.source = source;
        }

        private ClassNode get(String modId, String owner) {
            return classes.computeIfAbsent(new Entry(modId, owner), entry -> {
                byte[] bytes = read(entry.modId, entry.owner + ".class");
                if (bytes == null) {
                    return Optional.empty();
                }
                try {
                    ClassNode node = new ClassNode();
                    new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                    return entry.owner.equals(node.name) ? Optional.of(node) : Optional.empty();
                } catch (RuntimeException failure) {
                    return Optional.empty();
                }
            }).orElse(null);
        }

        private byte[] read(String modId, String path) {
            try {
                return source.read(modId, path);
            } catch (IOException | RuntimeException failure) {
                return null;
            }
        }

        private boolean hasSupertype(String modId, ClassNode node, String wanted, Set<String> seen) {
            if (node == null || !seen.add(node.name)) {
                return false;
            }
            if (wanted.equals(node.superName) || node.interfaces.contains(wanted)) {
                return get(modId, wanted) != null;
            }
            for (String parent : node.interfaces) {
                if (hasSupertype(modId, get(modId, parent), wanted, seen)) {
                    return true;
                }
            }
            return node.superName != null && !node.superName.equals("java/lang/Object")
                    && hasSupertype(modId, get(modId, node.superName), wanted, seen);
        }

        private record Entry(String modId, String owner) {}
    }
}
