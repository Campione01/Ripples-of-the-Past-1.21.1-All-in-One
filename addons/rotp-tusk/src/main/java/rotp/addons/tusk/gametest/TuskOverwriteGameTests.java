package rotp.addons.tusk.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.ability.Act2Nails;
import rotp.addons.tusk.ability.TuskBlockBarrageAbility;
import rotp.addons.tusk.compat.TuskGoldenSpin;
import rotp.addons.tusk.compat.TuskSpinApi;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.addons.tusk.entity.NailEntity;
import rotp.addons.tusk.entity.NailHoleEntity;
import rotp.addons.tusk.overwrite.BarrageSeals;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OverwriteProviders;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.TierView;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.init.ModGamerules;
import rotp.core.powersystem.entityaction.ActionPhase;

@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskOverwriteGameTests {
    private static final ResourceLocation HANDLER = TuskAddon.id("nail_barrage");
    private static final ResourceLocation PAUSE = TuskAddon.id("sbr/nail_pull_pause");
    private static final ResourceLocation SEAL = TuskAddon.id("sbr/nail_barrage_seal");
    private static final ResourceLocation RECOVERY = TuskAddon.id("sbr/barrage_recovery");
    private static final WriteRequest.Parameters EMPTY = new WriteRequest.Parameters(0, "", "", false, Map.of());
    private static final TierView BASE = new TierView(Set.of(), Map.of(), Map.of(), false);

    private TuskOverwriteGameTests() {}

    @GameTest(template = "empty", batch = "tusk_overwrite_registration")
    public static void overwriteRegistrationAcceptsNativeTargets(GameTestHelper helper) {
        var registration = registration(helper);
        var schemas = registration.schemas();
        helper.assertTrue(TuskAddon.MOD_ID.equals(registration.owner())
                        && schemas.keySet().equals(Set.of(PAUSE, SEAL, RECOVERY)),
                "Unexpected Tusk overwrite owner or operations: " + registration.owner() + " " + schemas.keySet());
        checkSchema(helper, schemas.get(PAUSE), OperationSchema.Kind.STATE,
                Set.of(SubjectRef.Kind.SELF, SubjectRef.Kind.PLAYER, SubjectRef.Kind.MOB));
        checkSchema(helper, schemas.get(SEAL), OperationSchema.Kind.STATE, Set.of(SubjectRef.Kind.PROJECTILE));
        checkSchema(helper, schemas.get(RECOVERY), OperationSchema.Kind.EVENT, Set.of(SubjectRef.Kind.STAND));
        helper.succeed();
    }

    private static void checkSchema(GameTestHelper helper, OperationSchema schema, OperationSchema.Kind kind,
                                    Set<SubjectRef.Kind> targets) {
        helper.assertTrue(schema.kind() == kind && schema.modes().keySet().equals(Set.of("")),
                "Unexpected kind or options for " + schema.operationId());
        for (var target : SubjectRef.Kind.values()) {
            helper.assertTrue(schema.accepts(target, EMPTY) == targets.contains(target),
                    "Incorrect default target " + target + " for " + schema.operationId());
        }
    }

    @GameTest(template = "empty", batch = "tusk_overwrite_pull", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void nailPausePreservesSpinAndTracksItsAnchor(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskOwPull");
            Vec3 anchor = fixture.feet.add(0, 0, 4);
            Vec3 sample = anchor.add(3, 0, 0);
            var target = fixture.spawnStillZombie(anchor);
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
            target.setHealth(target.getMaxHealth());
            TuskAct4NailGameTests.onFinish(helper, () -> InfiniteSpinEffect.clear(target));
            var subject = new SubjectRef.Entity(SubjectRef.Kind.MOB, fixture.level.dimension().location(), target.getUUID());
            var request = request(fixture, PAUSE, subject);
            InfiniteSpinEffect.apply(target, fixture.owner, true);
            helper.assertTrue(registration(helper).provider().plan(request) instanceof Refusal
                            && InfiniteSpinEffect.isGolden(target) && InfiniteSpinEffect.step(target) == 0,
                    "A rotation without a nail must be refused and left intact");
            InfiniteSpinEffect.clear(target);
            InfiniteSpinEffect.applyNail(target, fixture.owner, true);
            long start = InfiniteSpinEffect.startedAt(target);
            float health = target.getHealth();
            var preview = plan(helper, request);
            checkPull(helper, target, sample, anchor);
            var pause = apply(helper, request, preview);
            checkPull(helper, target, sample, null);

            // Remove the live spin record so only the saved entity data can carry the pause.
            var saved = target.saveWithoutId(new CompoundTag());
            InfiniteSpinEffect.clear(target);
            target.load(saved);
            checkPull(helper, target, sample, null);
            helper.startSequence().thenIdle(12).thenExecute(() -> {
                helper.assertTrue(InfiniteSpinEffect.appliedBy(target, fixture.owner.getUUID())
                                && InfiniteSpinEffect.isGolden(target) && InfiniteSpinEffect.startedAt(target) == start
                                && InfiniteSpinEffect.step(target) > 0 && target.getHealth() < health,
                        "Pausing pull must preserve the same golden rotation and its damage pulses");
                checkPull(helper, target, sample, null);
                pause.undo(helper, RestoreOutcome.RESTORED);
                checkPull(helper, target, sample, anchor);

                var fresh = request(fixture, PAUSE, subject);
                var beforeReplacement = plan(helper, fresh);
                var old = apply(helper, fresh, beforeReplacement);
                InfiniteSpinEffect.clear(target);
                Vec3 other = sample.add(3, 0, 0);
                target.setPos(other);
                InfiniteSpinEffect.applyNail(target, fixture.owner, true);
                old.undo(helper, RestoreOutcome.SUPERSEDED);
                helper.assertTrue(registration(helper).provider().apply(context(fresh, beforeReplacement),
                        beforeReplacement) instanceof Refusal, "A stale plan paused a different nail anchor");
                checkPull(helper, target, sample, other);
                var timed = apply(helper, fresh, plan(helper, fresh));
                checkPull(helper, target, sample, null);
                helper.runAfterDelay(99, () -> checkPull(helper, target, sample, null));
                helper.runAfterDelay(100, () -> {
                    checkPull(helper, target, sample, other);
                    timed.expire(helper);
                    checkPull(helper, target, sample, other);
                    helper.succeed();
                });
            });
        });
    }

    // Sample the real post-tick between pulses so damage knockback cannot imitate a pull.
    private static void checkPull(GameTestHelper helper, LivingEntity target, Vec3 sample, Vec3 anchor) {
        target.setPos(sample);
        target.setDeltaMovement(Vec3.ZERO);
        if (target.tickCount % 10 == 0) {
            target.tickCount++;
        }
        InfiniteSpinEffect.onEntityTick(new EntityTickEvent.Post(target));
        Vec3 expected = anchor == null ? Vec3.ZERO
                : anchor.subtract(sample.add(0, target.getBbHeight() * 0.4F, 0)).normalize().scale(0.4);
        helper.assertTrue(target.getDeltaMovement().distanceToSqr(expected) < 1.0E-10,
                "Expected nail impulse " + expected + ", got " + target.getDeltaMovement());
    }

    @GameTest(template = "empty", batch = "tusk_overwrite_seal", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void sealedNailKeepsItsHoleAfterImpact(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskOwSeal");
            var stand = fixture.stand();
            BlockPos first = prepareLine(helper, fixture, false);
            helper.runAfterDelay(2, () -> TuskAct4NailGameTests.fire(helper, fixture, Act2Nails.FULL_CHARGE, true, nail -> {
                var request = sealRequest(fixture, nail);
                var preview = plan(helper, request);
                Vec3 velocity = nail.getDeltaMovement();
                nail.setBlockBarrage(false);
                var provider = registration(helper).provider();
                helper.assertTrue(provider.plan(request) instanceof Refusal
                                && provider.apply(context(request, preview), preview) instanceof Refusal
                                && stand.carriesNail(nail) && nail.carrierGolden() && nail.getDeltaMovement().equals(velocity),
                        "A nail without a barrage trigger accepted a stale seal or lost its ride");
                nail.setBlockBarrage(true);
                var early = apply(helper, request, plan(helper, request));
                early.undo(helper, RestoreOutcome.RESTORED);
                helper.assertTrue(!BarrageSeals.blocksBarrage(fixture.level, nail), "Manual undo left the seal active");
                var seal = apply(helper, request, plan(helper, request));
                helper.assertTrue(BarrageSeals.blocksBarrage(fixture.level, nail) && nail.carrierGolden()
                                && nail.isInfiniteNail() && stand.carriesNail(nail)
                                && TuskGoldenSpin.amount(fixture.owner) == 400
                                && TuskAddon.state(fixture.owner).getNailCount() == 9,
                        "Sealing the trigger changed the shot or refunded its cost");
                helper.startSequence().thenWaitUntil(() ->
                        helper.assertTrue(nail.isRemoved(), "Waiting for sealed impact")
                ).thenExecute(() -> {
                    var holes = fixture.level.getEntities(TuskAddon.NAIL_HOLE_ENTITY.get(), h -> h.ownedBy(fixture.owner));
                    helper.assertTrue(holes.size() == 1 && holes.getFirst().isInfiniteHole()
                                    && holes.getFirst().carrierGolden() && stand.carriesNail(holes.getFirst())
                                    && !stand.isBlockBarrage() && fixture.level.getBlockState(first).is(Blocks.STONE),
                            "A sealed shot must leave its golden ACT4 hole without a barrage");
                    seal.undo(helper, RestoreOutcome.FINISHED);
                }).thenIdle(8).thenExecute(() -> {
                    helper.assertTrue(!stand.isBlockBarrage() && fixture.level.getBlockState(first).is(Blocks.STONE)
                                    && fixture.level.getEntities(TuskAddon.NAIL_ENTITY.get(),
                                            n -> n.getOwner() == fixture.owner).isEmpty()
                                    && TuskAddon.state(fixture.owner).getNailCount() == 9,
                            "Undo reconstructed the projectile, tunnel or spent nail after impact");
                    stand.cancelNailAssault();
                    checkSealExpiry(helper, fixture, first);
                });
            }));
        });
    }

    private static void checkSealExpiry(GameTestHelper helper, TuskFixture fixture, BlockPos first) {
        var stand = fixture.stand();
        TuskSpinApi.reportGoldenSpin(fixture.owner, true, 1.0F);
        helper.assertTrue(stand.beginNailShot(Act2Nails.FULL_CHARGE, 1), "Could not launch the expiry control");
        var nail = fixture.level.getEntities(TuskAddon.NAIL_ENTITY.get(), stand::carriesNail).getFirst();
        TuskAct4NailGameTests.onFinish(helper, nail::discard);
        // Keep a second ridden nail in flight until the real server clock reaches the deadline.
        nail.setNoGravity(true);
        nail.setPos(Vec3.atCenterOf(first.north(4)));
        nail.setDeltaMovement(0, 0, 0.01);
        var request = sealRequest(fixture, nail);
        var timed = apply(helper, request, plan(helper, request));
        helper.runAfterDelay(99, () -> helper.assertTrue(BarrageSeals.blocksBarrage(fixture.level, nail),
                "The seal ended before tick 100"));
        helper.runAfterDelay(100, () -> {
            helper.assertTrue(stand.carriesNail(nail) && !nail.isRemoved(), "The control nail did not stay in flight");
            helper.assertTrue(!BarrageSeals.blocksBarrage(fixture.level, nail), "The seal exceeded 100 ticks");
            timed.expire(helper);
            nail.setDeltaMovement(0, 0, 2);
            helper.startSequence().thenWaitUntil(() ->
                    helper.assertTrue(nail.isRemoved(), "Waiting for impact after expiry")
            ).thenExecute(() -> helper.assertTrue(stand.isBlockBarrage(),
                    "The seal still blocked the barrage after 100 ticks")).thenSucceed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_overwrite_recovery", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void barrageRecoveryResumesOnlyUnprocessedBlocks(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskOwRecovery");
            var stand = fixture.stand();
            BlockPos first = prepareLine(helper, fixture, true);
            var dirt = trackDirt(helper, fixture, first);
            var subject = new SubjectRef.Stand(fixture.level.dimension().location(), fixture.owner.getUUID(),
                    TuskAddon.id("tusk"), OptionalInt.of(0), Optional.of(stand.getUUID()), Optional.empty());
            helper.assertTrue(registration(helper).provider().plan(request(fixture, RECOVERY, subject)) instanceof Refusal
                            && !stand.isBlockBarrage() && fixture.level.getBlockState(first).is(Blocks.DIRT),
                    "An idle ACT4 must refuse recovery without changing its target");
            helper.runAfterDelay(2, () -> TuskAct4NailGameTests.fire(helper, fixture, Act2Nails.FULL_CHARGE, true, nail -> {
                helper.startSequence().thenWaitUntil(() ->
                        helper.assertTrue(nail.isRemoved() && fixture.level.isEmptyBlock(first),
                                "Waiting for the first block barrage strike")
                ).thenExecute(() -> interruptBarrage(helper, fixture, subject, first, dirt));
            }));
        });
    }

    private static void interruptBarrage(GameTestHelper helper, TuskFixture fixture, SubjectRef.Stand subject,
                                         BlockPos first, List<ItemEntity> dirt) {
        var stand = fixture.stand();
        helper.assertTrue(stand.isBlockBarrage() && stand.getCurStandAction() instanceof TuskBlockBarrageAbility.BlockAction,
                "The paid shot did not start ACT4's block barrage");
        var action = (TuskBlockBarrageAbility.BlockAction) stand.getCurStandAction();
        var generation = action.generation();
        float tick = action.getPhaseTick();
        var request = request(fixture, RECOVERY, subject);
        var preview = plan(helper, request);
        helper.assertTrue(action.getPhase() == ActionPhase.PERFORM && action.remainingCells() == 29
                        && drops(dirt) == 1,
                "Preview must leave the remaining queue and the first drop intact");
        var interruption = apply(helper, request, preview);
        helper.assertTrue(registration(helper).provider().apply(context(request, preview), preview) instanceof Refusal,
                "A second write took over an existing recovery");
        helper.assertTrue(action.getPhase() == ActionPhase.RECOVERY && action.remainingCells() == 29
                        && fixture.level.isEmptyBlock(first) && TuskAddon.state(fixture.owner).getNailCount() == 9,
                "Recovery must stop the live barrage without restoring the first block or the nail");
        // Exercise sideways ejection when the glass replaces the broken block. Seed only this drop.
        var firstDrop = dirt.getFirst();
        firstDrop.setPos(Vec3.atCenterOf(first).add(0.24, -0.125, 0));
        firstDrop.getRandom().setSeed(0L);
        // A reset to the original path would hit this replacement before reaching the second cell.
        fixture.level.setBlockAndUpdate(first, Blocks.GLASS.defaultBlockState());
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(stand.getCurStandAction() == action && action.getPhase() == ActionPhase.RECOVERY
                            && fixture.level.getBlockState(first.south()).is(Blocks.DIRT) && drops(dirt) == 1,
                    "The barrage kept striking during recovery");
            interruption.undo(helper, RestoreOutcome.RESTORED);
            helper.assertTrue(stand.getCurStandAction() == action && generation.equals(action.generation())
                            && action.getPhase() == ActionPhase.PERFORM && action.getPhaseTick() == tick
                            && action.remainingCells() == 29 && fixture.level.getBlockState(first).is(Blocks.GLASS),
                    "Undo did not resume the original action at the next unprocessed cell");
            helper.startSequence().thenWaitUntil(() ->
                    helper.assertTrue(fixture.level.isEmptyBlock(first.south()), "Waiting for the resumed strike")
            ).thenExecute(() -> {
                helper.assertTrue(action.remainingCells() == 28 && fixture.level.getBlockState(first).is(Blocks.GLASS)
                                && drops(dirt) == 2,
                        "The resumed strike replayed a block or issued a duplicate drop");
                var next = request(fixture, RECOVERY, subject);
                var terminal = apply(helper, next, plan(helper, next));
                helper.runAfterDelay(12, () -> {
                    terminal.undo(helper, RestoreOutcome.FINISHED);
                    helper.assertTrue(stand.getCurStandAction() == null && !stand.isNailAssaultBusy()
                                    && fixture.level.getBlockState(first).is(Blocks.GLASS)
                                    && fixture.level.isEmptyBlock(first.south())
                                    && fixture.level.getBlockState(first.south(2)).is(Blocks.DIRT)
                                    && drops(dirt) == 2 && TuskAddon.state(fixture.owner).getNailCount() == 9,
                            "Undo after completion replayed the barrage, its drops or payment");
                    helper.succeed();
                });
            });
        });
    }

    private static BlockPos prepareLine(GameTestHelper helper, TuskFixture fixture, boolean withDrops) {
        var level = fixture.level;
        var breaking = level.getGameRules().getRule(ModGamerules.BREAK_BLOCKS);
        boolean previous = breaking.get();
        TuskAct4NailGameTests.onFinish(helper, () -> breaking.set(previous, level.getServer()));
        breaking.set(true, level.getServer());
        BlockPos first = fixture.owner.blockPosition().above().south(6);
        if (withDrops) {
            var drops = level.getGameRules().getRule(GameRules.RULE_DOBLOCKDROPS);
            boolean before = drops.get();
            TuskAct4NailGameTests.onFinish(helper, () -> drops.set(before, level.getServer()));
            drops.set(true, level.getServer());
        }
        for (int i = 0; i < 4; i++) {
            BlockPos pos = first.south(i);
            var saved = level.getBlockState(pos);
            TuskAct4NailGameTests.onFinish(helper, () -> level.setBlockAndUpdate(pos, saved));
            var block = i == 3 ? Blocks.BEDROCK : withDrops ? Blocks.DIRT : Blocks.STONE;
            level.setBlockAndUpdate(pos, block.defaultBlockState());
        }
        TuskAct4NailGameTests.onFinish(helper, () -> level.getEntities(TuskAddon.NAIL_HOLE_ENTITY.get(),
                hole -> hole.ownedBy(fixture.owner)).forEach(NailHoleEntity::discard));
        TuskNailGameTests.click(fixture, "tusk_nail_mode");
        return first;
    }

    private static List<ItemEntity> trackDirt(GameTestHelper helper, TuskFixture fixture, BlockPos first) {
        // Match the three dirt cells at spawn. Glass can push a drop well outside the line before undo.
        var line = new AABB(first).expandTowards(0, 0, 2);
        var dirt = new ArrayList<ItemEntity>();
        Consumer<EntityJoinLevelEvent> capture = event -> {
            if (event.getLevel() == fixture.level && event.getEntity() instanceof ItemEntity drop
                    && drop.getItem().is(Items.DIRT) && line.contains(drop.position())) {
                dirt.add(drop);
            }
        };
        NeoForge.EVENT_BUS.addListener(capture);
        TuskAct4NailGameTests.onFinish(helper, () -> {
            NeoForge.EVENT_BUS.unregister(capture);
            dirt.forEach(ItemEntity::discard);
        });
        return dirt;
    }

    private static int drops(List<ItemEntity> dirt) {
        return dirt.stream().filter(ItemEntity::isAlive).mapToInt(drop -> drop.getItem().getCount()).sum();
    }

    private static OverwriteProviders.Registration registration(GameTestHelper helper) {
        var registration = OverwriteProviders.snapshot().find(HANDLER);
        helper.assertTrue(registration.isPresent(), "Common setup did not register " + HANDLER);
        return registration.orElseThrow();
    }

    private static WriteRequest sealRequest(TuskFixture fixture, NailEntity nail) {
        return request(fixture, SEAL, new SubjectRef.Entity(SubjectRef.Kind.PROJECTILE,
                fixture.level.dimension().location(), nail.getUUID()));
    }

    private static WriteRequest request(TuskFixture fixture, ResourceLocation operation, SubjectRef subject) {
        var route = switch (subject.kind()) {
            case PROJECTILE -> WriteRequest.Route.CROSSHAIR;
            case STAND -> WriteRequest.Route.STAND;
            default -> WriteRequest.Route.MARK;
        };
        return new WriteRequest(fixture.level, fixture.owner, fixture.level.getGameTime(), operation,
                HANDLER, subject, route, EMPTY, BASE, WriteRequest.Evidence.NONE);
    }

    private static WritePlan.Ready plan(GameTestHelper helper, WriteRequest request) {
        var result = registration(helper).provider().plan(request);
        helper.assertTrue(result instanceof WritePlan.Ready, "Could not plan " + request.operationId() + ": " + result);
        var plan = (WritePlan.Ready) result;
        helper.assertTrue(plan.durationTicks() == (request.operationId().equals(RECOVERY) ? 0 : 100)
                        && plan.participants().size() == 1 && !plan.participants().getFirst().generation().isBlank(),
                "Incorrect duration or missing native generation for " + request.operationId());
        return plan;
    }

    private static ApplyContext context(WriteRequest request, WritePlan.Ready plan) {
        var deadline = plan.durationTicks() == 0 ? OptionalLong.empty()
                : OptionalLong.of(request.gameTime() + plan.durationTicks());
        return new ApplyContext(request, UUID.randomUUID(), request.gameTime(), deadline, Optional.empty());
    }

    private static Applied apply(GameTestHelper helper, WriteRequest request, WritePlan.Ready plan) {
        var context = context(request, plan);
        var result = registration(helper).provider().apply(context, plan);
        helper.assertTrue(result instanceof Receipt, "Could not apply " + request.operationId() + ": " + result);
        var receipt = (Receipt) result;
        return new Applied(context, plan, new Receipt(receipt.version(), receipt.data()));
    }

    private record Applied(ApplyContext context, WritePlan.Ready plan, Receipt receipt) {
        void undo(GameTestHelper helper, RestoreOutcome expected) {
            var actual = restore(helper, RestoreContext.Reason.MANUAL);
            helper.assertTrue(actual == expected, "Expected " + expected + " for " + context.request().operationId()
                    + " undo, got " + actual);
        }

        void expire(GameTestHelper helper) {
            helper.assertTrue(helper.getLevel().getGameTime() >= context.expiresAt().orElseThrow(),
                    "The server has not reached the overwrite deadline");
            var outcome = restore(helper, RestoreContext.Reason.EXPIRED);
            helper.assertTrue(outcome == RestoreOutcome.FINISHED,
                    "Expiry failed for " + context.request().operationId() + ": " + outcome);
        }

        private RestoreOutcome restore(GameTestHelper helper, RestoreContext.Reason reason) {
            var request = context.request();
            var restore = new RestoreContext(request.server(), context.recordId(), request.writer().getUUID(),
                    request.operationId(), HANDLER, plan.effective(), plan.participants(), plan.dependency(),
                    context.gameTime(), context.expiresAt(), context.realmSession(), request.level().getGameTime(),
                    reason == RestoreContext.Reason.MANUAL ? Optional.of(request.writer()) : Optional.empty(), reason);
            return registration(helper).provider().restore(restore, receipt);
        }
    }
}
