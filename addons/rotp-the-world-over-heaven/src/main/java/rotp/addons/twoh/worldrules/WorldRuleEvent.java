package rotp.addons.twoh.worldrules;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

public final class WorldRuleEvent {
    private WorldRuleEvent() {}

    public static final class Pre extends Event implements ICancellableEvent {
        private final ServerPlayer user;
        private final TwohWorldRules.Request request;
        private final TwohWorldRules.Quote quote;

        Pre(ServerPlayer user, TwohWorldRules.Request request, TwohWorldRules.Quote quote) {
            this.user = user;
            this.request = request;
            this.quote = quote;
        }

        public ServerPlayer user() { return user; }
        public TwohWorldRules.Request request() { return request; }
        public TwohWorldRules.Quote quote() { return quote; }
    }

    public static final class Applied extends Event {
        private final ServerPlayer user;
        private final TwohWorldRules.Request request;
        private final TwohWorldRules.CastResult result;

        Applied(ServerPlayer user, TwohWorldRules.Request request, TwohWorldRules.CastResult result) {
            this.user = user;
            this.request = request;
            this.result = result;
        }

        public ServerPlayer user() { return user; }
        public TwohWorldRules.Request request() { return request; }
        public TwohWorldRules.CastResult result() { return result; }
    }
}
