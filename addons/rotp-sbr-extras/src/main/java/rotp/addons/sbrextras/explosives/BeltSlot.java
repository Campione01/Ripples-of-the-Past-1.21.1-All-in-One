package rotp.addons.sbrextras.explosives;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.core.api.creature.CreatureWornSlots;

/** The belt slot of ScaryMountBridge on the dinosaur's own panel, with the same rights as putting it on by hand. */
final class BeltSlot implements CreatureWornSlots.WornSlot {
    private static final ResourceLocation ICON = ExtrasAddon.id("item/empty_slot_belt");

    private BeltSlot() {}

    static void register() {
        CreatureWornSlots.register(ExtrasAddon.id("belt"), new BeltSlot());
    }

    @Override
    public boolean has(Mob creature) {
        return ScaryMountBridge.hasSlot(creature);
    }

    @Override
    public boolean fits(ItemStack stack) {
        return stack.is(ExtrasItems.KAMIKAZE_BELT.get());
    }

    @Override
    public ResourceLocation icon() {
        return ICON;
    }

    @Override
    public Component name() {
        return Component.translatable("slot.rotp_sbr_extras.minion_belt");
    }

    @Override
    public ItemStack get(Mob creature) {
        return ScaryMountBridge.belt(creature);
    }

    @Override
    public boolean mayPut(ServerPlayer player, Mob creature) {
        return ScaryMountBridge.canManage(player, creature);
    }

    @Override
    public boolean mayTake(ServerPlayer player, Mob creature) {
        return ScaryMountBridge.canUnequip(player, creature);
    }

    @Override
    public void set(ServerPlayer player, Mob creature, ItemStack stack) {
        ScaryMountBridge.wear(player, creature, stack);
    }
}
