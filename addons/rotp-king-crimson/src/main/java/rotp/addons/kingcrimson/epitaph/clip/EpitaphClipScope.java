package rotp.addons.kingcrimson.epitaph.clip;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntFunction;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import rotp.addons.kingcrimson.epitaph.record.ActorKey;
import rotp.addons.kingcrimson.epitaph.record.EpitaphRecord;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;
import rotp.addons.kingcrimson.epitaph.sandbox.SandboxRoom;

public final class EpitaphClipScope {
    private final Set<Integer> ids;
    private final int caster;

    private EpitaphClipScope(Set<Integer> ids, int caster) {
        this.ids = Set.copyOf(ids);
        this.caster = caster;
    }

    public static EpitaphClipScope atPress(ServerPlayer user, Iterable<Entity> roots) {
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
        }
        return new EpitaphClipScope(ids, user.getId());
    }

    public static EpitaphClipScope of(ServerPlayer user, EpitaphRecord record, SandboxRoom room, IntFunction<Entity> bodies) {
        List<Entity> roots = record.tracks().stream().filter(track -> !track.isChild())
                .map(track -> bodies.apply(track.key().id())).filter(java.util.Objects::nonNull).toList();
        return atPress(user, roots).withRecord(record, record.foresight(), room);
    }

    public EpitaphClipScope withRecord(EpitaphRecord record, int lived, SandboxRoom room) {
        Set<Integer> scope = new HashSet<>(ids);
        for (int tick = 0; tick <= lived; tick++) {
            for (RecordedOp op : record.ops(tick)) {
                ActorKey victim = EpitaphClipEvents.victim(op);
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
        return new EpitaphClipScope(scope, caster);
    }

    private static void addEntity(Set<Integer> scope, Entity entity) {
        if (entity != null) {
            scope.add(entity.getId());
        }
    }

    int caster() {
        return caster;
    }

    public boolean shows(int about) {
        return about == -1 || about == caster || inScope(about);
    }

    public boolean inScope(int id) {
        return ids.contains(id);
    }
}
