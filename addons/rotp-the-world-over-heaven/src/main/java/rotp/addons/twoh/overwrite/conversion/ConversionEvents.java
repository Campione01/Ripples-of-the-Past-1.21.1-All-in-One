package rotp.addons.twoh.overwrite.conversion;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.SlotItemHandler;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Entry;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Phase;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Kind;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Presence;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Site;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Token;

@EventBusSubscriber(modid = "rotp_twoh")
public final class ConversionEvents {
    private static final Map<MinecraftServer, Pending> PENDING = new WeakHashMap<>();

    private static final class Pending {
        final Set<Entity> arrivals = new HashSet<>();
        final Set<ServerPlayer> respawns = new HashSet<>();
        final Set<Entity> deaths = new HashSet<>();
        final Map<Entity, DamageSource> damage = new WeakHashMap<>();
    }

    private ConversionEvents() {}

    private static Pending pending(MinecraftServer server) {
        return PENDING.computeIfAbsent(server, key -> new Pending());
    }

    static void supersedeDeath(LivingEntity revived) {
        if (revived.level() instanceof ServerLevel level) {
            Pending work = PENDING.get(level.getServer());
            if (work != null) work.deaths.removeIf(entity -> entity.getUUID().equals(revived.getUUID()));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level) {
            Entity entity = event.getEntity();
            if (entity instanceof ItemEntity item && !VesselLocations.tokens(item.getItem()).isEmpty()
                    || entity.getPersistentData().hasUUID(ConversionService.SOURCE.toString())) {
                pending(level.getServer()).arrivals.add(entity);
            }
        }
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Entity left = event.getEntity();
        MinecraftServer server = level.getServer();
        Entry entry = ConversionLedger.get(server).body(left.getUUID());
        if (entry == null || entry.player && !entry.vessel()) return;
        ConversionLifecycle.move(server, entry, VesselLocations.entity(left));
        if (!entry.vessel() || left.getRemovalReason() == null || !left.getRemovalReason().shouldDestroy()) return;

        DamageSource damage = pending(server).damage.get(left);
        if (damage != null) ConversionLifecycle.destroyed(server, entry, damage);
        else ConversionLifecycle.destroyed(server, entry, null, null);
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

    @SubscribeEvent
    public static void onPickup(ItemEntityPickupEvent.Post event) {
        if (event.getPlayer() instanceof ServerPlayer player && !VesselLocations.tokens(event.getOriginalStack()).isEmpty()) {
            seeInventory(player);
        }
    }

    @SubscribeEvent
    public static void onContainerClose(PlayerContainerEvent.Close event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        seeInventory(player);
        var menu = event.getContainer();
        if (menu == player.inventoryMenu) return;
        Site site = VesselLocations.physicalContainer(menu)
                .map(pos -> VesselLocations.container(player.serverLevel(), pos))
                .orElse(new Site(Kind.UNTRACKED, player.level().dimension(), player.position(), null));
        Set<Token> seen = new HashSet<>();
        for (Slot slot : menu.slots) {
            if (!(slot.container instanceof Inventory) && (site.kind() == Kind.CONTAINER || slot.getClass() == Slot.class)
                    && (!(slot instanceof SlotItemHandler capability) || capability.getItemHandler() instanceof IItemHandlerModifiable)) {
                ItemStack previous = slot.getItem();
                ItemStack current = previous.copy();
                ConversionLifecycle.sight(player.server, current, site, seen);
                if (!ItemStack.matches(previous, current)) slot.set(current);
            }
        }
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
        if (event.getEntity() instanceof ServerPlayer player) pending(player.server).respawns.add(player);
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        Pending pending = pending(server);
        for (Entity entity : List.copyOf(pending.arrivals)) {
            pending.arrivals.remove(entity);
            seeJoined(server, entity);
        }
        for (Entity death : List.copyOf(pending.deaths)) {
            pending.deaths.remove(death);
            if (death instanceof LivingEntity living && living.isDeadOrDying()) {
                finishDeath(server, living, pending.damage.get(living));
            }
        }
        for (ServerPlayer player : List.copyOf(pending.respawns)) {
            if (player.connection == null || player.hasDisconnected()) pending.respawns.remove(player);
            else if (player.connection.player == player) {
                pending.respawns.remove(player);
                ConversionLifecycle.respawn(player);
            }
        }
        ConversionLifecycle.tick(server);
    }

    /** Receives only actual block removals, after the normal break pipeline accepted the removal. */
    public static void blockRemoved(ServerLevel level, BlockPos pos, BlockState old, ServerPlayer breaker) {
        Entry entry = ConversionLedger.get(level.getServer()).block(level, pos);
        if (entry != null && entry.result.id().equals(BuiltInRegistries.BLOCK.getKey(old.getBlock()))) {
            ConversionLifecycle.destroyed(level.getServer(), entry, breaker, breaker);
        }
    }

    /** Attributes an explosion only after it removes the active vessel at this position. */
    public static void whileBlockExploded(ServerLevel level, BlockPos pos, BlockState before, DamageSource source,
            Runnable explode) {
        MinecraftServer server = level.getServer();
        ConversionLedger ledger = ConversionLedger.get(server);
        Entry entry = ledger.block(level, pos);
        boolean present = entry != null && entry.result.id().equals(BuiltInRegistries.BLOCK.getKey(before.getBlock()))
                && ConversionService.observe(server, entry).presence() == Presence.PRESENT;
        explode.run();
        if (present && ledger.block(level, pos) == entry
                && ConversionService.observe(server, entry).presence() == Presence.ABSENT) {
            ConversionLifecycle.destroyed(server, entry, source);
        }
    }

    /** Retains the cause during a native hurt call that may synchronously remove a vessel entity. */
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
            Entry entry = ConversionService.entityRecord(ConversionLedger.get(server), entity);
            if (entry != null && entry.phase == Phase.ACTIVE && entity.getUUID().equals(entry.site.entity())) {
                ConversionLifecycle.move(server, entry, VesselLocations.entity(entity));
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
            if (damage != null) ConversionLifecycle.destroyed(server, entry, damage);
            else ConversionLifecycle.destroyed(server, entry, null, null);
        }
        else {
            ledger.phase(entry, Phase.DEAD);
        }
    }
}
