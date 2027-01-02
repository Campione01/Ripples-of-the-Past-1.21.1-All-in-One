package rotp.addons.heyya;

import java.util.List;
import java.util.OptionalLong;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.ProofItems;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(HeyYaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DetourWriteGameTests {
    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 40)
    public static void detourRemovalEndsWithTheResistingMount(GameTestHelper helper) {
        var rider = HeyYaGameTests.summon(helper);
        var mount = helper.spawnWithNoFreeWill(EntityType.HORSE, 4, 2, 4);
        try {
            helper.assertTrue(rider.startRiding(mount, true), "Could not mount the horse");
            HeyYaGameTests.press(rider, HeyYaMod.DETOUR.get());
            var provider = WriteFixture.provider("detour");
            var request = WriteFixture.request(rider, "detour", "remove", rider);
            var plan = (WritePlan.Ready) provider.plan(request);
            var horse = plan.participants().getLast();
            var resisted = new WritePlan.Participant(horse.subject(), horse.conflictKey(), horse.generation(),
                    OptionalLong.of(100));
            var adjusted = new WritePlan.Ready(plan.effective(), plan.durationTicks(), plan.price(),
                    List.of(plan.participants().getFirst(), resisted), plan.dependency(), plan.preview(), plan.nativePlan());
            var context = WriteFixture.apply(request, adjusted);
            var receipt = (Receipt) provider.apply(context, adjusted);
            helper.assertTrue(!Detour.assisted(mount) && receipt.data().getLong("Until") == context.gameTime() + 100,
                    "The rider's full removal duration overrode the mount's resistance");
            helper.assertTrue(provider.restore(WriteFixture.undo(context, adjusted), receipt) == RestoreOutcome.RESTORED
                    && Detour.assisted(mount), "Undo failed to reveal the original ride");
        } finally {
            rider.stopRiding();
            mount.discard();
            HeyYaGameTests.remove(rider);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 40)
    public static void detourWriteEndsOnDismountAndPreservesOtherRiders(GameTestHelper helper) {
        var provider = WriteFixture.provider("detour");
        var writer = HeyYaGameTests.player(helper);
        var first = helper.spawn(EntityType.CAMEL, new BlockPos(2, 2, 4));
        var second = helper.spawn(EntityType.HORSE, new BlockPos(5, 2, 4));
        var passenger = helper.spawn(EntityType.PIG, new BlockPos(2, 2, 2));
        try {
            var self = WriteFixture.request(writer, "detour", "grant", writer);
            var mob = WriteFixture.request(writer, "detour", "grant", passenger);
            helper.assertTrue(provider.plan(mob) instanceof Refusal && !Detour.assisted(passenger),
                    "A mob without a mount received a ride");
            writer.setSprinting(true);
            double sprint = speed(writer);
            var foot = (WritePlan.Ready) provider.plan(self);
            var footCtx = WriteFixture.apply(self, foot);
            var footReceipt = (Receipt) provider.apply(footCtx, foot);
            helper.assertTrue(foot.participants().size() == 1 && near(speed(writer), sprint * 1.35)
                    && writer.maxUpStep() >= 1 && !HeyYaState.view(writer).active(),
                    "The writer needed a summoned Hey Ya! for a sprint");
            helper.assertTrue(provider.restore(WriteFixture.undo(footCtx, foot), footReceipt) == RestoreOutcome.RESTORED
                    && near(speed(writer), sprint) && writer.maxUpStep() < 1, "Foot grant survived undo");
            writer.setSprinting(false);

            double normal = speed(first);
            helper.assertTrue(writer.startRiding(first, true), "Could not ride the camel");
            var plan = (WritePlan.Ready) provider.plan(self);
            var ctx = WriteFixture.apply(self, plan);
            helper.assertTrue(plan.participants().size() == 2 && plan.price().units() == 1
                    && plan.durationTicks() == 200, "One ride should cost one write for 200 ticks");
            var receipt = (Receipt) provider.apply(ctx, plan);
            helper.assertTrue(near(speed(first), normal * 1.35) && Detour.assisted(first),
                    "The bound mount did not receive Detour");
            var remove = WriteFixture.request(writer, "detour", "remove", writer);
            var removal = (WritePlan.Ready) provider.plan(remove);
            var removeCtx = WriteFixture.apply(remove, removal);
            var removeReceipt = (Receipt) provider.apply(removeCtx, removal);
            helper.assertTrue(!Detour.assisted(first) && near(speed(first), normal),
                    "The mount retained the rider's removed grant");
            helper.assertTrue(provider.restore(WriteFixture.undo(removeCtx, removal), removeReceipt) == RestoreOutcome.RESTORED
                    && near(speed(first), normal * 1.35), "Undo did not reveal the original ride");
            float health = writer.getHealth();
            writer.hurt(writer.damageSources().fall(), 6);
            helper.assertTrue(writer.getHealth() == health, "The rider lost fall protection");
            helper.assertTrue(passenger.startRiding(first, true), "Could not share the mount");
            var other = (WritePlan.Ready) provider.plan(mob);
            var otherCtx = WriteFixture.apply(mob, other);
            var otherReceipt = (Receipt) provider.apply(otherCtx, other);
            writer.stopRiding();
            helper.assertTrue(near(speed(first), normal * 1.35), "Dismount canceled another rider's grant");
            helper.assertTrue(writer.startRiding(second, true) && !Detour.assisted(second),
                    "A granted ride transferred to a different horse");
            helper.assertTrue(provider.restore(WriteFixture.undo(ctx, plan), receipt) == RestoreOutcome.FINISHED,
                    "Undo recreated a finished ride");
            helper.assertTrue(provider.apply(WriteFixture.apply(self, plan), plan) instanceof Refusal
                    && !Detour.assisted(second), "A stale quote bound the replacement horse");
            helper.assertTrue(provider.restore(WriteFixture.undo(otherCtx, other), otherReceipt) == RestoreOutcome.RESTORED
                    && near(speed(first), normal), "The last rider left a speed modifier behind");
            writer.stopRiding();
            helper.assertTrue(writer.startRiding(first, true) && !Detour.assisted(first),
                    "Returning to the original mount reactivated a spent ride");
        } finally {
            writer.stopRiding();
            passenger.stopRiding();
            HeyYaGameTests.remove(writer);
            passenger.discard();
            first.discard();
            second.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 40)
    public static void detourRemovalRevealsNativeDeadlineOnUndo(GameTestHelper helper) {
        var provider = WriteFixture.provider("detour");
        var writer = HeyYaGameTests.summon(helper);
        try {
            writer.setSprinting(true);
            double sprint = speed(writer);
            var remove = WriteFixture.request(writer, "detour", "remove", writer);
            helper.assertTrue(provider.plan(remove) instanceof Refusal, "Removed an absent window");
            HeyYaGameTests.press(writer, HeyYaMod.DETOUR.get());
            long nativeUntil = HeyYaState.view(writer).detourUntil();
            var plan = (WritePlan.Ready) provider.plan(remove);
            var ctx = WriteFixture.apply(remove, plan);
            var receipt = (Receipt) provider.apply(ctx, plan);
            helper.assertTrue(!Detour.assisted(writer) && near(speed(writer), sprint),
                    "Suppression left the native speed active");
            helper.assertTrue(provider.restore(WriteFixture.undo(ctx, plan), receipt) == RestoreOutcome.RESTORED
                    && near(speed(writer), sprint * 1.35) && HeyYaState.view(writer).detourUntil() == nativeUntil,
                    "Removal changed the original Detour deadline");
        } finally {
            HeyYaGameTests.remove(writer);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 230)
    public static void detourWriteExpiresWithoutTheHost(GameTestHelper helper) {
        var provider = WriteFixture.provider("detour");
        var writer = HeyYaGameTests.player(helper);
        var mount = helper.spawn(EntityType.HORSE, new BlockPos(4, 2, 4));
        mount.setNoAi(true);
        mount.setTamed(true);
        double normal = speed(mount);
        Runnable cleanup = () -> {
            writer.stopRiding();
            HeyYaGameTests.remove(writer);
            mount.discard();
        };
        try {
            helper.assertTrue(writer.startRiding(mount, true), "Could not ride the horse");
            var request = WriteFixture.request(writer, "detour", "grant", writer);
            var plan = (WritePlan.Ready) provider.plan(request);
            var ctx = WriteFixture.apply(request, plan);
            var receipt = (Receipt) provider.apply(ctx, plan);
            var reloaded = new Receipt(receipt.version(), receipt.data());
            helper.assertTrue(provider.reconcile(WriteFixture.undo(ctx, plan), reloaded) == RestoreOutcome.ACTIVE,
                    "A live receipt did not reconnect");
            double[] lastSpeed = new double[1];
            helper.runAfterDelay(199, () -> lastSpeed[0] = speed(mount));
            helper.runAfterDelay(201, () -> {
                try {
                    helper.assertTrue(near(lastSpeed[0], normal * 1.35) && near(speed(mount), normal)
                            && !Detour.assisted(mount), "The rider's ten-second grant ended early or leaked");
                    helper.assertTrue(provider.restore(WriteFixture.undo(ctx, plan), reloaded) == RestoreOutcome.FINISHED,
                            "Undo replayed an expired ride");
                } finally {
                    cleanup.run();
                }
                helper.succeed();
            });
        } catch (RuntimeException | Error failure) {
            cleanup.run();
            throw failure;
        }
    }

    /** King Crimson puts the living body back, and no event tells of it. */
    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 40)
    public static void aBodyPutBackHasNeitherTheRideNorTheLuckOfSince(GameTestHelper helper) {
        var provider = WriteFixture.provider("detour");
        var user = HeyYaGameTests.player(helper);
        try {
            user.setSprinting(true);
            double sprint = speed(user);
            double luck = user.getAttributeValue(Attributes.LUCK);
            var before = EntityStateRestore.capture(user);
            var request = WriteFixture.request(user, "detour", "grant", user);
            var plan = (WritePlan.Ready) provider.plan(request);
            provider.apply(WriteFixture.apply(request, plan), plan);
            helper.assertTrue(near(speed(user), sprint * 1.35), "Setup: no Detour");
            EntityStateRestore.restore(user, before, ProofItems.STAY);
            user.setSprinting(true);
            EventHooks.fireEntityTickPost(user);
            helper.assertTrue(!Detour.assisted(user) && near(speed(user), sprint),
                    "Put back to before the ride the user runs at " + speed(user) + " of " + sprint);

            StandPower power = PowerClass.STAND.attachGet(user);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(HeyYaMod.HEY_YA.get())).applied()
                    && HeyYaMod.HEY_YA.get().summon(user, power), "Setup: no Hey Ya!");
            EventHooks.fireEntityTickPost(user);
            helper.assertTrue(near(user.getAttributeValue(Attributes.LUCK), luck + 3) && HeyYaState.view(user).active(),
                    "Setup: Hey Ya! brought no luck");
            EntityStateRestore.restore(user, before, ProofItems.STAY);
            EventHooks.fireEntityTickPost(user);
            helper.assertTrue(!HeyYaState.view(user).active() && near(user.getAttributeValue(Attributes.LUCK), luck),
                    "Put back to before Hey Ya! the user has the luck " + user.getAttributeValue(Attributes.LUCK)
                            + " of " + luck + ", with Hey Ya! out: " + HeyYaState.view(user).active());
        } finally {
            HeyYaGameTests.remove(user);
        }
        helper.succeed();
    }

    private static double speed(LivingEntity entity) {
        return entity.getAttributeValue(Attributes.MOVEMENT_SPEED);
    }

    private static boolean near(double actual, double expected) {
        return Math.abs(actual - expected) < 1.0E-5;
    }
}
