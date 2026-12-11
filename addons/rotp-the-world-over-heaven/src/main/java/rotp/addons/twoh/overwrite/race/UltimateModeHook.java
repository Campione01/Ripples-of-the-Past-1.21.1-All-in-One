package rotp.addons.twoh.overwrite.race;

import java.io.IOException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.file.Files;

import com.mojang.logging.LogUtils;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.Logger;

import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.ModList;
import rotp.core.impl.powers.pillarman.PillarmanMode;

final class UltimateModeHook {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String MOD = "rotp_ul";
    private static final String OWNER = "rotp/addons/ultimate_lifeform/power/UltimateLifeformData";
    private static final String METHOD = "setPreviousMode";
    private static final MethodType SIGNATURE = MethodType.methodType(void.class, LivingEntity.class, PillarmanMode.class);
    private static final String DESC = SIGNATURE.toMethodDescriptorString();

    private static boolean checked;
    private static boolean warned;
    private static @Nullable MethodHandle setter;

    private UltimateModeHook() {}

    static boolean available(PillarmanMode mode) {
        return mode == PillarmanMode.NONE || setter() != null;
    }

    static void apply(@Nullable Object data, LivingEntity target, PillarmanMode mode) {
        MethodHandle method = setter();
        if (method == null) throw new Unavailable();
        if (!method.type().parameterType(0).isInstance(data)) {
            disable("installed power data does not implement " + OWNER);
            throw new Unavailable();
        }
        try {
            method.invoke(data, target, mode);
        } catch (LinkageError failure) {
            disable("cannot link setter: " + failure.getClass().getSimpleName());
            throw new Unavailable();
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("Ultimate Lifeform could not install its Pillarman mode", failure);
        }
    }

    private static synchronized @Nullable MethodHandle setter() {
        if (checked) return setter;
        checked = true;
        var mods = ModList.get();
        var file = mods == null ? null : mods.getModFileById(MOD);
        if (file == null) return null;
        try {
            var path = file.getFile().findResource(OWNER + ".class");
            String missing = missing(Files.isRegularFile(path) ? Files.readAllBytes(path) : null);
            if (missing != null) {
                disable(missing);
                return null;
            }
            Class<?> owner = Class.forName(OWNER.replace('/', '.'), false, UltimateModeHook.class.getClassLoader());
            setter = MethodHandles.publicLookup().findVirtual(owner, METHOD, SIGNATURE);
        } catch (IOException | ReflectiveOperationException | LinkageError | RuntimeException failure) {
            disable("cannot read or link setter: " + failure.getClass().getSimpleName());
        }
        return setter;
    }

    static @Nullable String missing(@Nullable byte[] bytes) {
        if (bytes == null) return "class " + OWNER;
        var owner = new ClassNode(Opcodes.ASM9);
        new ClassReader(bytes).accept(owner, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        if (!OWNER.equals(owner.name) || (owner.access & Opcodes.ACC_PUBLIC) == 0) {
            return "public class " + OWNER;
        }
        boolean found = owner.methods.stream().anyMatch(method -> METHOD.equals(method.name)
                && DESC.equals(method.desc) && (method.access & (Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC)) == Opcodes.ACC_PUBLIC);
        return found ? null : "public instance method " + METHOD + DESC;
    }

    private static synchronized void disable(String reason) {
        setter = null;
        if (warned) return;
        warned = true;
        LOGGER.warn("[rotp_twoh] hook unavailable: ultimate_lifeform_mode -> {}#{}{} ({})", OWNER, METHOD, DESC, reason);
    }

    static final class Unavailable extends IllegalStateException {
        private Unavailable() {
            super("Ultimate Lifeform mode setter is unavailable");
        }
    }
}
