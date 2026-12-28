package rotp.addons.twoh.overwrite.conversion;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.DisplacedPlayers;
import rotp.addons.twoh.overwrite.ReturnPlaces;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Entry;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Phase;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Presence;
import rotp.addons.twoh.overwrite.conversion.body.BodyShape;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForm;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForms;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.core.api.history.event.WorldRewindEvent;
import rotp.core.api.sinner.SinnerVessels;

/** The records of beings that stay themselves and walk about as a block: who made them one, and what that block is by now. */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class ConversionWalkers {
    private static final int CHECK_TICKS = 20;
    /** Two boxes that only touch differ by the last digits of their numbers. */
    private static final double TOUCHING = 1e-6;

    private ConversionWalkers() {}

    /** What a being walks about as that is made this, or null when it does not then. */
    @Nullable
    static WalkingForm form(ConversionResult result, FormAnswers answers) {
        return answers.walks() ? result.blockState().map(block -> new WalkingForm(WholeBlock.withASide(block), answers.patch()))
                .orElse(null) : null;
    }

    /**
     * Where this being has room as this: right where it stands, else as near as the game moves one who grows, else beside that.
     *
     * @return the place of its feet, or null when there is none. Server side
     */
    @Nullable
    static Vec3 room(LivingEntity being, WalkingForm form) {
        Vec3 feet = being.position();
        EntityDimensions size = BodyShape.size(form.block());
        double wider = size.width() - being.getBbWidth();
        double higher = size.height() - being.getBbHeight();
        ServerLevel level = (ServerLevel) being.level();
        if (form.isPortal() || wider <= 0 && higher <= 0
                || level.noBlockCollision(being, size.makeBoundingBox(feet).deflate(TOUCHING))) return feet;
        // A lower one stays with its feet on the ground.
        Vec3 middle = feet.add(0, Math.min(being.getBbHeight(), size.height()) / 2, 0);
        double around = Math.max(0, wider) + TOUCHING;
        var free = level.findFreePosition(being, Shapes.create(AABB.ofSize(middle, around, Math.max(0, higher) + TOUCHING, around)),
                middle, size.width(), size.height(), size.width());
        return free.map(at -> at.subtract(0, size.height() / 2, 0))
                .orElseGet(() -> ReturnPlaces.near(level, feet, size.makeBoundingBox(Vec3.ZERO), being.getType(), being));
    }

    /**
     * The being walks about as this from now on, where it has room as that.
     *
     * @return false when it has none; then nothing has changed. Server side
     */
    static boolean wear(LivingEntity being, WalkingForm form) {
        ConversionSettling.liftOff(being);
        Vec3 at = room(being, form);
        if (at == null) return false;
        WalkingForms.wear(being, form);
        if (at.equals(being.position())) return true;
        if (being instanceof ServerPlayer player) player.connection.teleport(at.x, at.y, at.z, player.getYRot(), player.getXRot());
        else being.moveTo(at.x, at.y, at.z, being.getYRot(), being.getXRot());
        return true;
    }

    /** The being of this record as it is loaded somewhere now, alive, or null. */
    @Nullable
    static LivingEntity being(MinecraftServer server, Entry entry) {
        var seen = ConversionService.observe(server, entry);
        return seen.presence() == Presence.PRESENT && VesselLocations.entityAt(
                server.getLevel(seen.site().dimension()), seen.site()) instanceof LivingEntity being ? being : null;
    }

    /** Whether a record makes this being walk about as a block. Server side. */
    public static boolean isOnRecord(LivingEntity being) {
        return record(being) != null;
    }

    /**
     * The being is itself again and its record is closed; nothing happens to one that is no walking block. As out of any
     * other form it stands where it is or beside it, else where it was changed, else at its spawn. Server side.
     *
     * @return the being from now on: a mob that had to go to another world is a new entity there
     */
    public static LivingEntity end(LivingEntity being) {
        MinecraftServer server = being.getServer();
        Entry entry = takeOff(being);
        if (entry == null) return being;
        ServerPlayer author = server.getPlayerList().getPlayer(entry.last().author());
        if (author != null) DisplacedPlayers.refreshRows(author);
        return being.isAlive() ? ConversionService.makeRoom(server, entry, being) : being;
    }

    /** @return the record it had, which is closed now, or null */
    @Nullable
    private static Entry takeOff(LivingEntity being) {
        MinecraftServer server = being.getServer();
        ConversionSettling.liftOff(being);
        Entry entry = record(being);
        if (entry != null) {
            TwohRewindJournal.recordTouched(server, entry.subject);
            ConversionLedger.get(server).remove(entry);
        }
        WalkingForms.end(being);
        return entry;
    }

    /**
     * Something else is made of a walking block. For that it is itself right where it stands, for the hole a block stands in may be
     * too narrow for the being. Server side.
     *
     * @param change makes it that; when it does not come to that, the being is the block again that it was
     */
    static ConversionService.Outcome changeAgain(LivingEntity being, Entry form, Supplier<ConversionService.Outcome> change) {
        ConversionSettling.liftOff(being);
        WalkingForm worn = WalkingForms.of(being);
        takeOff(being);
        ConversionService.Outcome changed = change.get();
        if (!changed.success() && worn != null && being.isAlive()) {
            ConversionLedger.get(being.getServer()).add(form);
            WalkingForms.wear(being, worn);
        }
        return changed;
    }

    /** It has been loaded: its block may still stand in the world, and only its record knows that. Server side. */
    public static void loaded(LivingEntity being) {
        Entry entry = record(being);
        if (entry != null) ConversionSettling.check(being.getServer(), entry, being);
    }

    @Nullable
    static Entry record(LivingEntity being) {
        Entry entry = ConversionLedger.get(being.getServer()).subject(being.getUUID());
        return entry != null && entry.walks() ? entry : null;
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % CHECK_TICKS != 0) return;
        for (Entry entry : walkers(server)) {
            // It died as one, and comes back as itself.
            if (entry.phase != Phase.ACTIVE && ConversionService.outliving(server, entry) == 0) {
                ConversionLedger.get(server).drop(entry);
                continue;
            }
            LivingEntity being = being(server, entry);
            if (being == null) continue;
            // One that has come back from a death is again what the overwrite made it, whatever had become of that.
            boolean revived = entry.phase == Phase.DEAD;
            if (revived) {
                ConversionLifecycle.become(server, entry, entry.last().result(), VesselLocations.entity(being), List.of());
                ConversionLedger.get(server).phase(entry, Phase.ACTIVE);
            }
            else ConversionLifecycle.move(server, entry, VesselLocations.entity(being));
            WalkingForm form = entry.walking();
            // How far its block has grown and whether it burns is only on the being.
            if (!entry.waits() && form != null && !form.isLike(WalkingForms.of(being))) WalkingForms.wear(being, form);
            ConversionSettling.check(server, entry, being);
        }
    }

    /** A rewind gives a being back what it was at the mark and tells nobody. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRewound(WorldRewindEvent.Post event) {
        for (Entry entry : walkers(event.getServer())) {
            LivingEntity being = being(event.getServer(), entry);
            WalkingForm form = entry.walking();
            if (being == null || form == null) continue;
            WalkingForm worn = WalkingForms.of(being);
            if (worn == null || worn.settled() == null) WalkingForms.wear(being, form.isLike(worn) ? worn : form);
            ConversionSettling.check(event.getServer(), entry, being);
        }
    }

    private static List<Entry> walkers(MinecraftServer server) {
        return ConversionLedger.get(server).entries().stream().filter(Entry::walks).toList();
    }

    /**
     * The block this being is has become something else by the game's own rules: it goes on as that, or it was broken. Server side.
     *
     * @param doing    what did it and who is behind it
     * @param byItself whether it did so by what the block is, as a fire goes out in the rain
     */
    public static void turnedInto(LivingEntity being, BlockState next, DamageSource doing, boolean byItself) {
        WalkingForm form = WalkingForms.of(being);
        if (form == null || !being.isAlive()) return;
        Entry entry = record(being);
        if (entry == null || VesselBlockTrail.ends(form.block().getBlock(), next)) {
            broken(being, doing);
            if (byItself) diedOfForm(being);
            return;
        }
        ConversionLifecycle.become(being.getServer(), entry, ConversionResult.block(next), VesselLocations.entity(being), List.of());
        WalkingForms.wear(being, entry.walking());
    }

    /** The block this being is has been broken: it dies as the being in any other thing does, by whom the source names. Server side. */
    public static void broken(LivingEntity bearer, DamageSource source) {
        Entity breaker = SinnerVessels.responsiblePlayer(source);
        ConversionDeath.kill(bearer, id(breaker != null ? breaker : source.getEntity()), id(source.getDirectEntity()));
    }

    /** If this being has just died, it was of the block it walked about as: that form is over with this death. */
    static void diedOfForm(LivingEntity being) {
        Entry entry = being.isDeadOrDying() ? record(being) : null;
        if (entry != null) ConversionLifecycle.endWithDeath(being.getServer(), entry);
    }

    /** A being that is alive again after a death with which its form is over is itself at once. Server side. */
    static void takeOffEnded(LivingEntity being) {
        if (WalkingForms.of(being) == null) return;
        Entry entry = record(being);
        if (entry == null || entry.waits()) WalkingForms.end(being);
    }

    @Nullable
    static UUID id(@Nullable Entity entity) {
        return entity == null ? null : entity.getUUID();
    }
}
