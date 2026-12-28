package rotp.addons.sbrextras.explosives;

import java.util.UUID;
import java.util.function.Supplier;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.overwrite.ExtrasProvider;
import rotp.core.api.history.WorldCopies;
import rotp.core.api.overwrite.OverwriteLifecycle;

/** Server-owned history of the one real slot. Only the current cosmetic bit goes to trackers. */
public final class BeltHistory {
    private static final ResourceLocation HANDLER = ExtrasAddon.id("equipment_snapshot");
    private static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ExtrasAddon.MOD_ID);
    private static final String HISTORY_NAME = "belt_history";
    private static final Supplier<AttachmentType<CompoundTag>> HISTORY = TYPES.register(HISTORY_NAME,
            () -> AttachmentType.builder(() -> new CompoundTag()).serialize(CompoundTag.CODEC).build());
    private static final Supplier<AttachmentType<CompoundTag>> LOOK = TYPES.register("belt_appearance",
            () -> AttachmentType.builder(() -> new CompoundTag()).serialize(CompoundTag.CODEC)
                    .sync(ByteBufCodecs.BOOL.map(BeltHistory::view, tag -> tag.getBoolean("Glint"))).build());

    private BeltHistory() {}

    static void register(IEventBus bus) {
        TYPES.register(bus);
        WorldCopies.nameShownItems(ExtrasAddon.id(HISTORY_NAME).toString());
        NeoForge.EVENT_BUS.addListener(BeltHistory::onLeave);
    }

    public static CompoundTag history(Mob mob) {
        var tag = mob.getExistingDataOrNull(HISTORY);
        return tag == null ? new CompoundTag() : tag.copy();
    }

    /** Called after transfer checks and before the native split or removal. Never archive protected contents. */
    static void capture(Player controller, Mob mob, ItemStack before, ItemStack after) {
        var previous = mob.getExistingDataOrNull(HISTORY);
        if (ExtrasProvider.protectedItem(before) || ExtrasProvider.protectedItem(after)) {
            mob.removeData(HISTORY);
        } else {
            var tag = new CompoundTag();
            tag.putUUID("Generation", UUID.randomUUID());
            tag.putUUID("Controller", controller.getUUID());
            tag.putUUID("Minion", mob.getUUID());
            tag.putString("Slot", EquipmentSlot.CHEST.getName());
            tag.put("Before", before.saveOptional(mob.registryAccess()));
            tag.put("After", after.copyWithCount(1).saveOptional(mob.registryAccess()));
            mob.setData(HISTORY, tag);
        }
        finishAppearance(mob);
        finishTransfer(mob, previous);
    }

    /** The overwrite and its reversal are not fresh native transfers. Keep the earlier snapshot available. */
    public static void replace(Mob mob, ItemStack stack, CompoundTag history) {
        mob.setItemSlot(EquipmentSlot.CHEST, stack);
        if (!stack.isEmpty()) mob.setGuaranteedDrop(EquipmentSlot.CHEST);
        mob.setData(HISTORY, history.copy());
        finishAppearance(mob);
    }

    private static CompoundTag view(boolean glint) {
        var tag = new CompoundTag();
        tag.putBoolean("Glint", glint);
        return tag;
    }

    public static boolean glint(Entity entity) {
        var tag = entity.getExistingDataOrNull(LOOK);
        return tag != null && tag.getBoolean("Glint");
    }

    /** Keep the real stack out of the renderer's cosmetic path. A dropped belt can already have native foil. */
    public static ItemStack display(ItemEntity entity, ItemStack stack) {
        if (!stack.is(ExtrasItems.KAMIKAZE_BELT.get()) || !entity.hasData(LOOK)) return stack;
        ItemStack copy = stack.copy();
        copy.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, glint(entity));
        return copy;
    }

    public static ListTag layers(Entity entity) {
        var tag = entity.getExistingDataOrNull(LOOK);
        return tag == null ? new ListTag() : tag.getList("Layers", Tag.TAG_COMPOUND).copy();
    }

    public static void setLayers(Entity entity, ListTag layers) {
        if (layers.isEmpty()) {
            entity.removeData(LOOK);
        } else {
            var tag = view(layers.getCompound(layers.size() - 1).getBoolean("Glint"));
            tag.put("Layers", layers.copy());
            entity.setData(LOOK, tag);
        }
    }

    private static void finishAppearance(Entity entity) {
        if (!entity.hasData(LOOK)) return;
        ListTag layers = layers(entity);
        entity.removeData(LOOK);
        for (int i = 0; i < layers.size(); i++) {
            var layer = layers.getCompound(i);
            if (layer.hasUUID("Record")) {
                OverwriteLifecycle.complete(entity.getServer(), HANDLER, layer.getUUID("Record"));
            }
        }
    }

    private static void finishTransfer(Mob mob, CompoundTag history) {
        if (history != null && history.hasUUID("Record")) {
            OverwriteLifecycle.complete(mob.getServer(), HANDLER, history.getUUID("Record"));
        }
    }

    private static void onLeave(EntityLeaveLevelEvent event) {
        Entity entity = event.getEntity();
        if (event.getLevel().isClientSide() || entity.getRemovalReason() == null
                || !entity.getRemovalReason().shouldDestroy()) return;
        finishAppearance(entity);
        if (entity instanceof Mob mob && mob.hasData(HISTORY)) {
            finishTransfer(mob, mob.removeData(HISTORY));
        }
    }
}
