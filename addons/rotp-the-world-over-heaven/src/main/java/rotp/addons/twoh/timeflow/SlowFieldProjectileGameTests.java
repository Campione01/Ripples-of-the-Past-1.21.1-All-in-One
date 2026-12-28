package rotp.addons.twoh.timeflow;

import java.util.List;
import java.util.Map;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.core.api.time.TimeFlowFields;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SlowFieldProjectileGameTests {
    private SlowFieldProjectileGameTests() {}

    @GameTest(template = "empty", batch = "twoh_slow_projectile")
    public static void slowFieldPreservesArrowImpactInsideAndAfterExit(GameTestHelper helper) {
        var level = helper.getLevel();
        var caster = new TwohMockPlayer(helper);
        var chunk = caster.chunkPosition();
        // Center the field one chunk west so its east edge is the test chunk's east edge.
        double edge = chunk.getMaxBlockX() + 1;
        Vec3 start = new Vec3(edge - 12, caster.getY() + 9, chunk.getMinBlockZ() + 4);
        caster.setPos(start.add(-12, 0, 0));
        var control = new Shot(level, start);
        var inside = new Shot(level, start.add(0, 0, 4));
        var leaving = new Shot(level, start.add(9, 0, 8));
        var shots = List.of(control, inside, leaving);
        helper.testInfo.addListener(new GameTestListener() {
            private void clear() {
                TwohTimeFlow.rows(caster).forEach(row -> TwohTimeFlow.stop(caster, row.id()));
                for (Shot shot : shots) {
                    shot.discard();
                    shot.target.discard();
                }
            }

            @Override public void testStructureLoaded(GameTestInfo test) {}
            @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { clear(); }
            @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { clear(); }
            @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) { clear(); }
        });

        var spec = new TimeFlowSpec(Scope.AREA, 1, 0.25F, TimeFlowSpec.Thought.DISABLED,
                Map.of(control.getUUID(), false), Map.of());
        var selection = TwohTimeFlow.select(caster, spec);
        var quote = TwohTimeFlow.quote(caster, selection);
        helper.assertTrue(TwohTimeFlow.install(caster, selection, quote), "Could not install slow field " + quote);
        for (Shot shot : shots) {
            helper.assertTrue(level.addFreshEntity(shot.target) && level.addFreshEntity(shot), "Could not launch arrow");
        }

        helper.runAfterDelay(4, () -> {
            helper.assertTrue(control.damage > 0 && control.impact.length() > 1.9 && control.tickCount == 4,
                    "The exempt arrow did not hit at full speed on its fourth step");
            for (Shot slow : List.of(inside, leaving)) {
                helper.assertTrue(slow.tickCount == 1 && slow.getX() == slow.startX + 2 && slow.damage == 0,
                        "Quarter speed must give one full flight step in four server ticks");
            }
        });
        helper.runAfterDelay(16, () -> {
            helper.assertTrue(inside.rateAtHit == 0.25F && Float.isNaN(leaving.rateAtHit),
                    "Expected one hit inside the field and one beyond its boundary");
            // Both arrows take two slow steps. Only the last two steps of the crossing arrow take one tick each.
            helper.assertTrue(inside.hitTick - leaving.hitTick == 6, "Arrow did not resume normal travel on exit");
            for (Shot slow : List.of(inside, leaving)) {
                helper.assertTrue(slow.impact.equals(control.impact) && slow.damage == control.damage,
                        "Arrow hit with " + slow.impact + " for " + slow.damage
                                + " instead of " + control.impact + " for " + control.damage);
            }
            helper.succeed();
        });
    }

    /** Record the actual collision before vanilla applies its speed-dependent damage. */
    private static final class Shot extends Arrow {
        final Cow target;
        final double startX;
        Vec3 impact = Vec3.ZERO;
        long hitTick;
        float rateAtHit;
        float damage;

        Shot(ServerLevel level, Vec3 start) {
            super(EntityType.ARROW, level);
            startX = start.x;
            setPos(start);
            setDeltaMovement(2, 0, 0);
            target = EntityType.COW.create(level);
            target.removeFreeWill();
            target.setNoGravity(true);
            target.setPos(start.add(7.25, -0.9, 0));
        }

        @Override
        protected void onHitEntity(EntityHitResult hit) {
            if (hit.getEntity() == target) {
                impact = getDeltaMovement();
                hitTick = level().getGameTime();
                rateAtHit = TimeFlowFields.entityRate(this);
            }
            float before = target.getHealth();
            super.onHitEntity(hit);
            damage = before - target.getHealth();
        }
    }
}
