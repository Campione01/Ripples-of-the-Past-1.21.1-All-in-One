package rotp.addons.sbrextras.explosives;

import java.util.Set;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureDisguise;
import rotp.core.api.creature.CreaturePanels;
import rotp.core.api.entity.PlayerVessels;

/** One belt slot, backed by the same saved and tracked equipment as MinionMountMenu.Gear in SBR Add-on. */
public final class ScaryMountBridge {
    private static final ResourceLocation DINOSAUR = ResourceLocation.fromNamespaceAndPath("scary_monsters", "dinosaur");
    private static final Set<ResourceLocation> TYPES = Set.of(DINOSAUR,
            ResourceLocation.fromNamespaceAndPath("scary_monsters", "flying_dinosaur"),
            ResourceLocation.fromNamespaceAndPath("scary_monsters", "aquatic_dinosaur"));
    private static final EquipmentSlot SLOT = EquipmentSlot.CHEST;

    private ScaryMountBridge() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(ScaryMountBridge::equipFromHand);
        NeoForge.EVENT_BUS.addListener(ScaryMountBridge::removeAtBelt);
        NeoForge.EVENT_BUS.addListener(ScaryMountBridge::onDiscard);
    }

    /** Only the server has bonds. Clients can identify the renderers and predict a click by entity type. */
    public static boolean isMinion(Entity entity) {
        if (!(entity instanceof Mob mob)) return false;
        if (mob.level().isClientSide()) return dinosaurType(mob);
        var bond = CreatureBonds.bondOf(mob);
        return bond != null && DINOSAUR.equals(bond.source());
    }

    static boolean dinosaurType(Mob mob) {
        return TYPES.contains(BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()));
    }

    /** Live slot for rendering and inspection. A temporary loss of command never removes the equipment. */
    public static ItemStack belt(LivingEntity entity) {
        ItemStack stack = entity.getItemBySlot(SLOT);
        return stack.is(ExtrasItems.KAMIKAZE_BELT.get()) && entity instanceof Mob mob
                && (dinosaurType(mob) || isMinion(mob)) ? stack : ItemStack.EMPTY;
    }

    /** Recheck the same active profile, bond and reach as the follower panel on every transfer. */
    public static boolean canManage(Player player, Mob mob) {
        if (!(player instanceof ServerPlayer owner) || !player.isAlive() || player.isSpectator()
                || mob.level() != player.level() || !mob.isAlive() || !isMinion(mob)
                || player.distanceToSqr(mob) > CreaturePanels.BACKPACK_REACH * CreaturePanels.BACKPACK_REACH
                || PlayerVessels.isBound(owner) || CreatureDisguise.isDisguised(mob)) return false;
        if (captive(mob)) return false;
        var profile = CreaturePanels.profileFor(owner, mob);
        return profile != null && profile.creaturePage();
    }

    // ScaryPossessions sets this on binding and on loading a legacy captive, including offline players.
    private static boolean captive(Mob mob) {
        return mob.getPersistentData().getBoolean("PossessionTracked");
    }

    /** Server: a minion's chest is a belt slot unless it wears something else there. */
    static boolean hasSlot(Mob mob) {
        return isMinion(mob) && !captive(mob) && (mob.getItemBySlot(SLOT).isEmpty() || !belt(mob).isEmpty());
    }

    /** The server supplies its actual hand or menu stack. Transfer exactly one, even with new supply disabled. */
    public static boolean tryEquip(Player player, Mob mob, ItemStack source) {
        if (!source.is(ExtrasItems.KAMIKAZE_BELT.get()) || !mob.getItemBySlot(SLOT).isEmpty()
                || !canManage(player, mob)) return false;
        wear(player, mob, source.split(1));
        return true;
    }

    /** After canManage, or canUnequip when a belt comes off: the minion wears this one stack, or nothing. */
    static void wear(Player player, Mob mob, ItemStack stack) {
        BeltHistory.capture(player, mob, belt(mob), stack);
        mob.setItemSlot(SLOT, stack);
        if (!stack.isEmpty()) mob.setGuaranteedDrop(SLOT);
    }

    /** The caller reserves an empty destination first. Binding follows the vanilla armor slot. */
    public static ItemStack tryUnequip(Player player, Mob mob) {
        if (!canUnequip(player, mob)) return ItemStack.EMPTY;
        BeltHistory.capture(player, mob, belt(mob), ItemStack.EMPTY);
        return takeBelt(mob);
    }

    public static boolean canUnequip(Player player, Mob mob) {
        return canManage(player, mob) && !belt(mob).isEmpty() && (player.isCreative()
                || !EnchantmentHelper.has(belt(mob), EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE));
    }

    /** Server lifecycle only. A menu must use tryUnequip. */
    static ItemStack takeBelt(LivingEntity entity) {
        if (entity.level().isClientSide()) return ItemStack.EMPTY;
        ItemStack stack = belt(entity);
        if (!stack.isEmpty()) entity.setItemSlot(SLOT, ItemStack.EMPTY);
        return stack;
    }

    private static void equipFromHand(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof Mob mob) || !event.getItemStack().is(ExtrasItems.KAMIKAZE_BELT.get())
                || !isMinion(mob)) return;
        boolean accepted = mob.level().isClientSide() || tryEquip(event.getEntity(), mob, event.getItemStack());
        event.setCanceled(true);
        event.setCancellationResult(accepted ? InteractionResult.SUCCESS : InteractionResult.FAIL);
    }

    // Only a direct click on an occupied belt intercepts sneak-use. The head and feet still open the panel.
    private static void removeAtBelt(PlayerInteractEvent.EntityInteractSpecific event) {
        Player player = event.getEntity();
        if (event.getHand() != InteractionHand.MAIN_HAND || !player.isShiftKeyDown() || !event.getItemStack().isEmpty()
                || !(event.getTarget() instanceof Mob mob) || belt(mob).isEmpty()) return;
        double y = event.getLocalPos().y;
        if (!(y >= mob.getBbHeight() * 0.3 && y <= mob.getBbHeight() * 0.7)) return;
        if (!mob.level().isClientSide()) {
            ItemStack removed = tryUnequip(player, mob);
            if (removed.isEmpty()) return;
            player.setItemInHand(event.getHand(), removed);
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    // A cure or reversion discards the dinosaur. Death, chunk unload and travel each have their own equipment path.
    private static void onDiscard(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Mob mob)
                || mob.getRemovalReason() != Entity.RemovalReason.DISCARDED) return;
        ItemStack removed = takeBelt(mob);
        if (!removed.isEmpty()) mob.spawnAtLocation(removed);
    }
}
