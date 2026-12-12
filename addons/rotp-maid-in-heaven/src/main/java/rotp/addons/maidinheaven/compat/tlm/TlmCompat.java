package rotp.addons.maidinheaven.compat.tlm;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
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
        game.addListener(TlmCompat::restoreDiscStands);
        game.addListener(TlmCompat::useArrowOnMaid);
        game.addListener(MihScheduler::onServerTick);
        game.addListener(MihScheduler::onServerStopped);
        game.addListener(TlmCompat::onServerStopped);
    }

    private static void useArrowOnMaid(PlayerInteractEvent.EntityInteract event) {
        var stack = event.getItemStack();
        if (stack.getItem() instanceof StandArrowItem && event.getEntity() instanceof ServerPlayer player
                && event.getTarget() instanceof Mob maid && TlmHooks.isMaid(maid)) {
            boolean own = maid instanceof OwnableEntity pet && player.getUUID().equals(pet.getOwnerUUID());
            boolean pierced = own
                    ? StandArrowItem.onPiercedByArrow(maid, stack, maid.level(), java.util.Optional.of(player))
                    : MihAwakening.tryArrow(player, maid);
            if (!pierced) {
                explainArrowRefusal(player, maid);
                return;
            }
            var saved = stack.copy();
            stack.hurtAndBreak(1, player.serverLevel(), player, item -> StandArrowItem.onBreakArrow(
                    player.serverLevel(), player, event.getHand(), null, item, saved));
            if (!stack.isEmpty() && MihMaids.hasStand(maid)) {
                StandArrowLore.onStandGiven(stack);
            }
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        }
    }

    public static void explainArrowRefusal(Entity shooter, Entity target) {
        if (!(shooter instanceof ServerPlayer owner) || !(target instanceof Mob maid)
                || !TlmHooks.isMaid(maid) || !MaidInHeavenAddon.isActive()
                || !(maid instanceof OwnableEntity pet) || !owner.getUUID().equals(pet.getOwnerUUID())) {
            return;
        }
        String reason = MihMaids.hasStand(maid) ? "already_awakened"
                : maid.hasEffect(ModStatusEffects.STAND_VIRUS) ? "already_infected"
                : StandVirusMobGivers.find(maid).isEmpty() ? "unavailable" : null;
        if (reason != null) {
            owner.displayClientMessage(Component.translatable(MaidInHeavenAddon.MOD_ID + ".arrow." + reason), true);
        }
    }

    private static void restoreDiscStands(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof Mob mob && TlmHooks.isMaid(mob)) {
            MihDiscStands.onJoin(mob);
        }
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        MihOperations.reset();
        MihCombatTake.reset();
        MihDiscStands.reset();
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
