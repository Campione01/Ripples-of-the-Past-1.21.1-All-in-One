package rotp.addons.rokakaka;

import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import rotp.addons.rokakaka.ExchangeFeedback.Contact;
import rotp.addons.rokakaka.ExchangeFeedback.Lock;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.core.api.entity.HostIdChangedEvent;

/** The owner's attachment holds the paid fruit. Only loaded owners are indexed here. */
final class Pairings {
    private static final int WINDOW = 40;
    // A fed pet waits for its owner to eat his own fruit: the window plus the longest New fruit use (a cracked offhand).
    static final int PET_WINDOW = WINDOW + (ExchangeItem.Kind.NEW.ticks * 3 + 1) / 2;
    private static final int COOLDOWN = 600;
    private static final String FRUIT = "new_rokakaka_fruit";
    private static final Map<MinecraftServer, Pairings> SERVERS = new IdentityHashMap<>();
    private static final Comparator<LivingEntity> OLDEST = Comparator
            .comparingLong((LivingEntity owner) -> RokakakaState.get(owner).pairingDeadlineGameTime)
            .thenComparing(Entity::getUUID);
    private static final Comparator<LivingEntity> BY_ID = Comparator.comparing(Entity::getUUID);

    enum DonorMode { FATAL, BOTH_SURVIVE }
    static ModConfigSpec.EnumValue<DonorMode> fusionDonorMode;

    private final Map<UUID, LivingEntity> owners = new HashMap<>();
    private final Map<UUID, Finish> finishes = new TreeMap<>();

    private Pairings() {}

    static void configure(ModConfigSpec.Builder builder) {
        builder.push("fusion");
        fusionDonorMode = builder.comment("FATAL kills the donor. BOTH_SURVIVE leaves the donor at one health with severe stone.")
                .defineEnum("fusionDonorMode", DonorMode.FATAL);
        builder.pop();
    }

    static void register(IEventBus modBus) {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(Pairings::postTick);
        bus.addListener(Pairings::join);
        bus.addListener(Pairings::leave);
        bus.addListener(Pairings::hostIdChanged);
        bus.addListener(Pairings::login);
        bus.addListener(Pairings::respawn);
        bus.addListener(Pairings::logout);
        bus.addListener(EventPriority.LOWEST, Pairings::travel);
        bus.addListener(EventPriority.LOWEST, Pairings::death);
        bus.addListener(EventPriority.LOWEST, WallEyesFusion::died);
        bus.addListener(Pairings::stop);
    }

    private static Pairings cache(MinecraftServer server) {
        return SERVERS.computeIfAbsent(server, key -> new Pairings());
    }

    static boolean open(LivingEntity owner) {
        var state = RokakakaState.peek(owner);
        return state != null && state.pairingDeadlineGameTime >= 0;
    }

    static void enqueue(LivingEntity eater, ServerPlayer payer, InteractionHand hand, ItemStack stack) {
        if (eater.level() instanceof ServerLevel level && level == payer.level()) {
            cache(level.getServer()).finishes.putIfAbsent(eater.getUUID(), new Finish(eater, payer, hand, stack, level));
        }
    }

    private static void postTick(ServerTickEvent.Post event) {
        flush(event.getServer());
    }

    static void flush(MinecraftServer server) {
        var cache = SERVERS.get(server);
        if (cache == null) return;
        for (var owner : List.copyOf(cache.owners.values())) {
            cache.check(owner, owner.level().getGameTime());
        }
        if (cache.finishes.isEmpty()) return;
        var batch = List.copyOf(cache.finishes.values());
        cache.finishes.clear();
        for (Finish finish : batch) {
            if (cache != SERVERS.get(server)) break;
            cache.resolve(finish);
        }
    }

    private void check(LivingEntity owner, long now) {
        var state = RokakakaState.peek(owner);
        if (owner.isRemoved() || state == null || state.pairingDeadlineGameTime < 0) {
            owners.remove(owner.getUUID(), owner);
        }
        else if (StoneImmunity.applies(owner)) {
            refund(owner, state);
        }
        else if (now > state.pairingDeadlineGameTime) {
            refund(owner, state);
        }
        else if (now % 4 == 0 && owner.level() instanceof ServerLevel level) {
            // a slow ring of limestone dust, radius 1.2, between knee and waist (GAMEPLAY-SUGGESTIONS 2.2)
            double angle = now * Math.PI / 20;
            for (int i = 0; i < 3; i++) {
                double a = angle + i * Math.PI * 2 / 3;
                level.sendParticles(RokakakaParticles.PAIRING_EDDY.get(), owner.getX() + 1.2 * Math.cos(a),
                        owner.getY() + 0.4 + 0.2 * i, owner.getZ() + 1.2 * Math.sin(a), 1, 0, 0, 0, 0);
            }
        }
    }

    private record Finish(LivingEntity eater, ServerPlayer payer, InteractionHand hand, ItemStack stack, ServerLevel level) {
        boolean valid(long now) {
            if (eater.level() != level || payer.level() != level || eater.isRemoved() || payer.isRemoved()
                    || payer.getItemInHand(hand) != stack || stack.isEmpty() || !stack.is(Content.item(FRUIT))
                    || open(eater) || !Exchange.eligible(eater) || !ready(eater, now)) return false;
            return eater == payer || (Exchange.eligible(payer) && ready(payer, now)
                    && Exchange.tamedBy(eater, payer) && Exchange.contact(eater, payer)
                    && Exchange.onWall(eater) && Exchange.onWall(payer));
        }

        void pay(long now) {
            stack.shrink(1);
            RokakakaState.get(eater).lastUseGameTime = now;
            RokakakaState.get(payer).lastUseGameTime = now;
        }

        void refuse(String reason) {
            payer.displayClientMessage(Component.translatable("message.rotp_rokakaka." + reason), true);
        }
    }

    private static boolean ready(LivingEntity entity, long now) {
        var state = RokakakaState.peek(entity);
        return state == null || now >= state.exchangeCooldownDeadlineGameTime;
    }

    // An open pairing may be refunded. Only grant food and use statistics when the payment is final.
    private static void consumed(LivingEntity eater) {
        if (eater instanceof ServerPlayer player) {
            if (player.isAlive()) Exchange.nourish(player);
            player.awardStat(Stats.ITEM_USED.get(Content.item(FRUIT)));
        }
    }

    static Contact preview(ServerPlayer player) {
        if (Exchange.loveTrain(player)) return new Contact(Lock.LOVE_TRAIN, null);
        if (!Exchange.eligible(player)) return new Contact(Lock.OUT_OF_RANGE, null);
        var hand = player.getUsedItemHand();
        var finish = new Finish(player, player, hand, player.getItemInHand(hand), player.serverLevel());
        var cache = cache(player.serverLevel().getServer());
        if (Exchange.onWall(player)) {
            var owner = cache.partner(finish, player.level().getGameTime());
            if (owner != null) return new Contact(Lock.FUSION, owner);
        }
        return select(player);
    }

    private LivingEntity partner(Finish finish, long now) {
        return owners.values().stream()
                .filter(other -> matches(finish, other, now)).min(OLDEST).orElse(null);
    }

    // The same order is used for the live hint and for the final server-tick payment.
    private static Contact select(ServerPlayer eater) {
        boolean wall = Exchange.onWall(eater);
        var candidates = eater.level().getEntitiesOfClass(LivingEntity.class,
                eater.getBoundingBox().inflate(1.400001), other -> Exchange.contact(eater, other)
                        && !open(other) && other.isAlive());
        candidates.sort(Comparator.comparingDouble((LivingEntity other) -> Exchange.gapSquared(eater, other))
                .thenComparing(BY_ID));
        LivingEntity nearest = null;
        LivingEntity protectedTarget = null;
        for (var other : candidates) {
            if (Exchange.loveTrain(other)) {
                if (protectedTarget == null) protectedTarget = other;
                continue;
            }
            if (!Exchange.eligible(other)) continue;
            if (wall && Exchange.onWall(other) && (other instanceof ServerPlayer || Exchange.tamedBy(other, eater))) {
                return new Contact(Lock.FUSION, other);
            }
            if (nearest == null) nearest = other;
        }
        if (nearest != null) {
            return new Contact(Exchange.pvpAllows(eater, nearest) ? Lock.TRANSFER : Lock.PVP, nearest);
        }
        return protectedTarget == null ? new Contact(Lock.OUT_OF_RANGE, null) : new Contact(Lock.LOVE_TRAIN, protectedTarget);
    }

    private void resolve(Finish finish) {
        long now = finish.level.getGameTime();
        if (!finish.valid(now)) {
            finish.refuse("pairing_invalid");
            return;
        }
        LivingEntity eater = finish.eater;
        boolean wall = Exchange.onWall(eater);
        if (wall) {
            LivingEntity owner = partner(finish, now);
            if (owner != null) {
                var state = RokakakaState.get(owner);
                boolean simultaneous = state.pairingDeadlineGameTime - (owner instanceof ServerPlayer ? WINDOW : PET_WINDOW) == now;
                close(owner, state);
                finish.pay(now);
                if (WallEyesFusion.perform(owner, eater, simultaneous, now, fusionDonorMode.get())) {
                    Exchange.endSpin(owner);
                    Exchange.endSpin(eater);
                    consumed(owner);
                    consumed(eater);
                    RokakakaState.get(owner).exchangeCooldownDeadlineGameTime = now + COOLDOWN;
                    RokakakaState.get(eater).exchangeCooldownDeadlineGameTime = now + COOLDOWN;
                }
                return;
            }
        }
        if (eater != finish.payer) {
            // A mob only pairs with its feeder. An unrelated open pairing cannot claim the mob.
            if (!open(finish.payer)) start(finish, now);
            else finish.refuse("pairing_invalid");
            return;
        }

        Contact selection = select(finish.payer);
        if (selection.mode() == Lock.FUSION) {
            start(finish, now);
            return;
        }
        LivingEntity target = selection.target();
        if (target == null) {
            Exchange.refuseContact(finish.payer);
        }
        else if (selection.mode() != Lock.TRANSFER || !Exchange.transfer(finish.payer, target, () -> {
            finish.pay(now);
            consumed(eater);
            RokakakaState.get(eater).exchangeCooldownDeadlineGameTime = now + COOLDOWN;
        })) finish.refuse("exchange.protected");
    }

    private static boolean matches(Finish finish, LivingEntity owner, long now) {
        var state = RokakakaState.peek(owner);
        if (state == null || now > state.pairingDeadlineGameTime || owner == finish.eater
                || owner.level() != finish.level || owner.isRemoved() || !Exchange.contact(finish.eater, owner)
                || !Exchange.eligible(owner) || !Exchange.onWall(owner)) return false;
        if (finish.eater != finish.payer) return owner == finish.payer;
        return owner instanceof ServerPlayer || (finish.payer.getUUID().equals(state.pairingRefundTo)
                && Exchange.tamedBy(owner, finish.payer));
    }

    private void start(Finish finish, long now) {
        var paid = finish.stack.copyWithCount(1);
        finish.pay(now);
        var state = RokakakaState.get(finish.eater);
        state.pairingPaid = (CompoundTag) paid.save(finish.level.registryAccess());
        state.pairingDeadlineGameTime = now + (finish.eater == finish.payer ? WINDOW : PET_WINDOW);
        state.pairingRefundTo = finish.eater == finish.payer ? null : finish.payer.getUUID();
        owners.put(finish.eater.getUUID(), finish.eater);
        RokakakaState.snapshot(finish.eater);
    }

    private void close(LivingEntity owner, RokakakaState state) {
        owners.remove(owner.getUUID(), owner);
        state.pairingDeadlineGameTime = -1;
        state.pairingRefundTo = null;
        state.pairingPaid = null;
        RokakakaState.snapshot(owner);
    }

    private void refund(LivingEntity owner, RokakakaState state) {
        UUID feeder = state.pairingRefundTo;
        var paid = state.pairingPaid == null ? ItemStack.EMPTY
                : ItemStack.parseOptional(owner.registryAccess(), state.pairingPaid);
        if (paid.isEmpty()) paid = new ItemStack(Content.item(FRUIT));
        close(owner, state);
        if (owner instanceof ServerPlayer player) {
            give(player, paid);
        }
        else if (feeder != null && owner.level() instanceof ServerLevel level) {
            for (var world : level.getServer().getAllLevels()) {
                // A dead feeder's inventory is discarded on respawn. The queue pays him when he is back.
                if (world.getPlayerByUUID(feeder) instanceof ServerPlayer player && !player.isRemoved() && player.isAlive()) {
                    give(player, paid);
                    return;
                }
            }
            var data = RokakakaWorldData.get(level.getServer());
            if (ItemStack.isSameItemSameComponents(paid, new ItemStack(Content.item(FRUIT)))) {
                data.refunds.merge(feeder, 1, Integer::sum);
            } else {
                data.refundItems.computeIfAbsent(feeder, id -> new ListTag()).add(paid.save(level.registryAccess()));
            }
            data.setDirty();
        }
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        player.getInventory().add(stack);
        if (!stack.isEmpty()) player.drop(stack, false);
    }

    private static void give(ServerPlayer player, int amount) {
        while (amount > 0) {
            var stack = new ItemStack(Content.item(FRUIT));
            stack.setCount(Math.min(amount, stack.getMaxStackSize()));
            amount -= stack.getCount();
            player.getInventory().add(stack);
            if (!stack.isEmpty()) player.drop(stack, false);
        }
    }

    private static void hostIdChanged(HostIdChangedEvent event) {
        RokakakaWorldData.get(event.getHost().server).refundsGoOnTo(event.getFormerId(), event.getHost().getUUID());
    }

    private static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            payQueued(player);
            index(player);
        }
    }

    private static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) payQueued(player);
    }

    private static void payQueued(ServerPlayer player) {
        if (!player.isAlive()) return;
        var data = RokakakaWorldData.get(player.serverLevel().getServer());
        var due = data.refunds.remove(player.getUUID());
        if (due != null) {
            data.setDirty();
            give(player, due);
        }
        var items = data.refundItems.remove(player.getUUID());
        if (items != null) {
            data.setDirty();
            for (int i = 0; i < items.size(); i++) {
                var stack = ItemStack.parseOptional(player.registryAccess(), items.getCompound(i));
                if (!stack.isEmpty()) give(player, stack);
            }
        }
    }

    private static void end(LivingEntity owner) {
        if (owner instanceof ServerPlayer eater) ExchangeFeedback.clear(eater);
        if (owner.level() instanceof ServerLevel level) {
            var cache = SERVERS.get(level.getServer());
            if (cache != null) {
                cache.finishes.values().removeIf(finish -> finish.eater == owner || finish.payer == owner);
            }
            if (open(owner)) cache(level.getServer()).refund(owner, RokakakaState.get(owner));
        }
    }

    private static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        end(event.getEntity());
    }

    private static void travel(EntityTravelToDimensionEvent event) {
        if (event.getEntity() instanceof LivingEntity owner) end(owner);
    }

    private static void death(LivingDeathEvent event) {
        end(event.getEntity());
    }

    private static void join(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel) index(event.getEntity());
    }

    private static void index(Entity entity) {
        if (entity instanceof LivingEntity owner && open(owner) && owner.level() instanceof ServerLevel level) {
            cache(level.getServer()).owners.put(owner.getUUID(), owner);
        }
    }

    private static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof LivingEntity owner) {
            var cache = SERVERS.get(level.getServer());
            if (cache != null) cache.owners.remove(owner.getUUID(), owner);
        }
    }

    static void rebuild(MinecraftServer server) {
        SERVERS.remove(server);
        for (var level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) index(entity);
        }
    }

    // A regional rewind restores attachments in place. Owners and queued uses outside its region are untouched.
    static void reconcile(ServerLevel level, AABB region, List<LivingEntity> inside) {
        var cache = SERVERS.get(level.getServer());
        if (cache != null) {
            cache.owners.values().removeIf(owner -> owner.isRemoved() || !open(owner));
            cache.finishes.values().removeIf(finish -> finish.level == level
                    && (finish.eater.getBoundingBox().intersects(region) || finish.payer.getBoundingBox().intersects(region)));
        }
        inside.forEach(Pairings::index);
    }

    private static void stop(ServerStoppedEvent event) {
        SERVERS.remove(event.getServer());
    }
}
