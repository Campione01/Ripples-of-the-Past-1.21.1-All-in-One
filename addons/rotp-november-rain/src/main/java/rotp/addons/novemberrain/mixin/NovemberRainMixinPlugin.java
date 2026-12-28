package rotp.addons.novemberrain.mixin;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.logging.ILogger;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.fml.loading.moddiscovery.ModFileInfo;

/**
 * Admits the zone-rain hook only when the weather method it needs is there, read from the raw host class (no game class
 * is loaded for it): a missing method drops the hook with one warning and the zones take the drip path; unreadable host
 * bytes still admit it, as the injection is optional. One line is logged either way.
 */
public final class NovemberRainMixinPlugin implements IMixinConfigPlugin {
    static final String HOST = "net/minecraft/client/renderer/LevelRenderer";
    static final String METHOD = "renderSnowAndRain";
    static final String DESCRIPTOR = "(Lnet/minecraft/client/renderer/LightTexture;FDDD)V";
    static final String MIXIN = "ZoneRainLevelRendererMixin";

    /** The raw bytes of a class file in the host, or null when they cannot be read. */
    @FunctionalInterface
    interface HostClasses {
        @Nullable
        InputStream open(String entry) throws IOException;
    }

    private final HostClasses host;
    private final Consumer<String> info;
    private final Consumer<String> warn;
    @Nullable
    private Boolean admitted;

    public NovemberRainMixinPlugin() {
        this(NovemberRainMixinPlugin::minecraftClass, message -> logger().info(message),
                message -> logger().warn(message));
    }

    private static ILogger logger() {
        return MixinService.getService().getLogger("rotp_november_rain");
    }

    NovemberRainMixinPlugin(HostClasses host, Consumer<String> info, Consumer<String> warn) {
        this.host = host;
        this.info = info;
        this.warn = warn;
    }

    @Nullable
    private static InputStream minecraftClass(String entry) throws IOException {
        LoadingModList mods = LoadingModList.get();
        ModFileInfo file = mods == null ? null : mods.getModFileById("minecraft");
        if (file == null) {
            return null;
        }
        Path path = file.getFile().findResource(entry);
        return Files.isRegularFile(path) ? Files.newInputStream(path) : null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return !mixinClassName.endsWith(MIXIN) || admitted();
    }

    /** Whether the hook is admitted, decided once from the host's raw bytes. */
    boolean admitted() {
        if (admitted == null) {
            admitted = decide();
        }
        return admitted;
    }

    private boolean decide() {
        String target = HOST + "#" + METHOD + DESCRIPTOR;
        byte[] bytes = null;
        try (InputStream in = host.open(HOST + ".class")) {
            bytes = in == null ? null : in.readAllBytes();
        }
        catch (IOException | RuntimeException unreadable) {
            bytes = null;
        }
        if (bytes == null) {
            info.accept("[rotp_november_rain] hook active: zone-rain -> " + target + " (host bytes unreadable, optional)");
            return true;
        }
        if (!hasMethod(bytes)) {
            warn.accept("[rotp_november_rain] hook unavailable: zone-rain -> " + target + " (missing method)");
            return false;
        }
        info.accept("[rotp_november_rain] hook active: zone-rain -> " + target);
        return true;
    }

    private static boolean hasMethod(byte[] bytes) {
        boolean[] found = {false};
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                    String[] exceptions) {
                found[0] |= METHOD.equals(name) && DESCRIPTOR.equals(descriptor);
                return null;
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return found[0];
    }

    @Override
    public void onLoad(String mixinPackage) {}

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
