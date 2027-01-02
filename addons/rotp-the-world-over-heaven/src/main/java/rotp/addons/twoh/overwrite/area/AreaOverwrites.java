package rotp.addons.twoh.overwrite.area;

import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.net.RealmFxPayload.CopyPhase;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.rewind.OverwriteRewind;
import rotp.core.api.history.AreaEntry;
import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaMemory;
import rotp.core.api.history.SilentBlocks;
import rotp.core.api.overwrite.OverwriteProviders;
import rotp.core.api.time.TimeImmunities.Rewinder;
import rotp.core.api.time.event.RewindStartEvent;

/**
 * Three writes on a place around the writer: it goes back some seconds, it is noted down as it is now, and it becomes again
 * what it was when they noted it down. The core remembers and writes; here is who may, at what price, and what is found at
 * a press until its charge ends. Server thread.
 */
public final class AreaOverwrites {
    public static final ResourceLocation HANDLER = TheWorldOverHeavenAddon.id("area");
    public static final ResourceLocation REWIND = TheWorldOverHeavenAddon.id("area_rewind");
    public static final ResourceLocation NOTE = TheWorldOverHeavenAddon.id("area_note");
    public static final ResourceLocation RETURN = TheWorldOverHeavenAddon.id("area_return");
    /** What {@link #RETURN} calls the choice of the place, a selection of its key; without it, the last one noted there. */
    public static final String PLACE_INPUT = "place";
    /** From small to large; the options of the first two are called after them. */
    static final List<Integer> RANGES_BLOCKS = List.of(24, 40, 56);

    private static Supplier<OverwriteAvailability.Rules> rules = () -> OverwriteAvailability.Rules.DEFAULT;
    private static Predicate<ServerPlayer> questions = player -> false;

    private AreaOverwrites() {}

    /**
     * Once, while the add-on is constructed.
     *
     * @param settings what the operators allow now
     * @param limit    whether one more question of this player's is answered in this second; a yes counts as one
     */
    public static void register(IEventBus modBus, Supplier<OverwriteAvailability.Rules> settings, Predicate<ServerPlayer> limit) {
        rules = settings;
        questions = limit;
        modBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(() ->
                OverwriteProviders.register(TheWorldOverHeavenAddon.MOD_ID, HANDLER, new AreaProvider())));
        AreaHistory.remember(HANDLER, AreaOverwrites::recentPast);
        AreaHistory.hold(REWIND, AreaOverwrites::standsAgainst);
        AreaHistory.hold(RETURN, AreaOverwrites::standsAgainst);
        SilentBlocks.listen(HANDLER, OverwriteRewind::beforeSilentWrite);
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(ServerTickEvent.Post.class, event -> {
            AreaLooks.all().forEach(AreaLooks::tick);
            AreaPreviews.tick();
        });
        bus.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            AreaLooks.forget(event.getEntity().getUUID());
            AreaPreviews.forget(event.getEntity().getUUID());
        });
        bus.addListener(ServerStoppedEvent.class, event -> {
            AreaLooks.forgetAll();
            AreaPreviews.forgetAll();
        });
    }

    static String option(int radiusBlocks) {
        return Integer.toString(radiusBlocks);
    }

    private static boolean mayWriteHere(ServerPlayer player) {
        return TheWorldOverHeavenAddon.isTwoh(player) && TwohConfig.allowWorldEffectOverwrite()
                && !TwohConfig.overwriteBlocked(player.level())
                && (!player.isSpectator() || ConversionService.keepsOverwriteAccess(player));
    }

    /** Whether this player could write a noted place back here and now, if there is one. */
    static boolean mayReturn(ServerPlayer player) {
        var operation = OverwriteDefinitions.current().operation(RETURN);
        return player.isAlive() && player.mayBuild() && mayWriteHere(player) && operation != null
                && OverwriteAvailability.checkEnabled(operation, rules.get(), 0) == OverwriteAvailability.Code.OK;
    }

    /** Whether a question of theirs is answered now, within the number a second that all their questions share. */
    static boolean answersNow(ServerPlayer player) {
        return questions.test(player);
    }

    /** As wide and as long as this player could ask for now; null keeps nothing. */
    private static @Nullable AreaMemory recentPast(ServerPlayer player) {
        if (!mayWriteHere(player)) return null;
        var rewind = OverwriteDefinitions.current().operation(REWIND);
        if (rewind == null || rewind.magnitude() == null || OverwriteAvailability.checkEnabled(rewind, rules.get(),
                rewind.magnitude().defaultValue()) != OverwriteAvailability.Code.OK) return null;
        // his Heaven is filled with the copy of a world just then, which nobody will want back
        if (TwohRealm.realityCopyProgress(player).filter(copy -> copy.phase() == CopyPhase.START
                || copy.phase() == CopyPhase.PROGRESS).isPresent()) return null;
        var limits = TwohCorpseLimits.limitsFor(player, REWIND);
        int radius = 0;
        for (int range : RANGES_BLOCKS) {
            var gate = limits.gates().get(option(range));
            if (gate == null || gate.available()) radius = Math.max(radius, range);
        }
        int ticks = Math.clamp((int) limits.clamp(rewind.magnitude().max()), AreaMemory.MIN_TICKS, AreaMemory.MAX_TICKS);
        return radius == 0 ? null : new AreaMemory(radius, ticks);
    }

    /** No rewind of another power takes back what was written on a place. Another write of this Stand does. */
    private static boolean standsAgainst(AreaEntry write, Rewinder rewinder) {
        return !rewinder.source().getNamespace().equals(TheWorldOverHeavenAddon.MOD_ID)
                && !OverwriteRewind.mayZero(rewinder, write.label().owner());
    }

    /** Whether a press does this at once: they only look around and remember, so there is nothing to say. */
    public static boolean isDoneAtOnce(ResourceLocation operation) {
        return NOTE.equals(operation);
    }

    /** They write now: what was found and said before, for a page or a price, no longer counts. */
    public static void pressed(ServerPlayer writer) {
        AreaLooks.of(writer).pressed();
    }

    /**
     * Their charge begins. A place that goes back is kept as {@link #pressed this press} has found it until
     * {@link #release}, and everybody near sees its circle; any other operation is none of ours.
     */
    public static void hold(ServerPlayer writer, ResourceLocation operation, int chargeTicks) {
        if (REWIND.equals(operation) || RETURN.equals(operation)) AreaLooks.of(writer).hold(writer, chargeTicks);
    }

    /** Whether their charge ends with a place that goes back, which can be written at the safe point only. */
    public static boolean holds(ServerPlayer writer) {
        return AreaLooks.of(writer).holds();
    }

    /** Once the held write is queued, before this tick's marks are sampled. */
    public static void announce(ServerPlayer writer) {
        var place = AreaLooks.of(writer).heldPlace();
        var level = writer.server.getLevel(place.dimension());
        if (level != null) RewindStartEvent.post(writer, level, place.shape().bounds(),
                place.note() == null ? REWIND : RETURN, place.shape().centre().getCenter());
    }

    /** Their charge is over, {@code written} or not. Does nothing if it held no place. */
    public static void release(ServerPlayer writer, boolean written) {
        AreaLooks.of(writer).release(written);
    }

    /** Says on the action bar why this operation was refused, if the words of the refusal's code do not say it. */
    public static void tellWhy(ServerPlayer writer, ResourceLocation operation) {
        var why = AreaLooks.of(writer).why(operation);
        if (why != null) writer.displayClientMessage(why, true);
    }
}
