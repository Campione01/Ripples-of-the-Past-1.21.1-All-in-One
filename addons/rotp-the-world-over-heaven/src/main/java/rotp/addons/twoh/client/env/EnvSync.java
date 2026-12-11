package rotp.addons.twoh.client.env;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.worldrules.WorldRuleDefinition;
import rotp.addons.twoh.worldrules.WorldRuleEnvironment;
import rotp.addons.twoh.worldrules.WorldRuleEnvironmentPayload;

/**
 * The world-rule lane's environment sync (rotp_twoh:world_environment) as the rules {@link EnvClient} draws: the server
 * sends each player the whole snapshot for its dimension (at login, at a change of dimension, whenever a rule there
 * starts, changes or ends), already filtered for that viewer and in its order (region, realm, dimension, every
 * dimension; within one scope the newest rule first). The newest snapshot is kept and read only while its dimension is
 * the client's, so a snapshot of the last dimension never shows in the next one; logging out forgets it.
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class EnvSync {
    @Nullable private static ResourceKey<Level> dimension;
    private static List<EnvZone> zones = List.of();

    private EnvSync() {}

    /** A snapshot from the server (render thread). */
    public static void accept(WorldRuleEnvironmentPayload payload) {
        dimension = payload.dimension();
        zones = map(payload.zones());
    }

    /** {@link EnvClient#source}. */
    public static List<EnvZone> zones(ClientLevel level) {
        return zones(level.dimension());
    }

    static List<EnvZone> zones(ResourceKey<Level> current) {
        return current.equals(dimension) ? zones : List.of();
    }

    public static void clear() {
        dimension = null;
        zones = List.of();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    /**
     * The payload's rules as the environment picture's: a column keeps its centre and radius (a region, or one realm
     * session's arena in the shared realm dimension), none becomes the whole dimension (radius NaN); the order is the
     * rule's server-wide id; gravity keeps the rule's nominal factor (the picture, not the viewer's own motion).
     */
    static List<EnvZone> map(List<WorldRuleEnvironmentPayload.Zone> in) {
        List<EnvZone> out = new ArrayList<>(in.size());
        for (WorldRuleEnvironmentPayload.Zone z : in) {
            WorldRuleEnvironment.Column c = z.column();
            out.add(new EnvZone(z.id(), kind(z.type()), scope(z.scope()), c != null ? c.cx() : 0.0, c != null ? c.cz() : 0.0,
                    c != null ? c.radius() : Double.NaN, weather(z.weather()), z.dayTime(), z.frozen(), (float) z.gravity(),
                    z.order()));
        }
        return List.copyOf(out);
    }

    static EnvZone.Kind kind(WorldRuleEnvironmentPayload.Type type) {
        return switch (type) {
            case WEATHER -> EnvZone.Kind.WEATHER;
            case TIME -> EnvZone.Kind.TIME;
            case GRAVITY -> EnvZone.Kind.GRAVITY;
        };
    }

    /** A server-wide rule (until the restart) reaches every dimension as a universe one does. */
    static EnvZone.Scope scope(WorldRuleDefinition.Scope scope) {
        return switch (scope) {
            case AREA -> EnvZone.Scope.REGION;
            case REALM -> EnvZone.Scope.HEAVEN;
            case DIMENSION -> EnvZone.Scope.DIMENSION;
            case UNIVERSE, SERVER -> EnvZone.Scope.UNIVERSE;
        };
    }

    static EnvZone.Weather weather(WorldRuleEnvironment.Weather weather) {
        return switch (weather) {
            case CLEAR -> EnvZone.Weather.CLEAR;
            case RAIN -> EnvZone.Weather.RAIN;
            case THUNDER -> EnvZone.Weather.THUNDER;
            case SNOW -> EnvZone.Weather.SNOW;
        };
    }
}
