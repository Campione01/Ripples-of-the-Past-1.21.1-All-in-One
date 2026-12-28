package rotp.addons.twoh.overwrite.conversion;

import java.util.HashSet;
import java.util.List;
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
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Cell;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Entry;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Phase;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Kind;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Presence;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Site;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Token;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.addons.twoh.realm.RealmService;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.sinner.SinnerVessels;

final class ConversionLifecycle {
    private static final int CHECK_INTERVAL = 40;
    private static final int MAX_MISSES = 3;

    /** Who ends a thing, and with what. */
    record Cause(@Nullable Entity by, @Nullable Entity with) {
        static final Cause NONE = new Cause(null, null);

        static Cause of(DamageSource damage) {
            Entity credit = SinnerVessels.responsiblePlayer(damage);
            return new Cause(credit != null ? credit : damage.getEntity(), damage.getDirectEntity());
        }
    }

    private ConversionLifecycle() {}

    static void destroyed(MinecraftServer server, Entry entry, Cause cause) {
        destroyed(server, entry, cause, false);
    }

    /** @param byItself whether the thing ended by what it is, as a fire does in the rain */
    static void destroyed(MinecraftServer server, Entry entry, Cause cause, boolean byItself) {
        if (entry.phase != Phase.ACTIVE || !entry.vessel()) return;
        entry.destroyer = cause.by() == null ? null : cause.by().getUUID();
        entry.direct = cause.with() == null ? null : cause.with().getUUID();
        ConversionLedger ledger = ConversionLedger.get(server);
        ledger.phase(entry, Phase.PENDING_DEATH);
        if (byItself) endWithDeath(server, entry);
        if (entry.cells.size() > 1) VesselBlocks.clearRest(server.getLevel(entry.site.dimension()), entry.thing, entry.cells);
        completeDeath(server, entry, entry.player ? server.getPlayerList().getPlayer(entry.subject) : null);
    }

    /**
     * A being dies of what its newest overwrite made it. That one is over with this death, as if its time had run out; alive
     * again the being is what it was before it. Noted like an undo that waits, so that it holds however late the being comes back.
     */
    static void endWithDeath(MinecraftServer server, Entry entry) {
        ConversionLedger.get(server).waitForUndo(entry, entry.writes.size() - 1);
    }

    private static void completeDeath(MinecraftServer server, Entry entry, @Nullable ServerPlayer player) {
        Vec3 at = ConversionService.standing(entry.site);
        if (entry.player) {
            var release = new PlayerVessels.Release(new PlayerVessels.Location(entry.site.dimension(), at), false);
            if (player != null) {
                PlayerVessels.release(player, entry.bindingToken, release);
                PlayerVessels.recover(player);
                if (player.gameMode.getGameModeForPlayer() != entry.savedMode || PlayerVessels.isBound(player)) return;
                ConversionLedger ledger = ConversionLedger.get(server);
                ledger.phase(entry, Phase.WAITING_RESPAWN);
                if (player.isAlive()) ConversionDeath.kill(player, entry.destroyer, entry.direct);
                // What was bound to an arena does not outlast his death there.
                if (entry.realm() != null && player.isDeadOrDying()) ledger.keep(entry, entry.outlasting(entry.realm()));
            }
            else {
                PlayerVessels.release(server, entry.subject, entry.bindingToken, release);
            }
            return;
        }

        ServerLevel level = server.getLevel(entry.site.dimension());
        if (level == null || !level.isLoaded(BlockPos.containing(at))) return;
        LivingEntity original = ConversionService.spawnOriginal(level, at, entry);
        if (original != null) {
            ConversionService.stamp(original, entry);
            ConversionLedger.get(server).phase(entry, Phase.DEAD);
            ConversionDeath.kill(original, entry.destroyer, entry.direct);
        }
    }

    /** Nobody saw the end of a thing that merely cannot be found: its being goes on as the same thing, made again there. */
    private static void check(MinecraftServer server, Entry entry) {
        var observation = ConversionService.locate(server, entry);
        if (observation.presence() == Presence.PRESENT) {
            move(server, entry, observation.site());
            return;
        }
        int misses = observation.presence() == Presence.UNAVAILABLE ? 0 : Math.min(MAX_MISSES, entry.misses + 1);
        if (entry.misses != misses) {
            entry.misses = misses;
            ConversionLedger.get(server).setDirty();
        }
        if (misses == MAX_MISSES) ConversionService.remake(server, entry);
    }

    /** A dead creature's record goes as soon as nobody can bring the creature back any more. */
    private static void checkDead(MinecraftServer server, Entry entry) {
        ConversionLedger ledger = ConversionLedger.get(server);
        Presence body = entry.vessel() ? Presence.ABSENT : ConversionService.observe(server, entry).presence();
        // The server died, and this creature is one from before its death. A walking block is asked for elsewhere.
        if (body == Presence.PRESENT && !entry.walks()) ledger.phase(entry, Phase.ACTIVE);
        if (body != Presence.ABSENT || ledger.isDeathUnsaved(entry)) return;
        var revivals = ReviveRecords.get(server);
        if (!revivals.hasDeadForIdentity(entry.subject) && !revivals.hasDeadForIdentity(entry.site.entity())) ledger.drop(entry);
    }

    /**
     * A creature that was changed into something else and all the same comes from the disk: the server died, and its world is
     * one from before the overwrite or from after the undo. The thing is one too many then.
     */
    static void loaded(MinecraftServer server, Entity creature) {
        ConversionLedger ledger = ConversionLedger.get(server);
        Entry entry = ledger.subject(creature.getUUID());
        if (entry == null || entry.player || entry.walks() || !creature.isAlive()) return;
        if (entry.phase == Phase.ACTIVE) ledger.waitForUndo(entry, 0);
        else ledger.drop(entry);
    }

    /** The thing was seen here, as it was. The cells of one that walks stay its own until it has lifted off. */
    static void move(MinecraftServer server, Entry entry, Site site) {
        boolean stays = entry.walks() ? site.dimension() == entry.site.dimension() : site.equals(entry.site);
        become(server, entry, entry.thing, site, stays ? entry.cells : List.of());
    }

    /** The thing is somewhere else now, or something else. */
    static void become(MinecraftServer server, Entry entry, ConversionResult thing, Site site, List<Cell> cells) {
        ServerLevel realm = site.dimension() == TwohRealm.DIMENSION && entry.site.dimension() != TwohRealm.DIMENSION
                ? server.getLevel(TwohRealm.DIMENSION) : null;
        if (realm != null) entry.exit = RealmService.wayOut(realm, site.position(), VesselLocations.entityAt(realm, site));
        ConversionLedger.get(server).become(entry, thing, site, cells);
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
        for (Entry entry : ConversionLedger.get(server).entries()) {
            boolean due = due(server, entry.id);
            if (entry.phase == Phase.DEAD && !entry.player && due) checkDead(server, entry);
            if (entry.phase == Phase.PENDING_DEATH && due) {
                completeDeath(server, entry, entry.player ? server.getPlayerList().getPlayer(entry.subject) : null);
            }
            if (entry.player && entry.phase == Phase.WAITING_RESPAWN && due) {
                ServerPlayer player = server.getPlayerList().getPlayer(entry.subject);
                if (player != null && player.connection != null && player.connection.player == player) respawn(player);
            }
            if (entry.phase != Phase.ACTIVE) continue;
            if (entry.exit == null && entry.site.dimension() == TwohRealm.DIMENSION) noteWayOut(server, entry);
            if (entry.player && entry.vessel() && entry.site.kind() == Kind.INVENTORY) {
                ServerPlayer holder = server.getPlayerList().getPlayer(entry.site.entity());
                if (holder != null) {
                    Site site = VesselLocations.inventory(holder);
                    if (!site.equals(entry.site)) {
                        var anchor = ConversionService.anchor(server, site);
                        if (anchor != null) PlayerVessels.updateAnchor(server, entry.subject, entry.bindingToken, anchor);
                    }
                }
            }
            boolean runOut = runsOut(server, entry);
            if (runOut && ConversionService.finishWaiting(server, entry)) continue;
            if (!due || entry.realm() != null && restoreOutsideRealm(server, entry)
                    || entry.waits() && !runOut && ConversionService.finishWaiting(server, entry)) continue;
            if (entry.vessel()) check(server, entry);
        }
    }

    /**
     * R774 saved no way out of the Dark Dimension. An arena that a restart has ended gives its things back one by one, and
     * then its row goes too, so this is asked for before either.
     */
    private static void noteWayOut(MinecraftServer server, Entry entry) {
        ServerLevel realm = server.getLevel(TwohRealm.DIMENSION);
        if (realm != null) entry.exit = RealmService.wayOut(realm, entry.site.position(), entry.subject);
        if (entry.exit != null) ConversionLedger.get(server).setDirty();
    }

    /** Notes the undo of a form whose time is up, once: while it cannot be done it waits like any other. */
    private static boolean runsOut(MinecraftServer server, Entry entry) {
        int kept = entry.lasting(entry.writes.size(), server.overworld().getGameTime());
        if (kept == entry.writes.size() || entry.obstructed || entry.waits() && entry.undoTo <= kept) return false;
        ConversionLedger.get(server).waitForUndo(entry, kept);
        return true;
    }

    /** Spread over the interval, so that many forms are not all looked for in the same tick. */
    private static boolean due(MinecraftServer server, UUID record) {
        return Math.floorMod(server.getTickCount() + record.hashCode(), CHECK_INTERVAL) == 0;
    }

    /** What ends with an arena ends as soon as it is anywhere else, be it in the bag of somebody who came home. */
    private static boolean restoreOutsideRealm(MinecraftServer server, Entry entry) {
        var observation = ConversionService.observe(server, entry);
        if (observation.presence() != Presence.PRESENT) return false;
        Site site = observation.site();
        ServerLevel level = server.getLevel(site.dimension());
        return level != null && !TwohRealm.containsRulePosition(level, BlockPos.containing(site.position()), entry.realm())
                && ConversionService.undo(server, entry, entry.outlasting(entry.realm()), null).success();
    }

    static void login(ServerPlayer player) {
        ConversionLedger ledger = ConversionLedger.get(player.server);
        Entry entry = ledger.subject(player.getUUID());
        // The server died: its record knows of his death, but he is in his thing as he was before it.
        if (entry != null && entry.phase == Phase.WAITING_RESPAWN && player.isAlive() && player.isSpectator()
                && !player.server.isHardcore()) {
            ledger.phase(entry, Phase.ACTIVE);
        }
        ConversionRewind.login(player);
        if (entry != null && entry.phase == Phase.PENDING_DEATH) completeDeath(player.server, entry, player);
        // Or its record knows that he is a creature, and he does not; or that he died of his form, and he lives.
        if (entry != null && !entry.vessel() && (!entry.waits() || entry.phase == Phase.DEAD)) respawn(player);
        ConversionMorphs.refresh(player);
        // What was undone or ran out while he was away: he comes back as himself. A walking block first needs the land around it.
        if (entry != null && !entry.vessel() && !entry.walks() && entry.waits()) ConversionService.finishWaiting(player.server, entry);
    }

    static void respawn(ServerPlayer player) {
        Entry entry = ConversionLedger.get(player.server).subject(player.getUUID());
        if (entry == null || !player.isAlive()) return;
        if (entry.phase == Phase.DEAD && entry.waits() && !isFormerAgain(player, entry)) return;
        if (!entry.vessel()) {
            ConversionService.reactivateMorph(player, entry);
            if (entry.realm() != null) restoreOutsideRealm(player.server, entry);
        }
        else if (entry.phase == Phase.WAITING_RESPAWN && !player.server.isHardcore() && ConversionService.goesOn(player.server, entry)) {
            ConversionService.rebuildVessel(player, entry);
        }
    }

    /** Takes the look and the nature of a form off a player who died of it. Nothing of it may reach his first tick: the same rain still falls. */
    static void takeOffEnded(ServerPlayer player) {
        ConversionWalkers.takeOffEnded(player);
        Entry entry = ConversionLedger.get(player.server).subject(player.getUUID());
        if (entry != null && !entry.vessel() && entry.waits()) ConversionMorphs.clear(player);
    }

    /**
     * Closes the form that a player who walks about has died of.
     *
     * @return whether he was something else before it; his record is that of this one now, and he has yet to be made it
     */
    static boolean isFormerAgain(ServerPlayer player, Entry entry) {
        takeOffEnded(player);
        if (!ConversionService.goesOn(player.server, entry)) return false;
        ConversionLedger ledger = ConversionLedger.get(player.server);
        ledger.become(entry, entry.last().result(), VesselLocations.entity(player), List.of());
        ledger.phase(entry, Phase.WAITING_RESPAWN);
        return true;
    }
}
