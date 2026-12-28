package rotp.addons.twoh.overwrite.past;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.TradeWithVillagerEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.past.PastDeed.Act;
import rotp.addons.twoh.overwrite.past.PastDeed.Thing;

/** What a being picked up, lost and got in exchange. */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class PastThings {
    private static final double THROWN_WITHIN_BLOCKS = 6;
    /** The one that takes gold and is about to throw what it gives for it. */
    @Nullable private static Piglin trader;
    private static ItemStack gold = ItemStack.EMPTY;

    private PastThings() {}

    static void forget() {
        trader = null;
        gold = ItemStack.EMPTY;
    }

    /** A creature takes an item from the ground. Players have an event for it, which also knows how much was there. */
    public static void takes(LivingEntity being, Entity thing, int amount) {
        if (being instanceof Player || !(thing instanceof ItemEntity item) || !PastWatch.watches(being)) return;
        // A fox has the item in its mouth before it tells what it took.
        ItemStack taken = amount > 0 ? item.getItem().copyWithCount(amount) : being.getMainHandItem().copy();
        took(being, item, taken);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void pickedUp(ItemEntityPickupEvent.Post event) {
        Player player = event.getPlayer();
        if (!PastWatch.watches(player)) return;
        ItemStack original = event.getOriginalStack();
        took(player, event.getItemEntity(), original.copyWithCount(original.getCount() - event.getCurrentStack().getCount()));
    }

    private static void took(LivingEntity being, ItemEntity item, ItemStack taken) {
        if (taken.isEmpty()) return;
        Entity thrower = item.getOwner();
        Optional<PastBeing> from = thrower instanceof LivingEntity living && living != being ? Optional.of(PastBeing.of(living)) : Optional.empty();
        PastLogs.add(being, from, new Thing(Act.TOOK, List.of(taken), List.of(), List.of()));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void tossed(ItemTossEvent event) {
        ItemStack stack = event.getEntity().getItem();
        if (stack.isEmpty() || !PastWatch.watches(event.getPlayer())) return;
        PastLogs.add(event.getPlayer(), Optional.empty(),
                new Thing(Act.LOST, List.of(stack.copy()), List.of(event.getEntity().getUUID()), List.of()));
    }

    /** All that a player loses with their life is one line. The corpse parts among it go their own way. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void dropped(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof Player player) || !PastWatch.watches(player)) return;
        var stacks = new ArrayList<ItemStack>();
        var loose = new ArrayList<UUID>();
        for (ItemEntity item : event.getDrops()) {
            if (item.getItem().isEmpty() || StandProof.protects(item.getItem())) continue;
            stacks.add(item.getItem().copy());
            loose.add(item.getUUID());
        }
        if (!stacks.isEmpty()) PastLogs.add(player, Optional.empty(), new Thing(Act.LOST, stacks, loose, List.of()));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void traded(TradeWithVillagerEvent event) {
        Player player = event.getEntity();
        if (!PastWatch.watches(player)) return;
        var offer = event.getMerchantOffer();
        var given = new ArrayList<ItemStack>();
        if (!offer.getCostA().isEmpty()) given.add(offer.getCostA().copy());
        if (!offer.getCostB().isEmpty()) given.add(offer.getCostB().copy());
        PastLogs.add(player, Optional.of(PastBeing.of(event.getAbstractVillager())),
                new Thing(Act.BARTERED, List.of(offer.getResult().copy()), List.of(), given));
    }

    /** A piglin lets go of what it looked at so long, for something in return or not. */
    public static void letsGo(Piglin piglin, boolean barters) {
        trader = barters && piglin.isAdult() && piglin.getOffhandItem().isPiglinCurrency() && PastWatch.watches(piglin) ? piglin : null;
        gold = trader == null ? ItemStack.EMPTY : piglin.getOffhandItem().copy();
    }

    public static void throwsThings(Piglin piglin, List<ItemStack> things) {
        if (piglin != trader) return;
        ItemStack got = gold;
        List<ItemStack> given = things.stream().filter(stack -> !stack.isEmpty()).map(ItemStack::copy).toList();
        forget();
        PastWatch.later(() -> {
            if (!piglin.isAlive()) return;
            List<UUID> loose = piglin.level().getEntitiesOfClass(ItemEntity.class, piglin.getBoundingBox().inflate(THROWN_WITHIN_BLOCKS),
                    item -> item.getOwner() == piglin && item.getAge() <= 1).stream().map(Entity::getUUID).toList();
            PastLogs.add(piglin, Optional.empty(), new Thing(Act.BARTERED, List.of(got), loose, given));
        });
    }
}
