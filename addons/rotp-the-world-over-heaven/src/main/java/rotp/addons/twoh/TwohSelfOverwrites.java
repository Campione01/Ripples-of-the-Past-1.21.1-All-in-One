package rotp.addons.twoh;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.stream.Stream;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohOverwriteRuntime.Bound;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.SelfOverwritePayload;
import rotp.addons.twoh.overwrite.ExternalLedger;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Category;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Target;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Voice;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.slots.CellRef;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteKind;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteRun;
import rotp.core.api.entity.PlayerForms;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan.Participant;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Which writes he does on himself, what he says for them and how he is seen: a hand on the chest, or in another form a blow
 * of his Stand, and the write two thirds into the line. The charge itself is {@link TwohOverwriteRuntime}'s. Server.
 */
final class TwohSelfOverwrites {
    private TwohSelfOverwrites() {}

    /** His body or his own Stand. What he holds is a thing like any other. */
    static boolean onHimself(ServerPlayer player, Bound bound) {
        return bound.kind() == TargetKind.SELF || bound.kind() == TargetKind.STAND && bound.standKey() != null
                && bound.standKey().userId().equals(player.getUUID());
    }

    /** Taking something back is done without a word. Of what is on himself he has spoken in the charge. */
    static boolean takesBack(TwohOverwriteOrder order) {
        return order.definition() != null && order.definition().handler() == Handler.RESTORE_TRUTH;
    }

    /** Whether he charges for the write: for each on himself, whatever he is, and on what he wears, not on what he holds or has in his bag. */
    static boolean charges(ServerPlayer player, @Nullable Bound bound, TwohOverwriteOrder order) {
        var definition = order.definition();
        if (bound == null || definition == null) return false;
        if (!onHimself(player, bound)) return wears(bound) || TwohOverwriteSession.isOnHisOwnForm(player, bound, order);
        // what is taken back is where its own operation wrote it
        var written = takesBack(order) && order.record() != null ? OverwriteStates.visibleFind(player, order.record()) : null;
        return written == null ? !isInHisHand(player, definition, () -> named(player, bound, order))
                : !standsInHisHand(player, written.operation(), written.id());
    }

    /** The same of a write that stands: {@code operation} wrote it and {@code record} is its id. */
    static boolean standsInHisHand(ServerPlayer player, ResourceLocation operation, UUID record) {
        var definition = OverwriteDefinitions.current().operation(operation);
        return definition != null && isInHisHand(player, definition, () -> ExternalLedger.participants(player.server, record));
    }

    /**
     * An add-on's write on a thing that he holds has him as its target. One that can also be written on the thing itself may
     * have found what it is for in his body: then it names him alone, and else the thing.
     *
     * @param named what the add-on names as written on, in its plan or in the record of it; asked only where it decides
     */
    static boolean isInHisHand(ServerPlayer player, OverwriteOperationDefinition definition, Supplier<List<Participant>> named) {
        if (definition.handler() != Handler.EXTERNAL || definition.category() != Category.ITEM) return false;
        return !definition.targets().contains(Target.HELD_ITEM) || named.get().stream()
                .anyMatch(part -> part.subject() instanceof SubjectRef.Item item && item.kind() == SubjectRef.Kind.HELD_ITEM
                        && item.holder().equals(player.getUUID()));
    }

    /** What the add-on would write on now; nothing when it refuses. It is asked by his Stand, which comes for the write anyway. */
    private static List<Participant> named(ServerPlayer player, Bound bound, TwohOverwriteOrder order) {
        TwohOverwriteRuntime.callStand(player);
        var ready = ExternalOverwrite.plan(player, bound, order).ready();
        return ready == null ? List.of() : ready.participants();
    }

    private static boolean wears(Bound bound) {
        var lock = bound.cell();
        // of all that he has on him an empty place is not written on
        return lock != null && lock.holder().kind() == TargetKind.SELF && lock.cells().stream()
                .anyMatch(shown -> isWorn(shown.cell()) && !(lock.whole() && shown.stack().isEmpty()));
    }

    /** Whether a player wears what lies in this place of his: armour, or in a Curios slot. */
    static boolean isWorn(CellRef cell) {
        return cell.part() == CellRef.Part.CURIO || cell.part() == CellRef.Part.BAG
                && cell.slot() >= Inventory.INVENTORY_SIZE && cell.slot() < Inventory.SLOT_OFFHAND;
    }

    /**
     * Ends what he holds on himself. It goes on, and is paid, until he has said his line.
     *
     * @param processId as his book shows it
     * @return whether it is one of these; what else he may have is not asked for here
     */
    static boolean end(ServerPlayer player, long processId) {
        var held = Stream.of(TwohInviolability.process(player), TwohFistErasure.pageProcess(player))
                .filter(process -> process != null && process.id() == processId).findFirst();
        held.ifPresent(process -> TwohOverwriteCharges.speakOnHimself(player,
                SelfWrite.takingBack(OwnWrites.operationName(process.kind()), () -> {
                    if (!TwohInviolability.end(player, processId) && !TwohFistErasure.end(player, processId)) {
                        OwnWrites.tellUnlessDone(player, OwnWrites.Outcome.FINISHED);
                        return false;
                    }
                    TwohWriteFx.undone(player, player);
                    return true;
                })));
        return held.isPresent();
    }

    /** The operation decides first, then the way it was called: a chosen slot is quicker than the page. */
    static SelfOverwriteAct act(OverwriteOperationDefinition definition, boolean quick) {
        return definition.voice() == Voice.NEGATE ? SelfOverwriteAct.SHORT
                : quick ? SelfOverwriteAct.MIDDLE : SelfOverwriteAct.LONG;
    }

    static TwohVoice.ChargeLine line(SelfOverwriteAct act) {
        return switch (act) {
            case LONG -> TwohVoice.ChargeLine.TRUTH_AS_I_WILL;
            case MIDDLE -> TwohVoice.ChargeLine.THIS_IS_THE_TRUTH;
            case SHORT -> TwohVoice.ChargeLine.BUT;
        };
    }

    /**
     * A write on himself that is no order of the catalogue. Once the charge has begun one of the two ends is called, once.
     *
     * @param name what the charge is called on his screen
     * @param souls what it is going to cost, as he saw it
     * @param withoutStand whether he does it alone when his Stand cannot come
     * @param finish checks, pays and writes, says itself what went wrong, and returns whether anything was written
     * @param giveBack the charge was stopped: lets go of what was kept for it
     */
    record SelfWrite(Component name, long souls, SelfOverwriteAct act, boolean withoutStand, BooleanSupplier finish,
            Runnable giveBack) {
        SelfWrite(Component name, long souls, SelfOverwriteAct act, BooleanSupplier finish, Runnable giveBack) {
            this(name, souls, act, false, finish, giveBack);
        }

        /** Free, and no way back is lost with his Stand. */
        static SelfWrite takingBack(Component name, BooleanSupplier undo) {
            return new SelfWrite(name, 0, SelfOverwriteAct.LONG, true, undo, () -> {});
        }
    }

    /**
     * What he is: a person, or another being, or a block or a thing. What he only looks like is none of these.
     *
     * @param vessel names the block or thing that he is
     */
    private record Shape(Optional<PlayerForms.Form> form, Optional<UUID> vessel) {
        static Shape of(ServerPlayer player) {
            return new Shape(PlayerForms.form(player),
                    PlayerVessels.binding(player.server, player.getUUID()).map(PlayerVessels.Binding::token));
        }

        boolean isHisOwn() {
            return form.isEmpty() && vessel.isEmpty();
        }
    }

    /**
     * What everyone sees of one charge.
     *
     * @param shape what he was when he began it; the charge ends when he is something else
     * @param strike his Stand's blow, for {@link SelfOverwriteKind#BLOW} alone
     * @param alone his Stand could not come, and the charge goes on without it
     */
    record Show(SelfOverwriteRun run, Shape shape, @Nullable TwohSelfStrike strike, boolean alone) {
        /** Begins now, for all who see him. Has the Stand strike when he is in another form. {@code stand}: null when he is alone. */
        static Show begin(ServerPlayer player, @Nullable StandEntity stand, SelfOverwriteAct act) {
            var shape = Shape.of(player);
            var strike = shape.isHisOwn() || stand == null ? null : TwohSelfStrike.begin(player, stand, act);
            var kind = shape.isHisOwn() ? SelfOverwriteKind.CHEST
                    : strike == null ? SelfOverwriteKind.LIGHT : SelfOverwriteKind.BLOW;
            var show = new Show(new SelfOverwriteRun(act, kind, SelfOverwriteRun.usesRightHand(
                    player.getMainArm() == HumanoidArm.RIGHT, player.getMainHandItem().isEmpty()),
                    player.level().getGameTime()), shape, strike, stand == null);
            tell(player, show.run);
            return show;
        }

        /** To someone who comes into sight of him. */
        void showTo(ServerPlayer viewer, ServerPlayer player) {
            TwohPayloads.send(viewer, new SelfOverwritePayload(player.getId(), run));
        }

        /** Nothing was written: hand, Stand and light let go. */
        void breakOff(ServerPlayer player) {
            if (strike != null) strike.end();
            tell(player, run.breakOff(player.level().getGameTime()));
        }

        boolean sameForm(ServerPlayer player) {
            return Shape.of(player).equals(shape);
        }

        /** Those near him too: a respawn has already taken his old body out of the level, and nobody watches that. */
        private static void tell(ServerPlayer player, SelfOverwriteRun run) {
            var viewers = new LinkedHashSet<ServerPlayer>();
            TwohPayloads.addTrackingPlayers(player.serverLevel(), player, viewers);
            TwohPayloads.addNearbyFxPlayers(player.serverLevel(), player.position(), viewers);
            var payload = new SelfOverwritePayload(player.getId(), run);
            viewers.forEach(viewer -> TwohPayloads.send(viewer, payload));
        }
    }
}
