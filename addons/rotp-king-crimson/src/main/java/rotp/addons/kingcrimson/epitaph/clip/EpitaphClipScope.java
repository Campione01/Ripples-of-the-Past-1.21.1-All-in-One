package rotp.addons.kingcrimson.epitaph.clip;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntFunction;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import rotp.addons.kingcrimson.epitaph.record.ActorKey;
import rotp.addons.kingcrimson.epitaph.record.EpitaphRecord;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;
import rotp.addons.kingcrimson.epitaph.sandbox.SandboxRoom;

/**
 * Who is shown in a clip of the manga form: the one who foresees, the players, whoever is a danger to one of them, and the
 * creature or the player under the crosshair, whatever it is, with whoever that one deals with.
 */
public final class EpitaphClipScope {
    private final Set<Integer> ids;
    private final ServerPlayer user;
    /** The creature or the player under the crosshair at the press, foreseen for its own sake; nobody for none. */
    private final ActorKey target;
    /**
     * The user, what they ride and all aboard, when they ride; empty on foot. The client is sent them all, for the eye of the
     * clip sits among them, and draws none of them (EpitaphClipView.leftOut).
     */
    private final Set<Integer> aboard;

    private EpitaphClipScope(Set<Integer> ids, ServerPlayer user, ActorKey target, Set<Integer> aboard) {
        this.ids = Set.copyOf(ids);
        this.user = user;
        this.target = target;
        this.aboard = Set.copyOf(aboard);
    }

    /** @param aimed the creature or the player under the crosshair (EpitaphTargeting.aimedAt), null for none */
    public static EpitaphClipScope atPress(ServerPlayer user, Iterable<Entity> roots, @Nullable LivingEntity aimed) {
        Set<Integer> ids = new HashSet<>();
        ids.add(user.getId());
        List<Player> players = new ArrayList<>();
        players.add(user);
        List<Entity> bodies = new ArrayList<>();
        for (Entity body : roots) {
            bodies.add(body);
            if (body instanceof Player player && !player.isSpectator()) {
                ids.add(body.getId());
                players.add(player);
            }
        }
        for (Entity body : bodies) {
            if (body instanceof Enemy || (body instanceof Mob mob && players.contains(mob.getTarget()))
                    || (body instanceof NeutralMob neutral && players.stream().anyMatch(neutral::isAngryAt))) {
                ids.add(body.getId());
            }
            if (aimed != null && body.getRootVehicle() == aimed.getRootVehicle()) {
                ids.add(body.getId());
            }
        }
        Set<Integer> aboard = new HashSet<>();
        if (user.isPassenger()) {
            user.getRootVehicle().getSelfAndPassengers().forEach(member -> aboard.add(member.getId()));
        }
        return new EpitaphClipScope(ids, user, ActorKey.of(aimed), aboard);
    }

    public static EpitaphClipScope of(ServerPlayer user, EpitaphRecord record, SandboxRoom room, IntFunction<Entity> bodies) {
        List<Entity> roots = record.tracks().stream().filter(track -> !track.isChild())
                .map(track -> bodies.apply(track.key().id())).filter(java.util.Objects::nonNull).toList();
        return atPress(user, roots, null).withRecord(record, record.foresight(), room);
    }

    public EpitaphClipScope withRecord(EpitaphRecord record, int lived, SandboxRoom room) {
        Set<Integer> scope = new HashSet<>(ids);
        Set<Integer> bagged = new HashSet<>();
        for (int tick = 0; tick <= lived; tick++) {
            for (RecordedOp op : record.ops(tick)) {
                ActorKey victim = EpitaphClipEvents.victim(op);
                if (!target.isNone() && !victim.isNone()) {
                    if (record.ownerOf(op).equals(target)) {
                        scope.add(victim.id());
                    }
                    if (op instanceof RecordedOp.Death death && victim.id() != user.getId()
                            && room.info(victim) instanceof SandboxRoom.Phantom dead && dead.entity instanceof Player) {
                        death.drops().forEach(drop -> bagged.add(drop.child().id()));
                    }
                }
                if (!ids.contains(victim.id()) || op instanceof RecordedOp.EffectRemoved) {
                    continue;
                }
                if (!op.actor().isNone()) {
                    scope.add(op.actor().id());
                }
                DamageSource source = EpitaphClipEvents.source(op);
                if (source != null) {
                    addEntity(scope, source.getEntity());
                    addEntity(scope, source.getDirectEntity());
                }
            }
        }
        // Children and Stands take the root owner's scope, even if they already left the room.
        for (var track : record.tracks()) {
            var phantom = room.info(track.key());
            ActorKey owner = phantom == null ? track.owner() : phantom.owner;
            if (scope.contains(owner.id())) {
                scope.add(track.key().id());
            }
        }
        // A clip that may be about another player shows them die and not what falls from them: that would open their bag.
        scope.removeAll(bagged);
        return new EpitaphClipScope(scope, user, target, aboard);
    }

    private static void addEntity(Set<Integer> scope, Entity entity) {
        if (entity != null) {
            scope.add(entity.getId());
        }
    }

    int caster() {
        return user.getId();
    }

    ServerPlayer user() {
        return user;
    }

    ActorKey target() {
        return target;
    }

    /** Whether a creature or a player was under the crosshair at the press, foreseen for its own sake. */
    public boolean aims() {
        return !target.isNone();
    }

    /** Whether the user rode at the press. */
    public boolean rides() {
        return !aboard.isEmpty();
    }

    public boolean shows(int about) {
        return about == -1 || about == user.getId() || aboard.contains(about) || inScope(about);
    }

    public boolean inScope(int id) {
        return ids.contains(id);
    }
}
