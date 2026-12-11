package rotp.addons.scarymonsters.gametest;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.object.ObjectSources;
import rotp.core.api.creature.CreatureDisguise;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderParam;

@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryBedInputGameTests {
    private static final int TIMEOUT = 120 + GameTestChunkTickets.WAIT_TICKS;
    private static final double ATTACK_DAMAGE = 2.0D;

    private ScaryBedInputGameTests() {}

    @GameTest(template = "empty", batch = "scary_d3_bed_input", timeoutTicks = TIMEOUT)
    public static void theCrosshairLetsAnEnemySleepInAPosedBed(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            BedNight night = new BedNight(h.getLevel());
            h.testInfo.addListener(night);
            Fixture f = new Fixture(h, "D3BedOwner");
            BlockPos foot = BlockPos.containing(f.at(4.0D, 0.0D, 0.0D));
            BlockPos head = foot.east();
            ScaryDinosaurEntity dinosaur = poseBed(f, foot);
            var guest = f.player("D3BedGuest", Vec3.atBottomCenterOf(foot.south().above()));

            // Let login protection expire and allow the server to update skylight before the bed click.
            h.runAfterDelay(65, night::begin);
            h.runAfterDelay(67, () -> {
                h.assertTrue(f.owner.canHarmPlayer(guest), "Fixture owner cannot harm the survival guest");
                BlockHitResult hit = pickPosedBed(h, guest, foot, dinosaur);
                float health = guest.getHealth();
                h.assertTrue(guest.gameMode.useItemOn(guest, f.level, guest.getMainHandItem(),
                        InteractionHand.MAIN_HAND, hit).consumesAction(), "The aimed bed use was rejected");
                h.assertTrue(CreatureDisguise.isHeld(dinosaur),
                        "The posed bed sprang during block use before its sleeper could be observed");
                h.assertTrue(guest.isSleeping() && guest.getSleepingPos().filter(head::equals).isPresent()
                                && f.level.getBlockState(head).is(Blocks.RED_BED)
                                && f.level.getBlockState(head).getValue(BedBlock.OCCUPIED),
                        "The aimed bed use did not put the guest to sleep in its head");
                h.assertTrue(guest.getHealth() == health, "The guest was hit before the bed ambush ticked");

                h.startSequence().thenExecuteAfter(12, () -> {
                    h.assertTrue(!CreatureDisguise.isHeld(dinosaur) && !dinosaur.isInvisible(),
                            "The sleeping guest did not spring the bed ambush");
                    h.assertTrue(!guest.isSleeping() && guest.getSleepingPos().isEmpty(),
                            "The bed ambush did not wake the guest");
                    h.assertTrue(f.level.getBlockState(foot).isAir() && f.level.getBlockState(head).isAir(),
                            "The dinosaur did not take back both bed halves");
                    double expected = health - 4.0D * ATTACK_DAMAGE;
                    h.assertTrue(Math.abs(guest.getHealth() - expected) < 0.01D,
                            "The ambush did not deal four times the dinosaur's attack damage to its sleeper. "
                                    + "Expected " + expected + ", got " + guest.getHealth());
                }).thenSucceed();
            });
        });
    }

    private static ScaryDinosaurEntity poseBed(Fixture f, BlockPos foot) {
        ScaryPoseGameTests.placeBed(f, foot);
        var state = f.level.getBlockState(foot);
        var source = ObjectSources.captureBlock(f.level, foot, state);
        ObjectSources.removeBlock(f.level, foot, state);

        var dinosaur = ScaryMonstersAddon.DINOSAUR.get().create(f.level);
        f.helper.assertTrue(dinosaur != null, "Could not create the bed dinosaur");
        dinosaur.initialize(ScaryDinosaurType.MEDIUM, DinosaurKinds.get(false, DinosaurKinds.id("maiasaura")), 1, 1);
        dinosaur.setPos(Vec3.atBottomCenterOf(foot));
        dinosaur.setOwnerUuid(f.owner.getUUID());
        dinosaur.setNoGravity(true);
        dinosaur.setNoAi(true);
        dinosaur.setObjectSource(ObjectSources.BLOCK, source);
        dinosaur.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(ATTACK_DAMAGE);
        f.helper.assertTrue(f.level.addFreshEntity(dinosaur), "Could not spawn the bed dinosaur");

        var order = CreatureOrders.type(ScaryMonstersAddon.id("pose_as_source"));
        f.helper.assertTrue(order != null, "Pose as source is missing");
        var cooldown = ScaryMonstersConfig.POSE_COOLDOWN_SECONDS;
        double previous = cooldown.get();
        cooldown.set(0.0D);
        try {
            var answer = CreatureOrders.issue(f.owner, dinosaur, order, OrderParam.mode("on_use"));
            f.helper.assertTrue(CreatureDisguise.isHeld(dinosaur) && dinosaur.isInvisible(),
                    "Could not pose the bed dinosaur: " + answer.message());
        } finally {
            cooldown.set(previous);
        }
        f.helper.assertTrue(f.level.getBlockState(foot).is(Blocks.RED_BED)
                        && f.level.getBlockState(foot.east()).is(Blocks.RED_BED),
                "The pose did not restore both bed halves");
        return dinosaur;
    }

    private static BlockHitResult pickPosedBed(GameTestHelper helper, ServerPlayer guest, BlockPos foot,
            ScaryDinosaurEntity dinosaur) {
        guest.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(foot));
        Vec3 eyes = guest.getEyePosition(1.0F);
        double blockReach = guest.blockInteractionRange();
        double entityReach = guest.entityInteractionRange();
        BlockHitResult block = (BlockHitResult) guest.pick(Math.max(blockReach, entityReach), 1.0F, false);
        helper.assertTrue(block.getType() == HitResult.Type.BLOCK && block.getBlockPos().equals(foot)
                        && block.getLocation().closerThan(eyes, blockReach),
                "The block ray did not reach the bed foot");

        // Use GameRenderer's block-limited entity ray at the guest's current eye position.
        double blockDistanceSqr = eyes.distanceToSqr(block.getLocation());
        Vec3 ray = guest.getViewVector(1.0F).scale(Math.sqrt(blockDistanceSqr));
        Vec3 end = eyes.add(ray);
        AABB search = guest.getBoundingBox().expandTowards(ray).inflate(1.0D);
        EntityHitResult body = ProjectileUtil.getEntityHitResult(guest, eyes, end, search,
                entity -> entity == dinosaur, blockDistanceSqr);
        helper.assertTrue(body != null && body.getLocation().closerThan(eyes, entityReach)
                        && body.getLocation().distanceToSqr(eyes) < blockDistanceSqr,
                "The bed dinosaur would not occlude the bed if pickable");
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(guest, eyes, end, search,
                candidate -> !candidate.isSpectator() && candidate.isPickable(), blockDistanceSqr);
        helper.assertTrue(entity == null || entity.getLocation().distanceToSqr(eyes) >= blockDistanceSqr,
                "The crosshair picked an entity before the bed: " + (entity == null ? "" : entity.getEntity()));
        return block;
    }

    private static final class BedNight implements GameTestListener {
        private final ServerLevel level;
        private boolean active;
        private boolean previousPvp;
        private long previousDayTime;
        private long nightTime;

        private BedNight(ServerLevel level) {
            this.level = level;
        }

        private void begin() {
            previousPvp = level.getServer().isPvpAllowed();
            previousDayTime = level.getDayTime();
            nightTime = previousDayTime - Math.floorMod(previousDayTime, 24_000L) + 18_000L;
            active = true;
            level.getServer().setPvpAllowed(true);
            level.setDayTime(nightTime);
        }

        private void restore() {
            if (active) {
                // Keep the ticks the world's own daylight rule advanced during the test.
                level.setDayTime(previousDayTime + (level.getDayTime() - nightTime));
                level.getServer().setPvpAllowed(previousPvp);
                active = false;
            }
        }

        @Override public void testStructureLoaded(GameTestInfo info) {}
        @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { restore(); }
        @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { restore(); }
        @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) {
            restore();
        }
    }
}
