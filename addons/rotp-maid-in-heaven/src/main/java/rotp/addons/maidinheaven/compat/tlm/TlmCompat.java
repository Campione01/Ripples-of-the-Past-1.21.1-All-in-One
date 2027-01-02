package rotp.addons.maidinheaven.compat.tlm;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.compat.tlm.hooks.TlmHooks;
import rotp.addons.maidinheaven.network.MihBackpackFilterPayload;
import rotp.addons.maidinheaven.network.MihNetwork;
import rotp.addons.maidinheaven.ops.MihCombatTake;
import rotp.addons.maidinheaven.ops.MihDiscStands;
import rotp.addons.maidinheaven.ops.MihMaids;
import rotp.addons.maidinheaven.ops.MihOperations;
import rotp.addons.maidinheaven.ops.MihScheduler;
import rotp.addons.maidinheaven.ops.MihShowHold;
import rotp.addons.maidinheaven.ops.MihTrickHelp;
import rotp.core.api.stand.StandVirusMobGivers;
import rotp.core.init.ModStatusEffects;
import rotp.core.mechanics.standarrow.StandArrowItem;
import rotp.core.mechanics.standarrow.StandArrowLore;

/** TLM-free entry points so checking a branch never links another branch's host classes. */
public final class TlmCompat {
    /**
     * How far from her body her menus work, from the owner's eyes to her box. TLM's own reach check adds this to the
     * owner's 3-block reach, which let the menus work from 7 blocks.
     */
    public static final double MENU_RANGE = 4.0D;

    private static final int FEED_HOLD_TICKS = 10;
    private static final Map<Fed, Long> FED = new HashMap<>();

    private record Fed(UUID player, UUID maid) {}

    private TlmCompat() {}

    public static boolean inMenuRange(Player player, Entity maid) {
        return !maid.isRemoved() && maid.getBoundingBox().distanceToSqr(player.getEyePosition()) <= MENU_RANGE * MENU_RANGE;
    }

    public static void init() {
        TlmHooks.ready("maid-task");
        if (TlmHooks.ready("disc-panel")) {
            MihMenuTypes.bindPanel((id, inventory, data) -> MihPanelMenu.create(id, inventory, data.readInt()));
        }
        if (TlmHooks.ready("disc-backpack")) {
            MihMenuTypes.bindBackpack((id, inventory, data) -> MihBackpackMenu.create(id, inventory, data.readInt()));
        }
        IEventBus game = NeoForge.EVENT_BUS;
        if (TlmHooks.ready("disc-gift")) {
            MihDiscGift.register(game);
        }
        if (TlmHooks.ready("disc-tombstone")) {
            MihDiscTombstone.register(game);
        }
        if (TlmHooks.ready("revival-film")) {
            MihMaidEvents.register(game);
        }
        MihMaidFight.register(game);
        game.addListener(MihShowHold::onEntityLeave);
        game.addListener(TlmCompat::restoreDiscStands);
        game.addListener(TlmCompat::useArrowOnMaid);
        game.addListener(TlmCompat::feedApple);
        game.addListener(TlmCompat::ateApple);
        MihTrickHelp.register(game);
        game.addListener(MihScheduler::onServerTick);
        game.addListener(MihScheduler::onServerStopped);
        game.addListener(TlmCompat::onServerStopped);
    }

    private static void feedApple(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof Mob maid) || !maid.isAlive() || !TlmHooks.isMaid(maid)
                || !(event.getEntity() instanceof ServerPlayer player)) return;
        long now = maid.level().getGameTime();
        var food = event.getItemStack();
        var fed = new Fed(player.getUUID(), maid.getUUID());
        if ((food.is(Items.GOLDEN_APPLE) || food.is(Items.ENCHANTED_GOLDEN_APPLE)) && MihConstitution.restore(maid, player)) {
            food.consume(1, player);
        } else {
            // holding the button repeats the use, and a repeat after the apple is gone would open her menu
            Long until = FED.get(fed);
            if (until == null || now > until) {
                FED.remove(fed);
                return;
            }
        }
        FED.values().removeIf(end -> end < now);
        FED.put(fed, now + FEED_HOLD_TICKS);
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }

    private static void ateApple(LivingEntityUseItemEvent.Finish event) {
        var maid = event.getEntity();
        if (!maid.level().isClientSide() && TlmHooks.isMaid(maid)
                && (event.getItem().is(Items.GOLDEN_APPLE) || event.getItem().is(Items.ENCHANTED_GOLDEN_APPLE))) {
            MihConstitution.restore(maid, MihMaids.onlineOwner(maid));
        }
    }

    private static void useArrowOnMaid(PlayerInteractEvent.EntityInteract event) {
        var stack = event.getItemStack();
        if (stack.getItem() instanceof StandArrowItem && event.getTarget() instanceof Mob maid && TlmHooks.isMaid(maid)) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            if (!(event.getEntity() instanceof ServerPlayer player)) return;
            boolean pierced = StandArrowItem.onPiercedByArrow(maid, stack, maid.level(), java.util.Optional.of(player));
            if (!pierced) {
                if (!explainArrowRefusal(player, maid)) {
                    player.displayClientMessage(Component.translatable(MaidInHeavenAddon.MOD_ID + ".arrow.unavailable"), true);
                }
                return;
            }
            var saved = stack.copy();
            stack.hurtAndBreak(1, player.serverLevel(), player, item -> StandArrowItem.onBreakArrow(
                    player.serverLevel(), player, event.getHand(), null, item, saved));
            if (!stack.isEmpty() && MihMaids.hasStand(maid)) {
                StandArrowLore.onStandGiven(stack);
            }
        }
    }

    public static boolean explainArrowRefusal(Entity shooter, Entity target) {
        if (!(shooter instanceof ServerPlayer owner) || !(target instanceof Mob maid)
                || !TlmHooks.isMaid(maid) || !MaidInHeavenAddon.isActive()) {
            return false;
        }
        String reason = MihMaids.hasStand(maid) ? "already_awakened"
                : maid.hasEffect(ModStatusEffects.STAND_VIRUS) ? "already_infected"
                : StandVirusMobGivers.find(maid).isEmpty() ? "unavailable" : null;
        if (reason != null) {
            owner.displayClientMessage(Component.translatable(MaidInHeavenAddon.MOD_ID + ".arrow." + reason), true);
        }
        return reason != null;
    }

    private static void restoreDiscStands(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof Mob mob && TlmHooks.isMaid(mob)) {
            MihDiscStands.onJoin(mob);
        }
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        FED.clear();
        MihOperations.reset();
        MihCombatTake.reset();
        MihDiscStands.reset();
        MihShowHold.reset();
        MihTrickHelp.reset();
    }

    @Nullable
    public static MenuProvider panelProvider(Mob maid) {
        if (!TlmHooks.ready("disc-panel")) {
            return null;
        }
        // NeoForge does not send an open packet when createMenu returns null.
        return new SimpleMenuProvider((id, inventory, player) -> {
            if (!(player instanceof ServerPlayer server) || !MihNetwork.panelSupported(server)) {
                return null;
            }
            return MihPanelMenu.create(id, inventory, maid.getId());
        }, Component.translatable(MaidInHeavenAddon.MOD_ID + ".panel.title"));
    }

    public static void openBackpack(ServerPlayer player, int maidId) {
        if (TlmHooks.ready("disc-backpack") && MihNetwork.backpackSupported(player)) {
            MihBackpackMenu.open(player, maidId);
        }
    }

    public static void filterBackpack(ServerPlayer player, MihBackpackFilterPayload payload) {
        if (TlmHooks.ready("disc-backpack")) {
            MihBackpackMenu.filter(player, payload);
        }
    }
}
