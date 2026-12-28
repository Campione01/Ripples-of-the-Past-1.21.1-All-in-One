package rotp.addons.twoh.compat;

import java.util.List;
import java.util.stream.StreamSupport;

import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * The places inside Curios that the slot overwrite and the looks of what is worn hang on. One missing: its mixin stays out and the
 * overwrite is not offered.
 */
public final class CuriosHooks {
    private static final String STACKS_HANDLER = "top/theillusivec4/curios/common/inventory/CurioStacksHandler";
    private static final String DYNAMIC_STACKS = "top/theillusivec4/curios/api/type/inventory/IDynamicStackHandler";
    private static final String COSMETICS = "cosmeticStackHandler";
    private static final List<String> FIELDS = List.of("itemHandler:Ltop/theillusivec4/curios/api/type/capability/ICuriosItemHandler;",
            "modifiers:Ljava/util/Map;", COSMETICS + ":L" + DYNAMIC_STACKS + ";", "identifier:Ljava/lang/String;");
    private static final String RESIZE = "resize";
    private static final String RESIZE_DESCRIPTOR = "(I)V";
    private static final String UPDATE = "update";
    private static final String UPDATE_DESCRIPTOR = "()V";
    /** What draws the things in the slots on a body. */
    public static final String LAYER = "top.theillusivec4.curios.client.render.CuriosLayer";
    /** The part of its drawing that goes through the slots. */
    public static final String DRAW_SLOTS = "lambda$render$1";
    private static final String STACK_IN_SLOT = "getStackInSlot";
    private static final String STACK_IN_SLOT_DESCRIPTOR = "(I)Lnet/minecraft/world/item/ItemStack;";
    public static final String ASK_SLOT = "L" + DYNAMIC_STACKS + ";" + STACK_IN_SLOT + STACK_IN_SLOT_DESCRIPTOR;
    private static Boolean present;

    private CuriosHooks() {}

    /** Either side, with Curios loaded. Looked up once; a missing place is named in one log line. */
    public static synchronized boolean present() {
        if (present == null) {
            present = check(SealHookGuard.read(STACKS_HANDLER));
        }
        return present;
    }

    /** Client side, with Curios loaded. Whether what is worn in a slot can be drawn as what it looks like; if not, one log line says so. */
    public static boolean drawsSlots() {
        ClassNode layer = SealHookGuard.read(LAYER);
        if (layer != null && layer.methods.stream().anyMatch(method -> method.name.equals(DRAW_SLOTS)
                && (method.access & Opcodes.ACC_STATIC) == 0
                && calls(instructions(method), DYNAMIC_STACKS, STACK_IN_SLOT, STACK_IN_SLOT_DESCRIPTOR) > 0)) return true;
        TwohHookWarning.unavailable("worn-looks-curios", LAYER.replace('.', '/'), DRAW_SLOTS, "",
                layer == null ? "class not found" : "missing INVOKE " + ASK_SLOT);
        return false;
    }

    private static boolean check(@Nullable ClassNode curios) {
        if (curios == null) return missing(RESIZE, RESIZE_DESCRIPTOR, "class not found");
        for (String field : FIELDS) {
            if (curios.fields.stream().noneMatch(found -> field.equals(found.name + ":" + found.desc))) {
                return missing(RESIZE, RESIZE_DESCRIPTOR, "missing field " + field);
            }
        }
        MethodNode resize = method(curios, RESIZE, RESIZE_DESCRIPTOR);
        if (resize == null) return missing(RESIZE, RESIZE_DESCRIPTOR, "missing method");
        var cosmetics = instructions(resize).stream().dropWhile(instruction -> !(instruction instanceof FieldInsnNode field
                && field.owner.equals(STACKS_HANDLER) && field.name.equals(COSMETICS))).toList();
        if (calls(cosmetics, DYNAMIC_STACKS, "shrink", "(I)V") != 1) {
            return missing(RESIZE, RESIZE_DESCRIPTOR, "expected one INVOKE " + DYNAMIC_STACKS + "#shrink(I)V on " + COSMETICS);
        }
        MethodNode update = method(curios, UPDATE, UPDATE_DESCRIPTOR);
        if (update == null) return missing(UPDATE, UPDATE_DESCRIPTOR, "missing method");
        if (calls(instructions(update), STACKS_HANDLER, "getModifiersByOperation",
                "(Lnet/minecraft/world/entity/ai/attributes/AttributeModifier$Operation;)Ljava/util/Collection;") == 0) {
            return missing(UPDATE, UPDATE_DESCRIPTOR, "missing INVOKE " + STACKS_HANDLER + "#getModifiersByOperation");
        }
        return calls(instructions(update), "java/lang/Math", "max", "(DD)D") == 1
                || missing(UPDATE, UPDATE_DESCRIPTOR, "expected one INVOKE java/lang/Math#max(DD)D");
    }

    private static boolean missing(String method, String descriptor, String what) {
        TwohHookWarning.unavailable("curios-slot-count", STACKS_HANDLER, method, descriptor, what);
        return false;
    }

    @Nullable
    private static MethodNode method(ClassNode node, String name, String descriptor) {
        return node.methods.stream().filter(method -> method.name.equals(name) && method.desc.equals(descriptor)
                && (method.access & Opcodes.ACC_STATIC) == 0).findFirst().orElse(null);
    }

    private static List<AbstractInsnNode> instructions(MethodNode method) {
        return StreamSupport.stream(method.instructions.spliterator(), false).toList();
    }

    private static long calls(List<AbstractInsnNode> instructions, String owner, String name, String descriptor) {
        return instructions.stream().filter(instruction -> instruction instanceof MethodInsnNode call
                && call.owner.equals(owner) && call.name.equals(name) && call.desc.equals(descriptor)).count();
    }
}
