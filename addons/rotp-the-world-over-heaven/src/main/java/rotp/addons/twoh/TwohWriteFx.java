package rotp.addons.twoh;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.OverwriteFxPayload;
import rotp.addons.twoh.net.OverwriteFxPayload.AttributeDelta;
import rotp.addons.twoh.net.OverwriteFxPayload.OperationFx;
import rotp.addons.twoh.net.OverwriteWire.FxKind;
import rotp.addons.twoh.net.OverwriteWire.TargetDescriptor;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteReach;
import rotp.addons.twoh.overwrite.OverwriteStates.AuthoredRecord;
import rotp.addons.twoh.overwrite.slots.CellRef;
import rotp.addons.twoh.overwrite.slots.Cells;

/**
 * The picture and the cue of writes that no charge shows: a write taken back, a race changed, a body handed over, a hit that
 * never landed, what the erasing fists took.
 */
final class TwohWriteFx {
    private static final ResourceLocation RESTORE_TRUTH = TheWorldOverHeavenAddon.id("restore_truth");
    private static final ResourceLocation ERASE = TheWorldOverHeavenAddon.id("erase");
    /**
     * Where an item is that a write was on: in a hand of the body, or somewhere else on it or in a block. A client shows such a
     * write on the item; with {@link TargetRef#NONE} it shows it on the body or the block.
     */
    static final TargetRef MAIN_HAND = new TargetRef(TargetKind.HELD_MAIN, -1);
    static final TargetRef OFF_HAND = new TargetRef(TargetKind.HELD_OFF, -1);
    static final TargetRef CELL = OverwriteFxPayload.itemIn(null);
    /** A cue carries 16 blocks. */
    private static final double HEARD_SQR = 16 * 16;
    /** The tick in which an author last saw a far undo at himself: many at once are one picture and one cue there. */
    private static final Map<ServerPlayer, Integer> TOLD = new WeakHashMap<>();

    private TwohWriteFx() {}

    /**
     * Where the item in these cells is on their {@code holder}, as a picture names it; {@link #CELL} for cells in more than one
     * place of it.
     *
     * @param holder null for a block, and where it is not loaded
     */
    static TargetRef itemIn(List<CellRef> cells, @Nullable Entity holder) {
        var places = cells.stream().map(cell -> OverwriteFxPayload.itemIn(Cells.slotOf(cell, holder))).distinct().toList();
        return places.size() == 1 ? places.getFirst() : CELL;
    }

    static void undone(@Nullable ServerPlayer author, Entity body) {
        undone(author, body, TargetRef.NONE);
    }

    static void undone(@Nullable ServerPlayer author, Entity body, TargetRef item) {
        undone(author, (ServerLevel) body.level(), body, body.position(), item);
    }

    /**
     * A write of another add-on; {@code before} is its target before the undo, which may take that body away or bring it back,
     * and {@code item} where on that body the item was that it was on.
     */
    static void undone(MinecraftServer server, @Nullable ServerPlayer author, AuthoredRecord record, @Nullable Entity before,
            TargetRef item) {
        var body = find(server, record.target());
        if (body != null) {
            undone(author, body, item);
        } else if (before != null) {
            undone(author, (ServerLevel) before.level(), null, before.position());
        } else {
            var level = server.getLevel(ResourceKey.create(Registries.DIMENSION, record.dimension()));
            if (level != null) undone(author, level, null, Vec3.atCenterOf(record.position()));
            else if (author != null) undone(author, author);
        }
    }

    static void undone(@Nullable ServerPlayer author, ServerLevel level, @Nullable Entity body, Vec3 at) {
        undone(author, level, body, at, TargetRef.NONE);
    }

    /**
     * A write of one's own is gone, at {@code at}. Its author, when he is too far to notice, gets the same at himself; he
     * is null when he is offline. DIO never says anything to it.
     *
     * @param item where the item is that it was on; {@link TargetRef#NONE} when it was on the body or the block itself
     */
    static void undone(@Nullable ServerPlayer author, ServerLevel level, @Nullable Entity body, Vec3 at, TargetRef item) {
        show(level, author, item, body, at, "negation", RESTORE_TRUTH);
        TwohVoice.overwriteSound(level, at, TwohVoice.WriteSound.NEGATE);
        if (author == null || author.level() == level && author.distanceToSqr(at) <= HEARD_SQR) return;
        Integer tick = author.server.getTickCount();
        if (!tick.equals(TOLD.put(author, tick))) undone(author, author, item);
    }

    /** What his fists just erased: a body that lived goes like any creature, a thing or a block ({@code body} null) bursts. */
    static void erased(ServerPlayer author, @Nullable Entity body, Vec3 at) {
        if (body instanceof LivingEntity living && !OverwriteReach.isObject(living)) TwohAnnihilation.erase(author, living);
        else show(author.serverLevel(), body, at, "existence", ERASE);
    }

    /** Without a caster, so a charge of his that still runs keeps its own picture. */
    static void show(ServerLevel level, @Nullable Entity body, Vec3 at, String group, @Nullable ResourceLocation operation) {
        show(level, null, body, at, group, operation);
    }

    /**
     * The same, but whoever wrote on himself ({@code writer}, null when that is not known) is named: a client shows such a
     * write in another way than one by somebody else. Not while he charges another write, whose picture would end with it.
     */
    static void show(ServerLevel level, @Nullable ServerPlayer writer, @Nullable Entity body, Vec3 at, String group,
            @Nullable ResourceLocation operation) {
        show(level, writer, TargetRef.NONE, body, at, group, operation);
    }

    private static void show(ServerLevel level, @Nullable ServerPlayer writer, TargetRef item, @Nullable Entity body, Vec3 at,
            String group, @Nullable ResourceLocation operation) {
        int caster = writer != null && body == writer && !TwohOverwriteCharges.charging(writer) ? writer.getId() : -1;
        var viewers = new LinkedHashSet<ServerPlayer>();
        if (body != null) TwohPayloads.addTrackingPlayers(level, body, viewers);
        TwohPayloads.addNearbyFxPlayers(level, at, viewers);
        // The place goes along because a body that has just come back is not on every client yet.
        var target = new TargetDescriptor(item, body == null ? -1 : body.getId(), Component.empty(),
                BlockPos.containing(at));
        var operations = operation == null ? List.<OperationFx>of()
                : List.of(new OperationFx(0, operation, AttributeDelta.NONE, List.of()));
        var payload = new OverwriteFxPayload(FxKind.SUCCESS, group, caster, List.of(target), 1, null, false, Vec3.ZERO, operations);
        send(viewers, payload);
    }

    /**
     * Whoever has the item that was written on gets the changed item before the picture, not at their next tick: their client
     * sees by it whether that item has to come up again in the hand first.
     */
    static void send(Set<ServerPlayer> viewers, OverwriteFxPayload payload) {
        for (var viewer : viewers) {
            if (payload.kind() == FxKind.SUCCESS && payload.targets().stream().anyMatch(target -> isItemOf(viewer, target))) {
                viewer.containerMenu.broadcastChanges();
            }
            TwohPayloads.send(viewer, payload);
        }
    }

    private static boolean isItemOf(ServerPlayer holder, TargetDescriptor target) {
        return target.entityId() == holder.getId() && switch (target.target().kind()) {
            case HELD_MAIN, HELD_OFF, CELL -> true;
            default -> false;
        };
    }

    static @Nullable Entity find(MinecraftServer server, @Nullable UUID id) {
        if (id == null) return null;
        for (var level : server.getAllLevels()) {
            var body = level.getEntity(id);
            if (body != null) return body;
        }
        return null;
    }
}
