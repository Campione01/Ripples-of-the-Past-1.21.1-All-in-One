package rotp.addons.madeinheaven.state;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.MadeInHeavenServerConfig;
import rotp.addons.madeinheaven.api.UniverseEvent;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;

/**
 * The dead of a reset (owner, rounds 1, 4 and 5): those who died between the climb's start and the cut spectate the
 * new universe until its catch-up ends (completed, stopped or ended by a second reset), then are reborn: by default
 * as a brand-new person (PlayerProfileReset, through a respawn), at the world spawn; with dead.keepPlayerData as
 * themselves, at their respawn point. dead.keepItems gives back what they had and dropped. The reborn carry the
 * dopamine mark for the rest of that universe and get no visions. Offline ones are dealt with at their next login.
 */
public final class RebirthService {
    static final StandPowerTransitions.TransitionContext TRANSITION =
            new StandPowerTransitions.TransitionContext(MadeInHeavenAddon.id("universe_rebirth"), null);

    private RebirthService() {}

    static void spectate(ServerPlayer player) {
        UniversePlayerData universe = UniversePlayerData.of(player);
        if (!universe.spectating()) {
            universe.startSpectating(player.gameMode.getGameModeForPlayer());
        }
        if (!player.isSpectator()) {
            player.setGameMode(GameType.SPECTATOR);
        }
    }

    /** The catch-up ended: its dead are due, and reborn now if they are here and alive. */
    static void rebirthDue(MinecraftServer server, UniverseSavedData data) {
        data.takeDeadForRebirth();
        tick(server, data);
    }

    /** Each tick: the due who are online and alive (just logged in, or respawned from the death screen). */
    static void tick(MinecraftServer server, UniverseSavedData data) {
        if (!data.rebirthPending().isEmpty()) {
            for (UUID uuid : List.copyOf(data.rebirthPending())) {
                ServerPlayer player = server.getPlayerList().getPlayer(uuid);
                if (player != null && player.isAlive() && !player.isRemoved()) {
                    rebirth(player, data);
                }
            }
        }
        if (server.getTickCount() % 20 == 0) {
            returnHeldItems(server, data);
        }
    }

    /** The reborn instance: a new ServerPlayer unless the player keeps his data. */
    static ServerPlayer rebirth(ServerPlayer player, UniverseSavedData data) {
        if (data.exemptFromCut(player)) {
            UniverseResetService.retirePlayerReset(player, data);
            return player;
        }
        MinecraftServer server = player.getServer();
        MadeInHeavenServerConfig.Universe settings = MadeInHeavenServerConfig.universe();
        UniversePlayerData universe = UniversePlayerData.of(player);
        GameType mode = universe.previousGameMode() != null
                ? universe.previousGameMode()
                : player.gameMode.getGameModeForPlayer() == GameType.SPECTATOR
                        ? server.getDefaultGameType()
                        : player.gameMode.getGameModeForPlayer();
        universe.stopSpectating();
        UUID uuid = player.getUUID();
        data.markReborn(uuid);
        ListTag held = data.takeHeldItems(uuid);
        player.setGameMode(mode);
        ServerPlayer reborn;
        if (settings.deadKeepPlayerData()) {
            reborn = player;
            DimensionTransition target =
                    player.findRespawnPositionAndUseSpawnBlock(true, DimensionTransition.DO_NOTHING);
            Vec3 position = target.pos();
            player.teleportTo(target.newLevel(), position.x, position.y, position.z, target.yRot(), target.xRot());
        }
        else {
            List<ItemStack> kept = settings.deadKeepItems() ? ordinaryInventory(player) : List.of();
            List<ProtectedSlot> protectedSlots = protectedInventory(player);
            ServerLevel originalLevel = player.serverLevel();
            Vec3 deathDropPoint = new Vec3(player.getX(), player.getEyeY() - 0.3F, player.getZ());
            clearPowers(player);
            player.setRespawnPosition(Level.OVERWORLD, null, 0.0F, false, false);
            reborn = server.getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
            // as ServerGamePacketListenerImpl does with the player its own respawn returns
            reborn.connection.player = reborn;
            PlayerProfileReset.reset(reborn, settings.deadKeepItems());
            restoreProtectedInventory(reborn, protectedSlots, originalLevel, deathDropPoint);
            for (ItemStack stack : kept) {
                give(reborn, stack);
            }
            ForgottenPersons.forget(server, data, uuid);
        }
        if (held != null) {
            giveHeld(reborn, held);
        }
        UniversePlayerData rebornData = UniversePlayerData.of(reborn);
        rebornData.stopSpectating();
        rebornData.markReborn(data.epoch());
        reborn.syncData(MadeInHeavenAddon.UNIVERSE_PLAYER.get());
        NeoForge.EVENT_BUS.post(new UniverseEvent.PlayerReborn(reborn));
        return reborn;
    }

    private static void clearPowers(ServerPlayer player) {
        StandPower stand = StandPower.get(player);
        if (stand != null && stand.hasPower()) {
            StandPowerTransitions.fullReset(stand, TRANSITION);
        }
        PlayerPower power = PowerClass.PLAYER_POWER.get(player);
        if (power != null && power.getPowerType() != null) {
            power.setPowerType(null);
        }
    }

    private static List<ItemStack> ordinaryInventory(ServerPlayer player) {
        List<ItemStack> stacks = new ArrayList<>();
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (!stack.isEmpty() && !stack.is(MadeInHeavenAddon.STAND_PROOF)) {
                stacks.add(stack.copy());
            }
        }
        return stacks;
    }

    private record ProtectedSlot(int slot, ItemStack stack) {}

    private static List<ProtectedSlot> protectedInventory(ServerPlayer player) {
        List<ProtectedSlot> slots = new ArrayList<>();
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.is(MadeInHeavenAddon.STAND_PROOF)) {
                slots.add(new ProtectedSlot(slot, stack.copy()));
            }
        }
        return slots;
    }

    private static void restoreProtectedInventory(ServerPlayer reborn, List<ProtectedSlot> slots,
            ServerLevel originalLevel, Vec3 deathDropPoint) {
        for (ProtectedSlot saved : slots) {
            ItemStack current = reborn.getInventory().getItem(saved.slot());
            if (current.isEmpty()) {
                reborn.getInventory().setItem(saved.slot(), saved.stack());
            }
            else if (!ItemStack.matches(current, saved.stack())) {
                // A clone listener can occupy the original slot. Leave the stack at the pre-reset death-drop point.
                ItemEntity drop = new ItemEntity(originalLevel, deathDropPoint.x, deathDropPoint.y, deathDropPoint.z,
                        saved.stack());
                drop.setPickUpDelay(40);
                originalLevel.addFreshEntity(drop);
            }
        }
    }

    /** dead.keepItems: a death during an acceleration holds the drops (UniverseResetService.holdDrops). */
    private static void giveHeld(ServerPlayer player, ListTag held) {
        for (Tag element : held) {
            if (element instanceof CompoundTag tag) {
                ItemStack.parse(player.registryAccess(), tag).ifPresent(stack -> give(player, stack));
            }
        }
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        ItemStack rest = stack.copy();
        player.getInventory().add(rest);
        if (!rest.isEmpty()) {
            ArrivalService.dropAtFeet(player, rest);
        }
    }

    /** Drops held during a climb that did not end the universe go back to their owner. */
    private static void returnHeldItems(MinecraftServer server, UniverseSavedData data) {
        TimeAccelerationState climb = MadeInHeavenAddon.accelerationState(server.overworld());
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            UUID uuid = player.getUUID();
            if (!player.isAlive() || !data.holdsItems(uuid)
                    || data.deadPending().contains(uuid) || data.rebirthPending().contains(uuid)
                    || climb.deadDuringClimb().contains(uuid)) {
                continue;
            }
            ListTag held = data.takeHeldItems(uuid);
            if (held != null) {
                giveHeld(player, held);
            }
        }
    }
}
