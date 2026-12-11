package rotp.addons.maidinheaven.compat.tlm.hooks;

import com.google.gson.annotations.SerializedName;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.MultiANewArrayInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** Checks the declared host hooks from class bytes before loading compatibility classes. */
public final class TlmHookChecks {
    private TlmHookChecks() {}

    public record Hook(String branch, String kind, @SerializedName("class") String owner,
                       String method, String desc, List<Anchor> anchors, List<Member> members) {
        public Hook {
            anchors = anchors == null ? List.of() : List.copyOf(anchors);
            members = members == null ? List.of() : List.copyOf(members);
        }
    }

    public record Anchor(String type, String owner, String name, String desc) {
        public Anchor {
            if ("NEW".equals(type) || "TYPE".equals(type)) {
                owner = owner == null || owner.isEmpty() ? desc : owner;
                name = name == null || name.isEmpty() ? null : name;
            }
        }
    }

    public record Member(String kind, String owner, String name, String desc, List<String> access) {
        public Member {
            access = access == null ? List.of() : List.copyOf(access);
        }
    }

    public record Missing(String owner, String method, String desc, String reason) {
        public String warning(String branch) {
            return "[rotp_maid_in_heaven] hook unavailable: " + branch + " -> "
                    + owner + "#" + method + desc + " (" + reason + ")";
        }
    }

    /** The source accepts internal class names and returns null when their bytes are absent. */
    public static Map<String, Missing> check(List<Hook> hooks, Function<String, byte[]> source) {
        Resolver resolver = new Resolver(source);
        Map<String, Missing> failures = new LinkedHashMap<>();
        for (Hook hook : hooks) {
            if (failures.containsKey(hook.branch())) {
                continue;
            }
            String reason;
            try {
                reason = checkHook(hook, resolver);
            }
            catch (UnreadableClass e) {
                reason = e.getMessage();
            }
            if (reason != null) {
                failures.put(hook.branch(), new Missing(hook.owner(),
                        hook.method() == null ? "<class>" : hook.method(),
                        hook.method() == null ? "()V" : hook.desc(), reason));
            }
        }
        return Collections.unmodifiableMap(failures);
    }

    private static String checkHook(Hook hook, Resolver resolver) {
        ClassNode target = resolver.find(hook.owner());
        if (target == null) {
            return "missing class " + hook.owner();
        }
        if (hook.method() != null) {
            MethodNode method = declaredMethod(target, hook.method(), hook.desc());
            if (method == null) {
                List<String> descriptors = target.methods.stream().filter(candidate -> candidate.name.equals(hook.method()))
                        .map(candidate -> candidate.desc).sorted().toList();
                String found = descriptors.isEmpty() ? "" : " (found " + String.join(", ", descriptors) + ")";
                return "missing method " + hook.method() + hook.desc() + found;
            }
            if (!hook.anchors().isEmpty() && method.instructions.size() == 0) {
                return "method has no Code attribute";
            }
            for (Anchor anchor : hook.anchors()) {
                if (!containsAnchor(method, anchor)) {
                    return "missing anchor " + anchorLabel(anchor);
                }
            }
        }
        boolean inherit = !"mixin".equals(hook.kind());
        for (Member member : hook.members()) {
            String problem = memberProblem(member, resolver, inherit);
            if (problem != null) {
                return problem;
            }
        }
        return null;
    }

    private static MethodNode declaredMethod(ClassNode owner, String name, String desc) {
        for (MethodNode method : owner.methods) {
            if (method.name.equals(name) && method.desc.equals(desc)) {
                return method;
            }
        }
        return null;
    }

    private static String memberProblem(Member member, Resolver resolver, boolean inherit) {
        Integer access = switch (member.kind()) {
            case "field" -> resolver.fieldAccess(member, member.owner(), inherit, new HashSet<>());
            case "method" -> resolver.methodAccess(member, inherit);
            default -> null;
        };
        String detail = member.kind() + " " + member.owner() + "#" + member.name() + member.desc();
        if (access == null) {
            return "missing " + detail;
        }
        for (String requirement : member.access()) {
            boolean required = !requirement.startsWith("!");
            String flag = required ? requirement : requirement.substring(1);
            int bit = switch (flag) {
                case "public" -> Opcodes.ACC_PUBLIC;
                case "protected" -> Opcodes.ACC_PROTECTED;
                case "private" -> Opcodes.ACC_PRIVATE;
                case "static" -> Opcodes.ACC_STATIC;
                case "final" -> Opcodes.ACC_FINAL;
                default -> 0;
            };
            if (bit == 0 || required != ((access & bit) != 0)) {
                return detail + " access requires " + requirement;
            }
        }
        return null;
    }

    private static String anchorLabel(Anchor anchor) {
        if ("NEW".equals(anchor.type()) || "TYPE".equals(anchor.type())) {
            return (anchor.name() == null ? anchor.type() : anchor.name()) + " " + anchor.owner();
        }
        return anchor.type() + " " + anchor.owner() + "#" + anchor.name() + anchor.desc();
    }

    private static boolean containsAnchor(MethodNode method, Anchor anchor) {
        for (AbstractInsnNode instruction : method.instructions) {
            boolean matches = switch (anchor.type()) {
                case "INVOKE" -> instruction instanceof MethodInsnNode call
                        && matchesReference(anchor, call.owner, call.name, call.desc);
                case "FIELD" -> instruction instanceof FieldInsnNode field
                        && matchesReference(anchor, field.owner, field.name, field.desc);
                case "NEW" -> instruction instanceof TypeInsnNode type && type.getOpcode() == Opcodes.NEW
                        && matchesType(anchor, "NEW", type.desc);
                case "TYPE" -> switch (instruction.getOpcode()) {
                    case Opcodes.ANEWARRAY -> matchesType(anchor, "ANEWARRAY", ((TypeInsnNode) instruction).desc);
                    case Opcodes.CHECKCAST -> matchesType(anchor, "CHECKCAST", ((TypeInsnNode) instruction).desc);
                    case Opcodes.INSTANCEOF -> matchesType(anchor, "INSTANCEOF", ((TypeInsnNode) instruction).desc);
                    case Opcodes.MULTIANEWARRAY -> matchesType(anchor, "MULTIANEWARRAY",
                            ((MultiANewArrayInsnNode) instruction).desc);
                    default -> false;
                };
                default -> false;
            };
            if (matches) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesReference(Anchor anchor, String owner, String name, String desc) {
        return owner.equals(anchor.owner()) && name.equals(anchor.name()) && desc.equals(anchor.desc());
    }

    private static boolean matchesType(Anchor anchor, String opcode, String owner) {
        return owner.equals(anchor.owner()) && (anchor.name() == null || opcode.equals(anchor.name()));
    }

    private static final class Resolver {
        private final Function<String, byte[]> source;
        private final Map<String, ClassNode> classes = new HashMap<>();

        private Resolver(Function<String, byte[]> source) {
            this.source = source;
        }

        private ClassNode find(String owner) {
            if (owner == null) {
                return null;
            }
            if (!classes.containsKey(owner)) {
                classes.put(owner, read(owner));
            }
            return classes.get(owner);
        }

        private ClassNode read(String owner) {
            ClassNode parsed;
            try {
                byte[] bytes = source.apply(owner);
                if (bytes == null) {
                    return null;
                }
                parsed = new ClassNode(Opcodes.ASM9);
                new ClassReader(bytes).accept(parsed, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            }
            catch (RuntimeException e) {
                throw new UnreadableClass("unreadable class " + owner, e);
            }
            if (!owner.equals(parsed.name)) {
                throw new UnreadableClass("class declares " + parsed.name + ", expected " + owner, null);
            }
            return parsed;
        }

        private Integer methodAccess(Member member, boolean inherit) {
            ClassNode current = find(member.owner());
            Set<String> visited = new HashSet<>();
            ArrayDeque<String> interfaces = new ArrayDeque<>();
            while (current != null && visited.add(current.name)) {
                MethodNode method = declaredMethod(current, member.name(), member.desc());
                if (method != null && (current.name.equals(member.owner()) || (method.access & Opcodes.ACC_PRIVATE) == 0)) {
                    return method.access;
                }
                if (!inherit || "<init>".equals(member.name()) || "<clinit>".equals(member.name())) {
                    return null;
                }
                interfaces.addAll(current.interfaces);
                current = find(current.superName);
            }
            while (!interfaces.isEmpty()) {
                String name = interfaces.removeFirst();
                if (!visited.add(name)) {
                    continue;
                }
                ClassNode parent = find(name);
                if (parent != null) {
                    MethodNode method = declaredMethod(parent, member.name(), member.desc());
                    if (method != null && (method.access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC)) == 0) {
                        return method.access;
                    }
                    interfaces.addAll(parent.interfaces);
                }
            }
            return null;
        }

        private Integer fieldAccess(Member member, String owner, boolean inherit, Set<String> visited) {
            if (owner == null || !visited.add(owner)) {
                return null;
            }
            ClassNode current = find(owner);
            if (current == null) {
                return null;
            }
            for (FieldNode field : current.fields) {
                if (field.name.equals(member.name()) && field.desc.equals(member.desc())) {
                    return field.access;
                }
            }
            if (!inherit) {
                return null;
            }
            for (String parent : current.interfaces) {
                Integer inherited = fieldAccess(member, parent, true, visited);
                if (inherited != null) {
                    return inherited;
                }
            }
            return fieldAccess(member, current.superName, true, visited);
        }
    }

    private static final class UnreadableClass extends RuntimeException {
        private UnreadableClass(String reason, Throwable cause) {
            super(reason, cause);
        }
    }
}
