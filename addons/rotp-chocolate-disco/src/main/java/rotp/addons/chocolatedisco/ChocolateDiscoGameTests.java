package rotp.addons.chocolatedisco;

import static rotp.addons.chocolatedisco.ChocolateDiscoAddon.*;

import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandControlType;

@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class ChocolateDiscoGameTests {
    private ChocolateDiscoGameTests() {}

    record Board(ServerLevel level, LivingEntity user, StandPower power, DiscoGrid grid) {
        void click(String key) {
            power.getAbility(key).onClick(level, user, null);
        }

        Snowball shot(int cell) {
            Vec3 start = grid.above(cell);
            Snowball shot = new Snowball(level, start.x, start.y, start.z);
            shot.setDeltaMovement(0, 0, -1.6);
            level.addFreshEntity(shot);
            return shot;
        }
    }

    static Board board(GameTestHelper test) {
        var user = test.spawnWithNoFreeWill(EntityType.VILLAGER, 6, 2, 2);
        // Removing goals leaves LookControl ticking, which levels the scripted aim during a hold.
        user.setNoAi(true);
        user.setYRot(0);
        user.setYHeadRot(0);
        user.setXRot(0);
        StandPower power = PowerClass.STAND.attachGet(user);
        power.setStand(CHOCOLATE_DISCO.get());
        power.setStamina(power.getMaxStamina());
        test.assertTrue(CHOCOLATE_DISCO.get().summon(user, power), "Cannot summon the bracer");
        DiscoGrid grid = DiscoView.grid(user);
        test.assertTrue(grid != null && grid.origin() != null, "Missing server grid");
        return new Board(test.getLevel(), user, power, grid);
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void summonProjectsAtFeetAndRecallRemovesGrid(GameTestHelper test) {
        Board b = board(test);
        test.runAfterDelay(2, () -> {
            var type = b.power.getPowerType();
            var stats = type.getStandStats();
            test.assertTrue(type.getStandControlType() == StandControlType.PHENOMENON
                    && !type.canBeManuallyControlled() && !type.usesDistanceStrengthDecay(), "Wrong control topology");
            test.assertTrue(stats.getBasePower() == 0 && stats.getBaseAttackSpeed() == 10 && stats.rangeMax() == 20
                    && stats.getBaseDurability() == 11 && stats.getBasePrecision() == 14, "Wrong Stand stats");
            for (String name : List.of(SELECT, TRACK, ANCHOR, DROP, DEFLECT)) {
                var action = b.power.getAbility(name);
                test.assertTrue(action != null && action.getTranslationKey().equals(MOD_ID + ".ability." + name),
                        "Missing action or wrong resource namespace: " + name);
            }
            test.assertTrue(b.grid.cellAt(b.user.blockPosition()) == 5 && b.grid.heights().length == 110,
                    "F1 must include the wearer");
            test.assertTrue(b.grid.cellAt(b.grid.cellPos(109)) == 109
                    && b.grid.cellAt(b.grid.cellPos(109).south()) == -1, "K10 boundary");
            test.assertTrue(b.user.hasData(GRID_DATA), "Summon did not attach the grid");
            b.click(ANCHOR);
            GridPayload state = b.grid.snapshot();
            FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                GridPayload.CODEC.encode(buffer, state);
                GridPayload received = GridPayload.CODEC.decode(buffer);
                test.assertTrue(received.equals(state) && received.anchored() && received.selecting()
                        && received.pressTime() == b.level.getGameTime() && received.trackedId() == -1
                        && b.user.getData(GRID_DATA).anchored, "Grid payload lost the anchor or bracer phase");
            }
            finally {
                buffer.release();
            }
            type.unsummon(b.user, b.power);
            test.assertTrue(!b.user.hasData(GRID_DATA), "Recall retained the board attachment");
            test.assertTrue(b.power.userStandEffects.getEffectOfType(GRID.get()).isEmpty(), "Recall left a grid");
            test.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void heldSelectionFollowsAimThenReleases(GameTestHelper test) {
        Board b = board(test);
        b.user.setXRot((float) Math.toDegrees(Math.atan(b.user.getEyeHeight() / 4.0)));
        HeldInput held = b.power.getAbility(SELECT).onKeyPress(b.level, b.user, null,
                InputMethod.HOLD, 0, BufferingState.clickOnly());
        test.assertTrue(held != null && b.grid.selectedCell() == 49 && b.grid.selecting(), "Press missed F5");
        b.user.setXRot((float) Math.toDegrees(Math.atan(b.user.getEyeHeight() / 6.0)));
        test.runAfterDelay(6, () -> {
            test.assertTrue(b.grid.selectedCell() == 71, "Held input did not follow F7");
            held.onKeyRelease(b.user);
            b.user.setXRot(80);
        });
        test.runAfterDelay(20, () -> {
            test.assertTrue(!b.grid.selecting() && b.grid.selectedCell() == 71, "Release kept following aim");
            test.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void sweepingOverSquaresSoundsOnlyAtPressAndRelease(GameTestHelper test) {
        Board b = board(test);
        List<Float> heard = new ArrayList<>();
        Consumer<PlayLevelSoundEvent.AtPosition> ear = event -> {
            if (event.getLevel() == b.level && event.getSound() != null && event.getSound().value() == SLOT.get()
                    && event.getPosition().distanceToSqr(b.user.position()) < 4) heard.add(event.getOriginalVolume());
        };
        NeoForge.EVENT_BUS.addListener(PlayLevelSoundEvent.AtPosition.class, ear);
        b.user.setXRot((float) Math.toDegrees(Math.atan(b.user.getEyeHeight() / 4.0)));
        HeldInput held = b.power.getAbility(SELECT).onKeyPress(b.level, b.user, null,
                InputMethod.HOLD, 0, BufferingState.clickOnly());
        test.assertTrue(held != null && b.grid.selectedCell() == 49 && heard.equals(List.of(0.8F)),
                "The press did not sound once: " + heard);
        // The aim moves on by one square every two ticks.
        for (int step = 1; step <= 3; step++) {
            float distance = 4.0F + step;
            test.runAfterDelay(3 + 2 * step, () ->
                    b.user.setXRot((float) Math.toDegrees(Math.atan(b.user.getEyeHeight() / distance))));
        }
        test.runAfterDelay(12, () -> {
            test.assertTrue(b.grid.selectedCell() == 82 && heard.size() == 1,
                    "Sweeping to square " + b.grid.selectedCell() + " sounded " + heard);
            held.onKeyRelease(b.user);
            test.assertTrue(heard.equals(List.of(0.8F, 0.8F)), "Letting go did not sound once: " + heard);
        });
        test.runAfterDelay(17, () -> {
            NeoForge.EVENT_BUS.unregister(ear);
            test.assertTrue(heard.size() == 2, "The selection went on sounding after the release: " + heard);
            test.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void theBoardFollowsTheWearersBodySize(GameTestHelper test) {
        Board b = board(test);
        double[] sizes = {0.5, 1, 2};
        int[] widths = {7, 11, 19};
        int[] rows = {6, 10, 17};
        for (int i = 0; i < sizes.length; i++) {
            b.user.getAttribute(Attributes.SCALE).setBaseValue(sizes[i]);
            b.grid.tick();
            BlockPos feet = b.user.blockPosition();
            test.assertTrue(b.grid.width() == widths[i] && b.grid.rows() == rows[i],
                    "Board at size " + sizes[i] + ": " + b.grid.width() + " x " + b.grid.rows());
            test.assertTrue(b.grid.cellAt(feet) == widths[i] / 2
                    && b.grid.cellAt(feet.relative(b.grid.facing(), rows[i] - 1)) >= 0
                    && b.grid.cellAt(feet.relative(b.grid.facing(), rows[i])) == -1,
                    "The wearer is not on the middle of the first row at size " + sizes[i]);
        }
        test.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void visibleMarkFollowsAndBreaksOnInvisibility(GameTestHelper test) {
        Board b = board(test);
        LivingEntity target = test.spawnWithNoFreeWill(EntityType.VILLAGER, 6, 2, 6);
        b.click(TRACK);
        test.assertTrue(b.grid.trackedId() == target.getId(), "Failed to mark the visible target");
        target.setPos(target.position().add(1, 0, 0));
        test.runAfterDelay(2, () -> {
            test.assertTrue(b.grid.selectedCell() == 48, "Mark did not move to E5");
            target.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 40));
        });
        test.runAfterDelay(5, () -> {
            test.assertTrue(b.grid.trackedId() == -1, "Hidden target still tracked");
            test.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void anchorSurvivesTurnAndReleasesOutsideRange(GameTestHelper test) {
        Board b = board(test);
        BlockPos origin = b.grid.origin();
        b.click(ANCHOR);
        b.user.setYRot(180);
        test.runAfterDelay(2, () -> {
            test.assertTrue(b.grid.anchored() && b.grid.origin().equals(origin)
                    && b.grid.facing() == Direction.SOUTH, "Turning moved the anchored grid");
            b.user.setPos(b.user.position().add(0, 16, 0));
            b.user.setNoGravity(true);
        });
        test.runAfterDelay(4, () -> {
            test.assertTrue(!b.grid.anchored() && b.grid.facing() == Direction.NORTH, "Anchor outlived its range");
            test.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void volleyPreservesSpeedAndChargesOnce(GameTestHelper test) {
        Board b = board(test);
        test.runAfterDelay(1, () -> {
            float before = b.power.getStamina();
            List<Snowball> shots = List.of(b.shot(5), b.shot(44), b.shot(109));
            b.grid.tick();
            for (Snowball shot : shots) {
                test.assertTrue(shot.position().distanceToSqr(b.grid.above(0)) < 0.001
                        && Math.abs(shot.getDeltaMovement().y + 1.6) < 0.001, "Wrong exit or speed");
            }
            b.grid.tick();
            if (!b.power.isStaminaInfinite()) {
                test.assertTrue(Math.abs(before - b.power.getStamina() - b.power.getStaminaCostShare(24)) < 0.01,
                        "A volley must cost at most 24 with no recapture");
            }
            LivingEntity victim = test.spawnWithNoFreeWill(EntityType.COW, 8, 2, 6);
            victim.invulnerableTime = 10;
            DiscoGrid.onImpact(new ProjectileImpactEvent(shots.getFirst(), new EntityHitResult(victim)));
            test.assertTrue(victim.invulnerableTime == 0, "A second redirected hit would be lost");
            test.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void aDeflectedVolleyChargesOnce(GameTestHelper test) {
        Board b = board(test);
        test.runAfterDelay(1, () -> {
            float before = b.power.getStamina();
            List<Snowball> shots = List.of(b.shot(5), b.shot(44), b.shot(60));
            b.click(DEFLECT);
            for (Snowball shot : shots) {
                test.assertTrue(shot.position().distanceToSqr(b.grid.above(109)) < 0.001, "Quick Deflect split the volley");
            }
            test.assertTrue(b.grid.writes.pending() == null, "The deflection outlived its volley");
            if (!b.power.isStaminaInfinite()) {
                test.assertTrue(Math.abs(before - b.power.getStamina() - b.power.getStaminaCostShare(10)) < 0.01,
                        "Quick Deflect must cost 10 for the volley, not 10 for each shot");
            }
            test.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void aSlowShotKeepsItsSpeed(GameTestHelper test) {
        Board b = board(test);
        test.runAfterDelay(1, () -> {
            Snowball shot = b.shot(44);
            shot.setDeltaMovement(0, 0, -0.5);
            b.grid.tick();
            test.assertTrue(shot.position().distanceToSqr(b.grid.above(0)) < 0.001
                    && shot.getDeltaMovement().distanceToSqr(new Vec3(0, -0.5, 0)) < 1.0E-8,
                    "A slow shot left the grid faster than it came in");
            test.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void aDroppedItemNeverWarpsIntoACeiling(GameTestHelper test) {
        Board b = board(test);
        test.runAfterDelay(1, () -> {
            BlockPos ceiling = BlockPos.containing(b.grid.above(0));
            b.level.setBlockAndUpdate(ceiling, Blocks.STONE.defaultBlockState());
            Vec3 feet = b.user.position();
            ItemEntity item = new ItemEntity(b.level, feet.x, feet.y, feet.z, new ItemStack(Items.APPLE));
            b.level.addFreshEntity(item);
            b.grid.tick();
            test.assertTrue(item.position().equals(feet) && !DiscoGrid.redirected(item),
                    "An item was moved into the block over its exit");
            b.level.removeBlock(ceiling, false);
            b.grid.tick();
            test.assertTrue(item.position().equals(b.grid.above(0)), "The item stayed after its exit cleared");
            test.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void aCreatureDropLandsClearOfItsFriends(GameTestHelper test) {
        Board b = board(test);
        test.runAfterDelay(1, () -> {
            var scoreboard = b.level.getScoreboard();
            var team = scoreboard.addPlayerTeam("cd" + b.user.getUUID().toString().substring(0, 8));
            try {
                // An enemy in the air over row 10. The hazard still falls onto that cell's floor.
                LivingEntity enemy = test.spawnWithNoFreeWill(EntityType.PIG, 6, 14, 11);
                enemy.setNoGravity(true);
                LivingEntity friend = test.spawnWithNoFreeWill(EntityType.VILLAGER, 7, 2, 10);
                scoreboard.addPlayerToTeam(b.user.getScoreboardName(), team);
                scoreboard.addPlayerToTeam(friend.getScoreboardName(), team);
                b.user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TNT, 2));
                b.grid.directMob(enemy, enemy, true, true);
                Vec3 exit = b.grid.above(b.grid.selectedCell());
                var dropped = b.level.getEntitiesOfClass(PrimedTnt.class, AABB.ofSize(exit, 3, 3, 3));
                dropped.forEach(PrimedTnt::discard);
                test.assertTrue(b.grid.selectedCell() == 104 && dropped.isEmpty()
                        && b.user.getMainHandItem().getCount() == 2, "TNT fell onto the floor beside a friend");
                friend.discard();
                b.grid.directMob(enemy, enemy, true, true);
                dropped = b.level.getEntitiesOfClass(PrimedTnt.class, AABB.ofSize(exit, 3, 3, 3));
                dropped.forEach(PrimedTnt::discard);
                test.assertTrue(dropped.size() == 1 && b.user.getMainHandItem().getCount() == 1,
                        "The drop stayed blocked once the floor was clear");
            } finally {
                scoreboard.removePlayerTeam(team);
            }
            test.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void occupiedCellDropsStraightDown(GameTestHelper test) {
        Board b = board(test);
        Vec3 exit = b.grid.above(b.grid.selectedCell());
        LivingEntity target = test.spawnWithNoFreeWill(EntityType.VILLAGER, 11, 2, 2);
        target.setPos(exit.add(0.2, -3, -0.15));
        Snowball shot = b.shot(5);
        b.grid.tick();
        test.assertTrue(shot.getY() >= exit.y && shot.getY() > target.getBoundingBox().maxY
                && shot.position().subtract(target.position()).horizontalDistanceSqr() < 1.0E-8
                && shot.getDeltaMovement().distanceToSqr(new Vec3(0, -1.6, 0)) < 1.0E-8,
                "A shot must fall vertically above the occupant at its incoming speed");
        shot.tick();
        test.assertTrue(shot.isRemoved(), "Shot passed through the real occupant");

        var illusion = EntityType.byString("rotp_spin:spin_illusion");
        test.assertTrue(!Boolean.getBoolean(MOD_ID + ".requireSpin") || illusion.isPresent(),
                "Missing Spin illusion for the occupied cell test");
        illusion.ifPresent(type -> {
            target.discard();
            var image = type.create(b.level);
            test.assertTrue(image instanceof LivingEntity && image.canBeHitByProjectile(),
                    "Expected a Spin image with a projectile hit box");
            // Leave room below the image to observe the shot before it hits the floor.
            image.setPos(exit.add(0.15, -2.4, 0));
            test.assertTrue(b.level.addFreshEntity(image), "Could not place the optical image");
            Snowball through = b.shot(5);
            through.setDeltaMovement(0, 0, -2.8);
            b.grid.tick();
            test.assertTrue(through.position().equals(exit), "An optical image moved the exit");
            through.tick();
            test.assertTrue(!through.isRemoved() && through.getY() < image.getY(), "Shot struck the optical image");
            through.tick();
            test.assertTrue(through.isRemoved(), "Shot passed through the floor");
        });
        test.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void deflectUsesFarCornerWithoutRetargeting(GameTestHelper test) {
        Board b = board(test);
        test.runAfterDelay(1, () -> {
            Snowball shot = b.shot(5);
            b.click(DEFLECT);
            test.assertTrue(b.grid.flashCell() == 109 && b.grid.selectedCell() == 0
                    && shot.position().distanceToSqr(b.grid.above(109)) < 0.001
                    && shot.getDeltaMovement().y < 0, "Quick Deflect did not dump at K10");
            test.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void droppedObjectsUseOnlyWearerTile(GameTestHelper test) {
        Board b = board(test);
        test.runAfterDelay(1, () -> {
            Vec3 feet = b.user.position();
            ItemEntity item = new ItemEntity(b.level, feet.x, feet.y, feet.z, new ItemStack(Items.APPLE));
            ItemEntity other = new ItemEntity(b.level, feet.x, feet.y, feet.z + 2, new ItemStack(Items.APPLE));
            PrimedTnt tnt = new PrimedTnt(b.level, feet.x, feet.y, feet.z, b.user);
            b.level.addFreshEntity(item);
            b.level.addFreshEntity(other);
            b.level.addFreshEntity(tnt);
            b.grid.tick();
            boolean valid = item.position().equals(b.grid.above(0)) && tnt.position().equals(item.position())
                    && other.getZ() == feet.z + 2 && tnt.getOwner() == b.user;
            tnt.discard();
            test.assertTrue(valid, "Lost object identity or captured a different tile");
            test.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void handDropUsesSelectedSurface(GameTestHelper test) {
        Board b = board(test);
        b.level.setBlockAndUpdate(b.grid.cellPos(0).above(), Blocks.STONE_SLAB.defaultBlockState());
        test.runAfterDelay(1, () -> {
            b.user.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.IRON_NUGGET, 2));
            b.click(ANCHOR);
            Vec3 feet = b.user.position();
            b.user.setPos(feet.add(0, 0, -1));
            var drop = b.power.getAbility(DROP);
            float before = b.power.getStamina();
            test.assertTrue(b.grid.anchored() && b.grid.cellAt(b.user.blockPosition()) == -1
                    && !drop.checkConditions(b.power).isPositive(), "Drop available behind the anchored grid");
            // Revalidate at execution even if the wearer moved after the input check.
            AbilityInput.keyPressMob(drop, b.user, null, InputMethod.CLICK);
            test.assertTrue(b.user.getOffhandItem().getCount() == 2 && b.power.getStamina() == before
                    && !b.power.isAbilityOnCooldown(DROP) && b.grid.flashCell() == -1,
                    "Off-board drop spent a nugget, stamina or cooldown, or flashed a transfer");
            b.user.setPos(feet);
            test.assertTrue(drop.checkConditions(b.power).isPositive(), "Drop unavailable after returning to F1");
            AbilityInput.keyPressMob(drop, b.user, null, InputMethod.CLICK);
            float cost = b.power.isStaminaInfinite() ? 0 : b.power.getStaminaCostShare(15);
            test.assertTrue(Math.abs(before - b.power.getStamina() - cost) < 0.01,
                    "A successful hand drop must charge exactly once");
            Vec3 exit = b.grid.above(0);
            test.assertTrue(exit.y == b.grid.origin().getY() + 4.5 && b.user.getOffhandItem().getCount() == 1
                    && b.grid.flashCell() == 0 && b.grid.sourceCell() == 5,
                    "Drop did not consume one nugget at the raised A1 surface");
            test.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void aimNearACellEdgeKeepsTheBlockItMet(GameTestHelper test) {
        var user = test.spawnWithNoFreeWill(EntityType.VILLAGER, 6, 2, 6);
        user.setNoAi(true);
        user.setYRot(90);
        user.setYHeadRot(90);
        user.setXRot(30);
        Vec3 look = user.getViewVector(1);
        Vec3 eye = user.getEyePosition();
        Vec3 floor = eye.add(look.scale((user.getY() - eye.y) / look.y));
        // Land the look on the floor just inside the far edge of a block, nearer to it than 0.01 of a look.
        double edge = Math.floor(floor.x);
        user.setPos(user.getX() + edge + 0.004 - floor.x, user.getY(), user.getZ());
        Vec3 from = user.getEyePosition();
        var wall = test.getLevel().clip(new ClipContext(from, from.add(look.scale(24)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, user));
        test.assertTrue(wall.getType() == HitResult.Type.BLOCK && wall.getBlockPos().getX() == (int) edge
                && Math.abs(wall.getLocation().x - edge - 0.004) < 1.0E-6, "Fixture: the look missed the block edge");
        var sight = GridSight.aim(user, 24);
        test.assertTrue(sight.ground() != null && BlockPos.containing(sight.ground()).getX() == (int) edge,
                "An aim at the edge of a block selected the block beyond it");
        test.succeed();
    }
}
