package rotp.addons.chocolatedisco;

import static rotp.addons.chocolatedisco.ChocolateDiscoAddon.CHOCOLATE_DISCO;
import static rotp.addons.chocolatedisco.ChocolateDiscoAddon.MOD_ID;
import static rotp.addons.chocolatedisco.OverwriteTest.*;

import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef.Kind;
import rotp.core.api.overwrite.TierView;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.api.overwrite.WriteRequest.Related;
import rotp.core.api.overwrite.WriteRequest.Route;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class GridOverwriteGameTests {
    private static final String EXPAND = "choco_grid_expand";
    private static final String SCRAMBLE = "choco_grid_scramble";
    private static final String FIELD = "spatial_grid_override";
    private static final TierView PEAK = new TierView(Set.of(), Map.of("expansion", 4D, "duration_ticks", 2400D),
            Map.of("transfer", true), false);

    private GridOverwriteGameTests() {}

    private static DiscoGrid summon(GameTestHelper test, ServerPlayer user) {
        // O14 lies at (0, 13) inside the fourteen-block test floor.
        user.moveTo(test.absoluteVec(new Vec3(7.5, 2, 0.5)), 0, 0);
        var power = PowerClass.STAND.attachGet(user);
        power.setStand(CHOCOLATE_DISCO.get());
        power.setStamina(power.getMaxStamina());
        test.assertTrue(CHOCOLATE_DISCO.get().summon(user, power), "Grid did not summon");
        return DiscoView.grid(user);
    }

    private static Snowball shot(GameTestHelper test, DiscoGrid grid, int cell) {
        Vec3 pos = grid.above(cell);
        var shot = new Snowball(test.getLevel(), pos.x, pos.y, pos.z);
        shot.setDeltaMovement(0, 0, -1.6);
        test.assertTrue(test.getLevel().addFreshEntity(shot), "Could not spawn the incoming shot");
        return shot;
    }

    private static GridPayload roundTrip(DiscoGrid grid) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            GridPayload.CODEC.encode(buf, grid.snapshot());
            return GridPayload.CODEC.decode(buf);
        } finally {
            buf.release();
        }
    }

    private static boolean refused(WriteRequest request, Refusal.Code code) {
        return provider("grid").plan(request) instanceof Refusal refusal && refusal.code() == code;
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void expandedGridSyncsLastCellAndKeepsEconomy(GameTestHelper test) {
        var user = writer(test);
        try {
            var self = subject(Kind.SELF, user);
            var normal = request(user, "grid", EXPAND, self, "expand", 0, Map.of(), base(), Route.SELF);
            test.assertTrue(refused(normal, Refusal.Code.NOT_OWNED) && DiscoView.grid(user) == null,
                    "Expansion created an unowned grid");
            var grid = summon(test, user);
            var first = apply(normal);
            test.assertTrue(grid.width() == 13 && grid.rows() == 12 && grid.heights().length == 156
                    && grid.writes.get("expand").until() == normal.gameTime() + 1200, "Base expansion lost M12");
            test.assertTrue(first.restore() == RestoreOutcome.RESTORED && grid.heights().length == 110,
                    "Undo kept the expanded surface");
            var economy = apply(request(user, "grid", EXPAND, self, "economy", 0, Map.of(), base(), Route.SELF));
            var large = apply(request(user, "grid", EXPAND, self, "expand", 0, Map.of(), PEAK, Route.SELF));
            test.assertTrue(grid.width() == 15 && grid.rows() == 14 && grid.heights().length == 210
                    && grid.cellAt(grid.cellPos(209)) == 209, "Expanded surface or inverse mapping lost O14");
            user.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atBottomCenterOf(grid.cellPos(209).above()));
            grid.aimCell(true);
            var incoming = shot(test, grid, 208);
            grid.tick();
            var packet = roundTrip(grid);
            test.assertTrue(packet.width() == 15 && packet.rows() == 14 && packet.cell() == 209
                    && packet.source() == 208 && packet.destination() == 209 && incoming.position().equals(grid.above(209)),
                    "The selected cell, shot or signed payload missed O14");
            test.assertTrue(large.restore() == RestoreOutcome.RESTORED && grid.width() == 11 && grid.rows() == 10
                    && grid.heights().length == 110 && grid.selectedCell() == 5 && grid.warpCost(15) == 7.5F,
                    "Shrinking left an invalid selection or erased economy");
            packet = roundTrip(grid);
            test.assertTrue(packet.source() == -1 && packet.destination() == -1
                    && economy.restore() == RestoreOutcome.RESTORED && grid.warpCost(15) == 15,
                    "Undo retained a stale flash or the discounted cost");
        } finally {
            user.discard();
        }
        test.succeed();
    }

    private static WriteRequest later(WriteRequest req, int ticks) {
        return new WriteRequest(req.level(), req.writer(), req.gameTime() + ticks, req.operationId(), req.handlerId(),
                req.target(), req.route(), req.parameters(), req.tier(), req.evidence());
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void peakTransferKeepsCooldownAfterUndo(GameTestHelper test) {
        var user = writer(test);
        try {
            var grid = summon(test, user);
            var mob = test.spawnWithNoFreeWill(EntityType.PIG, 6, 2, 4);
            Vec3 start = mob.position();
            BlockPos dest = grid.cellPos(71);
            var inputs = Map.<String, WriteRequest.Input>of("mob", new Related(subject(Kind.MOB, mob)),
                    "destination", new Related(point(test.getLevel(), dest)));
            var self = subject(Kind.SELF, user);
            var denied = request(user, "grid", EXPAND, self, "transfer", 0, inputs, base(), Route.SELF);
            test.assertTrue(refused(denied, Refusal.Code.PART_REQUIRED) && mob.position().equals(start)
                    && grid.flashCell() == -1, "Base tier moved a mob");
            var transfer = request(user, "grid", EXPAND, self, "transfer", 0, inputs, PEAK, Route.SELF);
            var applied = apply(transfer);
            test.assertTrue(mob.position().equals(Vec3.atBottomCenterOf(dest.above()))
                    && grid.sourceCell() == grid.cellAt(BlockPos.containing(start)) && grid.flashCell() == 71,
                    "The named mob did not move between the selected cells");
            test.assertTrue(applied.restore() == RestoreOutcome.RESTORED && mob.position().equals(start)
                    && refused(later(transfer, 299), Refusal.Code.LIMIT_REACHED)
                    && ready(later(transfer, 300)).participants().size() == 2, "Manual undo changed the 15 s cooldown");
        } finally {
            user.discard();
        }
        test.succeed();
    }

    private static Map<String, WriteRequest.Input> transfer(GameTestHelper test, Mob mob, BlockPos dest) {
        return Map.of("mob", new Related(subject(Kind.MOB, mob)), "destination", new Related(point(test.getLevel(), dest)));
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void theTransferCooldownOutlivesDeath(GameTestHelper test) {
        var user = writer(test);
        var reborn = new FakePlayer(test.getLevel(), user.getGameProfile());
        try {
            var grid = summon(test, user);
            var mob = test.spawnWithNoFreeWill(EntityType.PIG, 6, 2, 4);
            var transfer = request(user, "grid", EXPAND, subject(Kind.SELF, user), "transfer", 0,
                    transfer(test, mob, grid.cellPos(71)), PEAK, Route.SELF);
            apply(transfer);
            test.assertTrue(refused(later(transfer, 299), Refusal.Code.LIMIT_REACHED), "Fixture: no cooldown after a transfer");
            NeoForge.EVENT_BUS.post(new PlayerEvent.Clone(reborn, user, true));
            test.assertTrue(reborn.getExistingData(ChocolateDiscoAddon.NEXT_TRANSFER).orElse(0L) == transfer.gameTime() + 300,
                    "Death cleared the 15 s transfer cooldown");
        } finally {
            reborn.discard();
            user.discard();
        }
        test.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void aFlashStaysOnItsBlocksWhileTheBoardFollows(GameTestHelper test) {
        var user = writer(test);
        try {
            var grid = summon(test, user);
            int width = grid.width();
            BlockPos from = grid.cellPos(width + 2);
            BlockPos to = grid.cellPos(2 * width + 3);
            grid.flash(width + 2, 2 * width + 3);
            BlockPos origin = grid.origin();
            user.setPos(user.position().add(Vec3.atLowerCornerOf(grid.facing().getClockWise().getNormal())));
            grid.tick();
            test.assertTrue(!grid.origin().equals(origin), "Fixture: the board did not follow its wearer");
            test.assertTrue(grid.sourceCell() >= 0 && grid.flashCell() >= 0 && grid.cellPos(grid.sourceCell()).equals(from)
                    && grid.cellPos(grid.flashCell()).equals(to), "A transfer flash slid with the board off its blocks");
        } finally {
            user.discard();
        }
        test.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void transferLeavesRidersAndMountsAlone(GameTestHelper test) {
        var user = writer(test);
        try {
            var grid = summon(test, user);
            var self = subject(Kind.SELF, user);
            var mob = test.spawnWithNoFreeWill(EntityType.PIG, 6, 2, 4);
            var rider = test.spawnWithNoFreeWill(EntityType.CHICKEN, 6, 2, 4);
            Vec3 start = mob.position();
            BlockPos dest = grid.cellPos(71);
            test.assertTrue(rider.startRiding(mob, true), "Could not seat the rider");
            for (Mob body : List.of(mob, rider)) {
                var moved = request(user, "grid", EXPAND, self, "transfer", 0, transfer(test, body, dest), PEAK, Route.SELF);
                test.assertTrue(refused(moved, Refusal.Code.WRONG_TARGET), "A mount or its rider was transferred");
            }
            rider.stopRiding();
            var applied = apply(request(user, "grid", EXPAND, self, "transfer", 0, transfer(test, mob, dest), PEAK, Route.SELF));
            Vec3 exit = Vec3.atBottomCenterOf(dest.above());
            test.assertTrue(mob.position().equals(exit), "The unridden mob did not move");
            test.assertTrue(rider.startRiding(mob, true) && applied.restore() == RestoreOutcome.CONFLICT
                    && mob.position().equals(exit), "Undo carried a new rider back unchecked");
            rider.stopRiding();
            test.assertTrue(applied.restore() == RestoreOutcome.RESTORED && mob.position().equals(start),
                    "Undo stayed blocked after the rider left");
        } finally {
            user.discard();
        }
        test.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void transferNeedsFootingUnderTheMob(GameTestHelper test) {
        var user = writer(test);
        try {
            var grid = summon(test, user);
            var self = subject(Kind.SELF, user);
            var mob = test.spawnWithNoFreeWill(EntityType.CHICKEN, 6, 2, 4);
            Vec3 start = mob.position();
            BlockPos hatch = grid.cellPos(71).above();
            test.getLevel().setBlockAndUpdate(hatch, Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.OPEN, true));
            var onHatch = request(user, "grid", EXPAND, self, "transfer", 0, transfer(test, mob, hatch), PEAK, Route.SELF);
            test.assertTrue(refused(onHatch, Refusal.Code.POSITION_UNSAFE) && mob.position().equals(start),
                    "A chicken was set on the thin edge of an open trapdoor");
            test.getLevel().setBlockAndUpdate(hatch, Blocks.OAK_TRAPDOOR.defaultBlockState());
            test.assertTrue(ready(onHatch).participants().size() == 2, "A closed trapdoor was refused as footing");
        } finally {
            user.discard();
        }
        test.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void undoReleasesPresentGridsWhileAUserIsAway(GameTestHelper test) {
        var first = writer(test);
        var second = writer(test);
        try {
            var near = summon(test, first);
            var away = summon(test, second);
            var area = point(test.getLevel(), first.blockPosition().below());
            var suppress = apply(request(first, "grid", FIELD, area, "suppress", 0, Map.of(), base(), Route.WORLD));
            test.assertTrue(suppress.restoreContext().participants().size() == 2 && near.suppressed() && away.suppressed(),
                    "The field missed a grid in range");
            second.discard();
            test.assertTrue(suppress.restore() == RestoreOutcome.UNAVAILABLE && !near.suppressed() && near.acceptsInput(),
                    "An absent user kept the field on the present grid");
        } finally {
            first.discard();
            second.discard();
        }
        test.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void playerWritesUseOnlyTheSelectedGrid(GameTestHelper test) {
        var caster = writer(test);
        var user = writer(test);
        try {
            var own = summon(test, caster);
            var other = subject(Kind.PLAYER, user);
            var expand = request(caster, "grid", EXPAND, other, "expand", 0, Map.of(), base(), Route.MARK);
            test.assertTrue(refused(expand, Refusal.Code.NOT_OWNED) && DiscoView.grid(user) == null,
                    "A missing grid fell back to the writer's grid");
            var grid = summon(test, user);
            var alias = request(caster, "grid", EXPAND, subject(Kind.SELF, user), "expand", 0, Map.of(), base(), Route.MARK);
            test.assertTrue(refused(alias, Refusal.Code.WRONG_TARGET), "Another player was treated as self");
            var expanded = apply(expand);
            var economy = apply(request(caster, "grid", EXPAND, other, "economy", 0, Map.of(), base(), Route.CONTACT));
            test.assertTrue(expanded.restoreContext().participants().getFirst().subject().equals(other)
                    && grid.width() == 13 && grid.warpCost(15) == 7.5F && own.width() == 11 && own.warpCost(15) == 15,
                    "The selected player's grid did not receive both benefits exclusively");
            test.assertTrue(expanded.restore() == RestoreOutcome.RESTORED && economy.restore() == RestoreOutcome.RESTORED
                    && grid.width() == 11 && grid.warpCost(15) == 15, "Player grid benefits survived undo");

            var mob = test.spawnWithNoFreeWill(EntityType.PIG, 6, 2, 4);
            Vec3 start = mob.position();
            BlockPos dest = grid.cellPos(71);
            var body = subject(Kind.MOB, mob);
            var inputs = Map.<String, WriteRequest.Input>of("mob", new Related(body),
                    "destination", new Related(point(test.getLevel(), dest)));
            var transfer = request(caster, "grid", EXPAND, other, "transfer", 0, inputs, PEAK, Route.MARK);
            var plan = ready(transfer);
            test.assertTrue(plan.price().intent() == OperationSchema.Intent.BENEFICIAL
                    && plan.participants().getFirst().subject().equals(other)
                    && plan.participants().getLast().subject().equals(body), "Transfer changed intent or participants");
            var moved = apply(transfer);
            test.assertTrue(mob.position().equals(Vec3.atBottomCenterOf(dest.above())) && grid.flashCell() == 71
                    && own.flashCell() == -1, "Transfer used the wrong grid or destination");
            test.assertTrue(moved.restore() == RestoreOutcome.RESTORED && mob.position().equals(start)
                    && refused(later(transfer, 299), Refusal.Code.LIMIT_REACHED)
                    && ready(request(caster, "grid", EXPAND, subject(Kind.SELF, caster), "transfer", 0,
                            inputs, PEAK, Route.SELF)).participants().size() == 2, "Transfer cooldown followed the writer");
        } finally {
            user.discard();
            caster.discard();
        }
        test.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void rightEyeLocksAndScramblesForFortyFiveSeconds(GameTestHelper test) {
        var caster = writer(test);
        var user = writer(test);
        try {
            var grid = summon(test, user);
            var other = subject(Kind.PLAYER, user);
            var eye = new TierView(Set.of(), Map.of("duration_ticks", 900D, "lock_ticks", 900D), Map.of(), false);
            var own = request(user, "grid", SCRAMBLE, other, "lock", 0, Map.of(), eye, Route.MARK);
            test.assertTrue(refused(own, Refusal.Code.WRONG_TARGET) && grid.acceptsInput(), "Self-lock was accepted");
            var lock = apply(request(caster, "grid", SCRAMBLE, other, "lock", 0, Map.of(), eye, Route.MARK));
            grid.toggleAnchor();
            test.assertTrue(grid.writes.get("lock").until() == lock.context().gameTime() + 900
                    && !grid.anchored() && !grid.acceptsInput(), "Right Eye did not lock the input for 900 ticks");
            test.assertTrue(lock.restore() == RestoreOutcome.RESTORED && grid.acceptsInput(), "Lock persisted");
            grid.toggleAnchor();
            test.assertTrue(grid.anchored(), "Input stayed blocked after undo");
            var mix = apply(request(caster, "grid", SCRAMBLE, other, "scramble", 0, Map.of(), eye, Route.MARK));
            int selected = grid.selectedCell();
            var redirected = shot(test, grid, 5);
            grid.tick();
            test.assertTrue(grid.writes.get("scramble").until() == mix.context().gameTime() + 900
                    && grid.selectedCell() == selected && grid.flashCell() != selected
                    && grid.cellAt(redirected.blockPosition()) == grid.flashCell() && DiscoGrid.redirected(redirected),
                    "Right Eye did not scramble the actual exit for 900 ticks");
            test.assertTrue(mix.restore() == RestoreOutcome.RESTORED, "Scramble undo failed");
            var ordinary = shot(test, grid, 5);
            grid.tick();
            test.assertTrue(ordinary.position().equals(grid.above(selected)), "Scramble outlived its receipt");
        } finally {
            user.discard();
            caster.discard();
        }
        test.succeed();
    }

    private static WriteRequest destination(ServerPlayer user, String op, String mode, BlockPos ground) {
        var level = user.serverLevel();
        return request(user, "grid", op, point(level, user.blockPosition().below()), mode, 0,
                Map.of("destination", new Related(point(level, ground))), base(), Route.WORLD);
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void spatialOverrideSuppressesThenRedirectsShots(GameTestHelper test) {
        var user = writer(test);
        try {
            var grid = summon(test, user);
            var far = destination(user, FIELD, "redirect", grid.cellPos(104));
            test.assertTrue(refused(far, Refusal.Code.OUT_OF_REACH) && !grid.writes.has("redirect"),
                    "Out-of-range redirect left a field behind");
            var area = point(test.getLevel(), user.blockPosition().below());
            var suppress = apply(request(user, "grid", FIELD, area, "suppress", 0, Map.of(), base(), Route.WORLD));
            var waiting = shot(test, grid, 5);
            Vec3 start = waiting.position();
            grid.tick();
            test.assertTrue(roundTrip(grid).suppressed() && !grid.acceptsInput()
                    && waiting.position().equals(start) && !DiscoGrid.redirected(waiting), "Suppressed grid intercepted");
            test.assertTrue(suppress.restore() == RestoreOutcome.RESTORED && !roundTrip(grid).suppressed()
                    && grid.acceptsInput(), "Suppression did not lift");
            var redirect = apply(destination(user, FIELD, "redirect", grid.cellPos(49)));
            grid.tick();
            test.assertTrue(waiting.position().equals(grid.above(49)) && grid.flashCell() == 49
                    && DiscoGrid.redirected(waiting), "Incoming shot missed the ground override");
            test.assertTrue(redirect.restore() == RestoreOutcome.RESTORED, "Redirect undo failed");
            var normal = shot(test, grid, 5);
            grid.tick();
            test.assertTrue(normal.position().equals(grid.above(grid.selectedCell())), "Field outlived undo");
        } finally {
            user.discard();
        }
        test.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void pendingDumpChangesOnlyOneSuccessfulVolley(GameTestHelper test) {
        var user = writer(test);
        try {
            var grid = summon(test, user);
            var dump = destination(user, "dump_destination", "", grid.cellPos(49));
            test.assertTrue(refused(dump, Refusal.Code.TARGET_LOST) && grid.writes.pending() == null,
                    "A write armed a dump without a pending volley");
            grid.deflect();
            var pending = grid.writes.pending();
            var first = apply(dump);
            test.assertTrue(first.restore() == RestoreOutcome.RESTORED && pending.equals(grid.writes.pending())
                    && !grid.writes.has("dump"), "Undo removed the underlying deflection");
            var once = apply(dump);
            grid.tick();
            test.assertTrue(pending.equals(grid.writes.pending()), "An empty pass consumed the volley");
            var a = shot(test, grid, 5);
            var b = shot(test, grid, 6);
            a.tickCount = 7;
            b.tickCount = 11;
            grid.tick();
            Vec3 exit = grid.above(49);
            test.assertTrue(a.position().equals(exit) && b.position().equals(exit) && a.tickCount == 7 && b.tickCount == 11
                    && !a.isRemoved() && !b.isRemoved(), "Dump split the volley or replaced its shots");
            test.assertTrue(grid.writes.pending() == null && once.restore() == RestoreOutcome.FINISHED,
                    "Consumed dump remained undoable");
            var next = shot(test, grid, 5);
            grid.tick();
            test.assertTrue(next.position().equals(grid.above(grid.selectedCell())), "The next volley inherited the dump");
        } finally {
            user.discard();
        }
        test.succeed();
    }
}
