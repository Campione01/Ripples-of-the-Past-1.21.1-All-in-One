package rotp.addons.madeinheaven.state;

import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.WeatheringCopper;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.DataMapHooks;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;
import rotp.addons.madeinheaven.AgingConfig;
import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.core.api.time.TimeImmunities;
import rotp.core.init.ModItemDataComponents;
import rotp.core.mechanics.standdisc.StandDiscItem;

@EventBusSubscriber(modid = MadeInHeavenAddon.MOD_ID)
public final class ItemAging {
    private static final DataMapType<Item, Item> SPOILAGE = DataMapType.builder(
            MadeInHeavenAddon.id("spoilage"), Registries.ITEM, BuiltInRegistries.ITEM.byNameCodec()).build();
    private static final TagKey<Item> STAND_ITEMS = TagKey.create(Registries.ITEM, MadeInHeavenAddon.id("stand_items"));
    private static final TagKey<Item> IMMUNE = TagKey.create(Registries.ITEM, MadeInHeavenAddon.id("aging_immune"));
    private static final TagKey<Item> GUNS = TagKey.create(Registries.ITEM, MadeInHeavenAddon.id("guns"));
    private static final long DAY = 24_000L;
    private static final long WEAR = 10L * DAY;

    // A held key asks again every tick while the gun is in use (one ask may come late), else with a new use every fourth
    // tick. Refusals further apart are separate presses, and each press clicks.
    private static final int IN_USE = 2;
    private static final int NEW_USE = 4;

    // The server tick each gun was last refused in.
    private static final WeakHashMap<ItemStack, Integer> JAMS = new WeakHashMap<>();
    // One server-thread queue. Joining and leaving cost O(1), even in a level full of drops.
    private static final ObjectLinkedOpenHashSet<ItemEntity> DROPS = new ObjectLinkedOpenHashSet<>();
    // A join can still be cancelled after this listener, or refused for a known UUID: admit a drop a tick later.
    private static final List<ItemEntity> JOINING = new ArrayList<>();
    private final WeakHashMap<Object, Cursor> visits = new WeakHashMap<>();
    // The time each stack was aged to: a stack moved to another slot or container is never charged twice,
    // nor for the days before it came.
    private final WeakHashMap<ItemStack, Long> aged = new WeakHashMap<>();
    private long elapsed;
    private long previous;
    // The last time at which stored items did not age.
    private long spared;
    private int playerIndex;
    private int turn;
    int checks;
    int changes;

    public static void register(RegisterDataMapTypesEvent event) {
        event.register(SPOILAGE);
    }

    @SubscribeEvent
    public static void joined(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof ItemEntity item && event.getLevel() instanceof ServerLevel) {
            JOINING.add(item);
        }
    }

    @SubscribeEvent
    public static void admit(ServerTickEvent.Pre event) {
        admitJoined();
    }

    private static void admitJoined() {
        for (ItemEntity item : JOINING) {
            if (!item.isRemoved() && item.level() instanceof ServerLevel level
                    && level.getEntity(item.getUUID()) == item) {
                DROPS.add(item);
            }
        }
        JOINING.clear();
    }

    static boolean queued(ItemEntity item) {
        return DROPS.contains(item);
    }

    @SubscribeEvent
    public static void left(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof ItemEntity item && event.getLevel() instanceof ServerLevel) {
            DROPS.remove(item);
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        DROPS.clear();
        JOINING.clear();
        JAMS.clear();
    }

    static boolean standItem(ItemStack stack) {
        return stack.getItem() instanceof StandDiscItem || stack.has(ModItemDataComponents.DISC_STAND.get())
                || stack.is(MadeInHeavenAddon.STAND_PROOF) || stack.is(STAND_ITEMS);
    }

    private static boolean immune(ItemStack stack) {
        return standItem(stack) || stack.is(IMMUNE) || stack.has(DataComponents.UNBREAKABLE);
    }

    static boolean jammed(Player player, ItemStack stack) {
        if (!stack.is(GUNS) || immune(stack) || !AgingConfig.JAM.get()) {
            return false;
        }
        TimeAccelerationState state = MadeInHeavenAddon.accelerationState(player.level());
        return state.worldAccelerates() && state.covers(player.level()) && !exempt(player, state)
                && state.dayTicksPerTick() >= DAY;
    }

    // Both sides refuse: a gun in use on its holder's own client rattles and kicks there. The server alone clicks.
    private static boolean refuses(Player player, ItemStack stack, int held) {
        if (!jammed(player, stack)) {
            return false;
        }
        if (player instanceof ServerPlayer shooter) {
            int now = shooter.server.getTickCount();
            Integer last = JAMS.put(stack, now);
            if (last == null || now - last > held) {
                player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 1.0F, 1.2F);
            }
        }
        return true;
    }

    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickItem event) {
        if (refuses(event.getEntity(), event.getItemStack(), NEW_USE)) {
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onHeldUse(LivingEntityUseItemEvent.Tick event) {
        if (event.getEntity() instanceof Player player && refuses(player, event.getItem(), IN_USE)) {
            event.setCanceled(true);
            // Vanilla ends a refused use on the server only. A key still held asks for a new one.
            if (player.level().isClientSide()) {
                player.stopUsingItem();
            }
        }
    }

    private static boolean exempt(Player player, TimeAccelerationState state) {
        return TimeImmunities.sharesAcceleration(player) || AgingConfig.exemptUser() && state.isOwner(player.getUUID());
    }

    // Only changes make a new stack. ItemEntity's synchronized data needs a different value.
    static ItemStack age(ItemStack stack, long before, long now) {
        if (stack.isEmpty() || immune(stack)) {
            return stack;
        }
        if (now / DAY > before / DAY) {
            Item food = AgingConfig.FOOD.get() ? stack.getItemHolder().getData(SPOILAGE) : null;
            if (food != null) {
                return stack.transmuteCopy(food);
            }
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            if (AgingConfig.DISCS.get() && id.getNamespace().equals("minecraft")
                    && id.getPath().startsWith("music_disc_")) {
                return stack.transmuteCopy(Items.DISC_FRAGMENT_5);
            }
            if (AgingConfig.COPPER.get() && stack.getItem() instanceof BlockItem blockItem
                    && blockItem.getBlock() instanceof WeatheringCopper) {
                Block next = DataMapHooks.getNextOxidizedStage(blockItem.getBlock());
                if (next != null && next.asItem() != Items.AIR) {
                    return stack.transmuteCopy(next);
                }
            }
        }
        long wear = now / WEAR - before / WEAR;
        if (wear > 0 && AgingConfig.DURABILITY.get() && stack.isDamageableItem()) {
            int remaining = stack.getMaxDamage() - stack.getDamageValue();
            if (remaining > 1) {
                ItemStack worn = stack.copy();
                worn.setDamageValue(stack.getDamageValue() + (int) Math.min(wear, remaining - 1));
                return worn;
            }
        }
        return stack;
    }

    void reset() {
        visits.clear();
        aged.clear();
        elapsed = 0;
        spared = 0;
        playerIndex = 0;
    }

    void tick(List<ServerPlayer> players, TimeAccelerationState state, long rate) {
        admitJoined();
        previous = elapsed;
        elapsed += rate;
        if (!AgingConfig.CONTAINERS.get() || !AgingConfig.ENABLED.get()) {
            spared = elapsed;
        }
        checks = changes = 0;
        int slots = AgingConfig.SLOTS.get();
        // A quarter of under four slots is none: the whole budget then takes turns, the carried items two ticks in
        // four, the drops and the stored items one each, the shares a larger budget gives them every tick.
        int round = slots < 4 ? turn++ & 3 : -1;
        int count = Math.min(round < 0 ? slots / 4 : round == 2 ? slots : 0, DROPS.size());
        for (int i = 0; i < count && available(); i++) {
            ItemEntity item = DROPS.removeFirst();
            checks++;
            if (item.isRemoved()) {
                continue;
            }
            DROPS.add(item);
            if (state.covers(item.level())) {
                Cursor cursor = visits.computeIfAbsent(item, key -> new Cursor(previous));
                ItemStack old = item.getItem();
                ItemStack next = age(old, cursor.began, elapsed);
                cursor.began = elapsed;
                if (next != old) {
                    changes++;
                    item.setItem(next);
                }
            }
        }
        // Keep a share for stored items. Continue both the player order and the slot order on the next tick.
        int limit = round < 0 ? slots - slots / 4 : round == 3 ? 0 : slots;
        for (int i = 0; i < players.size() && checks < limit && available(); i++) {
            if (playerIndex >= players.size()) {
                playerIndex = 0;
            }
            ServerPlayer player = players.get(playerIndex++);
            if (state.covers(player.level()) && !exempt(player, state)) {
                visit(player.getInventory(), limit, 0);
            }
            else {
                visits.remove(player.getInventory());
                checks++;
            }
        }
    }

    boolean available() {
        return checks < AgingConfig.SLOTS.get() && changes < AgingConfig.ITEM_CHANGES.get();
    }

    void container(Container container) {
        if (AgingConfig.CONTAINERS.get() && available()
                && !(container instanceof RandomizableContainer loot && loot.getLootTable() != null)) {
            visit(container, AgingConfig.SLOTS.get(), spared);
        }
    }

    private void visit(Container inventory, int limit, long floor) {
        Cursor cursor = visits.computeIfAbsent(inventory, key -> new Cursor(previous));
        int size = inventory.getContainerSize();
        if (cursor.slot >= size) {
            cursor.slot = 0;
        }
        if (cursor.slot == 0) {
            cursor.before = cursor.began;
            cursor.began = elapsed;
        }
        // A stack that stayed here had its turn in the pass before this one. An older time is from before a stay elsewhere,
        // or from before the setting spared this inventory.
        long here = Math.max(cursor.before, floor);
        while (cursor.slot < size && checks < limit && available()) {
            int slot = cursor.slot++;
            checks++;
            ItemStack old = inventory.getItem(slot);
            if (old.isEmpty()) {
                continue;
            }
            // a stack not seen before came this tick, as far as the sweep can tell
            Long since = aged.get(old);
            ItemStack next = age(old, since != null && since >= here ? since : previous, elapsed);
            aged.put(next, elapsed);
            if (next != old) {
                changes++;
                inventory.setItem(slot, next);
                inventory.setChanged();
            }
        }
        if (cursor.slot == size) {
            cursor.slot = 0;
        }
    }

    private static final class Cursor {
        int slot;
        // The times this pass and the one before it began at. A drop's pass is its one turn.
        long began;
        long before;

        Cursor(long now) {
            began = now;
        }
    }
}
