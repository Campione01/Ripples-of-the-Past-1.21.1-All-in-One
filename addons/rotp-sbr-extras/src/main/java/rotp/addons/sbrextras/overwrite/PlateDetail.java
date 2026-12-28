package rotp.addons.sbrextras.overwrite;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.FeatureState;
import rotp.addons.sbrextras.mount.MountSlot;
import rotp.addons.sbrextras.mount.MountWardrobe;
import rotp.addons.sbrextras.plate.NumberPlate;
import rotp.addons.sbrextras.plate.PlateFeature;
import rotp.addons.sbrextras.plate.PlateField;
import rotp.addons.sbrextras.plate.RaceRoster;
import rotp.addons.sbrextras.plate.RaceRoster.Entry;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OperationSchema.Field;
import rotp.core.api.overwrite.OperationSchema.InputKind;
import rotp.core.api.overwrite.OperationSchema.Magnitude;
import rotp.core.api.overwrite.OperationSchema.Mode;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

/** One plate detail, plus the two reservation keys when a registered number moves. */
public final class PlateDetail extends ExtrasProvider {
    private static final String RGB_UNIT = "overwrite.rotp_twoh.op.rotp_sbr_extras.sbr/plate_detail.input.rgb";

    public PlateDetail() {
        super("plate_detail", Feature.NUMBER_TAGS, OperationSchema.Kind.EVENT, Map.of(
                "number", mode(Map.of("number", new Field(InputKind.TEXT, true, Optional.empty(), Set.of()))),
                "color", mode(Map.of(
                        "region", new Field(InputKind.CHOICE, true, Optional.empty(), Set.of("cloth", "base", "text")),
                        "rgb", new Field(InputKind.NUMBER, true, Optional.of(new Magnitude(0, 0xFFFFFF, 1, RGB_UNIT)), Set.of())))));
    }

    private static Mode mode(Map<String, Field> fields) {
        return new Mode(Set.of(SubjectRef.Kind.MOB, SubjectRef.Kind.ITEM_ENTITY, SubjectRef.Kind.HELD_ITEM),
                OperationSchema.Intent.NEUTRAL, OperationSchema.SelfAccess.DIRECT, Optional.empty(), Set.of(), fields);
    }

    @Override
    protected WritePlan preview(WriteRequest request) {
        var subject = request.target();
        var carrier = entity(request);
        if (carrier == null || !carrier.isAlive()) return new Refusal(Refusal.Code.TARGET_LOST);
        int slot = slot(carrier, subject);
        var stack = read(carrier, subject, slot);
        if (!stack.is(PlateFeature.ITEM.get()) || stack.getCount() != 1) return new Refusal(Refusal.Code.WRONG_TARGET);
        if (protectedItem(stack)) return new Refusal(Refusal.Code.PROTECTED);
        var face = NumberPlate.get(stack);
        if (subject instanceof SubjectRef.Item item && (!item.itemId().equals(ExtrasAddon.id("number_plate"))
                || item.nativeId().isPresent() && !item.nativeId().equals(face.registration()))) {
            return new Refusal(Refusal.Code.TARGET_LOST);
        }
        var inputs = request.parameters().inputs();
        PlateField field;
        Tag next;
        if (request.parameters().option().equals("number")) {
            field = PlateField.NUMBER;
            String number = ((WriteRequest.Text) inputs.get("number")).value();
            if (!NumberPlate.valid(number)) return new Refusal(Refusal.Code.WRONG_TARGET);
            next = StringTag.valueOf(number);
        } else {
            var region = (WriteRequest.Selection) inputs.get("region");
            field = PlateField.valueOf(region.key().toUpperCase(Locale.ROOT));
            double rgb = ((WriteRequest.Amount) inputs.get("rgb")).value();
            if (rgb != Math.rint(rgb)) return new Refusal(Refusal.Code.WRONG_TARGET);
            next = IntTag.valueOf((int) rgb);
        }
        var before = field.read(face);
        if (before.equals(next)) return new Refusal(Refusal.Code.ALREADY_EXISTS);
        var data = new CompoundTag();
        data.putUUID("Carrier", carrier.getUUID());
        data.putInt("Slot", slot);
        data.putString("Field", field.key);
        data.put("Before", before);
        data.put("After", next);
        // An unregistered spare can be swapped for another plate with the same selected detail.
        data.putInt("StackHash", ItemStack.hashItemAndComponents(stack));
        face.registration().ifPresent(id -> data.putUUID("Plate", id));
        var previous = field.owner(stack);
        previous.ifPresent(id -> data.putUUID("Previous", id));
        var detail = participant(subject, "plate/" + field.key,
                slot + "/" + face.registration() + "/" + previous + "/" + before);
        if (field == PlateField.NUMBER && face.registration().isPresent()) {
            var state = FeatureState.get(request.level());
            var roster = RaceRoster.existing(request.server());
            var reserved = roster == null ? null : roster.registeredNumber(face);
            data.putBoolean("Unique", state.uniqueNumbers());
            if (reserved != null) {
                // A face changed while duplicates were allowed can differ from its reservation.
                data.putString("Reserved", reserved);
                String number = next.getAsString();
                if (!roster.renumber(state, face, number, false)) return new Refusal(Refusal.Code.CONFLICT);
                if (state.uniqueNumbers() && !reserved.equals(number)) {
                    var row = roster.entries().get(reserved);
                    data.put("OldRow", row.save());
                    data.put("NewRow", row.withoutOffer().save());
                    return ready(request, data, detail,
                            participant(subject, "plate/roster/" + reserved, Integer.toString(row.hashCode())),
                            participant(subject, "plate/roster/" + number, "free"));
                }
            }
        }
        return ready(request, data, detail);
    }

    @Override
    protected ApplyResult commit(ApplyContext context, WritePlan.Ready plan) {
        var request = context.request();
        var carrier = entity(request);
        if (carrier == null) return new Refusal(Refusal.Code.TARGET_LOST);
        var data = plan.nativePlan();
        var field = PlateField.valueOf(data.getString("Field").toUpperCase(Locale.ROOT));
        int slot = data.getInt("Slot");
        var current = read(carrier, request.target(), slot);
        var changed = field.changed(current, data.get("After"), Optional.of(context.recordId()));
        data.remove("StackHash");
        data.putUUID("Record", context.recordId());
        if (!publish(request.server(), data, false, () -> replace(carrier, slot, current, changed))) {
            return new Refusal(Refusal.Code.CONFLICT);
        }
        return new Receipt(1, data);
    }

    @Override
    protected RestoreOutcome undo(RestoreContext context, CompoundTag data) {
        if (context.participants().isEmpty() || !data.hasUUID("Record") || !data.hasUUID("Carrier")
                || !data.contains("Slot", Tag.TAG_INT)
                || !context.recordId().equals(data.getUUID("Record"))) return RestoreOutcome.CONFLICT;
        var subject = context.participants().getFirst().subject();
        UUID carrierId = data.getUUID("Carrier");
        if (!(subject instanceof SubjectRef.Entity entity && entity.entityId().equals(carrierId))
                && !(subject instanceof SubjectRef.Item item && item.holder().equals(carrierId))) return RestoreOutcome.CONFLICT;
        var level = level(context, subject);
        if (level == null) return RestoreOutcome.UNAVAILABLE;
        Entity carrier = subject.kind() == SubjectRef.Kind.HELD_ITEM ? player(context, subject)
                : level.getEntity(carrierId);
        if (carrier == null || carrier.level() != level || !carrier.isAlive()) return RestoreOutcome.UNAVAILABLE;
        int slot = data.getInt("Slot");
        var stack = read(carrier, subject, slot);
        if (!stack.is(PlateFeature.ITEM.get()) || stack.getCount() != 1 || protectedItem(stack)) {
            return RestoreOutcome.CONFLICT;
        }
        PlateField field;
        try {
            field = PlateField.valueOf(data.getString("Field").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException invalidField) {
            return RestoreOutcome.CONFLICT;
        }
        var before = data.get("Before");
        var after = data.get("After");
        if (!field.accepts(before) || !field.accepts(after)) return RestoreOutcome.CONFLICT;
        var face = NumberPlate.get(stack);
        if (!face.registration().equals(id(data, "Plate"))) return RestoreOutcome.CONFLICT;
        var previous = id(data, "Previous");
        var owner = field.owner(stack);
        if (owner.equals(previous) && field.read(face).equals(before)) {
            if (data.contains("OldRow")) {
                var roster = RaceRoster.existing(context.server());
                var original = roster == null ? null : roster.entries().get(data.getString("Reserved"));
                if (original == null || !original.save().equals(data.get("OldRow"))) return RestoreOutcome.CONFLICT;
            }
            return RestoreOutcome.FINISHED;
        }
        if (!owner.equals(Optional.of(context.recordId())) || !field.read(face).equals(after)) {
            return RestoreOutcome.SUPERSEDED;
        }
        if (field == PlateField.NUMBER && face.registration().isPresent() && !data.contains("OldRow")) {
            var roster = RaceRoster.existing(context.server());
            var reserved = roster == null ? null : roster.registeredNumber(face);
            if (!(reserved == null ? "" : reserved).equals(data.getString("Reserved"))) return RestoreOutcome.CONFLICT;
        }
        var changed = field.changed(stack, before, previous);
        return publish(context.server(), data, true, () -> replace(carrier, slot, stack, changed))
                ? RestoreOutcome.RESTORED : RestoreOutcome.CONFLICT;
    }

    private static Optional<UUID> id(CompoundTag tag, String key) {
        return tag.hasUUID(key) ? Optional.of(tag.getUUID(key)) : Optional.empty();
    }

    private static boolean publish(MinecraftServer server, CompoundTag data, boolean undo, BooleanSupplier change) {
        if (!data.contains("OldRow") && !data.contains("NewRow")) return change.getAsBoolean();
        var roster = RaceRoster.existing(server);
        if (roster == null) return false;
        String original = data.getString("Reserved");
        String applied = data.getString("After");
        var saved = data.getCompound("OldRow");
        if (!saved.hasUUID("Holder") || !saved.hasUUID("Plate")) return false;
        var oldRow = Entry.load(saved);
        var newRow = oldRow.withoutOffer();
        if (!newRow.save().equals(data.get("NewRow")) || !id(data, "Plate").equals(Optional.of(oldRow.plate()))) return false;
        return undo ? roster.moveWithPlate(applied, newRow, original, oldRow, change)
                : roster.moveWithPlate(original, oldRow, applied, newRow, change);
    }

    private static int slot(Entity carrier, SubjectRef subject) {
        if (carrier instanceof ServerPlayer player && hand(subject) != null) {
            return hand(subject) == InteractionHand.MAIN_HAND ? player.getInventory().selected : Inventory.SLOT_OFFHAND;
        }
        return carrier instanceof Mob ? MountSlot.PLATE.index() : -1;
    }

    private static ItemStack read(Entity carrier, SubjectRef subject, int slot) {
        if (subject.kind() == SubjectRef.Kind.MOB && carrier instanceof Mob mob && MountWardrobe.supports(mob)
                && slot == MountSlot.PLATE.index()) return MountWardrobe.equipped(mob, MountSlot.PLATE);
        if (subject.kind() == SubjectRef.Kind.ITEM_ENTITY && carrier instanceof ItemEntity drop && slot == -1) {
            return drop.getItem();
        }
        if (subject.kind() == SubjectRef.Kind.HELD_ITEM && carrier instanceof ServerPlayer player
                && (hand(subject) == InteractionHand.MAIN_HAND && slot >= 0 && slot < Inventory.getSelectionSize()
                || hand(subject) == InteractionHand.OFF_HAND && slot == Inventory.SLOT_OFFHAND)) {
            return player.getInventory().getItem(slot);
        }
        return ItemStack.EMPTY;
    }

    private static boolean replace(Entity carrier, int slot, ItemStack expected, ItemStack changed) {
        if (carrier instanceof Mob mob) return MountWardrobe.replace(mob, MountSlot.PLATE, expected, changed);
        if (carrier instanceof ItemEntity drop && ItemStack.matches(drop.getItem(), expected)) {
            drop.setItem(changed);
            return true;
        }
        if (carrier instanceof ServerPlayer player && ItemStack.matches(player.getInventory().getItem(slot), expected)) {
            player.getInventory().setItem(slot, changed);
            player.getInventory().setChanged();
            player.containerMenu.broadcastChanges();
            return true;
        }
        return false;
    }
}
