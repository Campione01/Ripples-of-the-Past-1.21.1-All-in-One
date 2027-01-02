package rotp.addons.sugarmountain;

import java.util.UUID;
import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.UseAnim;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import rotp.core.api.creature.CreatureBonds;

/** The drink is the consideration. The buyer keeps the treasure, the seller must finish the drink. */
public final class FairTrade {
    /** In a saved offer: the seller's name as text JSON; absent in offers of older versions. */
    public static final String PARTNER_NAME = "PartnerName";

    private FairTrade() {}

    static boolean needsTrade(LivingEntity entity) {
        if (!(entity instanceof ServerPlayer player)) return false;
        SpringRelics.mark(player, player.getMainHandItem());
        return SunsetLedger.owned(player, player.getMainHandItem());
    }

    static boolean pending(ServerPlayer player) {
        CompoundTag pact = player.getExistingDataOrNull(SpringTrial.PACT);
        if (pact == null) return false;
        if (parties(player, pact) != null) return true;
        // An offer nobody can take up any more is withdrawn, so it holds back no later one.
        player.removeData(SpringTrial.PACT);
        SpringPackets.sync(player);
        return false;
    }

    private static boolean consumable(ItemStack item) {
        return !SunsetLedger.stamped(item) && isFood(item);
    }

    private static boolean isFood(ItemStack item) {
        return item.getUseAnimation() == UseAnim.EAT || item.getUseAnimation() == UseAnim.DRINK;
    }

    /** Whether the target could trade with the debtor but has nothing to eat or drink in the main hand. */
    static boolean holdsNoFood(ServerPlayer debtor, LivingEntity target) {
        return target instanceof ServerPlayer && partner(debtor, target) && !isFood(target.getMainHandItem());
    }

    private static boolean partner(Player debtor, LivingEntity buyer) {
        return debtor != buyer && debtor.isAlive() && buyer.isAlive() && debtor.level() == buyer.level()
                && debtor.distanceToSqr(buyer) <= 36 && (buyer instanceof Player || buyer instanceof AbstractVillager
                || buyer instanceof Mob mob && (mob.isAlliedTo(debtor) || CreatureBonds.relation(mob, debtor).isFriendly()));
    }

    private static ItemStack drinkOf(LivingEntity buyer) {
        return buyer instanceof Player ? buyer.getMainHandItem() : new ItemStack(Items.HONEY_BOTTLE);
    }

    /**
     * Whether a click of this player offers what they hold to this creature. Asked for a Stand's arms' mode too, on either side:
     * a client knows only the stamp's owner, and no mob that is merely befriended.
     */
    static boolean offersTo(Player debtor, Entity target) {
        return debtor.isShiftKeyDown() && SunsetLedger.payer(debtor, debtor.getMainHandItem())
                && target instanceof LivingEntity buyer && partner(debtor, buyer) && consumable(drinkOf(buyer));
    }

    @SubscribeEvent
    public static void barter(PlayerInteractEvent.EntityInteract event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getHand() == InteractionHand.MAIN_HAND
                && player.isShiftKeyDown() && needsTrade(player) && offersTo(player, event.getTarget())
                && event.getTarget() instanceof LivingEntity buyer && offer(player, buyer)) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        }
    }

    public static boolean offer(LivingEntity user, LivingEntity target) {
        boolean support = user instanceof Mob;
        if (!((support ? target : user) instanceof ServerPlayer debtor) || !needsTrade(debtor)) return false;
        LivingEntity buyer = support ? user : target;
        if (!partner(debtor, buyer)) return false;
        ItemStack payment = debtor.getMainHandItem();
        ItemStack drink = drinkOf(buyer);
        if (!consumable(drink)) return false;
        if (!support && !(buyer instanceof ServerPlayer)) return exchange(debtor, buyer, payment, drink);
        ServerPlayer recipient = support ? debtor : (ServerPlayer) buyer;
        CompoundTag pact = new CompoundTag();
        pact.putUUID("Id", UUID.randomUUID());
        pact.putUUID("Partner", user.getUUID());
        pact.putString(PARTNER_NAME, Component.Serializer.toJson(user.getDisplayName(), user.registryAccess()));
        pact.putBoolean("Support", support);
        pact.put("Price", payment.save(user.registryAccess()));
        pact.put("Drink", drink.save(user.registryAccess()));
        recipient.setData(SpringTrial.PACT, pact);
        SpringPackets.sync(recipient);
        return true;
    }

    /** The pact {@code id} names, or null: another seller's newer offer replaces the one a click was meant for. */
    private static CompoundTag pact(ServerPlayer recipient, UUID id) {
        CompoundTag pact = recipient.getExistingDataOrNull(SpringTrial.PACT);
        return pact != null && pact.hasUUID("Id") && pact.getUUID("Id").equals(id) ? pact : null;
    }

    static boolean decline(ServerPlayer player, UUID id) {
        if (pact(player, id) == null) return false;
        player.removeData(SpringTrial.PACT);
        SpringPackets.sync(player);
        return true;
    }

    static boolean accept(ServerPlayer recipient, UUID id) {
        CompoundTag pact = pact(recipient, id);
        if (pact == null) return false;
        decline(recipient, id);
        Parties parties = parties(recipient, pact);
        return parties != null && exchange(parties.debtor(), parties.buyer(), parties.debtor().getMainHandItem(),
                parties.drink());
    }

    private record Parties(ServerPlayer debtor, LivingEntity buyer, ItemStack drink) {}

    /** Who trades under the pact, or null once it cannot go through: a partner gone or a price no longer in hand. */
    @Nullable
    private static Parties parties(ServerPlayer recipient, CompoundTag pact) {
        if (!(recipient.serverLevel().getEntity(pact.getUUID("Partner")) instanceof LivingEntity partner)) return null;
        boolean support = pact.getBoolean("Support");
        if (!support && !(partner instanceof ServerPlayer)) return null;
        ServerPlayer debtor = support ? recipient : (ServerPlayer) partner;
        LivingEntity buyer = support ? partner : recipient;
        ItemStack drink = ItemStack.parseOptional(recipient.registryAccess(), pact.getCompound("Drink"));
        if (!partner(debtor, buyer) || !needsTrade(debtor) || !ItemStack.matches(debtor.getMainHandItem(),
                ItemStack.parseOptional(recipient.registryAccess(), pact.getCompound("Price")))
                || !support && !ItemStack.matches(drink, buyer.getMainHandItem())) return null;
        return new Parties(debtor, buyer, drink);
    }

    private static boolean exchange(ServerPlayer debtor, LivingEntity buyer, ItemStack payment, ItemStack drink) {
        // A payment dropped to the world could go back to the seller without its stamp.
        if (!keeps(buyer, payment)) return false;
        ItemStack received = drink.copyWithCount(1);
        SunsetLedger.markPurchase(payment, received);
        if (!SunsetLedger.purchase(debtor, payment, payment.getCount(), received)) return false;
        boolean relic = payment.remove(SunsetLedger.STAMP.get()).hasUUID("Relic");
        debtor.setItemInHand(InteractionHand.MAIN_HAND, received);
        if (buyer instanceof ServerPlayer player) {
            player.getMainHandItem().shrink(1);
            player.getInventory().placeItemBackInInventory(payment);
            if (relic) SpringRelics.transferred(debtor, player);
        } else if (buyer instanceof AbstractVillager villager) {
            villager.getInventory().addItem(payment);
        }
        // any other creature keeps the payment: it has nothing to hand back
        SpringPackets.sync(debtor);
        return true;
    }

    /** Whether the buyer can take the whole unstamped payment, a player's drink already paid. */
    private static boolean keeps(LivingEntity buyer, ItemStack payment) {
        ItemStack plain = payment.copy();
        plain.remove(SunsetLedger.STAMP.get());
        if (buyer instanceof ServerPlayer player) {
            int room = player.getMainHandItem().getCount() == 1 ? plain.getMaxStackSize() : 0;
            return room + room(player.getInventory().items, plain) >= plain.getCount();
        }
        if (buyer instanceof AbstractVillager villager) {
            return room(villager.getInventory().getItems(), plain) >= plain.getCount();
        }
        return true;
    }

    private static int room(java.util.List<ItemStack> slots, ItemStack plain) {
        int room = 0;
        for (ItemStack slot : slots) {
            if (slot.isEmpty()) room += plain.getMaxStackSize();
            else if (ItemStack.isSameItemSameComponents(slot, plain)) room += Math.max(0, slot.getMaxStackSize() - slot.getCount());
        }
        return room;
    }
}
