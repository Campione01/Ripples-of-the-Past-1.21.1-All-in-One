package rotp.addons.twoh.client.overwrite.fx;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.bend.PetalFx;
import rotp.addons.twoh.client.overwrite.OwCodes;
import rotp.addons.twoh.client.overwrite.OwCodes.Group;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.page.ItemEditorScreen;
import rotp.addons.twoh.client.overwrite.page.TruthPageScreen;
import rotp.addons.twoh.net.OverwriteFxPayload;
import rotp.addons.twoh.net.OverwriteWire.TargetDescriptor;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.PositionEchoPayloads;
import rotp.addons.twoh.net.ProjectileReleasePayloads;
import rotp.addons.twoh.overwrite.OverwriteReach;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * World effects for overwrite targets, revives and Aura Armor. A charge marks the targets at their chest and feet; a
 * world write has none. Living erasures have a separate payload so they can play even after the target leaves the level.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class OwFx {
    public enum Phase { CHARGE_START, CHARGE_END, SUCCESS, INTERRUPTED, COUNTERED }

    /**
     * One target of a charge: an entity id (or -1), a block position for a block target, whether it is a dead record,
     * its operation's index in the catalogue (or -1), for an item in a hand which hand, whether it is the world that was
     * written on, from that position, and whether it is an item in a cell of that entity's or that block's, and in which slot
     * that entity holds or wears it (null: elsewhere, or not known), and whether it is only what the target before it has
     * become ({@link OverwriteFxPayload#isWhatItBecame}).
     */
    public record Spot(int entityId, @Nullable BlockPos pos, boolean dead, int opIndex, @Nullable InteractionHand hand,
            boolean world, boolean cell, @Nullable EquipmentSlot slot, boolean became) {
        public Spot(int entityId, @Nullable BlockPos pos, boolean dead, int opIndex, @Nullable InteractionHand hand, boolean world) {
            this(entityId, pos, dead, opIndex, hand, world, false, null, false);
        }

        public static Spot of(TargetDescriptor target, int opIndex) {
            return of(target, opIndex, false);
        }

        public static Spot of(TargetDescriptor target, int opIndex, boolean became) {
            TargetKind kind = target.target().kind();
            return new Spot(target.entityId(), target.position(), kind == TargetKind.DEAD, opIndex,
                    kind == TargetKind.HELD_MAIN ? InteractionHand.MAIN_HAND
                            : kind == TargetKind.HELD_OFF ? InteractionHand.OFF_HAND : null, kind == TargetKind.WORLD,
                    kind == TargetKind.CELL, OverwriteFxPayload.slotOf(target.target()), became);
        }

        /** An item in a hand or in a cell is written on, and not whoever has it. */
        boolean onAnItem() {
            return hand != null || cell;
        }

        /**
         * What is seen of the write: of an item never the erase of a living being, though the one who has it is alive.
         *
         * @param ownPath the operation's path when it is one of ours (rotp_twoh), else null
         * @param living  whether the entity is a living being
         */
        public FxStyle style(@Nullable String ownPath, Group group, boolean living) {
            return FxStyle.of(ownPath, group, dead, living && !onAnItem());
        }
    }

    /**
     * {@code requiredTicks} 0 when not known; {@code dropIds} the revive's returned drops; {@code spoken}: a write he
     * speaks, which nothing but its own time makes ready.
     */
    public record Event(Phase phase, String group, int casterId, List<Spot> spots, int requiredTicks, int heldTicks,
            int[] dropIds, boolean spoken) {
        Event with(List<Spot> spots) {
            return new Event(phase, group, casterId, spots, requiredTicks, heldTicks, dropIds, spoken);
        }
    }

    private static final int MAX_RELEASES_PER_EVENT = 24;
    private static final FxBatch BATCH = new FxBatch();
    private static final ChargeRings RINGS = new ChargeRings();
    private static final Releases RELEASES = new Releases();
    private static final ReviveFx REVIVES = new ReviveFx();
    private static final HeldProjectileFx HELD = new HeldProjectileFx();
    private static final PositionEchoFx ECHO = new PositionEchoFx();
    private static final AreaLineFx AREA = new AreaLineFx();
    /** A release or a living erasure can reach the client just after its target has left the level. */
    private static final Map<Integer, Departed> LEFT = new HashMap<>();
    private static final Unseen UNSEEN = new Unseen();
    private static final long NEVER = Long.MIN_VALUE;
    /** Game time of the viewer's last write on themself, or {@link #NEVER}. */
    private static long ownWriteAt = NEVER;

    private OwFx() {}

    /** Only when a late packet arrives after removal. Ticks and draws use the copied values. */
    @Nullable
    static LivingEntity departed(int id) {
        Departed left = LEFT.get(id);
        return left != null ? left.body().get() : null;
    }

    private static boolean covered(Minecraft mc) {
        return mc.screen instanceof TruthPageScreen || mc.screen instanceof ItemEditorScreen;
    }

    private static long now() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null ? mc.level.getGameTime() : 0L;
    }

    // ---------------------------------------------------------------------------------------------- entry points
    public static void accept(Event event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        long now = now();
        switch (event.phase()) {
            case CHARGE_START -> RINGS.start(event, now);
            case CHARGE_END, INTERRUPTED, COUNTERED -> RINGS.stop(event.casterId());
            case SUCCESS -> {
                RINGS.stop(event.casterId());
                release(UNSEEN.take(event, mc.player == null ? -1 : mc.player.getId(), covered(mc)), now);
            }
        }
    }

    /** rotp_twoh:aura_armor; {@code from} is where the hit came from, null when the payload does not say. */
    public static void auraArmor(int entityId, boolean blocked, @Nullable Vec3 from) {
        AuraArmorFx.hit(entityId, blocked, from, now());
    }

    /**
     * rotp_twoh:projectile_release_fx: one held, released or cleared projectile, taken only in the level it names and only
     * for the entity of that id with that UUID (an id this client does not track yet is kept a few ticks).
     */
    public static void projectileRelease(ProjectileReleasePayloads.Fx fx) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(fx.dimension())) {
            return;
        }
        Entity entity = level.getEntity(fx.entityId());
        if (entity != null && !fx.entityUuid().equals(entity.getUUID())) {
            return;
        }
        HELD.accept(fx, entity, now());
    }

    /** What the player holds still in the air himself and could let go, as of the last tick. Client thread. */
    public static HeldShots heldShots() {
        return HELD.his();
    }

    /** The position echo to show, replacing the last; drawn only in the level it names. */
    public static void showEcho(PositionEchoPayloads.Trace trace) {
        ECHO.show(trace);
    }

    public static void clearEcho() {
        ECHO.clear();
    }

    /** The aimed time-flow area: {@code radius} chunks around the centre chunk, the block aimed at, chosen or not. */
    public static void showArea(int centreChunkX, int centreChunkZ, int radius, BlockPos aimed, boolean chosen) {
        AREA.show(centreChunkX, centreChunkZ, radius, aimed.getX(), aimed.getY(), aimed.getZ(), chosen);
    }

    public static void hideArea() {
        AREA.hide();
    }

    /** The picture of a write is running. Client thread. */
    public static boolean anyWritten() {
        return RELEASES.anyWritten();
    }

    /** What is to be drawn of the writes in this frame, the same whether it is drawn realistically or in pixels. Client thread. */
    public static List<Written> written(float partialTick) {
        return RELEASES.written(now(), partialTick);
    }

    /**
     * Ticks since the viewer last overwrote themself with their own eyes in their body, with the partial tick; negative when
     * they have not in this level. Client thread.
     */
    public static float sinceOwnWrite(float partialTick) {
        return ownWriteAt == NEVER ? -1F : now() - ownWriteAt + partialTick;
    }

    @Nullable
    private static String ownPath(@Nullable OpDef op) {
        return op != null && TheWorldOverHeavenAddon.MOD_ID.equals(op.id().getNamespace()) ? op.id().getPath() : null;
    }

    private static void release(Event event, long now) {
        Minecraft mc = Minecraft.getInstance();
        Group fallbackGroup = OwCodes.parse(Group.class, event.group(), Group.VITAL);
        int made = 0;
        int next = 0;
        List<Spot> spots = event.spots();
        for (Spot spot : spots) {
            if (made >= MAX_RELEASES_PER_EVENT) {
                break;
            }
            next++;
            // it is bent as what it is now: nothing of it is left to bend, and a thing or a block was not erased either
            boolean turned = next < spots.size() && spots.get(next).became();
            OpDef op = OwState.defs().op(spot.opIndex()).orElse(null);
            Group group = op != null ? op.group() : fallbackGroup;
            String path = ownPath(op);
            Entity entity = spot.entityId() >= 0 ? mc.level.getEntity(spot.entityId()) : null;
            if (spot.became()) {
                // the flare stays where the shape was given up
                bend(mc.level, FxStyle.RESHAPE, spot, entity, null);
                continue;
            }
            boolean byItself = entity != null && spot.entityId() == event.casterId();
            Departed left = entity == null && spot.entityId() >= 0 ? LEFT.get(spot.entityId()) : null;
            boolean living = entity != null ? !OverwriteReach.isObject(entity) : left != null && left.living();
            FxStyle named = op == null ? FxStyle.byWord(event.group()) : null;
            FxStyle style = named != null ? named : spot.style(path, group, living);
            made++;
            if (style == FxStyle.ERASE) {
                // Only the dedicated living erase payload starts that effect.
                continue;
            }
            // the target as it stands there, and where a picture made for a figure stands on it
            WritePlace stood = null;
            WritePlace place = null;
            if (entity != null) {
                stood = new WritePlace(entity.position(), entity.getBbWidth(), entity.getBbHeight());
                place = WritePlace.of(entity, 1F);
            }
            else if (left != null) {
                stood = new WritePlace(left.feet(), left.width(), left.height());
                place = left.living() || left.body().get() != null ? stood
                        : WritePlace.ofThing(left.feet().add(0, left.height() * 0.5, 0), left.width(), left.height());
            }
            else if (spot.pos() != null) {
                stood = new WritePlace(Vec3.atBottomCenterOf(spot.pos())
                        .add(0, spot.world() ? FxMath.ground(mc.level, spot.pos()) : 0, 0), 1F, 1F);
                place = stood;
            }
            // recalling a Stand: the Stand is bent while this client has it; with it gone already, its user
            Entity stand = "recall_stand".equals(path) && entity != null ? FxShapes.standOf(entity) : null;
            if (!turned && FxStyle.lightWarp(style)) {
                switch (FxStyle.twist(stand != null, byItself, byItself && FxShapes.viewerInside(entity), spot.onAnItem())) {
                    case STAND -> PetalFx.written(stand);
                    case TARGET -> bend(mc.level, style, spot, entity, left);
                    case OWN_VIEW -> ownWriteAt = now;
                    case NOTHING -> {}
                }
            }
            if (style == FxStyle.REVIVE) {
                REVIVES.start(event.casterId(), event.dropIds(), now);
                continue;
            }
            if (stood == null || BodyWriteFx.play(style, entity != null ? entity : departed(spot.entityId()), spot, stood.feet(),
                    stood.height())) {
                continue;
            }
            // a place has the light warp alone, as a world rule has: its position is where the writer stands
            if (spot.world()) {
                continue;
            }
            // the change itself comes at the end of the server's tick: what stands there now is still the old block
            BlockPos block = spot.entityId() < 0 && !spot.dead() ? spot.pos() : null;
            // a front runs over the target as it stands there
            WritePlace shown = style.flares() ? place : stood;
            RELEASES.add(new Releases.Release(style, path, spot.entityId(), now, shown.feet(), shown.height(), shown.width(), block,
                    block == null ? null : mc.level.getBlockState(block), FxShapes.eye()));
            if (left != null) {
                RELEASES.bodyLeft(spot.entityId());
            }
        }
    }

    /**
     * What is written on is bent by its own shape: a body, a thing, a block; a place by the ground it is on. A thing that is
     * erased goes as an erased body does. A dead body is not there yet: it is bent when it has come back ({@link #revived}).
     */
    private static void bend(ClientLevel level, FxStyle style, Spot spot, @Nullable Entity entity, @Nullable Departed left) {
        if (style == FxStyle.REVIVE) {
            return;
        }
        if (style == FxStyle.ERASE_OBJECT && !spot.onAnItem()) {
            Entity thing = entity != null ? entity : left != null ? left.entity().get() : null;
            if (thing != null) {
                EraseFx.thing(thing);
                return;
            }
        }
        if (entity != null) {
            PetalFx.written(entity);
        }
        else if (spot.entityId() < 0 && spot.pos() != null) {
            boolean onTheGround = spot.world() && level.getBlockState(spot.pos()).getShape(level, spot.pos()).isEmpty();
            PetalFx.written(level, onTheGround ? spot.pos().below() : spot.pos());
        }
    }

    /** A dead body has come back and is seen again. Client thread. */
    static void revived(Entity body) {
        PetalFx.written(body);
        flare(body);
    }

    /**
     * A body has changed without a release of its own reaching it: its growth, a slot, its size, its return from the dead.
     * It has the flare of every write, unless one is on it already. Client thread.
     */
    static void flare(Entity body) {
        long now = now();
        if (!RELEASES.flaresOn(body.getId(), now)) {
            WritePlace place = WritePlace.of(body, 1F);
            RELEASES.add(new Releases.Release(FxStyle.FLARE, null, body.getId(), now, place.feet(), place.height(),
                    place.width(), null, null, FxShapes.eye()));
        }
    }

    // ---------------------------------------------------------------------------------------------- wiring
    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode == null || mc.level == null || mc.player == null) {
            return;
        }
        long now = now();
        Event unseen = UNSEEN.due(covered(mc));
        if (unseen != null) {
            release(unseen, now);
        }
        RINGS.tick(now);
        RELEASES.tick(now);
        HeldItemStar.tick(mc.player, now);
        REVIVES.tick(now);
        BodyPass.tick(now);
        AuraArmorFx.tick(now);
        IndividualTimeFx.tick(now);
        HELD.tick(mc.level, now);
        AREA.tick(mc.level);
        LEFT.values().removeIf(left -> left.stale(now));
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            ECHO.catchBodies(event.getPoseStack(), event.getCamera().getPosition());
        }
        else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
            BATCH.begin(event.getCamera());
            REVIVES.render(BATCH, now(), partialTick);
            BATCH.flush(event.getPoseStack());
        }
    }

    @SubscribeEvent
    public static void onRenderLiving(RenderLivingEvent.Pre<?, ?> event) {
        BodyPass.onRenderLiving(event);
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ClientLevel) {
            REVIVES.joined(event.getEntity(), now());
        }
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ClientLevel) {
            IndividualTimeFx.left(event.getEntity().getId());
            HELD.left(event.getEntity().getId(), event.getEntity().getUUID(), now());
            RELEASES.bodyLeft(event.getEntity().getId());
            LEFT.put(event.getEntity().getId(), Departed.of(event.getEntity(), now()));
        }
    }

    @SubscribeEvent
    public static void onPlayerClone(ClientPlayerNetworkEvent.Clone event) {
        if (event.getOldPlayer().level().dimension() != event.getNewPlayer().level().dimension()) {
            reset();
        }
    }

    /** The client's level is replaced: the bodies kept for a last frame belong to it. */
    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) {
            reset();
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
    }

    public static void reset() {
        RINGS.clear();
        RELEASES.clear();
        HeldItemStar.clear();
        REVIVES.clear();
        BodyPass.clear();
        AuraArmorFx.clear();
        IndividualTimeFx.clear();
        LEFT.clear();
        UNSEEN.clear();
        HELD.clear();
        ECHO.clear();
        AREA.hide();
        ownWriteAt = NEVER;
    }
}
