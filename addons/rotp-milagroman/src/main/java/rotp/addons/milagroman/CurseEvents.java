package rotp.addons.milagroman;

import java.util.List;

import net.minecraft.SharedConstants;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.core.api.entity.HostIdChangedEvent;
import rotp.core.api.stand.ItemReversionEvent;
import rotp.core.impl.stands.goldexperience.GETransformationEntity;

/** Where the game tells the curse something. Nothing is decided here. */
final class CurseEvents {
    private CurseEvents() {}

    static void register() {
        IEventBus bus = NeoForge.EVENT_BUS;
        bus.addListener(CurseEvents::serverTick);
        bus.addListener(CurseEvents::playerTick);
        bus.addListener(CurseEvents::join);
        bus.addListener(CurseEvents::leave);
        bus.addListener(CurseEvents::explosion);
        bus.addListener(CurseEvents::beforePickup);
        bus.addListener(CurseEvents::afterPickup);
        bus.addListener(CurseEvents::open);
        bus.addListener(CurseEvents::close);
        bus.addListener(CurseEvents::useBlock);
        bus.addListener(CurseEvents::useEntity);
        // As the original: what looks at the drops later sees the one piece.
        bus.addListener(EventPriority.HIGH, CurseEvents::drops);
        bus.addListener(CurseEvents::turnedBack);
        bus.addListener(Curse::nullified);
        bus.addListener(CurseEvents::hostIdChanged);
        bus.addListener(CurseEvents::login);
        bus.addListener(CurseEvents::logout);
        bus.addListener(CurseEvents::stopped);
    }

    private static void serverTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % SharedConstants.TICKS_PER_MINUTE == 0) Curse.everyMinute(event.getServer());
    }

    private static void playerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) Curse.tick(player);
    }

    private static void join(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        Entity entity = event.getEntity();
        if (entity instanceof ItemEntity money && Money.isCursed(money.getItem())) {
            Ledger ledger = Ledger.get(event.getLevel().getServer());
            ItemStack stack = money.getItem();
            MoneyMark mark = Money.mark(stack);
            if (!ledger.isGood(mark, Money.of(stack))) {
                event.setCanceled(true);
            } else if (mark.note() == ledger.bagNote) {
                Traces.loose(money);
            } else {
                Ledger.Out out = ledger.out(mark.note(), Money.of(stack));
                Place place = Place.of(money);
                if (!out.places.contains(place)) {
                    out.places.add(place);
                    ledger.changed();
                }
            }
        } else if (entity instanceof Villager villager && villager.getUUID().equals(Ledger.get(event.getLevel().getServer()).villager)) {
            villager.setData(Content.CURSED_VILLAGER, Unit.INSTANCE);
        } else if (entity instanceof GETransformationEntity life && !event.loadedFromDisk() && Money.isCursed(life.getSourceItemView())) {
            Curse.destroyed(event.getLevel().getServer(), life.getSourceItemView(), null);
        }
    }

    private static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Villager villager)) return;
        Entity.RemovalReason reason = villager.getRemovalReason();
        Ledger ledger = Ledger.get(event.getLevel().getServer());
        if (reason != null && reason.shouldDestroy() && villager.getUUID().equals(ledger.villager)) {
            ledger.villager = null;
            ledger.changed();
        }
    }

    private static void explosion(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        for (ServerPlayer player : List.copyOf(level.players())) {
            if (player.position().equals(event.getExplosion().center())) Curse.explosionAt(player);
        }
    }

    private static void beforePickup(ItemEntityPickupEvent.Pre event) {
        ItemStack stack = event.getItemEntity().getItem();
        if (!Money.isCursed(stack) || !(event.getPlayer() instanceof ServerPlayer player)) return;
        if (player instanceof FakePlayer) {
            event.setCanPickup(TriState.FALSE);
        } else if (!Ledger.get(player.server).isGood(Money.mark(stack), Money.of(stack))) {
            event.setCanPickup(TriState.FALSE);
            event.getItemEntity().discard();
        }
    }

    private static void afterPickup(ItemEntityPickupEvent.Post event) {
        if (Money.isCursed(event.getOriginalStack()) && event.getPlayer() instanceof ServerPlayer player) Curse.claim(player);
    }

    private static void open(PlayerContainerEvent.Open event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Ledger ledger = Ledger.get(player.server);
        if (!ledger.knowsMoney()) return;
        for (Slot slot : event.getContainer().slots) {
            ItemStack stack = slot.getItem();
            if (Money.isCursed(stack) && !ledger.isGood(Money.mark(stack), Money.of(stack))) slot.set(ItemStack.EMPTY);
        }
    }

    private static void close(PlayerContainerEvent.Close event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (Ledger.get(player.server).isHost(player.getUUID())) Spending.closed(player);
        else Curse.claim(player);
    }

    private static void useBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getEntity() instanceof ServerPlayer player && Ledger.get(player.server).isHost(player.getUUID())) {
            Traces.block(player, event.getPos());
        }
    }

    private static void useEntity(PlayerInteractEvent.EntityInteract event) {
        if (event.getEntity() instanceof ServerPlayer player && Ledger.get(player.server).isHost(player.getUUID())) {
            Traces.entity(player, event.getTarget());
        }
    }

    private static void drops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Ledger ledger = Ledger.get(player.server);
        if (!ledger.knowsMoney()) return;
        event.getDrops().removeIf(drop -> Money.isCursed(drop.getItem()));
        if (ledger.isHost(player.getUUID())) Curse.died(player, ledger, event.getDrops()::add);
        else Curse.letGo(player);
    }

    /** Crazy Diamond makes nothing clean of the money, nor of goods bought with it. */
    private static void turnedBack(ItemReversionEvent event) {
        if (event.getStack().has(Content.MARK) || event.getStack().has(Content.BOUGHT)) event.setCanceled(true);
    }

    /** This host is the one of the single player world, not the one of the curse. */
    private static void hostIdChanged(HostIdChangedEvent event) {
        Ledger.get(event.getHost().server).addFormerId(event.getFormerId());
    }

    private static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Ledger ledger = Ledger.get(player.server);
        if (ledger.isHost(player.getUUID())) {
            ledger.lastSeenMillis = System.currentTimeMillis();
            Curse.giveCopy(player, ledger);
        } else if (player.hasData(Content.HOST_COPY)) {
            Curse.setFree(player);
        } else {
            Curse.claim(player);
        }
    }

    private static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Ledger ledger = Ledger.get(player.server);
        if (ledger.isHost(player.getUUID())) {
            ledger.lastSeenMillis = System.currentTimeMillis();
            ledger.setDirty();
        } else {
            Curse.letGo(player);
        }
        Traces.forget(player.getUUID());
        Spending.forget(player.getUUID());
    }

    private static void stopped(ServerStoppedEvent event) {
        Curse.forgetServer();
        Spending.forgetServer();
    }
}
