package rotp.addons.twoh.compat;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

/** Creatures of other mods that take a block's container by themselves. Where a hook point is gone, that creature is left alone. */
public final class SealHookGuard implements IMixinConfigPlugin {
    private static final String LEVEL = "net/minecraft/world/level/Level";
    private static final String LEVEL_READER = "net/minecraft/world/level/LevelReader";
    private static final String CALL = "getBlockEntity";
    private static final String CALL_DESCRIPTOR = "(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/entity/BlockEntity;";
    private final Map<String, Boolean> available = new HashMap<>();

    @Override
    public synchronized boolean shouldApplyMixin(String target, String mixin) {
        return available.computeIfAbsent(mixin, name -> switch (name.substring(name.lastIndexOf('.') + 1)) {
            case "CopperGolemSealMixin" -> hookable("vanillabackport", target, LEVEL, "targetHasNotChanged");
            case "BambooBeeSealMixin" -> hookable("immersive_machinery", target, LEVEL, "getTask", "findTask", "tick");
            case "RaccoonSealMixin" -> hookable("alexsmobs", target, LEVEL_READER, "isChestRaidable");
            default -> false;
        });
    }

    private static boolean hookable(String host, String target, String asked, String... methods) {
        LoadingModList mods = LoadingModList.get();
        if (mods == null || mods.getModFileById(host) == null) return false;
        ClassNode node = read(target);
        for (String method : methods) {
            if (node == null || node.methods.stream().noneMatch(candidate -> candidate.name.equals(method) && asks(candidate, asked))) {
                TwohHookWarning.unavailable("sealed-container-" + host, target.replace('.', '/'), method, "",
                        node == null ? "class not found" : "no call of " + asked + "#" + CALL + CALL_DESCRIPTOR);
                return false;
            }
        }
        return true;
    }

    /** Null when there is no such class. */
    static ClassNode read(String target) {
        try {
            // ModLauncher's bytecode view. It does not define the class.
            return MixinService.getService().getBytecodeProvider().getClassNode(target.replace('/', '.'), true);
        } catch (ClassNotFoundException | IOException | RuntimeException | LinkageError missing) {
            return null; // the caller says which class is missing
        }
    }

    private static boolean asks(MethodNode method, String asked) {
        for (var instruction : method.instructions) {
            if (instruction instanceof MethodInsnNode call && call.owner.equals(asked) && call.name.equals(CALL)
                    && call.desc.equals(CALL_DESCRIPTOR)) return true;
        }
        return false;
    }

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
    @Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
}
