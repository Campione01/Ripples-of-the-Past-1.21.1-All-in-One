package rotp.addons.tusk.compat;

import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.util.function.Consumer;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/** Checks the optional Iris hand redirect against the host class bytes. */
public final class IrisHandHook {
    static final String HOST = "iris";
    static final String BRANCH = "iris-tusk-hands";
    public static final String TARGET = "net.irisshaders.iris.pathways.HandRenderer";
    static final String OWNER = TARGET.replace('.', '/');
    static final String METHOD = "canRender";
    static final String DESC = "(Lnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;)Z";
    public static final String SELECTOR = METHOD + DESC;
    static final String CAMERA = "net/minecraft/client/Camera";
    static final String CAMERA_METHOD = "getEntity";
    static final String CAMERA_DESC = "()Lnet/minecraft/world/entity/Entity;";
    public static final String ANCHOR = "L" + CAMERA + ";" + CAMERA_METHOD + CAMERA_DESC;

    private IrisHandHook() {}

    @FunctionalInterface
    interface ClassBytes {
        byte[] read() throws IOException;
    }

    static boolean allow(boolean hostPresent, ClassBytes bytes, Consumer<String> warn) {
        if (!hostPresent) {
            return false;
        }
        String problem;
        try {
            problem = missing(bytes.read());
        } catch (NoSuchFileException absent) {
            problem = "class " + OWNER;
        } catch (IOException | RuntimeException unreadable) {
            problem = "unreadable class " + OWNER + ": " + unreadable.getClass().getSimpleName();
        }
        if (problem == null) {
            return true;
        }
        warn.accept("[rotp_t] hook unavailable: " + BRANCH + " -> " + OWNER + "#" + SELECTOR + " (" + problem + ")");
        return false;
    }

    private static String missing(byte[] bytes) {
        if (bytes == null) {
            return "class " + OWNER;
        }
        ClassNode target = new ClassNode();
        new ClassReader(bytes).accept(target, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        if (!OWNER.equals(target.name)) {
            return "class " + OWNER;
        }
        for (MethodNode method : target.methods) {
            if (!METHOD.equals(method.name) || !DESC.equals(method.desc)) {
                continue;
            }
            if ((method.access & Opcodes.ACC_STATIC) != 0) {
                return "method " + SELECTOR + " is static";
            }
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call && CAMERA.equals(call.owner)
                        && CAMERA_METHOD.equals(call.name) && CAMERA_DESC.equals(call.desc)) {
                    return null;
                }
            }
            return "missing anchor INVOKE " + CAMERA + "#" + CAMERA_METHOD + CAMERA_DESC;
        }
        return "missing method " + SELECTOR;
    }
}
