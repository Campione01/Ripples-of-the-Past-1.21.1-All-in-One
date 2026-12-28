package rotp.addons.twoh.overwrite.past;

import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.FollowingProvider;
import rotp.addons.twoh.overwrite.HostileWrites;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.past.PastSubject.Live;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OperationSchema.Field;
import rotp.core.api.overwrite.OperationSchema.InputKind;
import rotp.core.api.overwrite.OperationSchema.Mode;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal.Code;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.api.overwrite.WriteRequest.Input;
import rotp.core.api.overwrite.WriteRequest.Parameters;
import rotp.core.api.overwrite.WriteRequest.Related;
import rotp.core.api.overwrite.WriteRequest.Text;

/**
 * Whose a being is and whom it hates, as they are now. The past knows how to write both, on the lines that the game itself
 * shows; here is only what the present asks for besides: what making a being obey and making it fight ask of the Saint's
 * Corpse holds for these as well.
 */
public final class RelationProvider implements FollowingProvider {
    public static final ResourceLocation RELATION = TheWorldOverHeavenAddon.id("relation");
    /** The name of a player in the writer's world, who need not be marked. */
    public static final String NAME = PastOption.NAME;
    /** One who is marked. */
    public static final String WHO = PastOption.WHO;
    /** Whether those of its kind around it turn as well. */
    public static final String TOGETHER = PastOption.TOGETHER;

    /** What can be written, by its own name and as the past has it. */
    public enum Choice {
        YOURS("owner.you", PastOption.OWNER_YOU, null), OF_MARKED("owner.other", PastOption.OWNER_OTHER, WHO),
        OF_NAMED("owner.named", PastOption.OWNER_OTHER, NAME), NOBODYS("owner.nobody", PastOption.OWNER_NOBODY, null),
        HATES_NOBODY("grudge.never", PastOption.GRUDGE_NEVER, null), HATES_MARKED("grudge.other", PastOption.GRUDGE_OTHER, WHO),
        HATES_NAMED("grudge.named", PastOption.GRUDGE_OTHER, NAME);

        private static final Map<String, Choice> BY_ID = Arrays.stream(values())
                .collect(Collectors.toUnmodifiableMap(Choice::id, Function.identity()));

        private final String id;
        private final PastOption past;
        @Nullable private final String asks;

        Choice(String id, PastOption past, @Nullable String asks) {
            this.id = id;
            this.past = past;
            this.asks = asks;
        }

        /** Null for what is none. */
        @Nullable
        public static Choice of(String id) {
            return BY_ID.get(id);
        }

        public String id() {
            return id;
        }

        /** Whether whoever is named for it has to be a player. */
        public boolean asksPlayer() {
            return past.asks() == PastOption.Asks.PLAYER;
        }

        private Live line() {
            return past.decidesMaster() ? Live.OWNER : Live.GRUDGE;
        }

        private Mode mode() {
            var inputs = new HashMap<String, Field>();
            if (asks != null) inputs.put(asks, field(asks.equals(WHO) ? InputKind.SUBJECT : InputKind.TEXT, true));
            if (past.canTakeInOthers()) inputs.put(TOGETHER, field(InputKind.FLAG, false));
            return new Mode(EnumSet.of(SubjectRef.Kind.MOB), OperationSchema.Intent.NEUTRAL, OperationSchema.SelfAccess.DIRECT,
                    Optional.empty(), Set.of(), inputs);
        }

        private static Field field(InputKind kind, boolean required) {
            return new Field(kind, required, Optional.empty(), Set.of());
        }
    }

    private final FollowingProvider past;

    RelationProvider(FollowingProvider past) {
        this.past = past;
    }

    @Override
    public Collection<OperationSchema> schema() {
        return List.of(new OperationSchema(RELATION, PastReceipt.VERSION, OperationSchema.Kind.EVENT,
                Arrays.stream(Choice.values()).collect(Collectors.toMap(Choice::id, Choice::mode))));
    }

    @Override
    public WritePlan plan(WriteRequest request) {
        try {
            var plan = past.plan(asked(request));
            return plan instanceof WritePlan.Ready ready ? new WritePlan.Ready(request.parameters(), ready.durationTicks(),
                    ready.price(), ready.participants(), ready.dependency(), ready.preview(), ready.nativePlan()) : plan;
        } catch (PastRefusal refusal) {
            return refusal.answer();
        }
    }

    @Override
    public ApplyResult apply(ApplyContext context, WritePlan.Ready plan) {
        try {
            return past.apply(new ApplyContext(asked(context.request()), context.recordId(), context.gameTime(), context.expiresAt(),
                    context.realmSession()), plan);
        } catch (PastRefusal refusal) {
            return refusal.answer();
        }
    }

    @Override
    public RestoreOutcome restore(RestoreContext context, Receipt receipt) {
        return past.restore(context, receipt);
    }

    @Override
    public RestoreOutcome reconcile(RestoreContext context, Receipt receipt) {
        return past.reconcile(context, receipt);
    }

    @Nullable
    @Override
    public Receipt follow(UUID recordId, Receipt receipt, LivingEntity former, LivingEntity body) {
        return past.follow(recordId, receipt, former, body);
    }

    /** The same as the past is asked for it. */
    private static WriteRequest asked(WriteRequest request) throws PastRefusal {
        var parameters = request.parameters();
        Choice choice = Choice.of(parameters.option());
        if (choice == null || !(request.target() instanceof SubjectRef.Entity ref)
                || !(PastBeing.find(request.server(), ref.entityId()) instanceof Mob mob)) throw new PastRefusal(Code.WRONG_TARGET);
        ServerPlayer writer = request.writer();
        boolean gives = choice.past != PastOption.OWNER_NOBODY && choice.past != PastOption.GRUDGE_NEVER;
        if (choice.line() == Live.OWNER) {
            if (gives && LivingOverwriteHandlers.isPersonOrHasStand(mob)) PastGates.ownsPeople(writer);
        } else {
            if (gives && !PastGrudge.canHold(mob)) throw new PastRefusal(Code.WRONG_TARGET);
            if (parameters.inputs().get(TOGETHER) instanceof WriteRequest.Flag flag && flag.value()) PastGates.turnsSeveral(writer);
        }
        var inputs = new HashMap<String, Input>(parameters.inputs());
        inputs.put(PastOption.LINE, new Text(choice.line().subject().id()));
        if (inputs.remove(NAME) instanceof Text name) inputs.put(WHO, named(writer, name.value().strip(), choice.line() == Live.GRUDGE));
        return new WriteRequest(request.level(), writer, request.gameTime(), request.operationId(), request.handlerId(), request.target(),
                request.route(), new Parameters(parameters.magnitude(), choice.past.id(), parameters.shape(), parameters.permanent(), inputs),
                request.tier(), request.evidence());
    }

    /** The host asks for the marked ones itself; of a name it knows nothing. */
    private static Related named(ServerPlayer writer, String name, boolean harms) throws PastRefusal {
        ServerPlayer player = writer.serverLevel().players().stream().filter(one -> one.isAlive() && !one.isSpectator()
                && one.getGameProfile().getName().equalsIgnoreCase(name)).findFirst().orElse(null);
        if (player == null) throw new PastRefusal(Code.OFFLINE);
        if (harms && !HostileWrites.allowed(writer, player)) throw new PastRefusal(Code.PVP_OFF);
        if (harms && HostileWrites.hasWholeCorpse(writer, player)) throw new PastRefusal(Code.PROTECTED);
        return new Related(new SubjectRef.Entity(player == writer ? SubjectRef.Kind.SELF : SubjectRef.Kind.PLAYER,
                player.level().dimension().location(), player.getUUID()));
    }

    /** Whose it is now; empty when it is nobody's. Of one who cannot be found any more the name is empty. Server thread. */
    public static Optional<PastBeing> master(Mob mob) {
        return PastTies.masterOf(mob).map(id -> PastBeing.named(mob.getServer(), id));
    }

    /** Whom it goes for or stays angry with now; empty when it is after nobody. The name as in {@link #master}. Server thread. */
    public static Optional<PastBeing> foe(Mob mob) {
        return PastGrudge.of(mob).foe().map(id -> PastBeing.named(mob.getServer(), id));
    }
}
