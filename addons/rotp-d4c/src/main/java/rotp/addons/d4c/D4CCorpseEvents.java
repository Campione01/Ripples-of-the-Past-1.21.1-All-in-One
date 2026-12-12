package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;

/**
 * Where the Saint Corpse registry sees the world (R773 corpse design, sections 1, 2 and 5): a scan of each player every
 * 20 ticks (inventory, the Curios slots, the absorbed parts), item entities joining and leaving, logging out,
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

    /** Reconciles carried and stored parts before publishing the player's effective part set. */
    static void scan(ServerPlayer player) {
        scan(player, true);
    }

    private static void scan(ServerPlayer player, boolean notifyAbsorbedChanges) {
        if (player.isAlive()) deliverCorpseReturns(player);
        D4CCorpseRegistry registry = D4CCorpseRegistry.get(player.server);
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
        List<ItemStack> received = new ArrayList<>(carried);
        if (enforced) {
            corpseReturns(player).stream().map(stack -> stack.get(D4CSaintCorpse.TOKEN.get())).forEach(seen::add);
        }
        for (Item part : D4CSaintCorpse.parts()) {
            ItemStack stack = D4CCorpseSlots.stack(player, part);
            if (stack.isEmpty()) continue;
            ItemStack kept = look(player, registry, enforced, stack, seen);
            if (kept != stack) {
                D4CCorpseSlots.set(player, part, ItemStack.EMPTY);
                give(player, kept);
            } else {
                received.add(stack);
            }
        }
        CuriosApi.getCuriosInventory(player).ifPresent(handler -> {
            ICurioStacksHandler curios = handler.getCurios().get(D4CCuriosAdapter.SAINT_CORPSE_SLOT);
            if (curios == null) return;
            var stacks = curios.getStacks();
            for (int slot = 0; slot < stacks.getSlots(); slot++) {
                ItemStack stack = stacks.getStackInSlot(slot);
                ItemStack kept = look(player, registry, enforced, stack, seen);
                if (kept != stack) {
                    stacks.setStackInSlot(slot, ItemStack.EMPTY);
                    give(player, kept);
                } else if (D4CSaintCorpse.isCorpse(stack)) {
                    received.add(stack);
                }
            }
        });
        if (enforced) {
            scanCarried(player, player.containerMenu, registry, seen);
            if (player.inventoryMenu != player.containerMenu) scanCarried(player, player.inventoryMenu, registry, seen);
            scanEnder(player, registry, seen);
            noteDeparted(player, registry, seen);
            reconcileAbsorbed(player, registry, notifyAbsorbedChanges);
            reconcilePairs(player, registry);
            carried.removeIf(ItemStack::isEmpty);
            received.removeIf(ItemStack::isEmpty);
        }
        publishHeld(player, carried);
        D4CCorpseAwakenings.check(player);
        D4CSaintCorpseAwakeningService.onReceived(player, received, D4CSaintCorpse.absorbed(player));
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
        D4CCorpseSlots.contents(player).forEach((id, stack) -> {
            if (registry.activeStack(stack)) {
                inventory.put(stack.get(D4CSaintCorpse.TOKEN.get()),
                        () -> D4CCorpseSlots.set(player, stack.getItem(), ItemStack.EMPTY));
            }
        });
        CuriosApi.getCuriosInventory(player).ifPresent(handler -> handler.findCurios(registry::activeStack).forEach(curio -> {
            ItemStack stack = curio.stack();
            equipped.put(stack.get(D4CSaintCorpse.TOKEN.get()), () -> {
                stack.setCount(0);
                handler.setEquippedCurio(curio.slotContext().identifier(), curio.slotContext().index(), ItemStack.EMPTY);
            });
        }));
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
            else if (D4CSaintCorpse.isCorpse(stack)) {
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
        D4CCorpseSlots.contents(player).values().stream()
                .filter(stack -> D4CSaintCorpse.isCorpse(stack) && (!enforced || registry.activeStack(stack)))
                .forEach(stack -> includeHeld(held, stack));
        ItemStack cursor = player.containerMenu.getCarried();
        if (D4CSaintCorpse.isPart(cursor.getItem()) && (!enforced || registry.activeStack(cursor))) {
            includeHeld(held, cursor);
        }
        // Use the same active Curios slots as hasPart.
        CuriosApi.getCuriosInventory(player).ifPresent(handler -> handler.findCurios(D4CSaintCorpse::isCorpse)
                .stream().filter(curio -> !enforced || registry.activeStack(curio.stack()))
                .forEach(curio -> includeHeld(held, curio.stack())));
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
        UUID token = stack.get(D4CSaintCorpse.TOKEN.get());
        Verdict verdict = token != null && seen.contains(token)
                ? Verdict.REPLICA
                : registry.sight(stack, HolderKind.PLAYER, player.getUUID(), player.serverLevel(),
                        player.blockPosition());
        if (verdict == Verdict.REPLICA) {
            if (token != null && D4CSaintCorpse.isEye(stack.getItem()) && stack.has(D4CSaintCorpse.SEALED_STAND.get())) {
                registry.noteConflictingSeal(stack.getItem(), token);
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
        if (D4CCorpseSlots.contents(player).values().stream().anyMatch(holds)) return true;
        if (corpseReturns(player).stream().anyMatch(holds)) return true;
        for (var slot : player.containerMenu.slots) {
            if (slot.container instanceof net.minecraft.world.inventory.CraftingContainer && holds.test(slot.getItem())) {
                return true;
            }
        }
        return CuriosApi.getCuriosInventory(player)
                .flatMap(handler -> handler.findFirstCurio(holds))
                .isPresent();
    }
    // ------------------------------------------------------------------ item entities

    @SubscribeEvent
    public static void onItemJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof ItemEntity item)
                || !D4CSaintCorpse.isCorpse(item.getItem())) {
            return;
        }
        ItemStack stack = item.getItem();
        Verdict verdict = D4CCorpseRegistry.get(level.getServer())
                .sight(stack, HolderKind.ITEM_ENTITY, item.getUUID(), level, item.blockPosition());
        if (verdict == Verdict.REPLICA) {
            item.setItem(replicaOf(stack));
        } else {
            item.setUnlimitedLifetime();
            item.setInvulnerable(true);
        }
    }

    @SubscribeEvent
    public static void rescueCorpseDrop(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof ItemEntity drop && drop.level() instanceof ServerLevel level
                && drop.isInvulnerable() && D4CSaintCorpse.isCorpse(drop.getItem())
                && drop.getY() < level.getMinBuildHeight()) {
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
            D4CCorpseRegistry.get(level.getServer()).destroyed(item.getItem(), item.getUUID());
        }
    }

    // ------------------------------------------------------------------ logout, death

    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            if (D4CCorpseRegistry.enforced(player.server)) scan(player, false);
            else if (player.isAlive()) deliverCorpseReturns(player);
            D4CSaintCorpse.syncAbsorbedParts(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            deliverCorpseReturns(player);
            D4CSaintCorpse.syncAbsorbedParts(player);
        }
    }

    static void keepUntilInventorySpace(ServerPlayer player, ItemStack stack) {
        List<ItemStack> outgoing = new ArrayList<>(corpseReturns(player));
        outgoing.add(stack);
        player.setData(D4CSaintCorpse.CORPSE_RETURNS, List.copyOf(outgoing));
    }

    private static List<ItemStack> corpseReturns(ServerPlayer player) {
        var stacks = player.getExistingDataOrNull(D4CSaintCorpse.CORPSE_RETURNS);
        return stacks == null ? List.of() : stacks;
    }

    private static void deliverCorpseReturns(ServerPlayer player) {
        moveCorpseReturns(player, corpseReturns(player), stack -> {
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
        if (event.getEntity() instanceof ServerPlayer player) D4CSaintCorpse.syncAbsorbedParts(player);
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

    // Resolve corpse custody after higher-priority death listeners.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity dying = event.getEntity();
        if (!(dying.level() instanceof ServerLevel level) || event.isCanceled()) {
            return;
        }
        Set<ResourceLocation> originalBody = D4CSaintCorpse.absorbed(dying);
        List<ItemStack> originalReturns = dying instanceof ServerPlayer player ? corpseReturns(player) : List.of();
        boolean protectedByLoveTrain = dying.hasEffect(D4CAddon.LOVE_TRAIN) || D4CLoveTrainManga.isCarrying(dying)
                || dying instanceof ServerPlayer player && D4CPhase2BService.ownsLoveTrainCorpse(player);
        D4CLoveTrainManga.endVesselDeath(dying);
        if (protectedByLoveTrain && dying instanceof ServerPlayer player) {
            D4CPhase2BService.endMangaLoveTrain(player, null);
        }
        D4CCorpseAwakenings.onDeath(event);
        boolean keepInventory = dying instanceof ServerPlayer
                && level.getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY);
        D4CCorpseRegistry registry = D4CCorpseRegistry.get(level.getServer());
        if (dying instanceof ServerPlayer) registry.dropReservations(dying.getUUID());
        ServerPlayer claimant = protectedByLoveTrain || keepInventory && !D4CConfig.erosionOverridesKeepInventory()
                ? null : claimant(dying, level);
        if (dying instanceof ServerPlayer player) {
            if (claimant != null) {
                claimPlayerParts(player, claimant, registry);
                moveCorpseReturns(player, originalReturns, stack -> registry.claimCarried(player, stack, claimant));
            }
            if (player.isDeadOrDying()) {
                if (!keepInventory) {
                    dropAttachedParts(player, originalBody, registry);
                    moveCorpseReturns(player, originalReturns, stack -> registry.dropCarriedOnDeath(player, stack));
                }
                resolveDeathCursor(player, player.containerMenu, keepInventory, registry);
                if (player.inventoryMenu != player.containerMenu) {
                    resolveDeathCursor(player, player.inventoryMenu, keepInventory, registry);
                }
            }
        }
        else if (claimant != null) {
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                if (registry.claimCarried(dying, dying.getItemBySlot(slot), claimant)) {
                    dying.setItemSlot(slot, ItemStack.EMPTY);
                }
            }
            if (dying instanceof InventoryCarrier carrier) {
                claimContainer(dying, carrier.getInventory(), claimant, registry);
            }
            claimCurios(dying, claimant, registry);
        }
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
        for (Item part : D4CSaintCorpse.parts()) {
            ItemStack slotted = D4CCorpseSlots.stack(player, part);
            if (!slotted.isEmpty() && registry.dropCarriedOnDeath(player, slotted)) {
                D4CCorpseSlots.set(player, part, ItemStack.EMPTY);
            }
        }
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
        claimCurios(player, claimant, registry);
        claimCursor(player, player.containerMenu, claimant, registry);
        if (player.inventoryMenu != player.containerMenu) claimCursor(player, player.inventoryMenu, claimant, registry);
        for (Item part : D4CSaintCorpse.parts()) {
            if (registry.claimCarried(player, D4CCorpseSlots.stack(player, part), claimant)) {
                D4CCorpseSlots.set(player, part, ItemStack.EMPTY);
            }
        }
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
    private static void resolveDeathCursor(ServerPlayer player, AbstractContainerMenu menu, boolean keepInventory,
            D4CCorpseRegistry registry) {
        ItemStack stack = menu.getCarried();
        if (!D4CSaintCorpse.isCorpse(stack)) return;
        if (keepInventory || !registry.dropCarriedOnDeath(player, stack)) {
            if (!corpseReturns(player).contains(stack)) keepUntilInventorySpace(player, stack);
        }
        menu.setCarried(ItemStack.EMPTY);
    }

    private static void claimCurios(LivingEntity holder, ServerPlayer claimant, D4CCorpseRegistry registry) {
        CuriosApi.getCuriosInventory(holder).ifPresent(handler -> {
            for (var curio : handler.findCurios(D4CSaintCorpse::isCorpse)) {
                if (registry.claimCarried(holder, curio.stack(), claimant)) {
                    var slot = curio.slotContext();
                    handler.setEquippedCurio(slot.identifier(), slot.index(), ItemStack.EMPTY);
                }
            }
        });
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

    public static void give(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    // ------------------------------------------------------------------ absorption

    /** Absorbs every represented part into the player and returns what is left in hand. */
    public static ItemStack absorb(ServerPlayer player, ItemStack stack) {
        if (!D4CSaintCorpse.isCorpse(stack)) {
            return stack;
        }
        boolean enforced = D4CCorpseRegistry.enforced(player.server);
        var registry = D4CCorpseRegistry.get(player.server);
        if (enforced && registry.sight(stack, HolderKind.PLAYER, player.getUUID(), player.serverLevel(),
                player.blockPosition()) == Verdict.REPLICA) {
            tellReplica(player, stack);
            return replicaOf(stack);
        }
        List<Item> into = D4CCorpseRegistry.isWrapper(stack.getItem())
                ? D4CCorpseRegistry.wrappedKinds(stack.getItem()) : List.of(stack.getItem());
        rotp.core.powersystem.standpower.StandInstance sealed = D4CCorpseAwakenings.sealedIn(stack);
        if (stack.has(D4CSaintCorpse.SEALED_STAND.get())
                && (!D4CSaintCorpse.isEye(stack.getItem()) || sealed == null || D4CCorpseAwakenings.hasStand(player))) {
            player.displayClientMessage(Component.translatable("message.rotp_d4c.corpse.sealed_refused"), true);
            return stack;
        }
        Set<ResourceLocation> absorbed = new LinkedHashSet<>(D4CSaintCorpse.absorbed(player));
        for (Item part : into) {
            if (absorbed.contains(D4CSaintCorpse.id(part))) {
                player.displayClientMessage(Component.translatable("message.rotp_d4c.corpse.already_absorbed",
                        part.getDescription()), true);
                return stack;
            }
        }
        if (enforced || registry.activeStack(stack)) {
            if (!registry.absorbStack(player, stack)) return stack;
        } else if (sealed != null && !D4CCorpseAwakenings.grant(player, sealed, D4CSaintCorpse.id(stack.getItem()))) {
            return stack;
        }
        for (Item part : into) {
            absorbed.add(D4CSaintCorpse.id(part));
        }
        D4CSaintCorpse.setAbsorbed(player, absorbed);
        D4CCorpseEyes.onAbsorbed(player, into);
        List<ItemStack> received = List.of(stack.copy());
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.6F, 1.6F);
        player.serverLevel().sendParticles(D4CAddon.GOLD_LIGHT.get(), player.getX(), player.getY(1.0D),
                player.getZ(), 30, 0.4D, 0.6D, 0.4D, 0.02D);
        player.displayClientMessage(Component.translatable("message.rotp_d4c.corpse.absorbed",
                stack.getHoverName()), true);
        stack.shrink(1);
        // the corpse's own routes before the receipt's random roll
        D4CCorpseAwakenings.check(player);
        D4CSaintCorpseAwakeningService.onReceived(player, received, absorbed);
        return stack;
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
        } else {
            registry.removeLater(owner, part);
        }
        return drawn;
    }
}
