package rotp.addons.twoh.overwrite.conversion;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ArmorStandItem;
import net.minecraft.world.item.BoatItem;
import net.minecraft.world.item.EndCrystalItem;
import net.minecraft.world.item.HangingEntityItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MinecartItem;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerDestroyItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.SlotItemHandler;
import rotp.addons.twoh.overwrite.OverwriteEntityCatalogue;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Entry;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Phase;
import rotp.addons.twoh.overwrite.conversion.ConversionLifecycle.Cause;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Kind;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Presence;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Site;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Token;
import rotp.core.api.history.WorldHistory;

@EventBusSubscriber(modid = "rotp_twoh")
public final class ConversionEvents {
    private static final Map<MinecraftServer, Pending> PENDING = new WeakHashMap<>();

    static final class Pending {
        final Set<Entity> arrivals = new HashSet<>();
        /** By player: the game takes the bodies he leaves and gets for equal. */
        final Map<UUID, ServerPlayer> respawns = new HashMap<>();
        final Set<Entity> deaths = new HashSet<>();
        final Map<Entity, DamageSource> damage = new WeakHashMap<>();
        /** Bodies of things that left the world by themselves and whose overwrite is taken back before this tick is over. */
        final Set<UUID> takenBack = new HashSet<>();
        final Map<Token, Use> used = new LinkedHashMap<>();
        final Map<Entry, Change> changed = new LinkedHashMap<>();
        /** Cells of beings that end with an arena and broke in this tick. What the game drops for a mined block comes after its end. */
        final Set<GlobalPos> brokenInArena = new HashSet<>();
        /** Whose doing it is what happens right now. */
        Cause cause = Cause.NONE;
        /** The thing that a player is setting down as an entity right now. */
        @Nullable Token settingDown;
        /** Water that is taken up right now goes into a sponge and not into a bucket. */
        boolean soaking;
        /** The cell whose block, if it ends right now, does so by what it is, else null. */
        @Nullable BlockPos perishing;
    }

    /** A stack that was used, and where it may go on: as a block in a cell or as the entity it was set down as. */
    record Use(@Nullable LivingEntity user, @Nullable GlobalPos cell, @Nullable Entity body) {}

    /**
     * The block of a thing is another one now.
     *
     * @param covered  that one was put or fell there
     * @param perished the block went by what it is and left nothing: a fire went out, snow melted
     */
    record Change(Cause cause, boolean covered, boolean perished) {}

    private ConversionEvents() {}

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        PENDING.remove(event.getServer());
    }

    static Pending pending(MinecraftServer server) {
        return PENDING.computeIfAbsent(server, key -> new Pending());
    }

    /**
     * The thing that is about to leave the world does it by itself, and its overwrite is taken back in this tick: nobody dies
     * with it. Server thread.
     */
    public static void isTakenBack(Entity leaving) {
        if (leaving.level() instanceof ServerLevel level) pending(level.getServer()).takenBack.add(leaving.getUUID());
    }

    static void supersedeDeath(LivingEntity revived) {
        if (revived.level() instanceof ServerLevel level) {
            Pending work = PENDING.get(level.getServer());
            if (work != null) work.deaths.removeIf(entity -> entity.getUUID().equals(revived.getUUID()));
        }
    }

    /** What was seen in this tick before the world went back did not happen. */
    static void rewound(MinecraftServer server) {
        Pending work = PENDING.get(server);
        if (work == null) return;
        work.used.clear();
        work.changed.clear();
        work.deaths.removeIf(dead -> {
            Entity now = dead instanceof ServerPlayer ? server.getPlayerList().getPlayer(dead.getUUID())
                    : ((ServerLevel) dead.level()).getEntity(dead.getUUID());
            return now != null && now != dead;
        });
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level) {
            Entity entity = event.getEntity();
            if (event.loadedFromDisk()) ConversionLifecycle.loaded(level.getServer(), entity);
            Pending pending = pending(level.getServer());
            if (entity instanceof ItemEntity item && !VesselLocations.tokens(item.getItem()).isEmpty()
                    || entity.getPersistentData().hasUUID(ConversionService.SOURCE.toString())) {
                pending.arrivals.add(entity);
            }
            if (pending.settingDown != null && !(entity instanceof ItemEntity)) {
                pending.used.putIfAbsent(pending.settingDown, new Use(null, null, entity));
            }
        }
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Entity left = event.getEntity();
        MinecraftServer server = level.getServer();
        // A rewind takes bodies out to make them again as they were.
        if (WorldHistory.isApplying(server)) return;
        ConversionLedger ledger = ConversionLedger.get(server);
        for (Entry carried : ledger.carriedBy(left.getUUID())) {
            ConversionLifecycle.move(server, carried, VesselLocations.carrier(left));
        }
        Entry entry = ledger.body(left.getUUID());
        if (entry == null || entry.player && !entry.vessel()) return;
        ConversionLifecycle.move(server, entry, VesselLocations.entity(left));
        if (!entry.vessel() || left.getRemovalReason() == null || !left.getRemovalReason().shouldDestroy()
                || pending(server).takenBack.contains(left.getUUID())) return;

        DamageSource damage = pending(server).damage.get(left);
        if (damage != null) ConversionLifecycle.destroyed(server, entry, Cause.of(damage));
        else if (ended(left)) ConversionLifecycle.destroyed(server, entry, Cause.NONE, hasLainItsTime(left));
    }

    /** Whether this is an item that has been on the ground as long as the game lets one be there. */
    private static boolean hasLainItsTime(Entity left) {
        return left instanceof ItemEntity item && item.getAge() >= item.lifespan;
    }

    /** A lasting thing that is taken out of the world without such an end was carried off by somebody or something. */
    private static boolean ended(Entity left) {
        if (left.getRemovalReason() == Entity.RemovalReason.KILLED
                || left.getY() < left.level().getMinBuildHeight() - 64) return true;
        if (left instanceof ItemEntity) return hasLainItsTime(left);
        if (left instanceof BlockAttachedEntity attached) return !attached.survives();
        return !(left instanceof VehicleEntity || left instanceof LivingEntity);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel level)) return;
        var living = event.getEntity();
        var ledger = ConversionLedger.get(level.getServer());
        Entry entry = living instanceof ServerPlayer ? ledger.subject(living.getUUID()) : ledger.body(living.getUUID());
        if (entry == null || entry.phase != Phase.ACTIVE || entry.player && entry.vessel()) return;
        Pending pending = pending(level.getServer());
        pending.deaths.add(living);
        if (entry.vessel() && !entry.player) pending.damage.put(living, event.getSource());
    }

    /** The game has made another creature of a form, as a drowned of a zombie. That one is the being now, and its undo ends that one. */
    @SubscribeEvent
    public static void onTurned(LivingConversionEvent.Post event) {
        if (!(event.getEntity().level() instanceof ServerLevel level) || event.getOutcome() == event.getEntity()) return;
        Entry entry = ConversionLedger.get(level.getServer()).body(event.getEntity().getUUID());
        if (entry == null || entry.player || entry.vessel()) return;
        ConversionService.stamp(event.getOutcome(), entry);
        nowIs(level.getServer(), entry, event.getOutcome());
    }

    private static void nowIs(MinecraftServer server, Entry entry, LivingEntity body) {
        ConversionLifecycle.become(server, entry, new ConversionResult(ConversionResult.Kind.CREATURE, EntityType.getKey(body.getType())),
                VesselLocations.entity(body), List.of());
    }

    /** Nothing of a form outlasts the arena that it ends with. What others put into it is theirs and lies down. */
    @SubscribeEvent
    public static void onBlockDrops(BlockDropsEvent event) {
        if (!VesselBlockTrail.leavesNothing(event.getLevel(), event.getPos())) return;
        // A shulker box would have it in its own item.
        if (event.getBlockEntity() instanceof Container box) Containers.dropContents(event.getLevel(), event.getPos(), box);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onPickup(ItemEntityPickupEvent.Post event) {
        if (event.getPlayer() instanceof ServerPlayer player && !VesselLocations.tokens(event.getOriginalStack()).isEmpty()) {
            seeInventory(player);
        }
    }

    @SubscribeEvent
    public static void onContainerClose(PlayerContainerEvent.Close event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var menu = event.getContainer();
        if (menu == player.inventoryMenu) {
            seeInventory(player);
            return;
        }
        VesselLocations.closed(menu);
        seeInventory(player);
        Site box = VesselLocations.physicalContainer(menu)
                .map(pos -> VesselLocations.container(player.serverLevel(), pos)).orElse(null);
        Set<Token> seen = new HashSet<>();
        for (Slot slot : menu.slots) {
            ItemStack previous = slot.getItem();
            var tokens = slot.container instanceof Inventory ? List.<Token>of() : VesselLocations.tokens(previous);
            if (tokens.isEmpty() || slot instanceof SlotItemHandler capability
                    && !(capability.getItemHandler() instanceof IItemHandlerModifiable)) continue;
            Site site = box != null ? box : VesselLocations.storageOf(player, tokens.getFirst());
            // An unknown menu's own kinds of slots may show a mere picture of the stack.
            if (site.kind() == Kind.UNTRACKED && slot.getClass() != Slot.class) continue;
            ItemStack current = previous.copy();
            ConversionLifecycle.sight(player.server, current, site, seen);
            if (!ItemStack.matches(previous, current)) slot.set(current);
        }
    }

    @SubscribeEvent
    public static void onUsedUp(PlayerDestroyItemEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) used(player, event.getOriginal());
    }

    @SubscribeEvent
    public static void onCrafted(PlayerEvent.ItemCraftedEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        for (int slot = 0; slot < event.getInventory().getContainerSize(); slot++) usedUp(player, event.getInventory().getItem(slot));
    }

    /** Whatever comes to its end while a player uses what he holds or a block is his doing. */
    public static InteractionResult whileUsing(ServerPlayer player, ItemStack held, Supplier<InteractionResult> use) {
        Pending pending = pending(player.server);
        Cause causeBefore = pending.cause;
        Token before = pending.settingDown;
        pending.cause = new Cause(player, player);
        pending.settingDown = setDownAsEntity(player.serverLevel(), held) ? VesselLocations.token(held).orElse(null) : null;
        try {
            return use.get();
        }
        finally {
            pending.cause = causeBefore;
            pending.settingDown = before;
        }
    }

    private static boolean setDownAsEntity(ServerLevel level, ItemStack held) {
        Item item = held.getItem();
        return item instanceof BoatItem || item instanceof MinecartItem || item instanceof ArmorStandItem
                || item instanceof HangingEntityItem || item instanceof EndCrystalItem
                || !VesselLocations.tokens(held).isEmpty() && OverwriteEntityCatalogue.setsDown(item, level);
    }

    /** What is eaten, burnt, worn out or worked into something else ends here, unless it is found again before the tick is over. */
    public static void whileUsed(ItemStack stack, @Nullable LivingEntity user, Runnable use) {
        ItemStack before = user != null && user.level() instanceof ServerLevel && !VesselLocations.tokens(stack).isEmpty()
                ? stack.copy() : ItemStack.EMPTY;
        use.run();
        if (!before.isEmpty() && stack.isEmpty()) used(user, before);
    }

    /** A taken item goes on in a jukebox, on a lectern or over a fire. */
    public static void handedOn(ItemStack taken, @Nullable LivingEntity user) {
        if (user != null && user.level() instanceof ServerLevel level) {
            for (Token token : VesselLocations.tokens(taken)) pending(level.getServer()).used.remove(token);
        }
    }

    public static void whileBurning(ServerLevel level, AbstractFurnaceBlockEntity furnace, Runnable burn) {
        List<Token> before = furnaceTokens(furnace);
        burn.run();
        if (before.isEmpty()) return;
        List<Token> after = furnaceTokens(furnace);
        for (Token token : before) {
            Entry entry = after.contains(token) ? null : current(level.getServer(), token);
            if (entry == null) continue;
            ConversionLifecycle.move(level.getServer(), entry, VesselLocations.container(level, furnace.getBlockPos()));
            ConversionLifecycle.destroyed(level.getServer(), entry, Cause.NONE);
        }
    }

    private static List<Token> furnaceTokens(AbstractFurnaceBlockEntity furnace) {
        var fuel = VesselLocations.tokens(furnace.getItem(1));
        var ingredient = VesselLocations.tokens(furnace.getItem(0));
        if (fuel.isEmpty()) return ingredient;
        var both = new ArrayList<>(fuel);
        both.addAll(ingredient);
        return both;
    }

    /** What is set down as an entity goes on as that; if none was seen, its trail is lost and nobody has ended it. */
    private static void used(LivingEntity user, ItemStack stack) {
        if (user.level() instanceof ServerLevel level && !setDownAsEntity(level, stack)) usedUp(user, stack);
    }

    private static void usedUp(LivingEntity user, ItemStack stack) {
        for (Token token : VesselLocations.tokens(stack)) {
            pending(user.getServer()).used.putIfAbsent(token, new Use(user, null, null));
        }
    }

    private static void settleUse(MinecraftServer server, Token token, Use use) {
        Entry entry = current(server, token);
        if (entry == null) return;
        var seen = ConversionService.locate(server, entry);
        if (seen.presence() == Presence.PRESENT) {
            ConversionLifecycle.move(server, entry, seen.site());
            return;
        }
        if (use.cell() != null && VesselBlockTrail.putDown(server, entry, use.cell())) return;
        Entity body = use.body();
        if (body != null && body.isAlive()) {
            ConversionService.stamp(body, entry);
            ConversionLifecycle.become(server, entry, new ConversionResult(ConversionResult.Kind.OBJECT, EntityType.getKey(body.getType())),
                    VesselLocations.entity(body), List.of());
            return;
        }
        LivingEntity user = use.user();
        if (user != null) {
            ConversionLifecycle.move(server, entry, user instanceof ServerPlayer player
                    ? VesselLocations.inventory(player) : VesselLocations.carrier(user));
        }
        ConversionLifecycle.destroyed(server, entry, new Cause(user, user));
    }

    @Nullable
    private static Entry current(MinecraftServer server, Token token) {
        Entry entry = ConversionLedger.get(server).get(token.id());
        return entry != null && entry.phase == Phase.ACTIVE && entry.token().equals(token) ? entry : null;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ConversionLifecycle.login(player);
            seeInventory(player);
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!event.isEndConquered()) ConversionLifecycle.takeOffEnded(player);
        pending(player.server).respawns.put(player.getUUID(), player);
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        Pending pending = pending(server);
        for (Entity entity : List.copyOf(pending.arrivals)) {
            pending.arrivals.remove(entity);
            seeJoined(server, entity);
        }
        for (var use : List.copyOf(pending.used.entrySet())) {
            pending.used.remove(use.getKey());
            settleUse(server, use.getKey(), use.getValue());
        }
        for (var change : List.copyOf(pending.changed.entrySet())) {
            pending.changed.remove(change.getKey());
            VesselBlockTrail.settle(server, change.getKey(), change.getValue());
        }
        pending.brokenInArena.clear();
        pending.takenBack.clear();
        for (Entity death : List.copyOf(pending.deaths)) {
            pending.deaths.remove(death);
            if (death instanceof LivingEntity living && living.isDeadOrDying()) {
                finishDeath(server, living, pending.damage.get(living));
            }
        }
        for (ServerPlayer player : List.copyOf(pending.respawns.values())) {
            boolean gone = player.connection == null || player.hasDisconnected();
            if (!gone && player.connection.player != player) continue;
            pending.respawns.remove(player.getUUID());
            if (!gone) ConversionLifecycle.respawn(player);
        }
        ConversionLifecycle.tick(server);
    }

    /** Retains the cause while a blow or a black hole may take the entity of a thing out of the world at once. */
    public static boolean whileDamaged(Entity entity, DamageSource source, BooleanSupplier hurt) {
        if (!(entity.level() instanceof ServerLevel level)
                || ConversionLedger.get(level.getServer()).body(entity.getUUID()) == null) return hurt.getAsBoolean();
        Pending pending = pending(level.getServer());
        DamageSource before = pending.damage.put(entity, source);
        try {
            return hurt.getAsBoolean();
        }
        finally {
            if (before == null) pending.damage.remove(entity);
            else pending.damage.put(entity, before);
        }
    }

    /** A creative packet may copy the item, but only the original slot can retain the conversion stamp. */
    public static ItemStack creativeStack(ServerPlayer player, int slot, ItemStack incoming) {
        if (VesselLocations.tokens(incoming).isEmpty()) return incoming;
        if (slot >= 0 && slot < player.inventoryMenu.slots.size()
                && ItemStack.matches(player.inventoryMenu.getSlot(slot).getItem(), incoming)) return incoming;
        ItemStack copy = incoming.copy();
        VesselLocations.stripWhere(copy, token -> true);
        return copy;
    }

    private static void seeJoined(MinecraftServer server, Entity entity) {
        if (!(entity.level() instanceof ServerLevel level) || !entity.isAlive()
                || VesselLocations.entityAt(level, VesselLocations.entity(entity)) != entity) return;
        if (entity instanceof ItemEntity item) {
            ItemStack previous = item.getItem();
            ItemStack current = previous.copy();
            ConversionLifecycle.sight(server, current, VesselLocations.entity(entity));
            if (!ItemStack.matches(previous, current)) item.setItem(current);
        }
        else {
            Entry entry = ConversionService.stampedFor(ConversionLedger.get(server), entity);
            if (entry == null || entry.phase != Phase.ACTIVE) return;
            if (entity.getUUID().equals(entry.site.entity())) {
                ConversionLifecycle.move(server, entry, VesselLocations.entity(entity));
            }
            // A rewind took back what the game had made of it.
            else if (!entry.player && !entry.vessel() && !entry.walks() && entity instanceof LivingEntity body
                    && ConversionService.observe(server, entry).presence() == Presence.ABSENT) {
                nowIs(server, entry, body);
            }
        }
    }

    private static void seeInventory(ServerPlayer player) {
        var inventory = player.getInventory();
        Site site = VesselLocations.inventory(player);
        Set<Token> seen = new HashSet<>();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack previous = inventory.getItem(i);
            if (!VesselLocations.tokens(previous).isEmpty()) {
                ItemStack current = previous.copy();
                ConversionLifecycle.sight(player.server, current, site, seen);
                if (!ItemStack.matches(previous, current)) inventory.setItem(i, current);
            }
        }
    }

    private static void finishDeath(MinecraftServer server, Entity entity, DamageSource damage) {
        var ledger = ConversionLedger.get(server);
        Entry entry = entity instanceof ServerPlayer ? ledger.subject(entity.getUUID()) : ledger.body(entity.getUUID());
        if (entry == null || entry.phase != Phase.ACTIVE) return;
        if (entry.vessel()) {
            ConversionLifecycle.destroyed(server, entry, damage != null ? Cause.of(damage) : Cause.NONE);
        }
        else {
            ledger.phase(entry, Phase.DEAD);
        }
    }
}
