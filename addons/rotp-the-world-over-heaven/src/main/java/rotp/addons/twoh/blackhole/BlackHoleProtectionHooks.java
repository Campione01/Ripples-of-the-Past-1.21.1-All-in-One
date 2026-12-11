package rotp.addons.twoh.blackhole;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;

/** Checks the packaged hook manifest against the class bytes selected by the loader. */
final class BlackHoleProtectionHooks {
    private static final String MANIFEST = "/META-INF/hooks/rotp_twoh.json";

    private BlackHoleProtectionHooks() {}

    @FunctionalInterface
    interface ClassBytes {
        byte[] read(String owner) throws IOException;
    }

    static final class Gate {
        private final String branch;
        private final String target;
        private final Consumer<String> warn;
        private final Set<String> warned = new HashSet<>();
        private final boolean installed;
        private final boolean available;

        private Gate(String branch, String target, Consumer<String> warn, boolean installed, boolean available) {
            this.branch = branch;
            this.target = target;
            this.warn = warn;
            this.installed = installed;
            this.available = available;
        }

        boolean installed() {
            return installed;
        }

        boolean available() {
            return available;
        }

        synchronized boolean reject(String reason) {
            if (warned.add(reason)) {
                warn.accept(warning(branch, target, reason));
            }
            return false;
        }
    }

    static Gate inspect(String mod, String branch, ClassBytes source, Consumer<String> warn) {
        if (source == null) {
            return new Gate(branch, "", warn, false, true);
        }
        String target = mod + "#" + MANIFEST;
        try {
            JsonObject host = null;
            for (var value : Manifest.ROOT.getAsJsonArray("hosts")) {
                var entry = value.getAsJsonObject();
                if (text(entry, "modId").equals(mod)) {
                    host = entry;
                    break;
                }
            }
            if (host != null) {
                var shapes = new Classes(source);
                boolean found = false;
                for (var value : host.getAsJsonArray("hooks")) {
                    var hook = value.getAsJsonObject();
                    if (!text(hook, "branch").equals(branch)) {
                        continue;
                    }
                    String method = text(hook, "method");
                    String desc = text(hook, "desc");
                    String owner = text(hook, "class");
                    String hookTarget = owner.replace('/', '.') + "#" + method + desc;
                    if (!found) {
                        target = hookTarget;
                        found = true;
                    }
                    String missing = missingHook(shapes, hook, owner, method, desc);
                    if (missing != null) {
                        return unavailable(branch, hookTarget, missing, warn);
                    }
                }
                if (found) {
                    return new Gate(branch, target, warn, true, true);
                }
            }
            return unavailable(branch, target, "missing manifest branch", warn);
        }
        catch (IOException | RuntimeException failure) {
            return unavailable(branch, target, "unreadable hook shape: " + failure.getClass().getSimpleName(), warn);
        }
    }

    private static Gate unavailable(String branch, String target, String reason, Consumer<String> warn) {
        var gate = new Gate(branch, target, warn, true, false);
        gate.reject(reason);
        return gate;
    }

    private static String warning(String branch, String target, String reason) {
        return "[rotp_twoh] hook unavailable: " + branch + " -> " + target + " (" + reason + ")";
    }

    private static String missingHook(Classes classes, JsonObject hook, String owner, String name, String desc)
            throws IOException {
        var target = classes.get(owner);
        if (target == null) {
            return "missing class " + owner;
        }
        var method = target.methods.stream()
                .filter(m -> m.name.equals(name) && m.desc.equals(desc)).findFirst().orElse(null);
        if (method == null) {
            return "missing method " + name + desc;
        }
        for (var value : array(hook, "anchors")) {
            var anchor = value.getAsJsonObject();
            boolean found = false;
            for (AbstractInsnNode insn : method.instructions) {
                if (matches(anchor, insn)) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                String kind = text(anchor, "type");
                String label = kind.equals("LDC") ? text(anchor, "desc")
                        : text(anchor, "owner") + "#" + text(anchor, "name") + text(anchor, "desc");
                return "missing anchor " + kind + " " + label;
            }
        }
        for (var value : array(hook, "members")) {
            var member = value.getAsJsonObject();
            String missing = missingMember(classes, member);
            if (missing != null) {
                return missing;
            }
        }
        return null;
    }

    private static boolean matches(JsonObject anchor, AbstractInsnNode insn) {
        String kind = text(anchor, "type");
        if (kind.equals("LDC")) {
            return insn instanceof LdcInsnNode literal && text(anchor, "desc").equals(literal.cst);
        }
        String owner = text(anchor, "owner");
        String name = text(anchor, "name");
        String desc = text(anchor, "desc");
        return switch (kind) {
            case "INVOKE" -> insn instanceof MethodInsnNode call
                    && owner.equals(call.owner) && name.equals(call.name) && desc.equals(call.desc);
            case "FIELD" -> insn instanceof FieldInsnNode field
                    && owner.equals(field.owner) && name.equals(field.name) && desc.equals(field.desc);
            default -> throw new IllegalStateException("Unsupported anchor: " + kind);
        };
    }

    private static String missingMember(Classes classes, JsonObject member) throws IOException {
        String owner = text(member, "owner");
        String name = text(member, "name");
        String desc = text(member, "desc");
        String kind = text(member, "kind");
        var shape = classes.get(owner);
        Integer access = shape == null ? null : switch (kind) {
            case "method" -> shape.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc))
                    .map(m -> m.access).findFirst().orElse(null);
            case "field" -> shape.fields.stream().filter(f -> f.name.equals(name) && f.desc.equals(desc))
                    .map(f -> f.access).findFirst().orElse(null);
            default -> throw new IllegalStateException("Unsupported member: " + kind);
        };
        String target = kind + " " + owner + "#" + name + desc;
        if (access == null) {
            return "missing member " + target;
        }
        for (var value : array(member, "access")) {
            String flag = value.getAsString();
            boolean expected = !flag.startsWith("!");
            int mask = switch (expected ? flag : flag.substring(1)) {
                case "public" -> Opcodes.ACC_PUBLIC;
                case "protected" -> Opcodes.ACC_PROTECTED;
                case "private" -> Opcodes.ACC_PRIVATE;
                case "static" -> Opcodes.ACC_STATIC;
                case "final" -> Opcodes.ACC_FINAL;
                default -> throw new IllegalStateException("Unsupported access: " + flag);
            };
            if (((access & mask) != 0) != expected) {
                return target + " access requires " + flag;
            }
        }
        return null;
    }

    private static JsonArray array(JsonObject value, String key) {
        return value.has(key) ? value.getAsJsonArray(key) : new JsonArray();
    }

    private static String text(JsonObject value, String key) {
        if (!value.has(key)) {
            throw new IllegalStateException("Missing manifest property: " + key);
        }
        return value.get(key).getAsString();
    }

    private static final class Manifest {
        private static final JsonObject ROOT = read();

        private static JsonObject read() {
            var stream = BlackHoleProtectionHooks.class.getResourceAsStream(MANIFEST);
            if (stream != null) {
                try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                    return JsonParser.parseReader(reader).getAsJsonObject();
                }
                catch (IOException | RuntimeException ignored) {
                    // Report a missing branch through the same diagnostic as an absent file.
                }
            }
            return JsonParser.parseString("{\"hosts\":[]}").getAsJsonObject();
        }
    }

    private record Classes(ClassBytes source, Map<String, ClassNode> nodes) {
        private Classes(ClassBytes source) {
            this(source, new HashMap<>());
        }

        ClassNode get(String owner) throws IOException {
            var node = nodes.get(owner);
            if (node == null) {
                byte[] data = source.read(owner);
                if (data == null) {
                    return null;
                }
                node = new ClassNode();
                new ClassReader(data).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                if (!owner.equals(node.name)) {
                    return null;
                }
                nodes.put(owner, node);
            }
            return node;
        }
    }
}
