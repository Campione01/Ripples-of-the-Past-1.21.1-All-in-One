package rotp.addons.twoh;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import rotp.addons.twoh.TwohOverwriteRuntime.Bound;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.net.PastPayloads;
import rotp.addons.twoh.net.PastPayloads.Offer;
import rotp.addons.twoh.net.PastPayloads.Past;
import rotp.addons.twoh.net.PastPayloads.Query;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.past.PastChoice;
import rotp.addons.twoh.overwrite.past.PastLine;
import rotp.addons.twoh.overwrite.past.PastList;
import rotp.addons.twoh.overwrite.past.PastOption;
import rotp.addons.twoh.overwrite.past.PastOption.Asks;
import rotp.addons.twoh.overwrite.past.PastOption.Write;
import rotp.addons.twoh.overwrite.past.PastProvider;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.addons.twoh.overwrite.stand.StandOverwriteMarks;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.api.overwrite.WriteRequest.Input;
import rotp.core.powersystem.standpower.StandPower;

/**
 * The past of a page's target as its reader's client gets it, for one question. What this reader could not write just now is
 * not in it: the check behind the price has the say. Server thread.
 */
final class TwohPastView {
    /** Of a name or a block it can only be one already, so that one of two will do. */
    private static final int SAMPLES = 2;
    private static final List<Input> NAMES = List.of(new WriteRequest.Text("A"), new WriteRequest.Text("B"));

    private final ServerPlayer reader;
    private final TwohOverwritePage page;
    private final LivingEntity being;
    /** Whom the reader has marked and who is here, and blocks that they can say; null until a choice asks for one. */
    @Nullable
    private List<LivingEntity> marked;
    @Nullable
    private List<Input> blocks;

    private TwohPastView(ServerPlayer reader, TwohOverwritePage page, LivingEntity being) {
        this.reader = reader;
        this.page = page;
        this.being = being;
    }

    /** {@code being}: null for a target that has no past to tell, or is not there; its past is empty. */
    static Past of(ServerPlayer reader, TwohOverwritePage page, @Nullable LivingEntity being, Query request) {
        if (being == null) return answer(request, List.of(), List.of());
        var view = new TwohPastView(reader, page, being);
        var past = PastList.of(reader, being, request.whole(), view::canBe);
        return answer(request, past.lines().stream().map(view::line).toList(), past.foremost());
    }

    private static Past answer(Query request, List<PastPayloads.Line> lines, List<Integer> foremost) {
        return new Past(request.nonce(), request.requestId(), request.target(), request.whole(), lines, foremost);
    }

    /** In whose past it stands. */
    private LivingEntity whose(PastLine line) {
        return line.whose().equals(reader.getUUID()) ? reader : being;
    }

    private PastPayloads.Line line(PastLine line) {
        LivingEntity whose = whose(line);
        int record = line.own().map(own -> page.livingRestoreRow(whose, own)).orElse(PastPayloads.NO_RECORD);
        return new PastPayloads.Line(line, record, line.choices().stream().flatMap(choice -> row(whose, choice)
                .map(on -> new Offer(choice, on)).stream()).toList());
    }

    /** What an order for it is written on; empty when the page has no row for that. */
    private Optional<TargetRef> row(LivingEntity whose, PastChoice choice) {
        return choice.through().isEmpty() ? Optional.of(TargetRef.NONE) : switch (choice.option()) {
            case KILL_ALIVE -> dead(choice).map(page::deadRef);
            case POWERS_NEVER_THIS_FAR, POWERS_NEVER_HAD -> stand(whose).map(page::ref);
            default -> Optional.of(TargetRef.NONE);
        };
    }

    private Optional<ReviveRecords.DeadRecord> dead(PastChoice choice) {
        return choice.says().who().flatMap(dead -> ReviveRecords.get(reader.server).deadFor(reader.getUUID()).stream()
                .filter(record -> record.identity().equals(dead.id())).findFirst());
    }

    private Optional<Bound> stand(LivingEntity whose) {
        return StandPower.getOptional(whose).flatMap(StandPower::getStandInstance)
                .map(stand -> Bound.stand(new StandOverwriteMarks.Key(whose.getUUID(), stand.getStandId())))
                .filter(stand -> !page.ref(stand).equals(TargetRef.NONE));
    }

    // ---------------------------------------------------------------------------------------------- what can be written
    private boolean canBe(PastLine line, PastChoice choice) {
        LivingEntity whose = whose(line);
        Bound target = whose == reader ? new Bound(TargetKind.SELF, null, false) : new Bound(TargetKind.MARK, whose.getUUID(), false);
        if (choice.through().isEmpty()) return named(choice.option()).anyMatch(chosen -> canBe(target, choice, chosen));
        ResourceLocation through = choice.through().get();
        return switch (choice.option()) {
            // The page has a group of its own for it, with its own rules.
            case POWERS_NEVER_THIS_PATH -> true;
            case KILL_ALIVE -> dead(choice).filter(record -> canBe(new Bound(TargetKind.DEAD, record.id(), false), through)).isPresent();
            case POWERS_NEVER_THIS_FAR, POWERS_NEVER_HAD -> stand(whose).filter(stand -> canBe(stand, through)).isPresent();
            default -> canBe(target, through);
        };
    }

    /** By the past itself; {@code chosen}: whoever or whatever it names. */
    private boolean canBe(Bound on, PastChoice choice, Map<String, Input> chosen) {
        PastOption option = choice.option();
        var inputs = new HashMap<>(chosen);
        inputs.put(PastOption.LINE, new WriteRequest.Text(choice.subject().id()));
        return canBe(on, new TwohOverwriteOrder(option.write() == Write.PAST_LIFE ? PastProvider.PAST_LIFE : PastProvider.PAST,
                on.kind() == TargetKind.SELF ? TargetMode.SELF : TargetMode.CROSSHAIR, 0, "", option.id(), false, null)
                        .withExternal(inputs, null));
    }

    /** By another overwrite, with as little of it as there is. */
    private boolean canBe(Bound on, ResourceLocation through) {
        var definition = OverwriteDefinitions.current().operation(through);
        double least = definition == null || definition.magnitude() == null ? 0 : definition.magnitude().min();
        return canBe(on, new TwohOverwriteOrder(through, TargetMode.CROSSHAIR, least, "", "", false, null));
    }

    private boolean canBe(Bound on, TwohOverwriteOrder order) {
        return TwohOverwriteChecks.check(reader, on, order).code() == Code.OK;
    }

    // ---------------------------------------------------------------------------------------------- what can be named
    /** All that an order for it could name, each by itself; one that names nothing is a single order. */
    private Stream<Map<String, Input>> named(PastOption option) {
        return switch (option.asks()) {
            case NOTHING, YOU -> Stream.of(Map.of());
            case WHO, PLAYER -> beings(option).map(one -> Map.of(PastOption.WHO, being(one)));
            case BLOCK -> blocks().stream().map(block -> Map.of(PastOption.BLOCK, block));
            case EFFECT -> Stream.of(PastProvider.BENEFIT, PastProvider.HARM).map(OverwriteDefinitions.current()::operation)
                    .filter(Objects::nonNull).flatMap(operation -> operation.options().stream())
                    .map(effect -> Map.of(PastOption.EFFECT, id(ResourceLocation.parse(effect))));
            case NAME -> NAMES.stream().map(name -> Map.of(PastOption.NAME, name));
        };
    }

    private Stream<LivingEntity> beings(PastOption option) {
        if (marked == null) {
            marked = OverwriteMarks.marks(reader).stream().map(mark -> reader.serverLevel().getEntity(mark.targetId()))
                    .filter(LivingEntity.class::isInstance).map(LivingEntity.class::cast).toList();
        }
        Stream<LivingEntity> others = marked.stream().filter(one -> option.asks() == Asks.WHO || one instanceof Player);
        return option.canNameWriter() ? Stream.concat(Stream.of(reader), others) : others;
    }

    private Input being(LivingEntity one) {
        var kind = one == reader ? SubjectRef.Kind.SELF : one instanceof Player ? SubjectRef.Kind.PLAYER : SubjectRef.Kind.MOB;
        return new WriteRequest.Related(new SubjectRef.Entity(kind, one.level().dimension().location(), one.getUUID()));
    }

    /** Whole blocks, which stand wherever something stood. */
    private List<Input> blocks() {
        if (blocks == null) {
            blocks = BuiltInRegistries.BLOCK.stream().filter(block -> block.defaultBlockState()
                    .isCollisionShapeFullBlock(reader.level(), reader.blockPosition()) && TwohPastMaterials.refusal(reader, block) == null)
                    .limit(SAMPLES).map(BuiltInRegistries.BLOCK::getKey).map(TwohPastView::id).toList();
        }
        return blocks;
    }

    private static Input id(ResourceLocation of) {
        return new WriteRequest.RegistryId(of);
    }
}
