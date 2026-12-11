package rotp.addons.twoh.compat;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

public final class TwohOptionalMixinGuard implements IMixinConfigPlugin {
    public static final String MOB_ROLL_CLASS = "rotp.addons.stand_bearing_creatures.api.MobStandRollAdjusters";
    private static final String MOB_ROLL = "rotp/addons/stand_bearing_creatures/api/MobStandRollAdjusters";
    private static final String MOB_SOURCE = "Lrotp/core/api/stand/StandUniquenessApi$MobStandSource;";
    private static final String STAND = "Lrotp/core/powersystem/standpower/type/StandType;";
    private static final String ADJUST = "(Lnet/minecraft/world/entity/LivingEntity;" + STAND + MOB_SOURCE + ")" + STAND;
    private static final String ALLOWED = "(Lnet/minecraft/server/MinecraftServer;" + STAND + MOB_SOURCE + ")Z";
    public static final String ADJUST_TARGET = "adjust" + ADJUST;

    private final Map<Branch, Boolean> availability = new HashMap<>();
    private String mixinPackagePrefix;

    @Override
    public synchronized boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        Branch branch = branchFor(mixinClassName);
        if (branch == null) return true;
        LoadingModList mods = LoadingModList.get();
        if (mods == null || mods.getModFileById(branch.host) == null) return false;

        return availability.computeIfAbsent(branch, key -> {
            // Read ModLauncher's bytecode view. This does not define the target or resolve its classes.
            Problem problem = inspect(key, internal -> MixinService.getService().getBytecodeProvider()
                    .getClassNode(internal.replace('/', '.'), true));
            if (problem == null) return true;
            TwohHookWarning.unavailable(key.label, problem.owner(), problem.method(), problem.descriptor(), problem.detail());
            return false;
        });
    }

    Branch branchFor(String mixinClassName) {
        if (mixinPackagePrefix == null || !mixinClassName.startsWith(mixinPackagePrefix)) return null;
        return switch (mixinClassName.substring(mixinPackagePrefix.length())) {
            case "HeavenIrisKeepMixin" -> Branch.RETAIN;
            case "HeavenIrisAliasMixin" -> Branch.ALIAS;
            case "MobStandRollMixin" -> Branch.DIARY;
            default -> null;
        };
    }

    static Problem inspect(Branch branch, ClassBytes classes) {
        var target = read(classes, branch.owner);
        if (target == null) return branch.problem("class " + branch.owner);
        boolean staticTarget = branch == Branch.DIARY;
        MethodNode method = method(target, branch.method, branch.descriptor, staticTarget, false);
        if (method == null || (method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) {
            return branch.problem("missing executable method " + branch.method + branch.descriptor);
        }

        if (branch == Branch.DIARY) {
            return method(target, "allowed", ALLOWED, true, true) == null
                    ? branch.problem("missing public static member allowed" + ALLOWED) : null;
        }
        if (branch == Branch.RETAIN) {
            boolean mutableCounter = target.fields.stream().anyMatch(field -> field.name.equals(TwohIrisHooks.RELOAD_COUNTER)
                    && field.desc.equals("I") && (field.access & (Opcodes.ACC_STATIC | Opcodes.ACC_FINAL)) == 0);
            if (!mutableCounter) return branch.problem("missing writable field " + TwohIrisHooks.RELOAD_COUNTER + ":I");
            for (var instruction : method.instructions) {
                if (instruction instanceof FieldInsnNode field && field.getOpcode() == Opcodes.PUTFIELD
                        && field.owner.equals(branch.owner) && field.name.equals(TwohIrisHooks.RELOAD_COUNTER)
                        && field.desc.equals("I")) return null;
            }
            return branch.problem("missing PUTFIELD " + TwohIrisHooks.RELOAD_COUNTER + ":I");
        }

        for (String anchor : TwohIrisHooks.ALIAS_ANCHORS) {
            int matches = 0;
            for (var instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKEINTERFACE
                        && anchor.equals("L" + call.owner + ";" + call.name + call.desc)) matches++;
            }
            if (matches != 1) return branch.problem("expected one INVOKE " + anchor + ", found " + matches);
        }
        for (TwohIrisHooks.Member member : TwohIrisHooks.ALIAS_MEMBERS) {
            var node = read(classes, member.owner());
            if (node == null || method(node, member.name(), member.descriptor(), member.isStatic(), true) == null) {
                return new Problem(member.owner(), member.name(), member.descriptor(), "missing public member");
            }
        }
        return null;
    }

    private static ClassNode read(ClassBytes classes, String owner) {
        try {
            ClassNode node = classes.read(owner);
            return node != null && owner.equals(node.name) ? node : null;
        } catch (ClassNotFoundException | IOException | RuntimeException | LinkageError failure) {
            return null;
        }
    }

    private static MethodNode method(ClassNode node, String name, String descriptor, boolean isStatic, boolean isPublic) {
        return node.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(descriptor)
                && ((m.access & Opcodes.ACC_STATIC) != 0) == isStatic
                && (!isPublic || (m.access & Opcodes.ACC_PUBLIC) != 0)).findFirst().orElse(null);
    }

    @FunctionalInterface
    interface ClassBytes {
        ClassNode read(String owner) throws ClassNotFoundException, IOException;
    }

    enum Branch {
        RETAIN("iris", TwohIrisHooks.RETAIN_BRANCH, TwohIrisHooks.PIPELINE,
                TwohIrisHooks.DESTROY, TwohIrisHooks.DESTROY_DESC),
        ALIAS("iris", TwohIrisHooks.ALIAS_BRANCH, TwohIrisHooks.PIPELINE,
                TwohIrisHooks.PREPARE, TwohIrisHooks.PREPARE_DESC),
        DIARY("rotp_mwp", "mob-diary-awakening", MOB_ROLL, "adjust", ADJUST);

        private final String host;
        private final String label;
        private final String owner;
        private final String method;
        private final String descriptor;

        Branch(String host, String label, String owner, String method, String descriptor) {
            this.host = host;
            this.label = label;
            this.owner = owner;
            this.method = method;
            this.descriptor = descriptor;
        }

        Problem problem(String detail) {
            return new Problem(owner, method, descriptor, detail);
        }
    }

    record Problem(String owner, String method, String descriptor, String detail) {}

    @Override
    public void onLoad(String mixinPackage) {
        // The Mixin config supplies the package. Dispatch only to its own mixins.
        mixinPackagePrefix = mixinPackage.endsWith(".") ? mixinPackage : mixinPackage + ".";
    }
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
    @Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
}
