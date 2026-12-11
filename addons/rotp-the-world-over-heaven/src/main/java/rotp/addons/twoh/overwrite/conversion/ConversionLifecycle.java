package rotp.addons.twoh.overwrite.conversion;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Entry;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Phase;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Kind;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Presence;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Site;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Token;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.sinner.SinnerVessels;

final class ConversionLifecycle {
    private static final int CHECK_INTERVAL = 40;
    private static final int MAX_MISSES = 3;
    private static final int EXPIRE_INTERVAL = 20 * 60;
    private static final long ORPHAN_AGE = 2 * 60 * EXPIRE_INTERVAL;

    private ConversionLifecycle() {}

    static void destroyed(MinecraftServer server, Entry entry, @Nullable Entity cause, @Nullable Entity direct) {
        if (entry.phase != Phase.ACTIVE || !entry.vessel()) return;
        recordCause(entry, cause, direct);
        ConversionLedger ledger = ConversionLedger.get(server);
        ledger.phase(entry, Phase.PENDING_DEATH);
        completeDeath(server, entry, entry.player ? server.getPlayerList().getPlayer(entry.subject) : null);
    }

    static void destroyed(MinecraftServer server, Entry entry, DamageSource damage) {
        Entity credit = SinnerVessels.responsiblePlayer(damage);
        destroyed(server, entry, credit != null ? credit : damage.getEntity(), damage.getDirectEntity());
    }

    private static void recordCause(Entry entry, @Nullable Entity cause, @Nullable Entity direct) {
        entry.destroyer = cause == null ? null : cause.getUUID();
        entry.direct = direct == null ? null : direct.getUUID();
    }

    private static void completeDeath(MinecraftServer server, Entry entry, @Nullable ServerPlayer player) {
        if (entry.player) {
            var release = new PlayerVessels.Release(new PlayerVessels.Location(entry.site.dimension(), entry.site.position()), false);
            if (player != null) {
                PlayerVessels.release(player, entry.bindingToken, release);
                PlayerVessels.recover(player);
                if (player.gameMode.getGameModeForPlayer() != entry.savedMode || PlayerVessels.isBound(player)) return;
                ConversionLedger.get(server).phase(entry, Phase.WAITING_RESPAWN);
                if (player.isAlive()) ConversionDeath.kill(player, entry.destroyer, entry.direct);
                if (entry.realm != null && player.isDeadOrDying()) ConversionLedger.get(server).remove(entry);
            }
            else {
                PlayerVessels.release(server, entry.subject, entry.bindingToken, release);
            }
            return;
        }

        ServerLevel level = server.getLevel(entry.site.dimension());
        if (level == null || !level.isLoaded(BlockPos.containing(entry.site.position()))) return;
        LivingEntity original = ConversionService.spawnOriginal(level, entry.site, entry);
        if (original != null) {
            ConversionService.stamp(original, entry);
            if (entry.realm != null) TwohSoulEnergy.markRealmBound(original, entry.realm);
            ConversionLedger.get(server).phase(entry, Phase.DEAD);
            ConversionDeath.kill(original, entry.destroyer, entry.direct);
        }
    }

    static void check(MinecraftServer server, Entry entry) {
        var observation = ConversionService.observe(server, entry);
        if (observation.presence() == Presence.PRESENT) {
            move(server, entry, observation.site());
            return;
        }
        int misses = observation.presence() == Presence.UNAVAILABLE ? 0 : entry.misses + 1;
        if (entry.misses != misses) {
            entry.misses = misses;
            ConversionLedger.get(server).setDirty();
        }
        if (misses >= MAX_MISSES) destroyed(server, entry, null, null);
    }

    static void move(MinecraftServer server, Entry entry, Site site) {
        ConversionLedger ledger = ConversionLedger.get(server);
        ledger.move(entry, site, ConversionService.now(server));
        if (!entry.player || !entry.vessel()) return;
        var anchor = ConversionService.anchor(server, site);
        if (anchor != null) PlayerVessels.updateAnchor(server, entry.subject, entry.bindingToken, anchor);
    }

    /** Called for a confirmed physical stack sighting, after inventory or world insertion. */
    static void sight(MinecraftServer server, ItemStack stack, Site site, Set<Token> alreadySeen) {
        if (VesselLocations.tokens(stack).isEmpty()) return;
        ConversionLedger ledger = ConversionLedger.get(server);
        VesselLocations.stripWhere(stack, token -> {
            Entry entry = ledger.get(token.id());
            if (entry == null || entry.phase != Phase.ACTIVE || !entry.token().equals(token)) return true;
            if (!sameSite(entry.site, site) && ConversionService.observe(server, entry).presence() == Presence.PRESENT) return true;
            if (!alreadySeen.add(token)) return true;
            move(server, entry, site);
            return false;
        });
    }

    static void sight(MinecraftServer server, ItemStack stack, Site site) {
        sight(server, stack, site, new HashSet<>());
    }

    private static boolean sameSite(Site left, Site right) {
        if (left.kind() != right.kind()) return false;
        return left.entity() != null ? left.entity().equals(right.entity())
                : left.dimension().equals(right.dimension()) && left.position().equals(right.position());
    }

    static void tick(MinecraftServer server) {
        long now = ConversionService.now(server);
        for (Entry entry : ConversionLedger.get(server).entries()) {
            if (entry.phase == Phase.PENDING_DEATH && now % CHECK_INTERVAL == 0) {
                completeDeath(server, entry, entry.player ? server.getPlayerList().getPlayer(entry.subject) : null);
            }
            if (entry.player && entry.phase == Phase.WAITING_RESPAWN && now % CHECK_INTERVAL == 0) {
                ServerPlayer player = server.getPlayerList().getPlayer(entry.subject);
                if (player != null && player.connection != null && player.connection.player == player) respawn(player);
            }
            if (entry.phase != Phase.ACTIVE) continue;
            if (entry.realm != null && now % CHECK_INTERVAL == 0 && restoreOutsideRealm(server, entry)) continue;
            if (entry.player && entry.vessel()) {
                if (entry.site.kind() == Kind.INVENTORY) {
                    ServerPlayer holder = server.getPlayerList().getPlayer(entry.site.entity());
                    if (holder != null) {
                        Site site = VesselLocations.inventory(holder);
                        if (!site.equals(entry.site)) {
                            var anchor = ConversionService.anchor(server, site);
                            if (anchor != null) PlayerVessels.updateAnchor(server, entry.subject, entry.bindingToken, anchor);
                        }
                    }
                }
                if (now % CHECK_INTERVAL == 0) check(server, entry);
            }
            else if (!entry.player && now % EXPIRE_INTERVAL == 0 && now - entry.lastSeen >= ORPHAN_AGE) {
                if (ConversionService.observe(server, entry).presence() == Presence.ABSENT) {
                    ConversionLedger.get(server).remove(entry);
                }
            }
        }
    }

    private static boolean restoreOutsideRealm(MinecraftServer server, Entry entry) {
        var observation = ConversionService.observe(server, entry);
        if (observation.presence() != Presence.PRESENT || observation.site().kind() != Kind.ENTITY) return false;
        Site site = observation.site();
        ServerLevel level = server.getLevel(site.dimension());
        Entity body = level == null ? null : VesselLocations.entityAt(level, site);
        return body != null && !TwohRealm.isInSession(body, entry.realm)
                && ConversionService.restoreRealm(server, entry.id, entry.realm).success();
    }

    static void login(ServerPlayer player) {
        Entry entry = ConversionLedger.get(player.server).subject(player.getUUID());
        if (entry != null && entry.phase == Phase.PENDING_DEATH) completeDeath(player.server, entry, player);
        ConversionMorphs.refresh(player);
    }

    static void respawn(ServerPlayer player) {
        Entry entry = ConversionLedger.get(player.server).subject(player.getUUID());
        if (entry == null || !player.isAlive()) return;
        if (!entry.vessel()) {
            ConversionService.reactivateMorph(player, entry);
        }
        else if (entry.phase == Phase.WAITING_RESPAWN && !player.server.isHardcore()) {
            ConversionService.rebuildVessel(player, entry);
        }
    }
}
