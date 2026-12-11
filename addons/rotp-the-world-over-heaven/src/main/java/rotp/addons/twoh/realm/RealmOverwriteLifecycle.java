package rotp.addons.twoh.realm;

import java.util.UUID;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.overwrite.OverwriteStates;

/** Ends a session's temporary overwrite before the realm service returns a participant. */
public final class RealmOverwriteLifecycle {
    private RealmOverwriteLifecycle() {}

    public static void install() {
        var previous = TwohRealm.integration();
        TwohRealm.configureIntegration(new TwohRealm.Integration() {
            @Override
            public void opened(MinecraftServer server, UUID session, ServerPlayer caster, Vec3 centre, double radius) {
                previous.opened(server, session, caster, centre, radius);
            }

            @Override
            public void left(Entity entity, UUID session) {
                end(entity, session);
                previous.left(entity, session);
            }

            @Override
            public Entity beforeReturn(Entity entity, UUID session) {
                end(entity, session);
                return previous.beforeReturn(entity, session);
            }

            @Override
            public void closed(MinecraftServer server, UUID session) {
                previous.closed(server, session);
            }

            @Override
            public int[] ruleIndices(MinecraftServer server, UUID session) {
                return previous.ruleIndices(server, session);
            }
        });
    }

    private static void end(Entity entity, UUID session) {
        OverwriteStates.endRealmStates(entity, session);
    }
}
