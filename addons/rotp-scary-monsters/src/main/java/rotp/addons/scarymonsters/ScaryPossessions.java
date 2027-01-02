package rotp.addons.scarymonsters;

import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.state.ScaryPossessionData;
import rotp.addons.scarymonsters.state.ScaryPossessionData.Possession;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.entity.PlayerVessels.Anchor;
import rotp.core.api.entity.PlayerVessels.Binding;
import rotp.core.api.entity.PlayerVessels.Location;
import rotp.core.api.entity.PlayerVessels.Options;
import rotp.core.api.entity.PlayerVessels.Release;

final class ScaryPossessions {
    static final ResourceLocation SOURCE = ScaryMonstersAddon.id("possession");
    static final String FACET = "possession";
    private static final String TRACKED = "PossessionTracked";
    private static final String LEGACY_MODE = "PlayerGameMode";
    private static final Options OPTIONS = new Options(false, true);
    private static final Set<ServerPlayer> LEAVING = Collections.newSetFromMap(new WeakHashMap<>());

    private ScaryPossessions() {}

    static boolean begin(ServerPlayer player, ScaryDinosaurEntity dinosaur, UUID owner) {
        if (!PlayerVessels.bind(player, dinosaur.getUUID(), SOURCE, owner, Anchor.entity(dinosaur), OPTIONS)) return false;
        dinosaur.setPossessedPlayerUuid(player.getUUID());
        dinosaur.getPersistentData().putBoolean(TRACKED, true);
        dinosaur.getPersistentData().putLong(ScaryDinosaurEntity.POSSESSED_SINCE, player.server.overworld().getGameTime());
        var state = ScaryMonstersAddon.state(player);
        state.setPossessedDinosaur(dinosaur.getUUID());
        if (state.dinosaurForm()) DinosaurParts.refresh(player);
        // without icon and particles; the game would take them from a potion they have had themselves, too
        MobEffectInstance own = player.getEffect(MobEffects.INVISIBILITY);
        state.applyOwnedEffect(FACET, player, new MobEffectInstance(MobEffects.INVISIBILITY, 6000, 0, false,
                own != null && own.isVisible(), own != null && own.showIcon()));
        return true;
    }

    static boolean occupied(ServerPlayer player) {
        var state = ScaryMonstersAddon.state(player);
        return PlayerVessels.isBound(player) || state.possessedDinosaur() != null || state.ownsFacet(FACET)
                || ScaryPossessionData.get(player.serverLevel()).get(player.getUUID()) != null;
    }

    @Nullable
    static Binding binding(MinecraftServer server, UUID player) {
        return PlayerVessels.binding(server, player).filter(value -> SOURCE.equals(value.source())).orElse(null);
    }

    @Nullable
    static Binding track(ScaryDinosaurEntity dinosaur) {
        UUID playerId = dinosaur.getPossessedPlayerUuid();
        if (playerId == null || !(dinosaur.level() instanceof ServerLevel level)) return null;
        var server = level.getServer();
        UUID dinosaurId = dinosaur.getUUID();
        Binding current = binding(server, playerId);
        if (current != null) {
            if (!dinosaurId.equals(current.token())) {
                clear(dinosaur);
                return null;
            }
            if (current.anchor().kind() == PlayerVessels.AnchorKind.ENTITY) {
                PlayerVessels.updateAnchor(server, playerId, dinosaurId, Anchor.entity(dinosaur));
            }
            dinosaur.getPersistentData().putBoolean(TRACKED, true);
            return current;
        }
        var player = server.getPlayerList().getPlayer(playerId);
        var old = ScaryPossessionData.get(level).get(playerId);
        if (old != null) {
            if (!dinosaurId.equals(old.dinosaur()) || old.terminal()) {
                clear(dinosaur);
                return null;
            }
            current = migrate(level, playerId, old, Anchor.entity(dinosaur), player);
        }
        else {
            CompoundTag data = dinosaur.getPersistentData();
            if (!data.getBoolean(TRACKED) && data.contains(LEGACY_MODE, Tag.TAG_INT)) {
                int mode = data.getInt(LEGACY_MODE);
                if (mode >= 0 && mode <= 3 && (player == null || legacyMatches(player, dinosaurId))) {
                    Location place = player == null ? Location.of(dinosaur) : Location.of(player);
                    Binding fromDinosaur = new Binding(dinosaurId, SOURCE, dinosaur.getOwnerUuid(),
                            Anchor.entity(dinosaur), OPTIONS, GameType.byId(mode), place);
                    if (PlayerVessels.importBinding(server, playerId, fromDinosaur)) {
                        current = fromDinosaur;
                        if (player != null) syncIdentity(player, current);
                    }
                }
            }
        }
        if (current == null) clear(dinosaur);
        else {
            dinosaur.getPersistentData().putBoolean(TRACKED, true);
            dinosaur.getPersistentData().remove(LEGACY_MODE);
        }
        return current;
    }

    static void login(ServerPlayer player) {
        LEAVING.remove(player);
        Binding current = binding(player.server, player.getUUID());
        if (current != null) {
            syncIdentity(player, current);
            return;
        }
        var level = player.serverLevel();
        var legacy = ScaryPossessionData.get(level);
        var old = legacy.get(player.getUUID());
        if (old != null) {
            if (legacyMatches(player, old.dinosaur()) || player.isSpectator()) {
                Anchor anchor = Anchor.entity(old.dinosaur(), Location.of(player));
                var host = findDinosaur(player.server, old.dinosaur());
                if (host != null) anchor = Anchor.entity(host);
                if (migrate(level, player.getUUID(), old, anchor, player) != null) return;
            }
            else {
                legacy.remove(player.getUUID(), old.dinosaur());
                var host = findDinosaur(player.server, old.dinosaur());
                if (host != null) clear(host);
            }
        }
        var state = ScaryMonstersAddon.state(player);
        if (state.possessedDinosaur() != null || state.ownsFacet(FACET)) PlayerVessels.recover(player);
        clearIdentity(player);
    }

    static void leaving(ServerPlayer player) {
        if (binding(player.server, player.getUUID()) != null) LEAVING.add(player);
    }

    static void onRideChanged(ServerPlayer player, ScaryDinosaurEntity dinosaur, boolean mounting) {
        Binding current = binding(player.server, player.getUUID());
        if (current == null || !dinosaur.getUUID().equals(current.token()) || dinosaur.isRemoved()
                || LEAVING.contains(player) || player.hasDisconnected() || !player.isAlive()) return;
        Anchor anchor = mounting ? Anchor.entity(dinosaur) : Anchor.item(player.serverLevel(), player.position());
        PlayerVessels.updateAnchor(player.server, player.getUUID(), current.token(), anchor);
    }

    private static boolean legacyMatches(ServerPlayer player, UUID dinosaur) {
        var state = ScaryMonstersAddon.state(player);
        return dinosaur.equals(state.possessedDinosaur())
                || state.possessedDinosaur() == null && state.ownsFacet(FACET);
    }

    @Nullable
    private static Binding migrate(ServerLevel level, UUID playerId, Possession old, Anchor anchor,
            @Nullable ServerPlayer player) {
        MinecraftServer server = level.getServer();
        var result = new Binding(old.dinosaur(), SOURCE, old.owner(), anchor, OPTIONS, old.originalMode(),
                player == null ? anchor.location() : Location.of(player));
        if (!PlayerVessels.importBinding(server, playerId, result)) return null;
        ScaryPossessionData.get(level).remove(playerId, old.dinosaur());
        if (old.terminal()) {
            Location spot = old.releaseDimension() != null && old.releaseSpot() != null
                    ? new Location(old.releaseDimension(), old.releaseSpot()) : result.savedPlace();
            release(server, playerId, result, new Release(spot, true), player);
        }
        else if (player != null) syncIdentity(player, result);
        return result;
    }

    private static void syncIdentity(ServerPlayer player, Binding binding) {
        ScaryMonstersAddon.state(player).setPossessedDinosaur(binding.token());
        if (ScaryMonstersAddon.state(player).dinosaurForm()) DinosaurParts.refresh(player);
        if (!player.isSpectator() || player.getVehicle() == null) PlayerVessels.recover(player);
    }

    static void clearIdentity(ServerPlayer player) {
        var state = ScaryMonstersAddon.state(player);
        state.setPossessedDinosaur(null);
        state.restoreOwnedEffect(FACET, player, MobEffects.INVISIBILITY);
        if (state.dinosaurForm()) DinosaurParts.refresh(player);
    }

    static boolean releaseDinosaur(ScaryDinosaurEntity dinosaur, @Nullable ServerPlayer player,
            @Nullable DamageSource fatalSource) {
        if (!(dinosaur.level() instanceof ServerLevel level)) return false;
        UUID playerId = dinosaur.getPossessedPlayerUuid();
        if (playerId == null || player != null && !playerId.equals(player.getUUID())) return false;
        Binding current = track(dinosaur);
        if (current == null) return false;
        if (player == null) player = level.getServer().getPlayerList().getPlayer(playerId);
        var spot = new Location(level.dimension(), dinosaur.position().add(0, 1, 0));
        if (!release(level.getServer(), playerId, current, new Release(spot, player == null), player)) return false;
        clear(dinosaur);
        if (fatalSource != null && player != null && player.isAlive()
                && player.gameMode.getGameModeForPlayer() == current.savedMode()) {
            dieWithDinosaur(player, dinosaur, fatalSource);
        }
        return true;
    }

    private static void dieWithDinosaur(ServerPlayer player, ScaryDinosaurEntity dinosaur, DamageSource source) {
        // The dinosaur already died. Its death cannot trigger another possession of the captive.
        ScaryInfections.cancelTarget(player);
        player.getCombatTracker().recordDamage(source, player.getHealth());
        player.setLastHurtByMob(dinosaur.getLastHurtByMob());
        player.setLastHurtByPlayer(dinosaur.getKillCredit() instanceof Player killer ? killer : null);
        player.lastHurtByPlayerTime = dinosaur.lastHurtByPlayerTime;
        player.setHealth(0.0F);
        player.die(source);
    }

    static boolean releaseStone(ItemEntity stone, boolean safe) {
        if (!(stone.level() instanceof ServerLevel level)) return false;
        CompoundTag snapshot = stone.getPersistentData().getCompound(ScaryDinosaurEntity.CAMOUFLAGE_TAG);
        if (!snapshot.hasUUID("PossessedPlayerUUID") || !snapshot.hasUUID("UUID")) return false;
        UUID playerId = snapshot.getUUID("PossessedPlayerUUID");
        UUID dinosaur = snapshot.getUUID("UUID");
        var server = level.getServer();
        var player = server.getPlayerList().getPlayer(playerId);
        Binding current = binding(server, playerId);
        if (current == null) {
            Possession legacy = ScaryPossessionData.get(level).get(playerId);
            if (legacy != null && dinosaur.equals(legacy.dinosaur()) && !legacy.terminal()) {
                current = migrate(level, playerId, legacy, Anchor.item(level, stone.position()), player);
            }
        }
        if (current == null || !dinosaur.equals(current.token())) return false;
        var spot = new Location(level.dimension(), stone.position().add(0, safe ? 0 : 1, 0));
        return release(server, playerId, current, new Release(spot, safe || player == null), player);
    }

    static boolean releaseAffected(ServerPlayer player, Binding current) {
        if (current == null) return false;
        var host = findDinosaur(player.server, current.token());
        if (host != null && player.getUUID().equals(host.getPossessedPlayerUuid())) {
            if (!releaseDinosaur(host, player, null)) return false;
            host.discard();
            return true;
        }
        for (ServerLevel level : player.server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof ItemEntity stone && stone.isAlive() && isStoneOf(stone, player, current.token())
                        && releaseStone(stone, false)) {
                    stone.getPersistentData().remove(ScaryDinosaurEntity.CAMOUFLAGE_TAG);
                    stone.discard();
                    return true;
                }
            }
        }
        return release(player.server, player.getUUID(), current, new Release(Location.of(player), true), player);
    }

    private static boolean isStoneOf(ItemEntity stone, ServerPlayer player, UUID dinosaur) {
        var snapshot = stone.getPersistentData().getCompound(ScaryDinosaurEntity.CAMOUFLAGE_TAG);
        return snapshot.hasUUID("PossessedPlayerUUID") && player.getUUID().equals(snapshot.getUUID("PossessedPlayerUUID"))
                && snapshot.hasUUID("UUID") && dinosaur.equals(snapshot.getUUID("UUID"));
    }

    static void releaseOwned(ServerPlayer owner) {
        UUID ownerId = owner.getUUID();
        var level = owner.serverLevel();
        var server = owner.server;
        for (UUID playerId : ScaryPossessionData.get(level).ownedBy(ownerId)) {
            Possession legacy = ScaryPossessionData.get(level).get(playerId);
            var player = server.getPlayerList().getPlayer(playerId);
            var place = Location.of(player == null ? owner : player);
            migrate(level, playerId, legacy, Anchor.entity(legacy.dinosaur(), place), player);
        }
        for (UUID playerId : PlayerVessels.boundPlayers(server, SOURCE, ownerId)) {
            Binding active = binding(server, playerId);
            if (active == null) continue;
            var player = server.getPlayerList().getPlayer(playerId);
            Location place = player == null ? active.anchor().location() : Location.of(player);
            release(server, playerId, active, new Release(place, true), player);
        }
    }

    private static boolean release(MinecraftServer server, UUID id, Binding current, Release release,
            @Nullable ServerPlayer player) {
        if (!(player == null ? PlayerVessels.release(server, id, current.token(), release)
                : PlayerVessels.release(player, current.token(), release))) return false;
        if (player != null) clearIdentity(player);
        return true;
    }

    @Nullable
    private static ScaryDinosaurEntity findDinosaur(MinecraftServer server, UUID dinosaur) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(dinosaur) instanceof ScaryDinosaurEntity host) return host;
        }
        return null;
    }

    private static void clear(ScaryDinosaurEntity dinosaur) {
        dinosaur.setPossessedPlayerUuid(null);
        dinosaur.getPersistentData().remove(LEGACY_MODE);
    }
}
