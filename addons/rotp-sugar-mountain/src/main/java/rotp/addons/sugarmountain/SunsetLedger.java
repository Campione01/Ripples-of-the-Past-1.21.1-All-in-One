package rotp.addons.sugarmountain;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Supplier;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CartographyTableMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.LoomMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.StonecutterMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.core.api.stand.StandNullificationEvent;

/** The debt follows the visitor across dimensions, including time spent offline. */
public final class SunsetLedger extends SavedData {
    static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, SugarMountainAddon.MOD_ID);
    static final Supplier<DataComponentType<CompoundTag>> STAMP = COMPONENTS.registerComponentType("sugar_deadline",
            b -> b.persistent(CompoundTag.CODEC).networkSynchronized(ByteBufCodecs.COMPOUND_TAG));

    private final Map<UUID, Debt> debts = new HashMap<>();
    private final Map<UUID, Map<UUID, Debt>> byOwner = new HashMap<>();
    private final TreeMap<Long, Set<UUID>> byDeadline = new TreeMap<>();
    private final Map<GlobalPos, List<UUID>> fruit = new HashMap<>();
    private final Set<UUID> condemned = new HashSet<>();
    /** Where the fruit of somebody condemned was hung, until they are taken. Not saved: after a restart it stays on the tree. */
    private final Map<UUID, List<GlobalPos>> hungSince = new HashMap<>();

    static final class Debt {
        final UUID owner;
        final GlobalPos source;
        final long deadline;
        /** A Great Tree's trial, whose failure hangs a fruit there. A portable spring has no tree to bear one. */
        final boolean tree;
        final List<UUID> relics = new ArrayList<>();
        int count;
        boolean violated;

        Debt(UUID owner, GlobalPos source, long deadline, boolean tree) {
            this.owner = owner;
            this.source = source;
            this.deadline = deadline;
            this.tree = tree;
        }
    }

    static SunsetLedger get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(SunsetLedger::new, SunsetLedger::load, null), "rotp_sugarmountain_trials");
    }

    static long sunset(long dayTime) {
        long remaining = 12000L - Math.floorMod(dayTime, 24000L);
        return dayTime + (remaining <= 0 ? remaining + 24000L : Math.max(6000L, remaining));
    }

    static UUID begin(ServerPlayer player, GlobalPos source, boolean tree) {
        UUID id = UUID.randomUUID();
        SunsetLedger ledger = get(player.server);
        ledger.recordTrial(id, new Debt(player.getUUID(), source, sunset(player.server.overworld().getDayTime()), tree));
        ledger.setDirty();
        return id;
    }

    static void grant(ServerPlayer player, GlobalPos source, ItemStack reward) {
        award(player, begin(player, source, true), reward);
    }

    static void award(ServerPlayer player, UUID trial, ItemStack stack) {
        SunsetLedger ledger = get(player.server);
        Debt debt = ledger.debts.get(trial);
        mark(trial, debt, stack, null);
        debt.count += stack.getCount();
        ledger.setDirty();
        player.getInventory().placeItemBackInInventory(stack);
    }

    static void bind(ServerPlayer player, UUID trial, UUID token) {
        SunsetLedger ledger = get(player.server);
        Debt debt = ledger.debts.get(trial);
        if (debt.relics.contains(token)) return;
        debt.relics.add(token);
        debt.count++;
        ledger.setDirty();
    }

    private void recordTrial(UUID id, Debt debt) {
        debts.put(id, debt);
        byOwner.computeIfAbsent(debt.owner, key -> new HashMap<>()).put(id, debt);
        byDeadline.computeIfAbsent(debt.deadline, key -> new HashSet<>()).add(id);
    }

    private void forget(UUID id, Debt debt) {
        debts.remove(id);
        Map<UUID, Debt> trials = byOwner.get(debt.owner);
        trials.remove(id);
        if (trials.isEmpty()) byOwner.remove(debt.owner);
        Set<UUID> due = byDeadline.get(debt.deadline);
        due.remove(id);
        if (due.isEmpty()) byDeadline.remove(debt.deadline);
    }

    private Map<UUID, Debt> trials(UUID owner) {
        return byOwner.getOrDefault(owner, Map.of());
    }

    void eachTrial(ServerPlayer player, java.util.function.BiConsumer<UUID, GlobalPos> visitor) {
        trials(player.getUUID()).forEach((id, debt) -> visitor.accept(id, debt.source));
    }

    boolean nextRelic(UUID owner) {
        return trials(owner).values().stream().anyMatch(debt -> !debt.relics.isEmpty());
    }

    void markRelic(ServerPlayer player, UUID token, ItemStack stack) {
        trials(player.getUUID()).forEach((id, debt) -> {
            if (debt.relics.contains(token)) mark(id, debt, stack, token);
        });
    }

    private static void mark(UUID trial, Debt debt, ItemStack stack, UUID token) {
        CompoundTag stamp = new CompoundTag();
        stamp.putUUID("Trial", trial);
        stamp.putUUID("Owner", debt.owner);
        stamp.putLong("Sunset", debt.deadline);
        if (token != null) stamp.putUUID("Relic", token);
        stack.set(STAMP.get(), stamp);
    }

    public static boolean stamped(ItemStack stack) {
        return stack.has(STAMP.get());
    }

    /** The stack's stamp, or null when it has none with a readable Owner and Trial (a command or an edited client). */
    private static CompoundTag stampOf(ItemStack stack) {
        CompoundTag stamp = stack.get(STAMP.get());
        return stamp != null && stamp.hasUUID("Owner") && stamp.hasUUID("Trial") ? stamp : null;
    }

    static boolean owned(ServerPlayer player, ItemStack stack) {
        CompoundTag stamp = stampOf(stack);
        if (stamp == null || !stamp.getUUID("Owner").equals(player.getUUID())) return false;
        Debt debt = get(player.server).debts.get(stamp.getUUID("Trial"));
        return debt != null && debt.owner.equals(player.getUUID());
    }

    static int outstanding(ServerPlayer player) {
        return get(player.server).trials(player.getUUID()).values().stream()
                .mapToInt(d -> d.count).sum();
    }

    static long nextDeadline(ServerPlayer player) {
        return get(player.server).trials(player.getUUID()).values().stream()
                .mapToLong(d -> d.deadline).min().orElse(0L);
    }

    static int fruits(MinecraftServer server, GlobalPos source) {
        return get(server).fruit.getOrDefault(source, List.of()).size();
    }

    /**
     * Which merchant payment slot (0 or 1) the goods join, or -1: the first the trader still owes for. A client knows
     * only the stamp's owner; the server's slot update corrects an expired one.
     */
    public static int tradePayer(Player trader, ItemStack first, ItemStack second) {
        return payer(trader, first) ? 0 : payer(trader, second) ? 1 : -1;
    }

    /** Whether the trader still owes for these goods, as far as their side knows. */
    static boolean payer(Player trader, ItemStack payment) {
        if (trader instanceof ServerPlayer buyer) return owned(buyer, payment);
        CompoundTag stamp = stampOf(payment);
        return trader != null && stamp != null && stamp.getUUID("Owner").equals(trader.getUUID());
    }

    public static void markPurchase(ItemStack payment, ItemStack result) {
        CompoundTag stamp = payment.get(STAMP.get());
        if (stamp == null || result.isEmpty()) return;
        CompoundTag next = stamp.copy();
        next.remove("Relic");
        result.set(STAMP.get(), next);
    }

    public static boolean purchase(ServerPlayer buyer, ItemStack payment, int paid, ItemStack result) {
        if (!owned(buyer, payment)) return false;
        CompoundTag stamp = payment.get(STAMP.get());
        UUID id = stamp.getUUID("Trial");
        SunsetLedger ledger = get(buyer.server);
        Debt debt = ledger.debts.get(id);
        if (stamp.hasUUID("Relic")) {
            UUID token = stamp.getUUID("Relic");
            if (!SpringRelics.settleTrade(buyer.server, token, id)) return false;
            debt.relics.remove(token);
        }
        debt.count += result.getCount() - paid;
        if (debt.count == 0 && !debt.violated) ledger.settle(buyer, id, debt);
        ledger.setDirty();
        if (debt.count == 0) SpringPackets.sync(buyer);
        return true;
    }

    /** A trial whose every reward is spent: the tree lets one fruit go and the visitor is thanked. */
    private void settle(ServerPlayer visitor, UUID id, Debt debt) {
        forget(id, debt);
        List<UUID> queue = debt.tree ? fruit.get(debt.source) : null;
        if (queue != null && !queue.isEmpty()) queue.removeFirst();
        if (queue != null && queue.isEmpty()) fruit.remove(debt.source);
        visitor.addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, 12000));
        visitor.sendSystemMessage(Component.translatable("message.rotp_sugarmountain.cleared"));
        var advancement = visitor.server.getAdvancements().get(SugarMountainAddon.id("toast"));
        if (advancement != null) visitor.getAdvancements().award(advancement, "spent");
    }

    /** One unit of a reward used up. Called before the stack shrinks: an emptied stack reads no stamp. */
    public static void spend(ServerPlayer player, ItemStack unit) {
        if (stamped(unit) && !unit.get(STAMP.get()).hasUUID("Relic")) {
            purchase(player, unit, 1, ItemStack.EMPTY);
        }
    }

    @SubscribeEvent
    public static void consume(LivingEntityUseItemEvent.Finish event) {
        ItemStack used = event.getItem();
        if (event.getEntity() instanceof ServerPlayer player && (used.has(DataComponents.FOOD)
                || used.getUseAnimation() == UseAnim.EAT || used.getUseAnimation() == UseAnim.DRINK)) spend(player, used);
    }

    /** Stamp the preview before quick-move can split or merge it. D4C keeps custody of its own composites. */
    public static void markCraft(ServerPlayer player, Container grid, ItemStack output) {
        if (output.isEmpty()) return;
        ItemStack first = ItemStack.EMPTY;
        long earliest = Long.MAX_VALUE;
        for (int i = 0; i < grid.getContainerSize(); i++) {
            ItemStack input = grid.getItem(i);
            if (!owned(player, input)) continue;
            CompoundTag stamp = input.get(STAMP.get());
            if (!stamp.hasUUID("Relic") && stamp.getLong("Sunset") < earliest) {
                first = input;
                earliest = stamp.getLong("Sunset");
            }
        }
        if (!first.isEmpty()) markPurchase(first, output);
    }

    @SubscribeEvent
    public static void craft(PlayerEvent.ItemCraftedEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Container grid = event.getInventory();
        ItemStack output = event.getCrafting();
        markCraft(player, grid, output);
        if (!owned(player, output)) return;
        SunsetLedger ledger = get(player.server);
        // Credit the entire result first. No intermediate zero can trigger a toast or release a fruit.
        Debt recipient = ledger.debts.get(output.get(STAMP.get()).getUUID("Trial"));
        recipient.count += output.getCount();
        boolean settled = false;
        for (int i = 0; i < grid.getContainerSize(); i++) {
            ItemStack ingredient = grid.getItem(i);
            if (!owned(player, ingredient)) continue;
            CompoundTag stamp = ingredient.get(STAMP.get());
            if (stamp.hasUUID("Relic")) continue;
            UUID id = stamp.getUUID("Trial");
            Debt source = ledger.debts.get(id);
            source.count--;
            // another trial's rewards all spent in this recipe: settled as a trade settles it
            if (source.count == 0 && !source.violated) {
                ledger.settle(player, id, source);
                settled = true;
            }
        }
        ledger.setDirty();
        if (settled) SpringPackets.sync(player);
    }

    /**
     * Before a click in a workstation whose take consumes its inputs (anvil, smithing table, grindstone, stonecutter,
     * loom, cartography table): what the player holds of each trial, or null when no reward is at work there. Each
     * consumes in its own way, so the difference afterwards is what was spent.
     */
    public static Map<UUID, Integer> beforeWork(AbstractContainerMenu menu, int slotId, ClickType type, Player player) {
        if (!(player instanceof ServerPlayer visitor) || slotId < 0 || slotId >= menu.slots.size()
                || type == ClickType.THROW || type == ClickType.CLONE
                || !(menu instanceof ItemCombinerMenu || menu instanceof GrindstoneMenu || menu instanceof StonecutterMenu
                        || menu instanceof LoomMenu || menu instanceof CartographyTableMenu)) return null;
        for (Slot slot : menu.slots) {
            if (!(slot.container instanceof Inventory) && stamped(slot.getItem())) return holdings(visitor, menu);
        }
        return null;
    }

    public static void afterWork(AbstractContainerMenu menu, Player player, Map<UUID, Integer> before) {
        ServerPlayer visitor = (ServerPlayer) player;
        Map<UUID, Integer> after = holdings(visitor, menu);
        Set<UUID> trials = new HashSet<>(before.keySet());
        trials.addAll(after.keySet());
        SunsetLedger ledger = get(visitor.server);
        boolean settled = false;
        for (UUID id : trials) {
            int change = after.getOrDefault(id, 0) - before.getOrDefault(id, 0);
            Debt debt = ledger.debts.get(id);
            if (change == 0 || debt == null) continue;
            debt.count += change;
            if (debt.count == 0 && !debt.violated) {
                ledger.settle(visitor, id, debt);
                settled = true;
            }
            ledger.setDirty();
        }
        if (settled) SpringPackets.sync(visitor);
    }

    /** Owned rewards by trial: inventory, cursor and the menu's working inputs, not the result preview. */
    private static Map<UUID, Integer> holdings(ServerPlayer player, AbstractContainerMenu menu) {
        Map<UUID, Integer> held = new HashMap<>();
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) hold(player, held, inventory.getItem(i));
        hold(player, held, menu.getCarried());
        for (Slot slot : menu.slots) {
            if (!(slot.container instanceof Inventory) && !(slot.container instanceof ResultContainer)
                    && !(menu instanceof LoomMenu loom && slot == loom.getResultSlot())) hold(player, held, slot.getItem());
        }
        return held;
    }

    private static void hold(ServerPlayer player, Map<UUID, Integer> held, ItemStack stack) {
        if (!owned(player, stack)) return;
        CompoundTag stamp = stack.get(STAMP.get());
        if (!stamp.hasUUID("Relic")) held.merge(stamp.getUUID("Trial"), stack.getCount(), Integer::sum);
    }

    /** Called at the durability break itself, before shrink erases the last stack's components. */
    public static void wornOut(ServerPlayer player, ItemStack tool) {
        spend(player, tool);
    }

    @SubscribeEvent
    public static void tossed(ItemTossEvent event) {
        if (event.getPlayer() instanceof ServerPlayer player) violate(player, event.getEntity().getItem());
    }

    static boolean violated(ServerPlayer player) {
        return get(player.server).trials(player.getUUID()).values().stream().anyMatch(d -> d.violated);
    }

    static void violate(ServerPlayer player, ItemStack stack) {
        violate(player.server, stack);
    }

    /** An item can be destroyed after the visitor has left the dimension or logged out. */
    static void violate(MinecraftServer server, ItemStack stack) {
        CompoundTag stamp = stampOf(stack);
        if (stamp == null) return;
        SunsetLedger ledger = get(server);
        Debt debt = ledger.debts.get(stamp.getUUID("Trial"));
        if (debt == null || !debt.owner.equals(stamp.getUUID("Owner"))) return;
        if (!debt.violated) {
            debt.violated = true;
            ledger.setDirty();
            ServerPlayer owner = server.getPlayerList().getPlayer(debt.owner);
            if (owner != null) owner.sendSystemMessage(Component.translatable("message.rotp_sugarmountain.violation"));
        }
    }

    /**
     * A gift thrown, stored or displayed condemns its trial only as long as it is away: once the visitor carries all
     * that is outstanding again, the violation is taken back. What was destroyed or is in other hands stays missing.
     */
    @SubscribeEvent
    public static void takeBack(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        SunsetLedger ledger = get(player.server);
        // Somebody who came back condemned, and had only just come into the world then.
        if (!ledger.condemned.isEmpty()) ledger.assimilate(player);
        boolean settled = false;
        for (var trial : List.copyOf(ledger.trials(player.getUUID()).entrySet())) {
            Debt debt = trial.getValue();
            if (!debt.violated || !carries(player, trial.getKey(), debt)) continue;
            debt.violated = false;
            ledger.setDirty();
            if (debt.count == 0) {
                ledger.settle(player, trial.getKey(), debt);
                settled = true;
            }
        }
        if (settled) SpringPackets.sync(player);
    }

    /** Whether the visitor's own inventory, not a menu or its previews, holds every outstanding reward of the trial. */
    private static boolean carries(ServerPlayer player, UUID trial, Debt debt) {
        Map<UUID, Integer> held = new HashMap<>();
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) hold(player, held, inventory.getItem(i));
        return held.getOrDefault(trial, 0) >= debt.count - debt.relics.size()
                && debt.relics.stream().allMatch(token -> SpringRelics.heldBy(player, token));
    }

    record BarkWarning(int flakes, double height, boolean creak) {}

    static BarkWarning warning(ServerPlayer player, long now, int tick) {
        long remaining = nextDeadline(player) - now;
        if (remaining <= 0 || remaining > 1200) return null;
        int stage = (int) ((1200 - remaining) / 100);
        return new BarkWarning(2 + stage, 0.08 + stage * 0.075, tick % 100 == 0);
    }

    @SubscribeEvent
    public static void bark(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 20 != 0) return;
        BarkWarning cue = warning(player, player.server.overworld().getDayTime(), player.tickCount);
        if (cue == null) return;
        var level = player.serverLevel();
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SPRUCE_WOOD.defaultBlockState()),
                player.getX(), player.getY(cue.height()), player.getZ(), cue.flakes(), 0.28, 0.17, 0.28, 0.025);
        if (cue.creak()) {
            level.playSound(null, player.blockPosition(), SoundEvents.WOODEN_TRAPDOOR_OPEN, SoundSource.PLAYERS,
                    0.26F, 0.70F);
        }
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        get(server).resolve(server, server.overworld().getDayTime());
    }

    void resolveTrial(ServerPlayer player, long now) {
        for (UUID id : List.copyOf(trials(player.getUUID()).keySet())) {
            Debt debt = debts.get(id);
            if (now >= debt.deadline) expire(player.server, id, debt);
        }
        assimilate(player);
    }

    private void resolve(MinecraftServer server, long now) {
        if (byDeadline.isEmpty() || now < byDeadline.firstKey()) return;
        Set<UUID> newlyDue = new HashSet<>();
        while (!byDeadline.isEmpty() && byDeadline.firstKey() <= now) {
            for (UUID id : List.copyOf(byDeadline.firstEntry().getValue())) {
                Debt debt = debts.get(id);
                expire(server, id, debt);
                newlyDue.add(debt.owner);
            }
        }
        for (UUID id : newlyDue) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) assimilate(player);
        }
    }

    private void expire(MinecraftServer server, UUID id, Debt debt) {
        recallRelics(server, id, debt);
        if (debt.tree) {
            List<UUID> queue = fruit.computeIfAbsent(debt.source, pos -> new ArrayList<>());
            if (!queue.contains(debt.owner)) {
                queue.add(debt.owner);
                hungSince.computeIfAbsent(debt.owner, owner -> new ArrayList<>()).add(debt.source);
            }
        }
        condemned.add(debt.owner);
        forget(id, debt);
        setDirty();
    }

    private static void recallRelics(MinecraftServer server, UUID id, Debt debt) {
        for (UUID token : debt.relics) {
            if (!SpringRelics.returnToSource(server, token, id)) {
                com.mojang.logging.LogUtils.getLogger().warn("D4C declined recall for trial {} token {}", id, token);
            }
        }
    }

    /** The tree takes the visitor as soon as they can be hurt, also when they leave and come back before. */
    static void condemn(ServerPlayer player) {
        SunsetLedger ledger = get(player.server);
        ledger.condemned.add(player.getUUID());
        ledger.setDirty();
    }

    void assimilate(ServerPlayer player) {
        if (!player.isAlive() || !condemned.contains(player.getUUID())) return;
        takeGoods(player);
        if (Assimilation.mustWait(player)) return;
        condemned.remove(player.getUUID());
        setDirty();
        List<GlobalPos> hung = hungSince.remove(player.getUUID());
        if (Assimilation.isRefused(player)) {
            if (hung != null) hung.forEach(source -> letFruitGo(source, player.getUUID()));
            return;
        }
        player.serverLevel().sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SPRUCE_WOOD.defaultBlockState()),
                player.getX(), player.getY(0.5), player.getZ(), 95, 0.32, 0.7, 0.32, 0.06);
        player.sendSystemMessage(Component.translatable("message.rotp_sugarmountain.assimilated"));
        Assimilation.take(player);
    }

    private void letFruitGo(GlobalPos source, UUID owner) {
        List<UUID> queue = fruit.get(source);
        if (queue != null && queue.remove(owner) && queue.isEmpty()) fruit.remove(source);
    }

    /**
     * A Stand nullification that reaches a visitor, whoever nullifies, the visitor too, ends the contracts that still run: the
     * goods and relics go back and the tree has no claim. Not on mere contact, or The World Over Heaven could never deal with it.
     */
    @SubscribeEvent
    public static void onNullified(StandNullificationEvent.Others event) {
        if (event.isContact() && !event.isTargetMode()) return;
        for (ServerPlayer visitor : event.getLevel().getEntitiesOfClass(ServerPlayer.class, event.getRegion(),
                player -> player.isAlive() && event.isInRange(player))) {
            boolean freed = visitor == event.getCaster() || visitor == event.getTarget();
            if (freed || !event.isCaster(visitor)) get(visitor.server).cancel(visitor);
        }
    }

    private void cancel(ServerPlayer visitor) {
        var running = List.copyOf(trials(visitor.getUUID()).entrySet());
        if (running.isEmpty()) return;
        for (var trial : running) {
            recallRelics(visitor.server, trial.getKey(), trial.getValue());
            forget(trial.getKey(), trial.getValue());
        }
        setDirty();
        takeGoods(visitor);
        SpringPackets.sync(visitor);
    }

    /** Whatever the visitor still has of trials that are over. */
    private void takeGoods(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (failed(player, inventory.getItem(i))) inventory.setItem(i, ItemStack.EMPTY);
        }
        // The cursor and a workstation's inputs go back to the inventory or the ground once the menu closes.
        AbstractContainerMenu open = player.containerMenu;
        if (failed(player, open.getCarried())) open.setCarried(ItemStack.EMPTY);
        for (AbstractContainerMenu menu : open == player.inventoryMenu ? List.of(open) : List.of(player.inventoryMenu, open)) {
            if (menu != player.inventoryMenu && SpringViolations.storage(menu)) continue;
            for (Slot slot : menu.slots) {
                if (!(slot.container instanceof Inventory) && !(slot.container instanceof ResultContainer)
                        && failed(player, slot.getItem())) slot.set(ItemStack.EMPTY);
            }
        }
    }

    /** A reward of the player's own from a trial the sunset closed. */
    private boolean failed(ServerPlayer player, ItemStack stack) {
        CompoundTag stamp = stampOf(stack);
        return stamp != null && stamp.getUUID("Owner").equals(player.getUUID()) && !stamp.hasUUID("Relic")
                && !debts.containsKey(stamp.getUUID("Trial"));
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag entries = new ListTag();
        debts.forEach((id, debt) -> {
            CompoundTag row = new CompoundTag();
            row.putUUID("Trial", id);
            row.putUUID("Owner", debt.owner);
            row.put("Source", GlobalPos.CODEC.encodeStart(NbtOps.INSTANCE, debt.source).getOrThrow());
            row.putLong("Sunset", debt.deadline);
            row.putInt("Count", debt.count);
            row.putBoolean("Violation", debt.violated);
            if (!debt.tree) row.putBoolean("Portable", true);
            row.put("Relics", uuids(debt.relics));
            entries.add(row);
        });
        ListTag trees = new ListTag();
        fruit.forEach((pos, queue) -> {
            CompoundTag tree = new CompoundTag();
            tree.put("Source", GlobalPos.CODEC.encodeStart(NbtOps.INSTANCE, pos).getOrThrow());
            tree.put("Queue", uuids(queue));
            trees.add(tree);
        });
        tag.put("Trials", entries);
        tag.put("Trees", trees);
        tag.put("Condemned", uuids(condemned));
        return tag;
    }

    private static ListTag uuids(Iterable<UUID> ids) {
        ListTag list = new ListTag();
        ids.forEach(id -> list.add(net.minecraft.nbt.NbtUtils.createUUID(id)));
        return list;
    }

    private static List<UUID> readIds(CompoundTag tag, String key) {
        return tag.getList(key, Tag.TAG_INT_ARRAY).stream().map(net.minecraft.nbt.NbtUtils::loadUUID).toList();
    }

    private static SunsetLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        SunsetLedger ledger = new SunsetLedger();
        for (Tag entry : tag.getList("Trials", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) entry;
            Debt debt = new Debt(row.getUUID("Owner"), GlobalPos.CODEC.parse(NbtOps.INSTANCE,
                    row.get("Source")).getOrThrow(), row.getLong("Sunset"), !row.getBoolean("Portable"));
            debt.count = row.getInt("Count");
            debt.violated = row.getBoolean("Violation");
            debt.relics.addAll(readIds(row, "Relics"));
            ledger.recordTrial(row.getUUID("Trial"), debt);
        }
        for (Tag entry : tag.getList("Trees", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) entry;
            List<UUID> queue = new ArrayList<>(readIds(row, "Queue"));
            if (queue.isEmpty()) continue;
            ledger.fruit.put(GlobalPos.CODEC.parse(NbtOps.INSTANCE, row.get("Source")).getOrThrow(), queue);
        }
        ledger.condemned.addAll(readIds(tag, "Condemned"));
        return ledger;
    }
}
