package rotp.addons.twoh.realm;

import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.PositionRestrictions;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.addons.twoh.overwrite.race.RacePhaseTwoEvents;
import rotp.addons.twoh.overwrite.slots.CellLedger;
import rotp.addons.twoh.overwrite.undo.ArenaBlocks;
import rotp.addons.twoh.overwrite.undo.WriteLog;

/** Ends a session's temporary overwrite before the realm service returns a participant. */
public final class RealmOverwriteLifecycle {
    /** Ends what was written until the arena closes on stacks and in the cells they lie in. Server thread. */
    public interface Stacks {
        /** All that was in the arena is still there. */
        void closing(MinecraftServer server, UUID session);

        /** Of one that is about to leave the arena, or has just left it. */
        void left(Entity holder, UUID session);
    }

    private RealmOverwriteLifecycle() {}

    public static void install(Stacks stacks) {
        var previous = TwohRealm.integration();
        TwohRealm.configureIntegration(new TwohRealm.Integration() {
            @Override
            public void opened(MinecraftServer server, UUID session, ServerPlayer caster, Vec3 centre, double radius) {
                previous.opened(server, session, caster, centre, radius);
            }

            @Override
            public void closing(MinecraftServer server, UUID session) {
                // A chest that came back by a rewrite goes again only with the same things in it.
                stacks.closing(server, session);
                OverwriteStates.endRealm(server, session);
                previous.closing(server, session);
            }

            @Override
            public void left(Entity entity, UUID session) {
                end(entity, session);
                stacks.left(entity, session);
                previous.left(entity, session);
            }

            @Override
            public Entity beforeReturn(Entity entity, UUID session) {
                end(entity, session);
                stacks.left(entity, session);
                return previous.beforeReturn(entity, session);
            }

            @Override
            public void closed(MinecraftServer server, UUID session, Predicate<BlockPos> ground, Function<UUID, GlobalPos> homes) {
                var realm = server.getLevel(TwohRealm.DIMENSION);
                WriteLog.groundGone(realm, ground, homes);
                CellLedger.groundGone(realm, ground, homes);
                BlockOverwrites.forget(realm, ground);
                ArenaBlocks.closed(server, session);
                previous.closed(server, session, ground, homes);
            }

            @Override
            public int[] ruleIndices(MinecraftServer server, UUID session) {
                return previous.ruleIndices(server, session);
            }
        });
    }

    private static void end(Entity entity, UUID session) {
        OverwriteStates.endRealmStates(entity, session);
        RacePhaseTwoEvents.leftArena(entity, session);
        PositionRestrictions.endRealmHold(entity);
    }
}
