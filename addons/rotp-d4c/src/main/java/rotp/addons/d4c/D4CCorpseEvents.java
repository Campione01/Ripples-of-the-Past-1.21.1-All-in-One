package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import rotp.addons.d4c.D4CCorpseRegistry.HolderKind;
import rotp.addons.d4c.D4CCorpseRegistry.State;
import rotp.addons.d4c.D4CCorpseRegistry.Verdict;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Where the Saint Corpse registry sees the world (R773 corpse design, sections 1, 2 and 5): a scan of each player every
 * 20 ticks (inventory and absorbed parts), item entities joining and leaving, logging out,
 * and a death with absorbed parts. A copy beyond the one real part becomes a replica.
 */
@EventBusSubscriber(modid = D4CAddon.MOD_ID)
public final class D4CCorpseEvents {
    static final int SCAN_INTERVAL_TICKS = 20;

    private D4CCorpseEvents() {}

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % SCAN_INTERVAL_TICKS == 0) {
            scan(player);
            D4CCorpseGuidance.tickPlayer(player);
        }
    }

    static void reconcileSpring(MinecraftServer server, D4CCorpseRegistry registry,
            @Nullable UUID holder, @Nullable UUID claimDrop) {
        if (holder == null) return;
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(claimDrop == null ? holder : claimDrop);
            if (entity instanceof ServerPlayer player) {
                endInterruptedTrain(player, registry);
                scan(player);
            } else if (entity instanceof LivingEntity npc) {
                endInterruptedTrain(npc, registry);
                D4CNpcCustody.reconcileSpring(npc, registry);
            } else if (entity instanceof ItemEntity drop && registry.recalled(drop.getItem())
                    && registry.settleReceipt(drop.getItem(), HolderKind.ITEM_ENTITY, drop.getUUID(), null,
                            level, drop.blockPosition(), null, 0)) {
                drop.discard();
            }
        }
    }

    private static void endInterruptedTrain(LivingEntity holder, D4CCorpseRegistry registry) {
        if (!registry.interrupted(holder.getUUID())) return;
        var user = D4CLoveTrainManga.runningUser(holder);
        if (user == null && holder instanceof ServerPlayer player) user = player;
        if (user != null) D4CPhase2BService.endMangaLoveTrain(user, null);
        if (!(holder instanceof ServerPlayer)) {
            for (var parent : registry.instances(D4CAddon.COMPLETE_SAINT_CORPSE.get())) {
                if (parent.state() == State.REMAINDER && holder.getUUID().equals(parent.holder())) {
                    registry.distribute(parent.token(), null, (ServerLevel) holder.level(), holder.blockPosition(), null, 0);
                }
            }
        }
    }

    /** Reconciles carried and stored parts before publishing the player's effective part set. */
    static void scan(ServerPlayer player) {
        scan(player, true);
    }

    private static void scan(ServerPlayer player, boolean notifyAbsorbedChanges) {
        D4CCorpseRegistry registry = D4CCorpseRegistry.get(player.server);
        registry.deliverRemainders(player);
        if (player.isAlive()) deliverCorpseReturns(player);
        applyPendingRemovals(player, registry, notifyAbsorbedChanges);
        boolean enforced = D4CCorpseRegistry.enforced(player.server);
        if (player.isSpectator()) {
            List<ItemStack> carried = new ArrayList<>();
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                ItemStack stack = player.getInventory().getItem(i);
                if (D4CSaintCorpse.isCorpse(stack) && (!enforced || registry.activeStack(stack))) carried.add(stack);
            }
            publishHeld(player, carried);
            return;
        }

        Set<UUID> seen = new HashSet<>();
        List<ItemStack> carried = scanInventory(player, registry, enforced, seen);
        if (enforced) {
            corpseReturns(player).stream().map(stack -> stack.get(D4CSaintCorpse.TOKEN.get())).forEach(seen::add);
            scanCarried(player, player.containerMenu, registry, seen);
            if (player.inventoryMenu != player.containerMenu) scanCarried(player, player.inventoryMenu, registry, seen);
            scanEnder(player, registry, seen);
            noteDeparted(player, registry, seen);
            reconcileAbsorbed(player, registry, notifyAbsorbedChanges);
            reconcilePairs(player, registry);
            carried.removeIf(ItemStack::isEmpty);
        }
        publishHeld(player, carried);
        D4CCorpseAwakenings.check(player);
        D4CSaintCorpseAwakeningService.onReceived(player, carried, D4CSaintCorpse.absorbed(player));
        D4CDevilPalms.checkEntry(player);
    }

    /** The command already delivered this stack. Claim and publish it in the same server tick. */
    public static void reconcileGivenCorpse(ServerPlayer player) {
        if (!player.isSpectator() && D4CCorpseRegistry.enforced(player.server)) {
            D4CCorpseRegistry registry = D4CCorpseRegistry.get(player.server);
            List<ItemStack> carried = scanInventory(player, registry, true, new HashSet<>());
            reconcilePairs(player, registry);
            carried.removeIf(ItemStack::isEmpty);
            publishHeld(player, carried);
        }
    }

    private static void scanCarried(ServerPlayer player, net.minecraft.world.inventory.AbstractContainerMenu menu,
            D4CCorpseRegistry registry, Set<UUID> seen) {
        ItemStack stack = menu.getCarried();
        ItemStack kept = look(player, registry, true, stack, seen);
        if (kept != stack) menu.setCarried(kept);
    }

    private static void scanEnder(ServerPlayer player, D4CCorpseRegistry registry, Set<UUID> seen) {
        var ender = player.getEnderChestInventory();
        for (int i = 0; i < ender.getContainerSize(); i++) {
            ItemStack raw = ender.getItem(i);
            if (!D4CSaintCorpse.isCorpse(raw)) continue;
            if (registry.recalled(raw)) {
                if (registry.settleReceipt(raw, HolderKind.ENDER_CHEST, player.getUUID(), player, player.serverLevel(),
                        player.blockPosition(), null, 0)) ender.setItem(i, ItemStack.EMPTY);
                continue;
            }
            UUID token = raw.get(D4CSaintCorpse.TOKEN.get());
            if (token != null && seen.contains(token) || registry.sight(raw, HolderKind.ENDER_CHEST, player.getUUID(),
                    player.serverLevel(), null) == Verdict.REPLICA) {
                ender.setItem(i, replicaOf(raw));
            } else {
                seen.add(raw.get(D4CSaintCorpse.TOKEN.get()));
            }
        }
    }

    private static void reconcilePairs(ServerPlayer player, D4CCorpseRegistry registry) {
        Map<UUID, Runnable> inventory = new LinkedHashMap<>();
        Map<UUID, Runnable> equipped = new LinkedHashMap<>();
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (registry.activeStack(stack)) {
                var holders = i >= player.getInventory().items.size() ? equipped : inventory;
                holders.put(stack.get(D4CSaintCorpse.TOKEN.get()), () -> stack.setCount(0));
            }
        }
        ItemStack cursor = player.containerMenu.getCarried();
        if (registry.activeStack(cursor)) {
            inventory.put(cursor.get(D4CSaintCorpse.TOKEN.get()), () -> cursor.setCount(0));
        }
        registry.reconcilePlayer(player, inventory, equipped);
    }

    private static List<ItemStack> scanInventory(ServerPlayer player, D4CCorpseRegistry registry, boolean enforced,
            Set<UUID> seen) {
        List<ItemStack> received = new ArrayList<>();
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            ItemStack kept = look(player, registry, enforced, stack, seen);
            if (kept != stack) {
                player.getInventory().setItem(slot, kept);
            }
            // A kept receipt waits for its recorded holder to be checked. It counts as no part.
            else if (D4CSaintCorpse.isCorpse(stack) && !(enforced && registry.recalled(stack))) {
                received.add(stack);
            }
        }
        return received;
    }

    static void refreshHeld(ServerPlayer player) {
        var registry = D4CCorpseRegistry.get(player.server);
        boolean enforced = D4CCorpseRegistry.enforced(player.server);
        List<ItemStack> carried = new ArrayList<>();
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (D4CSaintCorpse.isCorpse(stack) && (!enforced || registry.activeStack(stack))) carried.add(stack);
        }
        publishHeld(player, carried);
    }

    private static void publishHeld(ServerPlayer player, List<ItemStack> carried) {
        Set<ResourceLocation> held = new LinkedHashSet<>();
        for (ResourceLocation id : D4CSaintCorpse.absorbed(player)) {
            if (D4CSaintCorpse.part(id) != null) {
                held.add(id);
            }
        }
        carried.forEach(stack -> includeHeld(held, stack));
        var registry = D4CCorpseRegistry.get(player.server);
        boolean enforced = D4CCorpseRegistry.enforced(player.server);
        ItemStack cursor = player.containerMenu.getCarried();
        if (D4CSaintCorpse.isPart(cursor.getItem()) && (!enforced || registry.activeStack(cursor))) {
            includeHeld(held, cursor);
        }
        Set<ResourceLocation> previous = player.getExistingDataOrNull(D4CSaintCorpse.HELD);
        if (held.isEmpty()) {
            if (previous != null) {
                player.removeData(D4CSaintCorpse.HELD);
            }
        }
        else if (!held.equals(previous)) {
            player.setData(D4CSaintCorpse.HELD, Set.copyOf(held));
        }
    }

    private static void includeHeld(Set<ResourceLocation> held, ItemStack stack) {
        if (D4CCorpseRegistry.isWrapper(stack.getItem())) {
            D4CCorpseRegistry.wrappedKinds(stack.getItem()).forEach(part -> held.add(D4CSaintCorpse.id(part)));
        }
        else {
            held.add(D4CSaintCorpse.id(stack.getItem()));
        }
    }

    // A corpse stack in the player's hands: real, adopted, or turned into a replica (returned in its place).
    private static ItemStack look(ServerPlayer player, D4CCorpseRegistry registry, boolean enforced, ItemStack stack,
            Set<UUID> seen) {
        if (!enforced || !D4CSaintCorpse.isCorpse(stack)) {
            return stack;
        }
        if (registry.recalled(stack)) {
            return registry.settleReceipt(stack, HolderKind.PLAYER, player.getUUID(), player, player.serverLevel(),
                    player.blockPosition(), null, 0) ? ItemStack.EMPTY : stack;
        }
        UUID token = stack.get(D4CSaintCorpse.TOKEN.get());
        Verdict verdict = token != null && seen.contains(token)
                ? Verdict.REPLICA
                : registry.sight(stack, HolderKind.PLAYER, player.getUUID(), player.serverLevel(),
                        player.blockPosition());
        if (verdict == Verdict.REPLICA) {
            if (token != null && D4CSaintCorpse.isEye(stack.getItem()) && stack.has(D4CSaintCorpse.SEALED_STAND.get())) {
                registry.noteConflictingSeal(stack);
            }
            ItemStack replica = replicaOf(stack);
            tellReplica(player, stack);
            return replica;
        }
        UUID now = stack.get(D4CSaintCorpse.TOKEN.get());
        if (now != null) {
            seen.add(now);
        }
        return stack;
    }

    private static void noteDeparted(ServerPlayer player, D4CCorpseRegistry registry, Set<UUID> seen) {
        for (Item part : D4CSaintCorpse.parts()) noteDeparted(player, registry, seen, part);
        noteDeparted(player, registry, seen, D4CAddon.COMPLETE_SAINT_CORPSE.get());
        noteDeparted(player, registry, seen, D4CAddon.SAINT_CORPSE_EYE_BUNDLE.get());
    }

    private static void noteDeparted(ServerPlayer player, D4CCorpseRegistry registry, Set<UUID> seen, Item part) {
        for (D4CCorpseRegistry.Entry entry : registry.instances(part)) {
            if (entry.state() == State.STACK && entry.holderKind() == HolderKind.PLAYER
                    && player.getUUID().equals(entry.holder()) && !seen.contains(entry.token())) {
                registry.leftHolder(entry, player);
            }
        }
    }

    private static void reconcileAbsorbed(ServerPlayer player, D4CCorpseRegistry registry, boolean notifyHolder) {
        Set<ResourceLocation> previous = D4CSaintCorpse.absorbed(player);
        Set<ResourceLocation> kept = new LinkedHashSet<>();
        for (Item part : D4CSaintCorpse.parts()) {
            ResourceLocation id = D4CSaintCorpse.id(part);
            var body = registry.body(part, player.getUUID());
            if (body != null && body.state() == State.ABSORBED) {
                kept.add(id);
            } else if (body == null && previous.contains(id) && registry.canAdoptBody(player, part)) {
                registry.absorbed(player, Set.of(part));
                kept.add(id);
            } else if (body == null && previous.contains(id) && !registry.bodyWasTracked(player.getUUID(), part)) {
                ItemStack original = new ItemStack(part);
                give(player, replicaOf(original));
                tellReplica(player, original);
            }
        }
        if (!kept.equals(previous)) D4CSaintCorpse.setAbsorbed(player, kept, notifyHolder);
    }

    private static void applyPendingRemovals(ServerPlayer player, D4CCorpseRegistry registry, boolean notifyHolder) {
        if (registry.pendingRemovals(player.getUUID()).isEmpty()) {
            return;
        }
        Set<ResourceLocation> removed = registry.takePendingRemovals(player.getUUID());
        Set<ResourceLocation> kept = new LinkedHashSet<>(D4CSaintCorpse.absorbed(player));
        kept.removeAll(removed);
        D4CSaintCorpse.setAbsorbed(player, kept, notifyHolder);
    }

    static boolean carriesToken(ServerPlayer player, @Nullable UUID token, ItemStack except) {
        if (token == null) return false;
        D4CCorpseRegistry registry = D4CCorpseRegistry.get(player.server);
        java.util.function.Predicate<ItemStack> holds = stack -> stack != except
                && token.equals(stack.get(D4CSaintCorpse.TOKEN.get())) && registry.activeStack(stack);
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            if (holds.test(player.getInventory().getItem(slot))) return true;
        }
        if (holds.test(player.containerMenu.getCarried()) || holds.test(player.inventoryMenu.getCarried())) return true;
        if (corpseReturns(player).stream().anyMatch(holds)) return true;
        for (var slot : player.containerMenu.slots) {
            if (slot.container instanceof net.minecraft.world.inventory.CraftingContainer && holds.test(slot.getItem())) {
                return true;
            }
        }
        return false;
    }
    // ------------------------------------------------------------------ item entities

    @SubscribeEvent(receiveCanceled = true)
    public static void onNpcJoin(EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof LivingEntity npc) || npc instanceof net.minecraft.world.entity.player.Player
                || !(event.getLevel() instanceof ServerLevel level) || level.getServer().overworld() == null) return;
        if (event.isCanceled()) {
            // History discards a stored companion at load, after handing over its stacks.
            if (event.loadedFromDisk() && npc.getRemovalReason() == Entity.RemovalReason.DISCARDED
                    && D4CCompanions.isCompanion(npc) && D4CCorpseRegistry.enforced(level.getServer())) {
                D4CNpcCustody.layAfterRewind(npc, level);
            }
            return;
        }
        var registry = D4CCorpseRegistry.get(level.getServer());
        if (!event.loadedFromDisk() && D4CCorpseRegistry.enforced(level.getServer())) {
            registry.restoreNpcBody(npc);
        }
        if (!registry.hasSpringChanges()) return;
        endInterruptedTrain(npc, registry);
        D4CNpcCustody.reconcileSpring(npc, registry);
    }

    @SubscribeEvent
    public static void onItemJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof ItemEntity item)) {
            return;
        }
        ItemStack stack = item.getItem();
        if (!D4CSaintCorpse.isCorpse(stack)) {
            // Burnt or blown up a box lets its contents fall, of age it takes them with it.
            if (hasPartInside(stack)) item.setUnlimitedLifetime();
            return;
        }
        var registry = D4CCorpseRegistry.get(level.getServer());
        if (registry.recalled(stack)) {
            if (registry.settleReceipt(stack, HolderKind.ITEM_ENTITY, item.getUUID(), null, level, item.blockPosition(),
                    null, 0)) {
                event.setCanceled(true);
            } else {
                // The receipt still answers for its children. It must outlast the wait like an original.
                item.setUnlimitedLifetime();
                item.setInvulnerable(true);
            }
            return;
        }
        ask(item);
        if (D4CSaintCorpse.isCorpse(item.getItem())) {
            item.setUnlimitedLifetime();
            item.setInvulnerable(true);
        }
    }

    // A shulker box or a bundle, a bundle in a box too.
    private static boolean hasPartInside(ItemStack stack) {
        var box = stack.get(DataComponents.CONTAINER);
        var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        return box != null && box.nonEmptyStream().anyMatch(D4CCorpseEvents::isOrHasPart)
                || bundle != null && bundle.itemCopyStream().anyMatch(D4CCorpseEvents::isOrHasPart);
    }

    private static boolean isOrHasPart(ItemStack stack) {
        return D4CSaintCorpse.isCorpse(stack) || hasPartInside(stack);
    }

    /**
     * Lets an original fall out of a thing that goes, or is emptied, without a drop of its own. Out of a shulker box or a
     * bundle the originals fall alone; the box stays in its place without them.
     *
     * @param put writes the place the stack is in; it is empty before the stack falls
     * @return false when nothing has changed: no original, one still held where it is booked, or the join was refused
     */
    static boolean layDown(ServerLevel level, Vec3 at, ItemStack stack, Consumer<ItemStack> put) {
        if (!D4CCorpseRegistry.enforced(level.getServer())) return false;
        if (!D4CSaintCorpse.isCorpse(stack)) {
            return hasPartInside(stack) && layContentsDown(level, at, stack, put);
        }
        put.accept(ItemStack.EMPTY);
        if (D4CCorpseRegistry.get(level.getServer()).isTheOriginal(stack, level.getServer())) {
            ItemEntity drop = new ItemEntity(level, at.x, at.y, at.z, stack);
            drop.setDefaultPickUpDelay();
            if (level.addFreshEntity(drop)) return true;
        }
        put.accept(stack);
        return false;
    }

    private static boolean layContentsDown(ServerLevel level, Vec3 at, ItemStack stack, Consumer<ItemStack> put) {
        ItemStack left = stack.copy();
        boolean laid = false;
        var box = stack.get(DataComponents.CONTAINER);
        if (box != null) {
            List<ItemStack> contents = new ArrayList<>(box.stream().toList());
            laid = layEachDown(level, at, contents);
            left.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(contents));
        }
        var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null) {
            List<ItemStack> contents = new ArrayList<>(bundle.itemCopyStream().toList());
            laid |= layEachDown(level, at, contents);
            contents.removeIf(ItemStack::isEmpty);
            left.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(contents));
        }
        if (laid) put.accept(left);
        return laid;
    }

    private static boolean layEachDown(ServerLevel level, Vec3 at, List<ItemStack> contents) {
        boolean laid = false;
        for (int i = 0; i < contents.size(); i++) {
            int place = i;
            laid |= layDown(level, at, contents.get(place), stack -> contents.set(place, stack));
        }
        return laid;
    }

    // Server thread only. What holds an original whose booked place could not be asked. A player's bag, a maid's and a
    // storage cart are asked at every scan of theirs, a chest by D4CCorpseStorage.
    private static final Set<Entity> WAITING = Collections.newSetFromMap(new WeakHashMap<>());

    /** Books what this creature, item or item frame holds to it, or makes a replica of it; asks again later where it has to wait. */
    static void ask(Entity holder) {
        boolean answered = holder instanceof LivingEntity npc ? D4CNpcCustody.bookCarried(npc)
                : holder instanceof ItemEntity item ? bookLying(item, item.getItem(), replica -> {
                    item.setItem(replica);
                    item.setInvulnerable(false);
                })
                : !(holder instanceof ItemFrame frame) || bookLying(frame, frame.getItem(), frame::setItem);
        if (answered) WAITING.remove(holder);
        else WAITING.add(holder);
    }

    private static boolean bookLying(Entity place, ItemStack stack, Consumer<ItemStack> put) {
        if (!(place.level() instanceof ServerLevel level) || !D4CSaintCorpse.isCorpse(stack)) return true;
        var registry = D4CCorpseRegistry.get(level.getServer());
        if (registry.recalled(stack)) {
            if (registry.settleReceipt(stack, HolderKind.ITEM_ENTITY, place.getUUID(), null, level, place.blockPosition(),
                    null, 0)) put.accept(ItemStack.EMPTY);
            return true;
        }
        Verdict verdict = registry.sight(stack, HolderKind.ITEM_ENTITY, place.getUUID(), level, place.blockPosition());
        if (verdict == Verdict.REPLICA) put.accept(replicaOf(stack));
        return verdict != Verdict.WAITS;
    }

    @SubscribeEvent
    public static void askAgain(EntityTickEvent.Post event) {
        Entity holder = event.getEntity();
        if (!WAITING.isEmpty() && holder.tickCount % SCAN_INTERVAL_TICKS == 0 && WAITING.contains(holder)) ask(holder);
    }

    // The frame has the part only after this event, and the hand still has it for a moment then: asked at a tick of its own.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onFrameUse(PlayerInteractEvent.EntityInteract event) {
        if (event.getTarget() instanceof ItemFrame frame && frame.level() instanceof ServerLevel
                && D4CSaintCorpse.isCorpse(event.getItemStack())) WAITING.add(frame);
    }

    @SubscribeEvent
    public static void onFrameJoin(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof ItemFrame frame && event.getLevel() instanceof ServerLevel
                && D4CSaintCorpse.isCorpse(frame.getItem())) WAITING.add(frame);
    }

    @SubscribeEvent
    public static void rescueCorpseDrop(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof ItemEntity drop && drop.level() instanceof ServerLevel level
                && drop.getY() < level.getMinBuildHeight()
                && (drop.isInvulnerable() && D4CSaintCorpse.isCorpse(drop.getItem()) || hasPartInside(drop.getItem()))) {
            drop.setPos(drop.getX(), level.getMinBuildHeight() + 4.0D, drop.getZ());
            drop.setDeltaMovement(0.0D, 0.0D, 0.0D);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeathDrops(LivingDropsEvent event) {
        event.getDrops().stream().filter(drop -> D4CSaintCorpse.isCorpse(drop.getItem()))
                .forEach(D4CCorpseEvents::scatterDeathDrop);
    }

    static void scatterDeathDrop(ItemEntity drop) {
        double angle = drop.level().getRandom().nextDouble() * Math.TAU;
        drop.setDeltaMovement(Math.cos(angle) * 0.15D, 0.22D, Math.sin(angle) * 0.15D);
    }

    // /kill uses KILLED. Pickup, hoppers, chunk unload and dimension travel do not release a part.
    @SubscribeEvent
    public static void onItemLeave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof ItemEntity item)
                || !D4CSaintCorpse.isCorpse(item.getItem())) {
            return;
        }
        Entity.RemovalReason reason = item.getRemovalReason();
        if (reason == Entity.RemovalReason.KILLED && D4CCorpseRegistry.enforced(level.getServer())) {
            D4CCorpseRegistry.get(level.getServer()).destroyed(item.getItem(), item.getUUID(), level.getServer());
        }
    }

    // ------------------------------------------------------------------ logout, death

    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            D4CCorpseSlots.returnLegacyItems(player);
            D4CSaintCorpseAwakeningService.migrateRootHistory(player);
            // A rumor map can be used before the first inventory scan, even with uniqueness off.
            var registry = D4CCorpseRegistry.get(player.server);
            if (D4CCorpseRegistry.enforced(player.server)) {
                endInterruptedTrain(player, registry);
                registry.resumeSpringDelivery(player);
                scan(player, false);
            }
            else if (player.isAlive()) {
                deliverCorpseReturns(player);
                refreshHeld(player);
            }
            D4CSaintCorpse.syncAbsorbedParts(player);
            D4CCorpseAttributes.apply(player, D4CCorpseAttributes.parts(player));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            deliverCorpseReturns(player);
            D4CSaintCorpse.syncAbsorbedParts(player);
            D4CCorpseAttributes.apply(player, D4CCorpseAttributes.parts(player));
        }
    }

    static void keepUntilInventorySpace(ServerPlayer player, ItemStack stack) {
        List<ItemStack> outgoing = new ArrayList<>(corpseReturns(player));
        outgoing.add(stack);
        player.setData(D4CSaintCorpse.CORPSE_RETURNS, List.copyOf(outgoing));
    }

    static List<ItemStack> corpseReturns(ServerPlayer player) {
        var stacks = player.getExistingDataOrNull(D4CSaintCorpse.CORPSE_RETURNS);
        return stacks == null ? List.of() : stacks;
    }

    static void forgetReturn(ServerPlayer player, ItemStack waiting) {
        moveCorpseReturns(player, List.of(waiting), stack -> true);
    }

    private static void deliverCorpseReturns(ServerPlayer player) {
        moveCorpseReturns(player, corpseReturns(player), stack -> {
            if (D4CCorpseRegistry.get(player.server).recalled(stack)) return true;
            int slot = player.getInventory().getFreeSlot();
            if (slot < 0) return false;
            player.getInventory().setItem(slot, stack);
            return true;
        });
    }

    private static void moveCorpseReturns(ServerPlayer player, List<ItemStack> eligible,
            java.util.function.Predicate<ItemStack> move) {
        if (eligible.isEmpty()) return;
        var original = corpseReturns(player);
        var remaining = original.stream().filter(stack -> !eligible.contains(stack) || !move.test(stack)).toList();
        if (remaining.isEmpty()) {
            player.removeData(D4CSaintCorpse.CORPSE_RETURNS);
        } else if (remaining.size() < original.size()) {
            player.setData(D4CSaintCorpse.CORPSE_RETURNS, remaining);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            D4CSaintCorpse.syncAbsorbedParts(player);
            D4CCorpseAttributes.apply(player, D4CCorpseAttributes.parts(player));
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            scan(player);
            D4CCorpseGuidance.forget(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerStopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event) {
        D4CCorpseGuidance.clear();
    }

    // Lightning, shears and a tadpole's growth do not go through Mob.convertTo. They tell before the old body leaves.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onConverted(LivingConversionEvent.Post event) {
        D4CNpcCustody.turnedInto(event.getEntity(), event.getOutcome());
    }

    // Resolve corpse custody after higher-priority death listeners.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity dying = event.getEntity();
        if (!(dying.level() instanceof ServerLevel level) || event.isCanceled()) {
            return;
        }
        D4CCorpseAttributes.apply(dying, Set.of());
        // Asked before the left eye may take the Stand out of the dying user.
        boolean staysWithUser = dying instanceof ServerPlayer player && staysThroughDeath(player);
        Set<ResourceLocation> originalBody = D4CSaintCorpse.absorbed(dying);
        List<ItemStack> originalReturns = dying instanceof ServerPlayer player ? corpseReturns(player) : List.of();
        boolean protectedByLoveTrain = dying.hasEffect(D4CAddon.LOVE_TRAIN) || D4CLoveTrainManga.isCarrying(dying)
                || dying instanceof ServerPlayer player && D4CPhase2BService.ownsLoveTrainCorpse(player);
        D4CLoveTrainManga.endVesselDeath(dying);
        if (protectedByLoveTrain && dying instanceof ServerPlayer player) {
            D4CPhase2BService.endMangaLoveTrain(player, null);
        }
        D4CCorpseAwakenings.onDeath(event);
        boolean keepInventory = (dying instanceof ServerPlayer || D4CCompanions.isCompanion(dying))
                && level.getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY);
        D4CCorpseRegistry registry = D4CCorpseRegistry.get(level.getServer());
        if (dying instanceof ServerPlayer) registry.dropReservations(dying.getUUID());
        boolean keepsParts = keepInventory || staysWithUser;
        ServerPlayer claimant = protectedByLoveTrain || keepsParts && !D4CConfig.erosionOverridesKeepInventory()
                ? null : claimant(dying, level);
        if (dying instanceof ServerPlayer player) {
            if (claimant != null) {
                claimPlayerParts(player, claimant, registry);
                moveCorpseReturns(player, originalReturns, stack -> registry.claimCarried(player, stack, claimant));
            }
            if (player.isDeadOrDying()) {
                if (!keepsParts) {
                    dropAttachedParts(player, originalBody, registry);
                    moveCorpseReturns(player, originalReturns, stack -> registry.dropCarriedOnDeath(player, stack));
                } else if (!keepInventory) {
                    keepCarriedParts(player, registry);
                }
                resolveDeathCursor(player, player.containerMenu, keepsParts, registry);
                if (player.inventoryMenu != player.containerMenu) {
                    resolveDeathCursor(player, player.inventoryMenu, keepsParts, registry);
                }
            }
        }
        else {
            // keepInventory returns a companion's dislodged parts to its owner as well as its body.
            ServerPlayer recipient = D4CCompanions.deathRecipient(dying, claimant);
            D4CCompanions.settleDeath(dying, recipient, registry);
            D4CNpcCustody.settleDeath(dying, recipient, registry);
            if (claimant == null) return;
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                if (registry.claimCarried(dying, dying.getItemBySlot(slot), claimant)) {
                    dying.setItemSlot(slot, ItemStack.EMPTY);
                }
            }
            if (dying instanceof InventoryCarrier carrier) {
                claimContainer(dying, carrier.getInventory(), claimant, registry);
            }
        }
    }

    // The owner, R775. Nobody comes back from a death in a hardcore world, so there the parts fall for others to find.
    private static boolean staysThroughDeath(ServerPlayer player) {
        return !D4CConfig.theWorldOverHeavenDropsParts() && !player.server.isHardcore()
                && D4CWholeCorpse.holdsTheWorldOverHeaven(player);
    }

    /** Out of the bag, which the death empties, and off the crafting squares, which the closing menu does. */
    private static void keepCarriedParts(ServerPlayer player, D4CCorpseRegistry registry) {
        var bag = player.getInventory();
        for (int slot = 0; slot < bag.getContainerSize(); slot++) {
            int index = slot;
            keepCarriedPart(player, bag.getItem(slot), () -> bag.setItem(index, ItemStack.EMPTY), registry);
        }
        keepCraftingParts(player, player.containerMenu, registry);
        if (player.inventoryMenu != player.containerMenu) keepCraftingParts(player, player.inventoryMenu, registry);
    }

    private static void keepCraftingParts(ServerPlayer player, AbstractContainerMenu menu, D4CCorpseRegistry registry) {
        for (var slot : menu.slots) {
            if (slot.container instanceof CraftingContainer) {
                keepCarriedPart(player, slot.getItem(), () -> slot.set(ItemStack.EMPTY), registry);
            }
        }
    }

    // A copy, and one that a spring has called back, falls and is dealt with there as ever.
    private static void keepCarriedPart(ServerPlayer player, ItemStack stack, Runnable empty, D4CCorpseRegistry registry) {
        if (!D4CSaintCorpse.isCorpse(stack) || !registry.mayUseStack(player, stack)) return;
        empty.run();
        keepUntilInventorySpace(player, stack);
    }

    private static void dropAttachedParts(ServerPlayer player, Set<ResourceLocation> originalBody,
            D4CCorpseRegistry registry) {
        Set<ResourceLocation> remaining = new LinkedHashSet<>(D4CSaintCorpse.absorbed(player));
        for (ResourceLocation id : originalBody) {
            Item part = D4CSaintCorpse.part(id);
            if (part != null && remaining.contains(id) && registry.dropAbsorbedOnDeath(player, part)) {
                remaining.remove(id);
            }
        }
        D4CSaintCorpse.setAbsorbed(player, remaining);
    }

    @Nullable
    private static ServerPlayer claimant(LivingEntity dying, ServerLevel level) {
        CompoundTag claim = dying.getPersistentData().getCompound(D4CSaintCorpse.CLAIM_KEY);
        if (!claim.hasUUID("claimant") || !claim.contains("until", Tag.TAG_LONG)
                || claim.getLong("until") < level.getGameTime()) {
            return null;
        }
        ServerPlayer recipient = level.getServer().getPlayerList().getPlayer(claim.getUUID("claimant"));
        return recipient != dying && recipient != null && recipient.isAlive() ? recipient : null;
    }

    private static void claimPlayerParts(ServerPlayer player, ServerPlayer claimant, D4CCorpseRegistry registry) {
        claimContainer(player, player.getInventory(), claimant, registry);
        claimCursor(player, player.containerMenu, claimant, registry);
        if (player.inventoryMenu != player.containerMenu) claimCursor(player, player.inventoryMenu, claimant, registry);
        applyPendingRemovals(player, registry, true);
        Set<ResourceLocation> absorbed = D4CSaintCorpse.absorbed(player);
        Set<ResourceLocation> remaining = new LinkedHashSet<>(absorbed);
        for (ResourceLocation id : absorbed) {
            Item part = D4CSaintCorpse.part(id);
            if (part != null && registry.claimAbsorbed(player, part, claimant)) {
                remaining.remove(id);
            }
        }
        if (remaining.size() != absorbed.size()) {
            D4CSaintCorpse.setAbsorbed(player, remaining);
        }
    }

    private static void claimCursor(ServerPlayer player, AbstractContainerMenu menu, ServerPlayer recipient,
            D4CCorpseRegistry registry) {
        if (registry.claimCarried(player, menu.getCarried(), recipient)) menu.setCarried(ItemStack.EMPTY);
    }

    // Vanilla's inventory and respawn copying do not include menu cursors.
    private static void resolveDeathCursor(ServerPlayer player, AbstractContainerMenu menu, boolean keepsParts,
            D4CCorpseRegistry registry) {
        ItemStack stack = menu.getCarried();
        if (!D4CSaintCorpse.isCorpse(stack)) return;
        if (keepsParts || !registry.dropCarriedOnDeath(player, stack)) {
            if (!corpseReturns(player).contains(stack)) keepUntilInventorySpace(player, stack);
        }
        menu.setCarried(ItemStack.EMPTY);
    }

    private static void claimContainer(LivingEntity holder, Container inventory, ServerPlayer claimant,
            D4CCorpseRegistry registry) {
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (registry.claimCarried(holder, inventory.getItem(slot), claimant)) {
                inventory.setItem(slot, ItemStack.EMPTY);
                inventory.setChanged();
            }
        }
    }

    // ------------------------------------------------------------------ replicas

    /** An inert replica of a part or of the complete corpse: same look, labelled, no effects, in no tag. */
    public static ItemStack replicaOf(ItemStack original) {
        ItemStack replica = new ItemStack(D4CAddon.SAINT_CORPSE_REPLICA.get());
        replica.set(D4CSaintCorpse.REPLICA_OF.get(), D4CSaintCorpse.id(original.getItem()));
        var sealed = original.get(D4CSaintCorpse.SEALED_STAND.get());
        if (sealed != null) replica.set(D4CSaintCorpse.SEALED_STAND.get(), sealed);
        Component name = original.get(DataComponents.CUSTOM_NAME);
        if (name != null) {
            replica.set(DataComponents.CUSTOM_NAME, name);
        }
        return replica;
    }

    private static void tellReplica(ServerPlayer player, ItemStack original) {
        player.sendSystemMessage(Component.translatable("message.rotp_d4c.corpse.replica",
                original.getHoverName()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        player.serverLevel().sendParticles(ParticleTypes.ASH, player.getX(), player.getY() + 1.0D, player.getZ(),
                12, 0.3D, 0.4D, 0.3D, 0.01D);
    }

    // Inventory.add reports success and empties the stack for a full creative inventory. An original must not vanish.
    public static void give(ServerPlayer player, ItemStack stack) {
        D4CCorpseSlots.giveOrDrop(player, stack);
    }

    // ------------------------------------------------------------------ absorption

    public static void releaseSeal(ServerPlayer player, ItemStack eye) {
        var stand = D4CCorpseAwakenings.sealedIn(eye);
        if (D4CCorpseRegistry.get(player.server).releaseSeal(player, eye)) {
            D4CCorpseAwakenings.released(player, player, stand);
        }
    }

    /** Absorbs every represented part into the player and returns what is left in hand. */
    public static ItemStack absorb(ServerPlayer player, ItemStack stack) {
        if (!D4CSaintCorpse.isCorpse(stack)) {
            return stack;
        }
        boolean enforced = D4CCorpseRegistry.enforced(player.server);
        var registry = D4CCorpseRegistry.get(player.server);
        // The next scan settles a recalled stack. A receipt may still have to stay.
        if (registry.recalled(stack)) return stack;
        if (enforced && registry.sight(stack, HolderKind.PLAYER, player.getUUID(), player.serverLevel(),
                player.blockPosition()) == Verdict.REPLICA) {
            tellReplica(player, stack);
            return replicaOf(stack);
        }
        List<Item> into = partsIn(stack);
        var seal = stack.get(D4CSaintCorpse.SEALED_STAND.get());
        if (seal != null && !D4CSaintCorpse.isEye(stack.getItem())) return stack;
        boolean dissolving = seal != null && (!seal.isValid() || D4CCorpseAwakenings.hasStand(player));
        Set<ResourceLocation> absorbed = D4CSaintCorpse.absorbed(player);
        for (Item part : into) {
            if (absorbed.contains(D4CSaintCorpse.id(part))) {
                player.displayClientMessage(Component.translatable("message.rotp_d4c.corpse.already_absorbed",
                        part.getDescription()), true);
                return stack;
            }
        }
        if (enforced || registry.activeStack(stack)) {
            if (!registry.absorbStack(player, stack)) return stack;
        } else if (seal != null && (!D4CCorpseRegistry.untrackedEye(player, stack)
                || !D4CCorpseAwakenings.acceptSeal(player, player, stack))) {
            return stack;
        }
        finishAbsorption(player, List.of(stack), into, dissolving);
        return stack;
    }

    /** Takes the missing parts together, leaving the Stand user's rite to supply its own sound and light. */
    public static boolean absorbAllSilently(ServerPlayer player) {
        if (D4CLoveTrainManga.runsWithCorpseOf(player) != null) return false;
        var registry = D4CCorpseRegistry.get(player.server);
        boolean enforced = D4CCorpseRegistry.enforced(player.server);
        var missing = new LinkedHashSet<>(D4CSaintCorpse.parts());
        for (ResourceLocation id : D4CSaintCorpse.absorbed(player)) {
            Item part = D4CSaintCorpse.part(id);
            if (!missing.remove(part)) continue;
            var body = registry.body(part, player.getUUID());
            if (body == null ? enforced : body.state() != State.ABSORBED) return false;
        }
        if (missing.isEmpty()) return true;

        // A spare loose eye must not rule out the bundle that supplies both eyes.
        var places = D4CWholeCorpse.places(player);
        places.removeIf(place -> !D4CSaintCorpse.isCorpse(place.stack()));
        places.sort(Comparator.comparingInt(place -> -partsIn(place.stack()).size()));
        Map<D4CWholeCorpse.Place, Runnable> transfers = new LinkedHashMap<>();
        List<Item> into = new ArrayList<>();
        for (var place : places) {
            var parts = partsIn(place.stack());
            if (!missing.containsAll(parts)) continue;
            Runnable take = registry.prepareUnsealedAbsorption(player, place.stack());
            if (take == null) continue;
            transfers.put(place, take);
            into.addAll(parts);
            missing.removeAll(parts);
            if (missing.isEmpty()) break;
        }
        if (!missing.isEmpty()) return false;

        transfers.values().forEach(Runnable::run);
        finishAbsorption(player, transfers.keySet().stream().map(D4CWholeCorpse.Place::stack).toList(), into, true);
        for (var place : transfers.keySet()) {
            if (place.stack().isEmpty()) place.empty().run();
        }
        player.getInventory().setChanged();
        return D4CSaintCorpse.absorbedAll(player);
    }

    private static List<Item> partsIn(ItemStack stack) {
        return D4CCorpseRegistry.isWrapper(stack.getItem())
                ? D4CCorpseRegistry.wrappedKinds(stack.getItem()) : List.of(stack.getItem());
    }

    private static void finishAbsorption(ServerPlayer player, List<ItemStack> stacks, List<Item> into, boolean silent) {
        Set<ResourceLocation> absorbed = new LinkedHashSet<>(D4CSaintCorpse.absorbed(player));
        for (Item part : into) {
            absorbed.add(D4CSaintCorpse.id(part));
        }
        D4CSaintCorpse.setAbsorbed(player, absorbed);
        D4CCorpseEyes.onAbsorbed(player, into);
        List<ItemStack> received = stacks.stream().map(ItemStack::copy).toList();
        if (!silent) {
            player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.6F, 1.6F);
            player.serverLevel().sendParticles(D4CAddon.GOLD_LIGHT.get(), player.getX(), player.getY(1.0D),
                    player.getZ(), 30, 0.4D, 0.6D, 0.4D, 0.02D);
        }
        stacks.forEach(stack -> stack.shrink(1));
        refreshHeld(player);
        // the corpse's own routes before the receipt's random roll
        D4CCorpseAwakenings.check(player);
        D4CSaintCorpseAwakeningService.onReceived(player, received, absorbed);
    }

    /**
     * One part out of a body as a real stack (D4C's corpse_extract, the remains, /corpseadmin extract). A part of an
     * offline owner is taken from his body when he next comes back.
     */
    public static ItemStack takeOut(ServerLevel level, UUID owner, Item part, @Nullable ServerPlayer receiver,
            net.minecraft.core.BlockPos at) {
        return takeOut(level, owner, level.getServer().getPlayerList().getPlayer(owner), part, receiver, at);
    }

    /** As above, from a body the caller has in hand (a target in reach); null: the owner is away. */
    public static ItemStack takeOut(ServerLevel level, UUID owner, @Nullable ServerPlayer body, Item part,
            @Nullable ServerPlayer receiver, net.minecraft.core.BlockPos at) {
        D4CCorpseRegistry registry = D4CCorpseRegistry.get(level.getServer());
        ResourceLocation id = D4CSaintCorpse.id(part);
        if (body != null && !D4CSaintCorpse.absorbed(body).contains(id)) return ItemStack.EMPTY;
        if (body != null && registry.body(part, owner) == null && D4CCorpseRegistry.enforced(level.getServer())) {
            registry.absorbed(body, Set.of(part));
        }
        ItemStack drawn = registry.drawnOut(part, level, owner, receiver, at);
        if (drawn.isEmpty()) return ItemStack.EMPTY;
        if (body != null) {
            Set<ResourceLocation> kept = new LinkedHashSet<>(D4CSaintCorpse.absorbed(body));
            kept.remove(id);
            D4CSaintCorpse.setAbsorbed(body, kept);
            refreshHeld(body);
        } else {
            registry.removeLater(owner, part);
        }
        return drawn;
    }
}
