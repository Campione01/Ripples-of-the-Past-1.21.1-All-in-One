package rotp.addons.milagroman;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.phys.Vec3;

/** Trading is the one way to spend cursed money: the goods are kept, and the trader throws the money back with something on top. */
public final class Spending {
    private static final double THROWN_BLOCKS_PER_TICK = 0.3;
    /** As long as the game's own refusal. */
    private static final int SHAKES_HEAD_TICKS = 40;

    /** What a trader throws back when the screen is closed. */
    private record Refund(MoneyMark mark, Money kind, int count, @Nullable UUID trader) {}

    private static final Map<UUID, List<Refund>> REFUNDS = new HashMap<>();
    /** Of {@link #recipesOf}. */
    private static Set<Item> comesApart = Set.of();
    @Nullable private static RecipeManager recipesOf;

    private Spending() {}

    /**
     * What lies ready in a trader's result slot once the payment is looked at.
     *
     * @return the goods as they are handed over, or an empty stack if this trader does not take the money
     */
    public static ItemStack goodsFor(Merchant merchant, ItemStack first, ItemStack second, ItemStack goods) {
        if (goods.isEmpty() || !(merchant.getTradingPlayer() instanceof ServerPlayer player)) {
            // The client does not know whether they take it: the server puts the goods there if they do.
            return Money.isCursed(first) || Money.isCursed(second) ? ItemStack.EMPTY : goods;
        }
        Ledger ledger = Ledger.get(player.server);
        if (!Money.isCursed(first) && !Money.isCursed(second)) {
            if (isNobodysMoney(player, merchant, goods)) goods.set(Content.MARK, MoneyMark.OWNERLESS);
            return goods;
        }
        if (!ledger.isHost(player.getUUID()) || !Curse.isReal(player) || goods.is(Content.NOT_FOR_CURSED_MONEY)
                || !ledger.mayTrade(idOf(merchant), Ledger.time(player.server))) {
            return ItemStack.EMPTY;
        }
        for (ItemStack paid : List.of(first, second)) {
            if (Money.isCursed(paid) && !ledger.isGood(Money.mark(paid), Money.of(paid))) return ItemStack.EMPTY;
        }
        if (comesApartIntoRiches(player.server, goods)) goods.set(Content.BOUGHT, Unit.INSTANCE);
        return goods;
    }

    /** A trader has just made the sound of refusing a payment. A villager's shaking of the head ends by itself, no other trader's does. */
    public static void refused(AbstractVillager trader) {
        if (trader instanceof Villager && trader.getTradingPlayer() instanceof ServerPlayer player
                && player.containerMenu instanceof MerchantMenu menu
                && (Money.isCursed(menu.getSlot(0).getItem()) || Money.isCursed(menu.getSlot(1).getItem()))) {
            trader.setUnhappyCounter(SHAKES_HEAD_TICKS);
        }
    }

    /** Whether the emeralds of this trade are the money that is nobody's yet. */
    public static boolean isNobodysMoney(ServerPlayer player, Merchant merchant, ItemStack goods) {
        Ledger ledger = Ledger.get(player.server);
        return ledger.host() == null && goods.is(Items.EMERALD) && Curse.isReal(player)
                && merchant instanceof Villager villager && villager.getUUID().equals(ledger.villager)
                // To them they are only emeralds, and the villager keeps the curse.
                && !Curse.isProof(player, false);
    }

    // A trader of another mod need not be an entity. All of one kind count as one then.
    private static UUID idOf(Merchant merchant) {
        return merchant instanceof Entity entity ? entity.getUUID()
                : UUID.nameUUIDFromBytes(merchant.getClass().getName().getBytes(StandardCharsets.UTF_8));
    }

    /** What was put together out of these is bought with cursed money if one of them was. @return the same stack */
    public static ItemStack madeOf(ItemStack result, List<ItemStack> parts) {
        if (!result.isEmpty() && parts.stream().anyMatch(part -> part.has(Content.BOUGHT))) result.set(Content.BOUGHT, Unit.INSTANCE);
        return result;
    }

    private static boolean comesApartIntoRiches(MinecraftServer server, ItemStack goods) {
        RecipeManager recipes = server.getRecipeManager();
        // Every reload of the data packs brings a new one.
        if (recipesOf != recipes) {
            comesApart = madeOfRiches(recipes, server.registryAccess());
            recipesOf = recipes;
        }
        return comesApart.contains(goods.getItem());
    }

    /**
     * Everything that is made of metal or gems in however many steps, a map of a compass and that of iron: from the riches up
     * through what each thing goes into. An item is followed once, so blocks and ingots that turn into each other end it.
     */
    private static Set<Item> madeOfRiches(RecipeManager recipes, HolderLookup.Provider registries) {
        var goesInto = new HashMap<Item, Set<Item>>();
        for (RecipeHolder<?> recipe : recipes.getRecipes()) {
            Item result = recipe.value().getResultItem(registries).getItem();
            for (Ingredient ingredient : recipe.value().getIngredients()) {
                for (ItemStack option : ingredient.getItems()) goesInto.computeIfAbsent(option.getItem(), item -> new HashSet<>()).add(result);
            }
        }
        var found = new HashSet<Item>();
        var open = new ArrayDeque<Item>();
        BuiltInRegistries.ITEM.getTagOrEmpty(Content.NOT_WON_FROM_GOODS).forEach(rich -> open.add(rich.value()));
        while (!open.isEmpty()) {
            Item item = open.remove();
            if (found.add(item)) open.addAll(goesInto.getOrDefault(item, Set.of()));
        }
        return found;
    }

    /** Counts the cursed money in the two payment slots. */
    public static int[] countPayment(ItemStack first, ItemStack second) {
        int[] counts = new int[Money.KINDS];
        for (ItemStack stack : List.of(first, second)) {
            Money kind = Money.isCursed(stack) ? Money.of(stack) : null;
            if (kind != null) counts[kind.ordinal()] += stack.getCount();
        }
        return counts;
    }

    /**
     * A trade has just been made.
     *
     * @param goods    the stack that was taken, as far as it is still one
     * @param nobodys  whether it was the money of the cursed villager, asked before the trade
     * @param laidFirst a copy of what lay in the first payment slot before
     * @param before   the cursed money in the payment slots before
     * @param after    the same now
     * @return whether cursed money had a part in it
     */
    public static boolean traded(ServerPlayer player, Merchant merchant, ItemStack goods, boolean nobodys, ItemStack laidFirst,
            int[] before, int[] after) {
        if (nobodys) {
            Ledger ledger = Ledger.get(player.server);
            if (ledger.host() == null && merchant instanceof Entity villager) {
                Curse.begin(player, villager.getUUID(), List.of());
                if (goods.is(Items.EMERALD) && Money.isCursed(goods)) {
                    goods.set(Content.MARK, ledger.bagMark());
                    ledger.bag[Money.EMERALD.ordinal()] += goods.getCount();
                    ledger.changed();
                }
            }
            return true;
        }
        int[] paid = new int[Money.KINDS];
        boolean any = false;
        for (int i = 0; i < paid.length; i++) {
            paid[i] = Math.max(0, before[i] - after[i]);
            any |= paid[i] > 0;
        }
        if (!any) return false;
        Ledger ledger = Ledger.get(player.server);
        if (merchant instanceof Villager villager && villager.isAlive() && !villager.getUUID().equals(ledger.origin)
                && isEnoughToPassOn(ledger, laidFirst) && Curse.hasNeverHadASecondPlayer(player.server, player.getUUID())) {
            Curse.passToVillager(player, villager);
        } else {
            spend(player, ledger, idOf(merchant), merchant instanceof Entity trader ? trader : null, paid);
        }
        return true;
    }

    /**
     * Whether what lay in the first payment slot takes the curse along: a whole stack of the money, or all the host had of its
     * kind if that is less. The latter only once some has been spent before, or it would be over with their first loaf of
     * bread. The second slot cannot count: a trade with one price wants it empty.
     */
    private static boolean isEnoughToPassOn(Ledger ledger, ItemStack laidFirst) {
        Money kind = Money.isCursed(laidFirst) ? Money.of(laidFirst) : null;
        if (kind == null) return false;
        return laidFirst.getCount() >= kind.maxStack()
                || laidFirst.getCount() == ledger.bag[kind.ordinal()] && ledger.hostHasSpent();
    }

    private static void spend(ServerPlayer host, Ledger ledger, UUID traderId, @Nullable Entity trader, int[] paid) {
        for (int i = 0; i < paid.length; i++) ledger.bag[i] -= Math.min(paid[i], ledger.bag[i]);
        ledger.traded(traderId, Ledger.time(host.server));
        REFUNDS.computeIfAbsent(host.getUUID(), id -> new ArrayList<>()).addAll(owe(host.server, ledger, trader, paid));
    }

    // Written down at once, so that nothing is lost if the screen never closes in order.
    private static List<Refund> owe(MinecraftServer server, Ledger ledger, @Nullable Entity trader, int[] paid) {
        int[] interest = Money.interestOn(paid);
        var refunds = new ArrayList<Refund>();
        long due = Ledger.time(server) + Curse.LIES_TICKS;
        for (Money kind : Money.values()) {
            int count = paid[kind.ordinal()] + interest[kind.ordinal()];
            if (count <= 0) continue;
            var out = new Ledger.Out(ledger.nextNote(), kind, count, due, false, null, List.of());
            ledger.outs.add(out);
            refunds.add(new Refund(new MoneyMark(ledger.serial(), out.note), kind, count, trader == null ? null : trader.getUUID()));
        }
        ledger.changed();
        return refunds;
    }

    /** The screen of the trader is closed. */
    static void closed(ServerPlayer host) {
        List<Refund> refunds = REFUNDS.remove(host.getUUID());
        if (refunds == null) return;
        Ledger ledger = Ledger.get(host.server);
        boolean thrown = false;
        for (Refund refund : refunds) {
            Entity trader = refund.trader == null ? null : host.serverLevel().getEntity(refund.trader);
            thrown |= throwBack(ledger, trader instanceof LivingEntity living ? living : null, host, refund);
        }
        if (thrown) Curse.sound(host, Content.MONEY_RETURN.get(), 0.8F, 1.0F);
    }

    private static boolean throwBack(Ledger ledger, @Nullable LivingEntity trader, ServerPlayer host, Refund refund) {
        Ledger.Out out = refund.mark.serial() != ledger.serial() ? null : ledger.out(refund.mark.note(), refund.kind);
        if (out == null) return false;
        if (trader == null || !trader.isAlive()) {
            ledger.outs.remove(out);
            ledger.outs.add(out.dueAt(0));
            ledger.changed();
            return false;
        }
        Vec3 from = new Vec3(trader.getX(), trader.getEyeY() - THROWN_BLOCKS_PER_TICK, trader.getZ());
        Vec3 way = host.position().add(0, 1, 0).subtract(from).normalize().scale(THROWN_BLOCKS_PER_TICK);
        for (int left = refund.count; left > 0; left -= refund.kind.maxStack()) {
            var money = new ItemEntity(trader.level(), from.x, from.y, from.z,
                    refund.kind.stack(Math.min(left, refund.kind.maxStack()), refund.mark));
            money.setThrower(trader);
            money.setTarget(host.getUUID());
            money.setDeltaMovement(way);
            money.setDefaultPickUpDelay();
            trader.level().addFreshEntity(money);
        }
        return true;
    }

    // -- Piglins --------------------------------------------------------------------------------------------------------------

    /** Whether this piglin takes this cursed gold. Unmarked gold is not asked about. */
    public static boolean piglinTakes(Piglin piglin, ItemStack gold) {
        if (piglin.level().isClientSide()) return true;
        Ledger ledger = Ledger.get(piglin.getServer());
        MoneyMark mark = Money.mark(gold);
        if (Money.of(gold) != Money.INGOT || !ledger.isGood(mark, Money.INGOT)) return false;
        Ledger.Out out = ledger.out(mark.note(), Money.INGOT);
        return (out == null || out.taker == null) && ledger.mayTrade(piglin.getUUID(), Ledger.time(piglin.getServer()));
    }

    /** A piglin has just taken this gold. The trade counts from now on, or many piglins could take it before the first has paid. */
    public static void piglinTook(Piglin piglin) {
        // A child only plays with it.
        if (piglin.isAdult()) Ledger.get(piglin.getServer()).traded(piglin.getUUID(), Ledger.time(piglin.getServer()));
    }

    /** A piglin has just given something for this ingot. */
    public static void piglinPaid(Piglin piglin, ItemStack gold) {
        Ledger ledger = Ledger.get(piglin.getServer());
        MoneyMark mark = Money.mark(gold);
        if (Money.of(gold) != Money.INGOT || !ledger.isGood(mark, Money.INGOT)) return;
        ServerPlayer host = piglin.getServer().getPlayerList().getPlayer(ledger.host());
        // The ingot left the bag when it was handed over; if that has not been counted yet, it is now.
        if (host != null) Curse.count(host, ledger);
        Ledger.Out out = ledger.out(mark.note(), Money.INGOT);
        if (out == null) return;
        ledger.take(out, gold.getCount());
        int[] paid = new int[Money.KINDS];
        paid[Money.INGOT.ordinal()] = gold.getCount();
        List<Refund> refunds = owe(piglin.getServer(), ledger, piglin, paid);
        if (host == null || host.level() != piglin.level()) return;
        boolean thrown = false;
        for (Refund refund : refunds) thrown |= throwBack(ledger, piglin, host, refund);
        if (thrown) Curse.sound(host, Content.MONEY_RETURN.get(), 0.8F, 1.0F);
    }

    static void forget(UUID player) {
        REFUNDS.remove(player);
    }

    static void forgetServer() {
        REFUNDS.clear();
        comesApart = Set.of();
        recipesOf = null;
    }
}
