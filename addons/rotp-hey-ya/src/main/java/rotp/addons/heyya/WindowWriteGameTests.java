package rotp.addons.heyya;

import static rotp.addons.heyya.WriteFixture.provider;
import static rotp.addons.heyya.WriteFixture.request;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(HeyYaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WindowWriteGameTests {
    private static final String CHEER = "cheer_window";
    private static final String LUCK = "lucky_break";

    private record Applied(String path, ApplyContext context, WritePlan.Ready plan, Receipt receipt) {
        RestoreOutcome undo() {
            return provider(path).restore(WriteFixture.undo(context, plan), receipt);
        }
    }

    private static Applied write(ServerPlayer writer, ServerPlayer target, String path, String mode) {
        var request = request(writer, path, mode, target);
        var provider = provider(path);
        var plan = (WritePlan.Ready) provider.plan(request);
        var context = WriteFixture.apply(request, plan);
        return new Applied(path, context, plan, (Receipt) provider.apply(context, plan));
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 40)
    public static void undoCancellationKeepsTheInterruptedReceipt(GameTestHelper helper) {
        var user = HeyYaGameTests.summon(helper);
        try {
            var grant = write(user, user, CHEER, "refresh");
            var end = write(user, user, CHEER, "end");
            var context = WriteFixture.undo(grant.context, grant.plan);
            helper.assertTrue(provider(CHEER).reconcile(context, grant.receipt) == RestoreOutcome.ACTIVE
                    && !HeyYaState.encouraged(user), "The suspended grant was lost or applied through cancellation");
            HeyYaMod.HEY_YA.get().forceUnsummon(user, StandPower.get(user));
            helper.assertTrue(end.undo() == RestoreOutcome.RESTORED && HeyYaState.encouraged(user)
                    && grant.undo() == RestoreOutcome.RESTORED && !HeyYaState.encouraged(user)
                    && !user.hasEffect(MobEffects.DIG_SPEED), "A restored grant lost its original receipt");
        } finally { HeyYaGameTests.remove(user); }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 40)
    public static void recallWithdrawsOnlyNativePotions(GameTestHelper helper) {
        var user = HeyYaGameTests.summon(helper);
        try {
            user.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 36));
            HeyYaGameTests.press(user, HeyYaMod.CHEER.get());
            WindowWrites.escape(user, user.level().getGameTime());
            HeyYaMod.HEY_YA.get().forceUnsummon(user, StandPower.get(user));
            helper.assertTrue(!HeyYaState.encouraged(user) && !user.hasEffect(MobEffects.MOVEMENT_SPEED)
                    && user.getEffect(MobEffects.DIG_SPEED).getDuration() == 36,
                    "Recall leaked escape or cheer, or removed an independent haste potion");
        } finally { HeyYaGameTests.remove(user); }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 70)
    public static void loginDropsAnExpiredEscape(GameTestHelper helper) {
        var user = HeyYaGameTests.player(helper);
        WindowWrites.escape(user, user.level().getGameTime());
        var saved = user.saveWithoutId(new CompoundTag()).copy();
        HeyYaGameTests.remove(user);
        helper.runAfterDelay(45, () -> {
            var returning = HeyYaGameTests.player(helper);
            try {
                saved.putUUID("UUID", returning.getUUID());
                returning.load(saved);
                helper.assertTrue(returning.hasEffect(MobEffects.MOVEMENT_SPEED), "The saved slide was missing");
                HeyYaState.login(new PlayerEvent.PlayerLoggedInEvent(returning));
                helper.assertTrue(!returning.hasEffect(MobEffects.MOVEMENT_SPEED)
                        && HeyYaState.view(returning).protectedUntil() == 0, "Login extended an expired escape");
            } finally { HeyYaGameTests.remove(returning); }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 70)
    public static void loadedTimeAgesOnlyTheIndependentPotion(GameTestHelper helper) {
        var cow = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 3);
        cow.setNoGravity(true);
        long start = cow.level().getGameTime();
        cow.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 85));
        WindowEffects.cheer(cow, cow, start);
        helper.runAfterDelay(8, () -> {
            int played = 160 - cow.getEffect(MobEffects.DIG_SPEED).getDuration();
            var saved = cow.saveWithoutId(new CompoundTag()).copy();
            cow.discard();
            helper.assertTrue(played > 1 && played < 15, "The first part of the grant did not tick");
            helper.runAfterDelay(24, () -> {
                var loaded = EntityType.COW.create(helper.getLevel());
                try {
                    loaded.load(saved);
                    helper.assertTrue(helper.getLevel().addFreshEntity(loaded), "Could not reload the recipient");
                    long left = start + 160 - helper.getLevel().getGameTime();
                    helper.assertTrue(loaded.getEffect(MobEffects.DIG_SPEED).getDuration() == left
                            && loaded.getEffect(MobEffects.MOVEMENT_SPEED).getDuration() == left,
                            "A native grant paused its absolute timer while unloaded");
                    helper.assertTrue(WindowEffects.personal(loaded, 0) && !loaded.hasEffect(MobEffects.MOVEMENT_SPEED)
                            && loaded.getEffect(MobEffects.DIG_SPEED).getDuration() == 85 - played,
                            "The independent potion aged offline or the owned layer became independent");
                } finally { loaded.discard(); }
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 70)
    public static void promotedCheerStillBelongsToItsWindow(GameTestHelper helper) {
        var cow = helper.spawnWithNoFreeWill(EntityType.COW, 3, 2, 3);
        cow.setNoGravity(true);
        long now = cow.level().getGameTime();
        WindowEffects.cheer(cow, cow, now);
        WindowWrites.escape(cow, now);
        helper.runAfterDelay(44, () -> {
            try {
                var speed = cow.getEffect(MobEffects.MOVEMENT_SPEED);
                helper.assertTrue(speed != null && speed.getAmplifier() == 0, "Cheer was not promoted after the slide");
                helper.assertTrue(WindowEffects.personal(cow, 0) && !cow.hasEffect(MobEffects.MOVEMENT_SPEED)
                        && !cow.hasEffect(MobEffects.DIG_SPEED), "The promoted potion became independent");
            } finally { cow.discard(); }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 40)
    public static void cheerWriteKeepsOtherPotions(GameTestHelper helper) {
        var user = HeyYaGameTests.player(helper);
        try {
            user.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 48));
            var provider = provider(CHEER);
            helper.assertTrue(provider.plan(request(user, CHEER, "end", user)) instanceof Refusal
                    && !HeyYaState.encouraged(user) && !user.hasEffect(MobEffects.DIG_SPEED)
                    && user.getEffect(MobEffects.MOVEMENT_SPEED).getDuration() == 48, "End claimed a foreign potion");
            var grant = write(user, user, CHEER, "refresh");
            helper.assertTrue(grant.plan.durationTicks() == 160 && HeyYaState.encouraged(user)
                    && !HeyYaState.view(user).active() && user.getEffect(MobEffects.DIG_SPEED).getDuration() == 160
                    && user.getEffect(MobEffects.MOVEMENT_SPEED).getDuration() == 160, "Incomplete direct cheer");
            user.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 300, 2));
            helper.assertTrue(grant.undo() == RestoreOutcome.RESTORED && !HeyYaState.encouraged(user)
                    && user.getEffect(MobEffects.MOVEMENT_SPEED).getDuration() == 48
                    && user.getEffect(MobEffects.DIG_SPEED).getAmplifier() == 2
                    && user.getEffect(MobEffects.DIG_SPEED).getDuration() == 300, "Undo lost another potion owner");
        } finally { HeyYaGameTests.remove(user); }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 40)
    public static void endCheerRestoresOnlyRemainingTime(GameTestHelper helper) {
        var writer = HeyYaGameTests.player(helper);
        var target = HeyYaGameTests.summon(helper);
        HeyYaGameTests.press(target, HeyYaMod.CHEER.get());
        long started = target.level().getGameTime();
        var end = write(writer, target, CHEER, "end");
        boolean ended = !HeyYaState.encouraged(target) && !target.hasEffect(MobEffects.MOVEMENT_SPEED)
                && !target.hasEffect(MobEffects.DIG_SPEED);
        helper.runAfterDelay(5, () -> {
            try {
                long left = started + 160 - target.level().getGameTime();
                helper.assertTrue(ended && end.undo() == RestoreOutcome.RESTORED && HeyYaState.encouraged(target)
                        && left < 160 && target.getEffect(MobEffects.DIG_SPEED).getDuration() == left,
                        "The native window was restarted or lost");
                var power = StandPower.get(target);
                power.resolveCounter.addResolveValue(power, 10);
                helper.assertTrue(Math.abs(power.resolveCounter.getResolveValue() - 11.5F) < .001F,
                        "Restore should grant one positive Resolve bonus");
            } finally {
                HeyYaGameTests.remove(target);
                HeyYaGameTests.remove(writer);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 40)
    public static void luckyWriteSpendsOneCharge(GameTestHelper helper) {
        var user = HeyYaGameTests.player(helper);
        try {
            long now = user.level().getGameTime();
            var provider = provider(LUCK);
            helper.assertTrue(provider.plan(request(user, LUCK, "cancel", user)) instanceof Refusal
                    && HeyYaState.view(user).breakUntil() == 0 && !user.hasEffect(MobEffects.MOVEMENT_SPEED),
                    "Cancellation created a missing charge");
            var grant = write(user, user, LUCK, "arm");
            helper.assertTrue(HeyYaState.view(user).breakUntil() == now + 80 && !HeyYaState.view(user).active(),
                    "Expected a four-second charge without summoning");
            var cancel = request(user, LUCK, "cancel", user);
            var pending = (WritePlan.Ready) provider.plan(cancel);
            user.hurt(user.damageSources().fall(), 60);
            var slide = user.getEffect(MobEffects.MOVEMENT_SPEED);
            helper.assertTrue(user.getHealth() == 20 && HeyYaState.view(user).breakUntil() == 0
                    && HeyYaState.view(user).protectedUntil() == now + 15 && slide != null
                    && slide.getAmplifier() == 1 && slide.getDuration() == 40, "Missing one-hit escape");
            helper.assertTrue(provider.apply(WriteFixture.apply(cancel, pending), pending) instanceof Refusal
                    && grant.undo() == RestoreOutcome.FINISHED && HeyYaState.view(user).breakUntil() == 0,
                    "An old quote or undo revived a spent charge");
            var stop = write(user, user, LUCK, "cancel_escape");
            helper.assertTrue(!user.hasEffect(MobEffects.MOVEMENT_SPEED) && HeyYaState.view(user).protectedUntil() == 0
                    && stop.undo() == RestoreOutcome.RESTORED && HeyYaState.view(user).protectedUntil() == now + 15
                    && user.getEffect(MobEffects.MOVEMENT_SPEED).getAmplifier() == 1, "Escape reversal failed");
            user.hurt(user.damageSources().fellOutOfWorld(), 60);
            helper.assertTrue(!user.isAlive(), "A written guard blocked void damage");
        } finally { HeyYaGameTests.remove(user); }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, timeoutTicks = 40)
    public static void luckyWritesSeparateProtectionSources(GameTestHelper helper) {
        var writer = HeyYaGameTests.player(helper);
        var target = HeyYaGameTests.summon(helper);
        try {
            long now = target.level().getGameTime();
            HeyYaGameTests.press(target, HeyYaMod.BREAK.get());
            var stop = write(writer, target, LUCK, "cancel");
            helper.assertTrue(HeyYaState.view(target).breakUntil() == 0 && stop.undo() == RestoreOutcome.RESTORED
                    && HeyYaState.view(target).breakUntil() == now + 80, "Charge did not return");
            var guard = write(writer, target, LUCK, "protect");
            var escape = write(writer, target, LUCK, "escape");
            long until = now + HeyYaConfig.INVULNERABILITY_TICKS.get();
            helper.assertTrue(HeyYaState.view(target).protectedUntil() == until && guard.plan.durationTicks() == until - now
                    && target.getEffect(MobEffects.MOVEMENT_SPEED).getAmplifier() == 1, "Slide shortened protection");
            var removeGuard = write(writer, target, LUCK, "cancel_protection");
            helper.assertTrue(HeyYaState.view(target).protectedUntil() == now + 15
                    && guard.undo() == RestoreOutcome.SUPERSEDED && removeGuard.undo() == RestoreOutcome.RESTORED
                    && escape.undo() == RestoreOutcome.RESTORED && !target.hasEffect(MobEffects.MOVEMENT_SPEED)
                    && HeyYaState.view(target).protectedUntil() == until, "Protection owners were mixed");
            target.hurt(target.damageSources().generic(), 60);
            helper.assertTrue(target.getHealth() == 20 && HeyYaState.view(target).breakUntil() == now + 80
                    && !target.hasData(HeyYaMod.SAVE_READY), "Protection spent the charge or miracle");
        } finally {
            HeyYaGameTests.remove(target);
            HeyYaGameTests.remove(writer);
        }
        helper.succeed();
    }
}
