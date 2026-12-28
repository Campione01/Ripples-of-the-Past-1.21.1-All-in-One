package rotp.addons.sbrextras.overwrite;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.explosives.BeltHistory;
import rotp.addons.sbrextras.explosives.ExtrasComponents;
import rotp.addons.sbrextras.explosives.ExtrasItems;
import rotp.addons.sbrextras.explosives.ScaryMountBridge;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OperationSchema.Intent;
import rotp.core.api.overwrite.OperationSchema.Mode;
import rotp.core.api.overwrite.OperationSchema.SelfAccess;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

final class EquipmentSnapshot extends ExtrasProvider {
    private static final String LOOK = "appearance";
    private static final String RESTORE = "restore";
    private static final EquipmentSlot SLOT = EquipmentSlot.CHEST;

    EquipmentSnapshot() {
        super("equipment_snapshot", Feature.EXPLOSIVES, OperationSchema.Kind.EVENT, Map.of(
                LOOK, new Mode(Set.of(SubjectRef.Kind.ITEM_ENTITY, SubjectRef.Kind.MOB), Intent.NEUTRAL,
                        SelfAccess.DIRECT, Optional.empty(), Set.of(), Map.of()),
                RESTORE, new Mode(Set.of(SubjectRef.Kind.MOB), Intent.BENEFICIAL,
                        SelfAccess.DIRECT, Optional.empty(), Set.of(), Map.of())));
    }

    @Override
    protected WritePlan preview(WriteRequest request) {
        Entity target = entity(request);
        ServerPlayer owner = request.writer();
        if (target == null || !target.isAlive()) return new Refusal(Refusal.Code.TARGET_LOST);
        if (target instanceof ItemEntity drop && request.target().kind() == SubjectRef.Kind.ITEM_ENTITY) {
            if (drop.getTarget() != null && !drop.getTarget().equals(owner.getUUID())) {
                return new Refusal(Refusal.Code.NOT_OWNED);
            }
            if (request.target() instanceof SubjectRef.Item item
                    && !item.itemId().equals(BuiltInRegistries.ITEM.getKey(drop.getItem().getItem()))) {
                return new Refusal(Refusal.Code.TARGET_LOST);
            }
            return appearance(request, drop, drop.getItem());
        }
        if (!(target instanceof Mob mob) || request.target().kind() != SubjectRef.Kind.MOB
                || !ScaryMountBridge.isMinion(mob)) return new Refusal(Refusal.Code.WRONG_TARGET);
        if (!ScaryMountBridge.canManage(owner, mob)) return new Refusal(Refusal.Code.NOT_OWNED);
        ItemStack current = mob.getItemBySlot(SLOT);
        if (!current.isEmpty() && !belt(current)) return new Refusal(Refusal.Code.WRONG_TARGET);
        if (protectedItem(current)) return new Refusal(Refusal.Code.PROTECTED);
        if (LOOK.equals(request.parameters().option())) return appearance(request, mob, current);

        CompoundTag history = BeltHistory.history(mob);
        if (!history.hasUUID("Generation")) return new Refusal(Refusal.Code.TARGET_LOST);
        if (!matchesId(history, "Minion", mob.getUUID()) || !matchesId(history, "Controller", owner.getUUID())
                || !SLOT.getName().equals(history.getString("Slot"))) return new Refusal(Refusal.Code.NOT_OWNED);
        if (history.hasUUID("Record")) return new Refusal(Refusal.Code.ALREADY_EXISTS);
        ItemStack prior = read(mob, history, "Before");
        ItemStack expected = read(mob, history, "After");
        if (prior == null || expected == null || prior.isEmpty() == current.isEmpty()
                || !ItemStack.matches(current, expected)) return new Refusal(Refusal.Code.TARGET_LOST);
        if (protectedItem(prior)) return new Refusal(Refusal.Code.PROTECTED);
        // The previous delivery remains with its recipient. Its transfer ID belongs only to that real stack.
        if (!prior.isEmpty()) prior.remove(ExtrasComponents.BELT_TRANSFER.get());
        if (!current.isEmpty() && !ScaryMountBridge.canUnequip(owner, mob)) return new Refusal(Refusal.Code.PROTECTED);

        // A historic occupied slot is reconstructed. Its former recipient keeps any equipment already returned.
        // In the reverse direction reserve an actual empty cell before taking a worn piece off.
        int destination = current.isEmpty() ? -1 : owner.getInventory().getFreeSlot();
        if (!current.isEmpty() && destination < 0) return new Refusal(Refusal.Code.LIMIT_REACHED);
        var tag = new CompoundTag();
        tag.putUUID("Minion", mob.getUUID());
        tag.putUUID("Controller", owner.getUUID());
        tag.putString("Slot", SLOT.getName());
        tag.putUUID("Generation", history.getUUID("Generation"));
        tag.put("Before", current.saveOptional(mob.registryAccess()));
        tag.put("After", prior.saveOptional(mob.registryAccess()));
        tag.putInt("Destination", destination);
        String generation = tag.getUUID("Generation").toString();
        var slot = participant(request.target(), "belt/chest", generation);
        var controller = new SubjectRef.Entity(SubjectRef.Kind.SELF, request.target().dimension(), owner.getUUID());
        String key = destination < 0 ? "belt/control/" + mob.getUUID() : "belt/inventory/" + destination;
        return ready(request, tag, slot, participant(controller, key, generation));
    }

    private WritePlan appearance(WriteRequest request, Entity target, ItemStack stack) {
        if (!belt(stack)) return new Refusal(Refusal.Code.WRONG_TARGET);
        if (protectedItem(stack)) return new Refusal(Refusal.Code.PROTECTED);
        var tag = new CompoundTag();
        tag.putUUID("Target", target.getUUID());
        tag.putUUID("Controller", request.writer().getUUID());
        tag.put("Stack", stack.save(target.registryAccess()));
        if (target instanceof ItemEntity drop && drop.getTarget() != null) tag.putUUID("Owner", drop.getTarget());
        var layers = BeltHistory.layers(target);
        boolean current = layers.isEmpty() ? target instanceof ItemEntity && stack.hasFoil() : BeltHistory.glint(target);
        tag.putBoolean("Glint", !current);
        String generation = layers.isEmpty() ? "native" : layers.getCompound(layers.size() - 1).getUUID("Record").toString();
        if (target instanceof Mob mob) {
            var history = BeltHistory.history(mob);
            if (history.hasUUID("Generation")) generation += "/" + history.getUUID("Generation");
        }
        return ready(request, tag, participant(request.target(), "belt/appearance", generation));
    }

    @Override
    protected ApplyResult commit(ApplyContext context, WritePlan.Ready plan) {
        var data = plan.nativePlan();
        data.putUUID("Record", context.recordId());
        Entity target = entity(context.request());
        if (target == null) return new Refusal(Refusal.Code.TARGET_LOST);
        if (LOOK.equals(plan.effective().option())) {
            ListTag layers = BeltHistory.layers(target);
            var layer = new CompoundTag();
            layer.putUUID("Record", context.recordId());
            layer.putBoolean("Glint", data.getBoolean("Glint"));
            layers.add(layer);
            BeltHistory.setLayers(target, layers);
        } else {
            Mob mob = (Mob) target;
            ServerPlayer owner = context.request().writer();
            ItemStack replacement = read(mob, data, "After");
            if (replacement == null || protectedItem(replacement)) return new Refusal(Refusal.Code.PROTECTED);
            int destination = data.getInt("Destination");
            var history = BeltHistory.history(mob);
            history.putUUID("Record", context.recordId());
            if (destination >= 0) {
                ItemStack outgoing = mob.getItemBySlot(SLOT).copy();
                UUID transfer = UUID.randomUUID();
                outgoing.set(ExtrasComponents.BELT_TRANSFER.get(), transfer);
                data.putUUID("Transfer", transfer);
                owner.getInventory().setItem(destination, outgoing);
            }
            BeltHistory.replace(mob, replacement, history);
            if (destination >= 0) syncInventory(owner);
        }
        return new Receipt(1, data);
    }

    @Override
    protected RestoreOutcome undo(RestoreContext context, CompoundTag data) {
        return inspect(context, data, true);
    }

    @Override
    public RestoreOutcome reconcile(RestoreContext context, Receipt receipt) {
        return receipt.version() == 1 ? inspect(context, receipt.data(), false) : RestoreOutcome.UNAVAILABLE;
    }

    private RestoreOutcome inspect(RestoreContext context, CompoundTag data, boolean undo) {
        if (context.participants().isEmpty() || !matchesId(data, "Record", context.recordId())
                || !matchesId(data, "Controller", context.authorId())) return RestoreOutcome.UNAVAILABLE;
        SubjectRef subject = context.participants().getFirst().subject();
        var world = level(context, subject);
        UUID id = subject instanceof SubjectRef.Entity ref ? ref.entityId()
                : subject instanceof SubjectRef.Item item ? item.holder() : null;
        if (world == null || id == null) return RestoreOutcome.UNAVAILABLE;
        Entity target = world.getEntity(id);
        if (target == null) return RestoreOutcome.UNAVAILABLE;
        if (!target.isAlive()) return RestoreOutcome.FINISHED;
        if (LOOK.equals(context.effective().option()) && matchesId(data, "Target", id)) {
            var layers = BeltHistory.layers(target);
            for (int i = 0; i < layers.size(); i++) {
                if (matchesId(layers.getCompound(i), "Record", context.recordId())) {
                    if (!undo) return RestoreOutcome.ACTIVE;
                    layers.remove(i);
                    BeltHistory.setLayers(target, layers);
                    return RestoreOutcome.RESTORED;
                }
            }
            return RestoreOutcome.SUPERSEDED;
        }
        if (!(target instanceof Mob mob) || !matchesId(data, "Minion", id) || !SLOT.getName().equals(data.getString("Slot"))
                || !RESTORE.equals(context.effective().option()) || context.participants().size() != 2) {
            return RestoreOutcome.UNAVAILABLE;
        }
        var history = BeltHistory.history(mob);
        if (!matchesId(history, "Record", context.recordId()) || !history.hasUUID("Generation")
                || !matchesId(data, "Generation", history.getUUID("Generation"))) return RestoreOutcome.SUPERSEDED;
        ServerPlayer owner = player(context, context.participants().get(1).subject());
        if (owner == null) return RestoreOutcome.UNAVAILABLE;
        if (!matchesId(history, "Controller", owner.getUUID()) || !matchesId(data, "Controller", owner.getUUID())
                || !ScaryMountBridge.canManage(owner, mob)) return RestoreOutcome.CONFLICT;
        ItemStack before = read(mob, data, "Before");
        ItemStack after = read(mob, data, "After");
        ItemStack actual = mob.getItemBySlot(SLOT);
        if (before == null || after == null || before.isEmpty() == after.isEmpty()
                || !data.contains("Destination", Tag.TAG_INT)) return RestoreOutcome.UNAVAILABLE;
        if (protectedItem(before) || protectedItem(after) || protectedItem(actual)) return RestoreOutcome.CONFLICT;
        if (!ItemStack.matches(actual, after)) return RestoreOutcome.SUPERSEDED;
        int destination = data.getInt("Destination");
        if (before.isEmpty()) {
            if (destination != -1 || !ScaryMountBridge.canUnequip(owner, mob)) return RestoreOutcome.CONFLICT;
        } else {
            if (destination < 0 || destination >= owner.getInventory().items.size() || !data.hasUUID("Transfer")) {
                return RestoreOutcome.UNAVAILABLE;
            }
            ItemStack displaced = owner.getInventory().getItem(destination);
            if (protectedItem(displaced)) return RestoreOutcome.CONFLICT;
            ItemStack expected = before.copy();
            expected.set(ExtrasComponents.BELT_TRANSFER.get(), data.getUUID("Transfer"));
            if (!ItemStack.matches(displaced, expected)) return RestoreOutcome.CONFLICT;
        }
        if (!undo) return RestoreOutcome.ACTIVE;

        // Both slots and their owner still match. No destination search or inventory merge during undo.
        if (destination >= 0) owner.getInventory().setItem(destination, ItemStack.EMPTY);
        history.remove("Record");
        history.putUUID("Generation", UUID.randomUUID());
        BeltHistory.replace(mob, before, history);
        if (destination >= 0) syncInventory(owner);
        return RestoreOutcome.RESTORED;
    }

    private static void syncInventory(ServerPlayer owner) {
        owner.getInventory().setChanged();
        owner.containerMenu.broadcastChanges();
    }

    private static boolean matchesId(CompoundTag tag, String key, UUID expected) {
        return tag.hasUUID(key) && tag.getUUID(key).equals(expected);
    }

    private static boolean belt(ItemStack stack) {
        return stack.is(ExtrasItems.KAMIKAZE_BELT.get()) && stack.getCount() == 1;
    }

    /** Malformed or missing data is not an empty historical slot. */
    private static ItemStack read(Mob mob, CompoundTag data, String key) {
        if (!data.contains(key, Tag.TAG_COMPOUND)) return null;
        var tag = data.getCompound(key);
        if (tag.isEmpty()) return ItemStack.EMPTY;
        return ItemStack.parse(mob.registryAccess(), tag).filter(EquipmentSnapshot::belt).orElse(null);
    }
}
