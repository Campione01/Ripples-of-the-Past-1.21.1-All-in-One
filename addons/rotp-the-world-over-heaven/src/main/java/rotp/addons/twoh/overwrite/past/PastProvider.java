package rotp.addons.twoh.overwrite.past;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.FollowingProvider;
import rotp.addons.twoh.overwrite.past.PastBack.Answer;
import rotp.addons.twoh.overwrite.past.PastOption.Write;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OverwriteLifecycle;
import rotp.core.api.overwrite.OverwriteProviders;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreContext.Reason;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

/**
 * The rewrites of a past in the common ledger: worked out, paid for, written and undone like every other overwrite. Two
 * operations, because what gives or takes life costs the same in one's own Heaven, while the rest can end with that for less.
 */
public final class PastProvider implements FollowingProvider {
    public static final ResourceLocation HANDLER = TheWorldOverHeavenAddon.id("past");
    public static final ResourceLocation PAST = HANDLER;
    public static final ResourceLocation PAST_LIFE = TheWorldOverHeavenAddon.id("past_life");
    /** The overwrite that has the effects which do good, with their prices. */
    public static final ResourceLocation BENEFIT = TheWorldOverHeavenAddon.id("effect_beneficial");
    /** And the one that has all others. */
    public static final ResourceLocation HARM = TheWorldOverHeavenAddon.id("effect_hostile");

    private PastProvider() {}

    /** Whether it is one of the two that write a past. */
    public static boolean writes(ResourceLocation operation) {
        return operation.equals(PAST) || operation.equals(PAST_LIFE);
    }

    @EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
    static final class Setup {
        @SubscribeEvent
        static void register(FMLCommonSetupEvent event) {
            event.enqueueWork(() -> {
                var past = new PastProvider();
                OverwriteProviders.register(TheWorldOverHeavenAddon.MOD_ID, HANDLER, past);
                OverwriteProviders.register(TheWorldOverHeavenAddon.MOD_ID, RelationProvider.RELATION, new RelationProvider(past));
                PastTies.register();
            });
        }
    }

    @Override
    public Collection<OperationSchema> schema() {
        return List.of(schema(PAST, Write.PAST), schema(PAST_LIFE, Write.PAST_LIFE));
    }

    private static OperationSchema schema(ResourceLocation operation, Write write) {
        return new OperationSchema(operation, PastReceipt.VERSION, OperationSchema.Kind.EVENT, Arrays.stream(PastOption.values())
                .filter(option -> option.write() == write).collect(Collectors.toMap(PastOption::id, PastOption::mode)));
    }

    @Override
    public WritePlan plan(WriteRequest request) {
        try {
            return PastPlans.of(PastAsk.read(request)).ready(request);
        } catch (PastRefusal refusal) {
            return refusal.answer();
        }
    }

    @Override
    public ApplyResult apply(ApplyContext context, WritePlan.Ready ready) {
        WriteRequest request = context.request();
        PastPlan plan;
        try {
            plan = PastPlans.of(PastAsk.read(request));
        } catch (PastRefusal refusal) {
            return refusal.answer();
        }
        ServerPlayer writer = request.writer();
        PastActs acts = new PastActs(writer, context.gameTime());
        try {
            PastWatch.quietly(() -> {
                for (PastPlan.Act act : plan.acts()) act.write(acts);
            });
            Receipt receipt = new PastReceipt(plan.ask().being().getUUID(), plan.isLasting(), PastPlan.tellers(plan.told()), acts.back())
                    .save(request.server().registryAccess());
            tell(plan, context, acts);
            if (acts.isSettled()) settle(request.server(), context.recordId());
            // Last, since what is taken back again must not be told.
            if (!acts.filled().isEmpty()) WorldHistory.tellWritten(request.level(), acts.filled(), plan.ask().entry().from());
            acts.tellItemMoves();
            return receipt;
        } catch (PastRefusal refusal) {
            takeBack(acts, request.server(), writer.getUUID(), context.gameTime());
            return refusal.answer();
        } catch (RuntimeException broken) {
            takeBack(acts, request.server(), writer.getUUID(), context.gameTime());
            throw broken;
        }
    }

    private static void takeBack(PastActs acts, MinecraftServer server, UUID author, long now) {
        PastWatch.quietly(() -> acts.takeBack(new PastScene(server, author, Set.of(), Set.of(), now, now, false)));
    }

    private static void tell(PastPlan plan, ApplyContext context, PastActs acts) {
        UUID record = context.recordId();
        MinecraftServer server = context.request().server();
        Optional<UUID> tie = tie(PastLogs.of(plan.ask().being()));
        for (PastPlan.Told line : plan.told()) {
            LivingEntity teller = body(server, acts.body(line.being()));
            if (teller == null) continue;
            PastLogs.orNew(teller).write(new PastRewrite(line.subject(), record, context.request().writer().getUUID(),
                    context.gameTime(), line.now(), line.was(), line == plan.told().getFirst() ? acts.moved() : List.of(), acts.isSettled()));
        }
        LivingEntity being = body(server, acts.body(plan.ask().being()));
        if (being == null) return;
        PastLog log = PastLogs.orNew(being);
        log.noLongerHolds(plan.fallen(), record);
        if (tie.equals(tie(log))) return;
        // The ledger knows of it only when this write is through.
        CreatureBonds.invalidate(being);
        PastWatch.later(() -> PastTies.changed(being));
    }

    /** The body it has now: a write can give it another one, or take it out of the world. */
    @Nullable
    private static LivingEntity body(MinecraftServer server, LivingEntity being) {
        return being.isRemoved() ? PastBeing.find(server, being.getUUID()) : being;
    }

    /** The record that says whose it is. */
    private static Optional<UUID> tie(@Nullable PastLog log) {
        return Optional.ofNullable(log == null ? null : log.tie()).map(PastRewrite::record);
    }

    /** Whoever died of it has a new life, and what is in another player's bag stays there: the record has done what it could. */
    private static void settle(MinecraftServer server, UUID record) {
        PastWatch.later(() -> OverwriteLifecycle.complete(server, HANDLER, record));
    }

    @Override
    public RestoreOutcome restore(RestoreContext context, Receipt saved) {
        if (context.reason() == Reason.DEATH) return ended(context, PastReceipt.tellers(saved));
        MinecraftServer server = context.server();
        PastReceipt receipt = PastReceipt.load(server.registryAccess(), saved);
        var needed = context.participants().stream().map(WritePlan.Participant::subject)
                .filter(subject -> subject.kind() == SubjectRef.Kind.PLAYER || subject.kind() == SubjectRef.Kind.SELF)
                .map(SubjectRef.Entity.class::cast).map(SubjectRef.Entity::entityId).collect(Collectors.toCollection(HashSet::new));
        if (!receipt.lasting()) needed.add(receipt.being());
        var written = receipt.tellers().stream().filter(teller -> isCovered(PastBeing.find(server, teller), context.recordId()))
                .collect(Collectors.toUnmodifiableSet());
        PastScene scene = new PastScene(server, context.authorId(), needed, written, context.createdAt(), context.gameTime(),
                context.reason() == Reason.MANUAL);

        if (context.reason() != Reason.CLEANUP) {
            // What was written over the same line later stands on it, and goes first.
            if (written.contains(receipt.being())) return RestoreOutcome.CONFLICT;
            if (receipt.back().stream().anyMatch(piece -> piece.waits(scene))) return RestoreOutcome.UNAVAILABLE;
        }
        List<Answer> answers = new ArrayList<>();
        PastWatch.quietly(() -> PastTies.loosened(context.recordId(), scene.find(receipt.being()),
                () -> answers.addAll(PastActs.undo(receipt.back(), scene))));
        boolean kept = answers.contains(Answer.KEPT) || answers.contains(Answer.PARTLY);
        boolean done = answers.contains(Answer.DONE) || answers.contains(Answer.PARTLY);
        if (kept && !done && context.reason() != Reason.CLEANUP) return RestoreOutcome.CONFLICT;
        for (UUID id : receipt.tellers()) {
            LivingEntity teller = scene.find(id);
            PastLog log = teller == null ? null : PastLogs.of(teller);
            if (log == null) continue;
            Optional<UUID> tie = tie(log);
            if (!log.unwrite(context.recordId())) continue;
            boolean changed = !tie.equals(tie(log));
            PastLogs.tidy(teller);
            if (changed) PastTies.changed(teller);
        }
        // What it was about can be no more: then it is over, and nothing was taken back.
        return done || answers.isEmpty() ? RestoreOutcome.RESTORED : RestoreOutcome.FINISHED;
    }

    private static boolean isOf(PastRewrite rewrite, UUID record) {
        return rewrite.record().equals(record);
    }

    /** Whether something later is written over it. Several lines can tell whose a being is, and the last word counts for all of them. */
    private static boolean isCovered(@Nullable LivingEntity teller, UUID record) {
        PastLog log = teller == null ? null : PastLogs.of(teller);
        return log != null && log.rewrites().stream().filter(rewrite -> isOf(rewrite, record)).anyMatch(rewrite ->
                log.rewriteOf(rewrite.subject()) != rewrite || rewrite.decidesMaster() && !isOf(log.tie(), record));
    }

    /** One of several beings in it died. The past of a being goes with it, unless something else in the world was changed. */
    @Override
    public RestoreOutcome reconcile(RestoreContext context, Receipt saved) {
        if (context.reason() != Reason.DEATH) return RestoreOutcome.ACTIVE;
        PastReceipt receipt = PastReceipt.load(context.server().registryAccess(), saved);
        LivingEntity being = receipt.lasting() ? null : atHand(context.server(), receipt.being());
        return being == null || !being.isRemoved() && being.isAlive() ? RestoreOutcome.ACTIVE : ended(context, receipt.tellers());
    }

    /** The record goes with the body it was written on. What it says stays true, for whoever tells of it and for the next body. */
    private static RestoreOutcome ended(RestoreContext context, List<UUID> tellers) {
        tellers.forEach(id -> change(atHand(context.server(), id), context.recordId(), PastRewrite::settle));
        return RestoreOutcome.FINISHED;
    }

    private static void change(@Nullable LivingEntity teller, UUID record, UnaryOperator<PastRewrite> how) {
        PastLog log = teller == null ? null : PastLogs.rewritten(teller);
        if (log != null) log.change(record, how);
    }

    /** The past goes along with whoever becomes another being, and so does what was written in it. */
    @Nullable
    @Override
    public Receipt follow(UUID record, Receipt saved, LivingEntity former, LivingEntity body) {
        Receipt next = PastReceipt.turned(saved, former.getUUID(), body.getUUID());
        PastReceipt receipt = PastReceipt.load(body.registryAccess(), next);
        boolean goesOn = receipt.isFor(body);
        for (UUID id : receipt.tellers()) {
            // The new body may not be in the world yet.
            change(id.equals(body.getUUID()) ? body : atHand(body.getServer(), id), record,
                    rewrite -> goesOn ? rewrite.turned(former.getUUID(), body.getUUID()) : rewrite.settle());
        }
        return goesOn ? next : null;
    }

    /** Also one that is dead or just leaving. */
    @Nullable
    private static LivingEntity atHand(MinecraftServer server, UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(id) instanceof LivingEntity being) return being;
        }
        return null;
    }
}
