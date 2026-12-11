package rotp.addons.twoh.mixin.worldrules;

import java.io.IOException;
import java.util.List;
import java.util.Set;

import com.mojang.logging.LogUtils;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

public final class WorldRuleMixinGuard implements IMixinConfigPlugin {
    static final String REGISTER = "(Ljava/lang/String;Lnet/minecraft/world/level/GameRules$Category;"
            + "Lnet/minecraft/world/level/GameRules$Type;)Lnet/minecraft/world/level/GameRules$Key;";
    private static final String OWNER = "net/minecraft/world/level/GameRules";
    private static final String MAP_PUT = "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;";
    private boolean warned;

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (!mixinClassName.endsWith(".TwohGameruleOriginMixin")) return true;
        String missing;
        try {
            // ModLauncher only exposes its transformed bytecode view, without defining the class.
            missing = missing(MixinService.getService().getBytecodeProvider().getClassNode(targetClassName, true));
        } catch (ClassNotFoundException | IOException | RuntimeException error) {
            missing = "class " + OWNER;
        }
        if (missing == null) return true;
        if (!warned) {
            warned = true;
            LogUtils.getLogger().warn("[rotp_twoh] hook unavailable: gamerule_origin -> {}#register{} ({})",
                    OWNER, REGISTER, missing);
        }
        return false;
    }

    static String missing(ClassNode node) {
        var method = node.methods.stream().filter(candidate -> candidate.name.equals("register")
                && candidate.desc.equals(REGISTER) && (candidate.access & Opcodes.ACC_STATIC) != 0).findFirst();
        if (method.isEmpty()) return "method register" + REGISTER;
        boolean map = false;
        boolean put = false;
        for (var instruction : method.get().instructions) {
            if (instruction instanceof FieldInsnNode field && field.getOpcode() == Opcodes.GETSTATIC
                    && field.owner.equals(OWNER) && field.name.equals("GAME_RULE_TYPES")
                    && field.desc.equals("Ljava/util/Map;")) map = true;
            if (instruction instanceof MethodInsnNode call && call.owner.equals("java/util/Map")
                    && call.name.equals("put") && call.desc.equals(MAP_PUT)) put = true;
        }
        if (!map) return "FIELD " + OWNER + "#GAME_RULE_TYPESLjava/util/Map;";
        return put ? null : "INVOKE java/util/Map#put" + MAP_PUT;
    }

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo info) {}
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo info) {}
}
