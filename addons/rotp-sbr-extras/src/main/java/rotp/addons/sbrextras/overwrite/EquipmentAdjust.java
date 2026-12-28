package rotp.addons.sbrextras.overwrite;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.guns.GunAdjustments;
import rotp.addons.sbrextras.guns.GunEnchantments;
import rotp.addons.sbrextras.guns.GunItem;
import rotp.addons.sbrextras.guns.GunState;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OperationSchema.Field;
import rotp.core.api.overwrite.OperationSchema.Mode;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.init.ModItemDataComponents;
import rotp.core.item.TommyGunItem;

/** A hand selects one inventory slot. Neither planning nor undo searches for another stack. */
final class EquipmentAdjust extends ExtrasProvider {
    private static final Map<String, ResourceKey<Enchantment>> ENCHANTMENTS = Map.of(
            "deadeye", GunEnchantments.DEADEYE, "kickback", GunEnchantments.KICKBACK,
            "fast_reload", GunEnchantments.FAST_RELOAD);
    private static final Field HAND = new Field(OperationSchema.InputKind.CHOICE, false, Optional.empty(),
            Set.of("main_hand", "off_hand"));

    EquipmentAdjust() {
        super("equipment_adjust", Feature.GUNS, OperationSchema.Kind.EVENT, Map.of(
                "enchantment", mode(1, "level", Map.of("hand", HAND, "enchantment", new Field(
                        OperationSchema.InputKind.CHOICE, true, Optional.empty(), ENCHANTMENTS.keySet()))),
                "quantity", mode(10, "rounds", Map.of("hand", HAND))));
    }

    private static Mode mode(int max, String unit, Map<String, Field> inputs) {
        return new Mode(Set.of(SubjectRef.Kind.SELF, SubjectRef.Kind.PLAYER), OperationSchema.Intent.HOSTILE,
                OperationSchema.SelfAccess.DIRECT, Optional.of(new OperationSchema.Magnitude(
                        0, max, 1, "overwrite.rotp_sbr_extras.unit." + unit)), Set.of(), inputs);
    }

    private static String choice(WriteRequest.Parameters parameters, String key) {
        return parameters.inputs().get(key) instanceof WriteRequest.Selection selection ? selection.key() : "";
    }

    private static Holder<Enchantment> enchantment(ServerPlayer player, WriteRequest.Parameters parameters) {
        var key = ENCHANTMENTS.get(choice(parameters, "enchantment"));
        return key == null ? null : player.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolder(key).orElse(null);
    }

    private static boolean compatible(ItemStack stack, Holder<Enchantment> enchantment) {
        if (enchantment == null || !stack.supportsEnchantment(enchantment)) return false;
        for (var other : stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY).keySet()) {
            if (!other.equals(enchantment) && !Enchantment.areCompatible(other, enchantment)) return false;
        }
        return true;
    }

    private static int value(ItemStack stack, Holder<Enchantment> enchantment) {
        return enchantment == null ? stack.getOrDefault(ModItemDataComponents.TOMMY_GUN_AMMO.get(), -1)
                : stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY).getLevel(enchantment);
    }

    @Override
    protected WritePlan preview(WriteRequest request) {
        var player = player(request);
        if (player == null) return new Refusal(Refusal.Code.TARGET_LOST);
        var parameters = request.parameters();
        int slot = choice(parameters, "hand").equals("off_hand") ? Inventory.SLOT_OFFHAND : player.getInventory().selected;
        ItemStack stack = player.getInventory().getItem(slot);
        if (!(stack.getItem() instanceof GunItem gun) || stack.getCount() != 1) {
            return new Refusal(Refusal.Code.WRONG_TARGET);
        }
        if (protectedItem(stack)) return new Refusal(Refusal.Code.PROTECTED);
        boolean amount = parameters.option().equals("quantity");
        var enchantment = enchantment(player, parameters);
        int written = (int) parameters.magnitude();
        if (written != parameters.magnitude() || (amount ? written > gun.capacity() : !compatible(stack, enchantment))) {
            return new Refusal(Refusal.Code.WRONG_TARGET);
        }
        int before = value(stack, enchantment);
        if (amount && (before < 0 || before > gun.capacity())) return new Refusal(Refusal.Code.WRONG_TARGET);
        if (before == written) return new Refusal(Refusal.Code.ALREADY_EXISTS);

        var adjustments = GunAdjustments.of(stack);
        var state = GunState.of(stack);
        var tag = new CompoundTag();
        tag.putUUID("holder", player.getUUID());
        tag.putInt("slot", slot);
        tag.putString("item", BuiltInRegistries.ITEM.getKey(gun).toString());
        tag.putString("field", amount ? "quantity" : choice(parameters, "enchantment"));
        tag.putInt("before", before);
        tag.putInt("written", written);
        tag.putBoolean("hadEnchantments", stack.has(DataComponents.ENCHANTMENTS));
        tag.putLong("reloadGeneration", adjustments.reloadGeneration());
        tag.putLong("reloadStart", state.reloadStartTick());
        tag.putInt("reloadTicks", state.reloadTicks());
        adjustments.owner(amount).ifPresent(id -> tag.putUUID("prior", id));
        String generation = tag.getString("item") + "/" + before + "/" + adjustments.owner(amount).orElse(null)
                + "/" + adjustments.reloadGeneration() + "/" + state.reloadStartTick() + "/" + state.reloadTicks();
        // Catch even a like-for-like hand swap between preview and commit. Never persist this call-local check.
        tag.putInt("instance", System.identityHashCode(stack));
        return ready(request, tag, participant(request.target(), "equipment_adjust/" + slot + "/" + parameters.option(),
                generation));
    }

    @Override
    protected ApplyResult commit(ApplyContext context, WritePlan.Ready plan) {
        var player = player(context.request());
        if (player == null) return new Refusal(Refusal.Code.TARGET_LOST);
        var tag = plan.nativePlan();
        var stack = player.getInventory().getItem(tag.getInt("slot"));
        var enchantment = enchantment(player, plan.effective());
        boolean amount = plan.effective().option().equals("quantity");
        if (!amount && enchantment == null) return new Refusal(Refusal.Code.WRONG_TARGET);
        tag.remove("instance");
        tag.putUUID("record", context.recordId());
        write(player, stack, enchantment, tag.getInt("written"), true);
        GunAdjustments.of(stack).bind(stack, amount, Optional.of(context.recordId()));
        syncInventory(player);
        return new Receipt(1, tag);
    }

    private static void write(ServerPlayer player, ItemStack stack, Holder<Enchantment> enchantment,
                              int next, boolean keepEmpty) {
        var gun = (GunItem) stack.getItem();
        boolean retime = enchantment != null && GunState.of(stack).reloading();
        int oldDuration = retime ? gun.reloadDuration(stack, player.level()) : 0;
        if (enchantment == null) {
            TommyGunItem.setAmmo(stack, next);
        } else {
            var updated = new ItemEnchantments.Mutable(stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY));
            updated.set(enchantment, next);
            if (!keepEmpty && updated.keySet().isEmpty()) stack.remove(DataComponents.ENCHANTMENTS);
            else stack.set(DataComponents.ENCHANTMENTS, updated.toImmutable());
        }
        GunAdjustments.reconcileReload(stack, enchantment == null, oldDuration,
                retime ? gun.reloadDuration(stack, player.level()) : 0);
    }

    private static void syncInventory(ServerPlayer player) {
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
        if (player.containerMenu != player.inventoryMenu) player.containerMenu.broadcastChanges();
    }

    @Override
    protected RestoreOutcome undo(RestoreContext context, CompoundTag data) {
        return resolve(context, data, true);
    }

    @Override
    public RestoreOutcome reconcile(RestoreContext context, Receipt receipt) {
        if (receipt.version() != 1 || !ExtrasAddon.id("equipment_adjust").equals(context.handlerId())
                || !schema().getFirst().operationId().equals(context.operationId())) {
            return RestoreOutcome.UNAVAILABLE;
        }
        return resolve(context, receipt.data(), false);
    }

    private static RestoreOutcome resolve(RestoreContext context, CompoundTag data, boolean undo) {
        boolean amount = context.effective().option().equals("quantity");
        String field = amount ? "quantity" : choice(context.effective(), "enchantment");
        int slot = data.getInt("slot");
        boolean offHand = choice(context.effective(), "hand").equals("off_hand");
        if (context.participants().size() != 1 || !data.hasUUID("record")
                || !context.recordId().equals(data.getUUID("record")) || !data.hasUUID("holder")
                || !field.equals(data.getString("field")) || !data.contains("before", Tag.TAG_INT)
                || !data.contains("written", Tag.TAG_INT) || data.getInt("written") != context.effective().magnitude()
                || !data.contains("slot", Tag.TAG_INT) || !data.contains("reloadGeneration", Tag.TAG_LONG)
                || (offHand ? slot != Inventory.SLOT_OFFHAND : slot < 0 || slot >= Inventory.getSelectionSize())) {
            return RestoreOutcome.UNAVAILABLE;
        }
        var player = player(context, context.participants().getFirst().subject());
        if (player == null || !player.getUUID().equals(data.getUUID("holder"))) return RestoreOutcome.UNAVAILABLE;
        var stack = player.getInventory().getItem(slot);
        if (!(stack.getItem() instanceof GunItem gun) || stack.getCount() != 1 || protectedItem(stack)
                || !BuiltInRegistries.ITEM.getKey(gun).toString().equals(data.getString("item"))) {
            return RestoreOutcome.CONFLICT;
        }
        var adjustments = GunAdjustments.of(stack);
        if (!adjustments.owner(amount).equals(Optional.of(context.recordId()))) return RestoreOutcome.CONFLICT;
        var enchantment = enchantment(player, context.effective());
        if (!amount && enchantment == null) return RestoreOutcome.UNAVAILABLE;
        int current = value(stack, enchantment);
        int written = data.getInt("written");
        int before = data.getInt("before");
        if (amount && (current < 0 || current > gun.capacity() || before < 0 || before > gun.capacity())) {
            return RestoreOutcome.CONFLICT;
        }
        // Spending is reversible. A later refill wins even if its entire contents have since been spent.
        boolean changed = amount ? adjustments.reloadGeneration() != data.getLong("reloadGeneration") || current > written
                : current != written;
        if (!changed) {
            if (!undo) return RestoreOutcome.ACTIVE;
            // Commit cancelled any old reload. A currently pending action belongs to the player.
            if (amount && GunState.of(stack).reloading()) return RestoreOutcome.CONFLICT;
            if (!amount && before > 0 && !compatible(stack, enchantment)) return RestoreOutcome.CONFLICT;
            write(player, stack, enchantment, before, data.getBoolean("hadEnchantments"));
        }
        adjustments.bind(stack, amount, data.hasUUID("prior") ? Optional.of(data.getUUID("prior")) : Optional.empty());
        syncInventory(player);
        return changed ? RestoreOutcome.SUPERSEDED : RestoreOutcome.RESTORED;
    }
}
