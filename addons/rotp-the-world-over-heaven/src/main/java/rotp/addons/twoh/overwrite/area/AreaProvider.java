package rotp.addons.twoh.overwrite.area;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.overwrite.area.AreaLooks.Look;
import rotp.addons.twoh.overwrite.area.AreaLooks.Place;
import rotp.addons.twoh.overwrite.rewind.OverwriteRewind;
import rotp.core.api.history.AreaEntry;
import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaLabel;
import rotp.core.api.history.AreaMemory;
import rotp.core.api.history.AreaRefusal;
import rotp.core.api.history.AreaShape;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OperationSchema.Field;
import rotp.core.api.overwrite.OperationSchema.InputKind;
import rotp.core.api.overwrite.OperationSchema.Intent;
import rotp.core.api.overwrite.OperationSchema.Label;
import rotp.core.api.overwrite.OperationSchema.Magnitude;
import rotp.core.api.overwrite.OperationSchema.Mode;
import rotp.core.api.overwrite.OverwriteLifecycle;
import rotp.core.api.overwrite.OverwriteProvider;
import rotp.core.api.overwrite.PriceTerms;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.Refusal.Code;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

/**
 * The three writes on a place as the host of all overwrites sees them. None of them stays in the host's own list: the core
 * keeps the noted places and what can be undone, after a crash too, so the host's record is closed as soon as it is made.
 */
final class AreaProvider implements OverwriteProvider {
    private static final String NAME = "name";
    private static final int RECEIPT_VERSION = 1;
    private static final int SHORTEST_TICKS = 5 * SharedConstants.TICKS_PER_SECOND;
    private static final List<OperationSchema> SCHEMAS = List.of(
            schema(AreaOverwrites.REWIND, ranges(Optional.of(
                    new Magnitude(SHORTEST_TICKS, AreaMemory.MAX_TICKS, SHORTEST_TICKS, "ticks")), Map.of())),
            schema(AreaOverwrites.NOTE, ranges(Optional.empty(), Map.of(NAME, input(InputKind.TEXT)))),
            schema(AreaOverwrites.RETURN, Map.of("", mode(Optional.empty(), Map.of(AreaOverwrites.PLACE_INPUT, input(InputKind.CHOICE))))));

    private static OperationSchema schema(net.minecraft.resources.ResourceLocation operation, Map<String, Mode> modes) {
        return new OperationSchema(operation, RECEIPT_VERSION, OperationSchema.Kind.EVENT, modes);
    }

    private static Map<String, Mode> ranges(Optional<Magnitude> magnitude, Map<String, Field> inputs) {
        var modes = new HashMap<String, Mode>();
        AreaOverwrites.RANGES_BLOCKS.forEach(range -> modes.put(AreaOverwrites.option(range), mode(magnitude, inputs)));
        return modes;
    }

    private static Mode mode(Optional<Magnitude> magnitude, Map<String, Field> inputs) {
        return new Mode(Set.of(SubjectRef.Kind.AREA), Intent.NEUTRAL, OperationSchema.SelfAccess.DIRECT, magnitude, Set.of(), inputs);
    }

    private static Field input(InputKind kind) {
        return new Field(kind, false, Optional.empty(), Set.of());
    }

    @Override
    public Collection<OperationSchema> schema() {
        return SCHEMAS;
    }

    @Override
    public WritePlan plan(WriteRequest request) {
        // none of them is a state that could last beyond his Heaven; the host asks again without that
        if (request.parameters().permanent()) return new Refusal(Code.WRONG_TARGET);
        var plan = request.operationId().equals(AreaOverwrites.NOTE) ? note(request)
                : request.operationId().equals(AreaOverwrites.REWIND) ? moment(request)
                : request.operationId().equals(AreaOverwrites.RETURN) ? noted(request)
                : new Refusal(Code.WRONG_TARGET);
        return plan instanceof Refusal refusal ? told(request, refusal) : plan;
    }

    private static Refusal told(WriteRequest request, Refusal refusal) {
        AreaLooks.of(request.writer()).refused(request.operationId(), refusal);
        return refusal;
    }

    private static WritePlan note(WriteRequest request) {
        var level = request.level();
        if (level.dimension().equals(TwohRealm.DIMENSION)) return refusal("heaven");
        if (!isLoaded(level, shape(request))) return refusal("too_far");
        return ready(request, 1, "");
    }

    private static boolean isLoaded(ServerLevel level, AreaShape shape) {
        return shape.chunks().stream().allMatch(chunk -> level.getChunkSource().getChunkNow(chunk.x, chunk.z) != null);
    }

    private static WritePlan moment(WriteRequest request) {
        if (!request.writer().mayBuild()) return new Refusal(Code.NO_PERMISSION);
        var look = look(request, null);
        if (!look.plan().ready()) return refusal(request, look.place().shape(), look.plan().refusal());
        return ready(request, AreaPrices.momentFactor(request.writer(), look.place().shape().radiusBlocks(), look.bossWorth()), "");
    }

    private static WritePlan noted(WriteRequest request) {
        if (!request.writer().mayBuild()) return new Refusal(Code.NO_PERMISSION);
        var place = meant(request);
        if (place == null) return refusal("not_noted");
        if (!isHere(place, request)) return refusal("elsewhere");
        var look = look(request, place);
        if (!look.plan().ready()) return refusal(request, place.shape(), look.plan().refusal());
        return ready(request, AreaPrices.notedFactor(request.writer(), place.shape().radiusBlocks(), look.bossWorth()),
                AreaPlaces.key(place));
    }

    private static Look look(WriteRequest request, @Nullable AreaEntry noted) {
        var place = noted == null
                ? new Place(request.level().dimension(), shape(request), (int) request.parameters().magnitude(), null)
                : Place.noted(noted);
        return AreaLooks.of(request.writer()).at(request.writer(), request.level(), place);
    }

    /** The place he has chosen, else the last one he noted down where he stands; null if there is none. */
    private static @Nullable AreaEntry meant(WriteRequest request) {
        var places = AreaPlaces.of(request.level().getServer(), request.writer().getUUID());
        return AreaPlaces.meant(places, chosen(request), request.level(), origin(request));
    }

    private static @Nullable String chosen(WriteRequest request) {
        return request.parameters().inputs().get(AreaOverwrites.PLACE_INPUT) instanceof WriteRequest.Selection selected
                ? selected.key() : null;
    }

    private static boolean isHere(AreaEntry place, WriteRequest request) {
        return AreaPlaces.isHere(place, request.level(), origin(request));
    }

    private static BlockPos origin(WriteRequest request) {
        return ((SubjectRef.Area) request.target()).origin();
    }

    /** The chosen place is served wherever its writer is, so that they are told where it is not. */
    @Override
    public List<Choice> choices(WriteRequest request, String field) {
        if (!request.operationId().equals(AreaOverwrites.RETURN) || !field.equals(AreaOverwrites.PLACE_INPUT)) return List.of();
        String chosen = chosen(request);
        return AreaPlaces.of(request.level().getServer(), request.writer().getUUID()).stream()
                .filter(place -> isHere(place, request) || AreaPlaces.key(place).equals(chosen))
                .map(place -> new Choice(AreaPlaces.key(place), AreaMemo.read(place.label().memo()).choice())).toList();
    }

    private static AreaShape shape(WriteRequest request) {
        return AreaShape.around(origin(request), Integer.parseInt(request.parameters().option()));
    }

    private static WritePlan.Ready ready(WriteRequest request, double factor, String generation) {
        var participant = new WritePlan.Participant(request.target(), AreaOverwrites.HANDLER, generation, OptionalLong.empty());
        return new WritePlan.Ready(request.parameters(), 0, new PriceTerms(request.parameters().option(), 1, factor, Map.of(),
                Intent.NEUTRAL), List.of(participant), Optional.empty(), Optional.empty(), new CompoundTag());
    }

    @Override
    public ApplyResult apply(ApplyContext context, WritePlan.Ready plan) {
        var request = context.request();
        var writer = request.writer();
        AreaRefusal refused;
        AreaShape shape;
        if (request.operationId().equals(AreaOverwrites.NOTE)) {
            shape = shape(request);
            String name = request.parameters().inputs().get(NAME) instanceof WriteRequest.Text typed ? typed.value() : "";
            refused = AreaHistory.note(request.level(), shape,
                    label(context, AreaMemo.noted(request.level(), shape.centre(), name)));
        } else {
            boolean moment = request.operationId().equals(AreaOverwrites.REWIND);
            var place = moment ? null : meant(request);
            if (!moment && place == null) return told(request, refusal("not_noted"));
            var look = look(request, place);
            shape = look.place().shape();
            var memo = moment ? AreaMemo.wentBack(look.place().ticksAgo() / SharedConstants.TICKS_PER_SECOND)
                    : AreaMemo.read(place.label().memo());
            refused = OverwriteRewind.onOnePlace(() -> look.plan().write(label(context, memo))).refusal();
        }
        return refused == AreaRefusal.NONE ? new Receipt(RECEIPT_VERSION, new CompoundTag())
                : told(request, refusal(request, shape, refused));
    }

    private static AreaLabel label(ApplyContext context, AreaMemo memo) {
        var request = context.request();
        return new AreaLabel(context.recordId(), request.operationId(), request.writer().getUUID(), memo.write());
    }

    /** Only the host's own rollback comes here, in the tick of the write: every other record is closed already. */
    @Override
    public RestoreOutcome restore(RestoreContext context, Receipt receipt) {
        if (context.reason() != RestoreContext.Reason.CLEANUP) return RestoreOutcome.FINISHED;
        boolean gone = context.operationId().equals(AreaOverwrites.NOTE)
                ? AreaHistory.forgetNote(context.server(), context.recordId())
                : AreaHistory.takeBack(context.server(), context.recordId());
        return gone ? RestoreOutcome.RESTORED : RestoreOutcome.UNAVAILABLE;
    }

    @Override
    public RestoreOutcome reconcile(RestoreContext context, Receipt receipt) {
        return RestoreOutcome.FINISHED;
    }

    @Override
    public void sync(RestoreContext context, Receipt receipt, ServerPlayer viewer) {
        if (context.reason() == RestoreContext.Reason.APPLIED) {
            OverwriteLifecycle.complete(context.server(), AreaOverwrites.HANDLER, context.recordId());
        }
    }

    /** Why it cannot be, in words of its own only where nobody can see the reason. */
    private static Refusal refusal(WriteRequest request, AreaShape shape, AreaRefusal why) {
        return switch (why) {
            case NOT_REMEMBERED -> {
                int seconds = AreaHistory.rememberedTicks(request.level(), shape) / SharedConstants.TICKS_PER_SECOND;
                yield seconds > 0 ? new Refusal(Code.NO_PERMISSION, words("seconds", seconds)) : refusal("no_past");
            }
            case TOO_MUCH_THERE -> refusal("too_much");
            case NOT_LOADED -> refusal("too_far");
            case NOTHING_TO_CHANGE -> refusal("unchanged");
            case UNKNOWN_ID -> refusal("not_noted");
            default -> new Refusal(Code.NO_PERMISSION);
        };
    }

    private static Refusal refusal(String why) {
        return new Refusal(Code.NO_PERMISSION, words(why));
    }

    private static Optional<Label> words(String key, int... numbers) {
        return Optional.of(new Label("overwrite.rotp_twoh.area.told." + key,
                Arrays.stream(numbers).mapToObj(Integer::toString).toList()));
    }
}
