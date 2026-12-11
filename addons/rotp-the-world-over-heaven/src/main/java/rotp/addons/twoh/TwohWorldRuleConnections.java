package rotp.addons.twoh;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;

import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.WorldRuleEnvironment;

final class TwohWorldRuleConnections {
    private TwohWorldRuleConnections() {}

    static void installRealm() {
        TwohWorldRules.configureRealms(new TwohWorldRules.RealmAccess() {
            @Override
            public UUID session(ServerPlayer caster) {
                return TwohRealm.ownSessionId(caster).orElse(null);
            }

            @Override
            public boolean contains(ServerLevel level, BlockPos position, UUID session) {
                return TwohRealm.containsRulePosition(level, position, session);
            }

            @Override
            public WorldRuleEnvironment.Column column(ServerLevel level, UUID session) {
                return TwohRealm.ruleGeometry(level, session)
                        .map(geometry -> new WorldRuleEnvironment.Column(BlockPos.containing(geometry.centre()),
                                Mth.floor(geometry.radius())))
                        .orElse(null);
            }
        });
        TwohRealm.configureWorldRules(new TwohRealm.WorldRuleHooks() {
            @Override
            public void opened(ServerPlayer caster, UUID session) {
                TwohWorldRules.addRealmDefaults(caster, session);
            }

            @Override
            public void closed(MinecraftServer server, UUID session) {
                TwohTimeFlow.endRealm(server, session).forEach(owner -> {
                    var player = server.getPlayerList().getPlayer(owner);
                    if (player != null) TwohOverwriteRuntime.syncTimeFlow(player);
                });
                TwohWorldRules.endRealm(server, session);
            }
        });
    }
}
