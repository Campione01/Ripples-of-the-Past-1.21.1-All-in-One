package rotp.addons.scarymonsters.tool;

import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.util.thread.EffectiveSide;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.state.DinosaurToolData;
import rotp.core.powersystem.standpower.StandPower;

public final class DinosaurTools {
    public record Tuning(double durability, double efficiency, double damage, double defense) {
        public static final Tuning DEFAULT = new Tuning(0.25, 0.25, 0.25, 0.25);
    }

    private static volatile Tuning clientTuning = Tuning.DEFAULT;

    private DinosaurTools() {}

    public static boolean clientView() {
        return FMLEnvironment.dist == Dist.CLIENT && EffectiveSide.get().isClient();
    }

    public static Tuning tuning() {
        return clientView() ? clientTuning : serverTuning();
    }

    public static Tuning serverTuning() {
        if (!ScaryMonstersConfig.SPEC.isLoaded()) return Tuning.DEFAULT;
        return new Tuning(ScaryMonstersConfig.TOOL_DURABILITY_BONUS.get(), ScaryMonstersConfig.TOOL_EFFICIENCY_BONUS.get(),
                ScaryMonstersConfig.TOOL_DAMAGE_BONUS.get(), ScaryMonstersConfig.TOOL_DEFENSE_BONUS.get());
    }

    public static void syncClientTuning(Tuning tuning) {
        clientTuning = tuning;
    }

    @Nullable
    public static DinosaurizedTool get(ItemStack stack) {
        var type = ScaryMonstersAddon.DINOSAURIZED_TOOL;
        return stack.isEmpty() || !type.isBound() ? null : stack.get(type.get());
    }

    public static boolean isDinosaurized(ItemStack stack) {
        return get(stack) != null;
    }

    public static int baseMax(ItemStack stack) {
        var marked = get(stack);
        return marked == null ? stack.getOrDefault(DataComponents.MAX_DAMAGE, 0)
                : marked.ownMaxDamage().orElseGet(() -> stack.getItem().components().getOrDefault(DataComponents.MAX_DAMAGE, 0));
    }

    public static InteractionHand hand(Player player) {
        return player.getMainHandItem().isEmpty() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }

    public static ItemStack held(Player player) {
        return player.getItemInHand(hand(player));
    }

    public static Optional<ToolRefusal> refusal(ItemStack stack) {
        return DinosaurToolRules.refusal(stack);
    }

    public static Optional<ToolRefusal> refusal(ServerPlayer owner, ItemStack stack) {
        var refusal = refusal(stack);
        if (refusal.isPresent()) return refusal;
        return used(owner) >= cap(resolve(owner), serverTuning()) ? Optional.of(ToolRefusal.CAP_FULL) : Optional.empty();
    }

    public static Optional<ToolRefusal> removeRefusal(Player owner, ItemStack stack) {
        if (stack.isEmpty()) return Optional.of(ToolRefusal.EMPTY_HAND);
        var marked = get(stack);
        return marked == null || !marked.owner().equals(owner.getUUID())
                ? Optional.of(ToolRefusal.NOT_YOURS) : Optional.empty();
    }

    public static int resolve(ServerPlayer owner) {
        var power = StandPower.get(owner);
        return power == null ? 0 : power.getResolveLevel();
    }

    public static int cap(int resolveLevel, Tuning tuning) {
        return DinosaurToolRules.cap(resolveLevel, tuning);
    }

    public static int used(ServerPlayer owner) {
        return DinosaurToolData.get(owner.serverLevel()).used(owner.getUUID());
    }

    public static int nextRise(int resolveLevel) {
        return DinosaurToolRules.nextRise(resolveLevel, ScaryMonstersConfig.TOOL_CAP_RISES.get());
    }

    public static Component message(ServerPlayer owner, ToolRefusal reason) {
        if (reason != ToolRefusal.CAP_FULL) return Component.translatable(reason.translationKey());
        int resolve = resolve(owner);
        int used = used(owner);
        int cap = cap(resolve, serverTuning());
        int next = nextRise(resolve);
        return next < 0 ? Component.translatable(reason.translationKey() + "_max", used, cap)
                : Component.translatable(reason.translationKey(), used, cap, next);
    }

    public static Optional<ToolRefusal> apply(ServerPlayer owner, ItemStack stack) {
        var refused = refusal(owner, stack);
        if (refused.isPresent()) return refused;
        int base = baseMax(stack);
        int damage = stack.getDamageValue();
        Optional<? extends Integer> patch = stack.getComponentsPatch().get(DataComponents.MAX_DAMAGE);
        var marked = new DinosaurizedTool(UUID.randomUUID(), owner.getUUID(), owner.serverLevel().getGameTime(), 0,
                patch == null ? Optional.empty() : patch.map(Integer::intValue));
        stack.set(ScaryMonstersAddon.DINOSAURIZED_TOOL.get(), marked);
        if (!DinosaurToolRules.hostsAnubis(stack)) {
            int boosted = DinosaurToolRules.boostedMax(base, serverTuning().durability());
            stack.set(DataComponents.MAX_DAMAGE, boosted);
            stack.setDamageValue(DinosaurToolRules.scaleDamage(damage, base, boosted));
        }
        DinosaurToolTracking.applied(owner, stack, marked);
        return Optional.empty();
    }

    public static Optional<ToolRefusal> remove(ServerPlayer owner, ItemStack stack) {
        var refused = removeRefusal(owner, stack);
        if (refused.isPresent()) return refused;
        var marked = get(stack);
        restore(stack);
        DinosaurToolData.get(owner.serverLevel()).remove(marked.id());
        return Optional.empty();
    }

    public static boolean removeFromInventory(ServerPlayer owner, UUID id) {
        var data = DinosaurToolData.get(owner.serverLevel());
        if (!canManage(owner, id, data)) return false;
        var found = DinosaurToolTracking.find(owner).get(id);
        if (found == null || !found.removable()) return false;
        found.restore();
        data.remove(id);
        return true;
    }

    public static boolean revoke(ServerPlayer owner, UUID id) {
        var data = DinosaurToolData.get(owner.serverLevel());
        if (!canManage(owner, id, data)) return false;
        var found = DinosaurToolTracking.find(owner).get(id);
        if (found == null) {
            data.revoke(id);
        } else {
            found.restore();
            data.remove(id);
        }
        return true;
    }

    private static boolean canManage(ServerPlayer owner, UUID id, DinosaurToolData data) {
        var entry = data.get(id);
        return entry != null && !entry.revoked() && entry.owner().equals(owner.getUUID());
    }

    public static void destroyed(ServerLevel level, ItemStack stack) {
        var mark = get(stack);
        if (mark == null) return;
        var data = DinosaurToolData.get(level);
        var entry = data.get(mark.id());
        if (entry != null && entry.owner().equals(mark.owner())) data.remove(mark.id());
    }

    public static ItemStack grindstoneRestore(ItemStack input) {
        var result = input.copy();
        restore(result);
        return result;
    }

    public static void restore(ItemStack stack) {
        if (!isDinosaurized(stack)) return;
        int base = baseMax(stack);
        int old = stack.getMaxDamage();
        int damage = stack.getDamageValue();
        stack.remove(ScaryMonstersAddon.DINOSAURIZED_TOOL.get());
        if (DinosaurToolRules.hostsAnubis(stack)) return;
        if (base > 0) {
            stack.set(DataComponents.MAX_DAMAGE, base);
            stack.setDamageValue(DinosaurToolRules.scaleDamage(damage, old, base));
        } else {
            stack.remove(DataComponents.MAX_DAMAGE);
            stack.remove(DataComponents.DAMAGE);
        }
    }

    public static void calibrate(ItemStack stack) {
        if (!isDinosaurized(stack) || DinosaurToolRules.hostsAnubis(stack)) return;
        int old = stack.getMaxDamage();
        int updated = DinosaurToolRules.boostedMax(baseMax(stack), serverTuning().durability());
        if (updated <= 0 || old == updated) return;
        int damage = stack.getDamageValue();
        stack.set(DataComponents.MAX_DAMAGE, updated);
        stack.setDamageValue(DinosaurToolRules.scaleDamage(damage, old, updated));
    }
}
