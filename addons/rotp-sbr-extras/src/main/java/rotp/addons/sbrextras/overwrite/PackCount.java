package rotp.addons.sbrextras.overwrite;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.cigarettes.CigarettePackItem;
import rotp.addons.sbrextras.cigarettes.CigarettesFeature;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

final class PackCount extends ExtrasProvider {
    private static final String RECORD = "rotp_sbr_extras.pack_write";

    PackCount() {
        super("pack_count", Feature.CIGARETTES, OperationSchema.Kind.EVENT, Map.of("", new OperationSchema.Mode(
                Set.of(SubjectRef.Kind.SELF, SubjectRef.Kind.PLAYER), OperationSchema.Intent.HOSTILE,
                OperationSchema.SelfAccess.DIRECT, Optional.of(new OperationSchema.Magnitude(
                        0, CigarettePackItem.CAPACITY, 1, "overwrite.rotp_sbr_extras.unit.cigarettes")),
                Set.of(), Map.of("hand", new OperationSchema.Field(OperationSchema.InputKind.CHOICE, false,
                        Optional.empty(), Set.of("main_hand", "off_hand"))))));
    }

    @Override
    protected WritePlan preview(WriteRequest request) {
        ServerPlayer holder = player(request);
        if (holder == null) return new Refusal(Refusal.Code.OFFLINE);
        var hand = (WriteRequest.Selection) request.parameters().inputs().get("hand");
        int slot = hand != null && hand.key().equals("off_hand") ? Inventory.SLOT_OFFHAND : holder.getInventory().selected;
        ItemStack pack = holder.getInventory().getItem(slot);
        if (!pack.is(CigarettesFeature.PACK)) return new Refusal(Refusal.Code.WRONG_TARGET);
        if (protectedItem(pack)) return new Refusal(Refusal.Code.PROTECTED);
        CompoundTag tag = new CompoundTag();
        tag.putInt("slot", slot);
        tag.putInt("count", CigarettePackItem.count(pack));
        tag.putBoolean("hadCount", pack.has(CigarettesFeature.COUNT.get()));
        tag.putInt("value", (int) request.parameters().magnitude());
        var data = pack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (data.hasUUID(RECORD)) tag.putUUID("previous", data.getUUID(RECORD));
        tag.putInt("instance", System.identityHashCode(pack));
        String generation = Integer.toString(ItemStack.hashItemAndComponents(pack));
        return ready(request, tag, participant(request.target(), "pack_count/" + slot, generation));
    }

    @Override
    protected ApplyResult commit(ApplyContext context, WritePlan.Ready plan) {
        ServerPlayer holder = player(context.request());
        CompoundTag tag = plan.nativePlan();
        tag.remove("instance");
        ItemStack pack = holder.getInventory().getItem(tag.getInt("slot"));
        CustomData.update(DataComponents.CUSTOM_DATA, pack, data -> data.putUUID(RECORD, context.recordId()));
        pack.set(CigarettesFeature.COUNT.get(), tag.getInt("value"));
        syncInventory(holder);
        return new Receipt(1, tag);
    }

    @Override
    protected RestoreOutcome undo(RestoreContext context, CompoundTag tag) {
        ServerPlayer holder = player(context, context.participants().getFirst().subject());
        if (holder == null) return RestoreOutcome.UNAVAILABLE;
        // The selected hotbar index can change. Only the marked pack owns this write.
        Inventory inventory = holder.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack pack = inventory.getItem(i);
            if (!pack.is(CigarettesFeature.PACK)) continue;
            var marker = pack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
            if (!marker.hasUUID(RECORD) || !context.recordId().equals(marker.getUUID(RECORD))) continue;
            if (protectedItem(pack)) return RestoreOutcome.CONFLICT;
            int now = CigarettePackItem.count(pack);
            int written = tag.getInt("value");
            if (now == written && !tag.getBoolean("hadCount")) {
                pack.remove(CigarettesFeature.COUNT.get());
            } else {
                // Cigarettes put in or smoked since the write stay so. Only the write's own difference is taken back.
                pack.set(CigarettesFeature.COUNT.get(),
                        Math.clamp(now + tag.getInt("count") - written, 0, CigarettePackItem.CAPACITY));
            }
            CustomData.update(DataComponents.CUSTOM_DATA, pack, data -> {
                if (tag.hasUUID("previous")) data.putUUID(RECORD, tag.getUUID("previous"));
                else data.remove(RECORD);
            });
            syncInventory(holder);
            return RestoreOutcome.RESTORED;
        }
        return RestoreOutcome.UNAVAILABLE;
    }

    private static void syncInventory(ServerPlayer holder) {
        holder.getInventory().setChanged();
        holder.inventoryMenu.broadcastChanges();
        if (holder.containerMenu != holder.inventoryMenu) holder.containerMenu.broadcastChanges();
    }
}
