package rotp.addons.heyya;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OverwriteProvider;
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
public final class AdviceWriteGameTests {
    private static final String PRIVATE = "private_foresight";
    private static final String BORROWED = "borrowed_cheer";
    private static final String BATCH = "hey_ya_advice_writes";

    private AdviceWriteGameTests() {}

    private record Applied(OverwriteProvider provider, ApplyContext context, WritePlan.Ready ready, Receipt receipt) {
        RestoreOutcome undo() {
            return provider.restore(WriteFixture.undo(context, ready), new Receipt(receipt.version(), receipt.data()));
        }
    }

    private static Applied write(ServerPlayer writer, String path, String option, LivingEntity target) {
        var provider = WriteFixture.provider(path);
        var request = WriteFixture.request(writer, path, option, target);
        if (!(provider.plan(request) instanceof WritePlan.Ready ready)) throw new AssertionError("No plan for " + option);
        var ctx = WriteFixture.apply(request, ready);
        if (!(provider.apply(ctx, ready) instanceof Receipt receipt)) throw new AssertionError("Rejected " + option);
        return new Applied(provider, ctx, ready, receipt);
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, batch = BATCH)
    public static void borrowedCheerSurvivesASave(GameTestHelper helper) {
        var owner = HeyYaGameTests.player(helper);
        var wolf = pet(helper, owner, 4);
        try {
            long now = owner.level().getGameTime();
            WindowEffects.cheer(owner, wolf, now);
            AdviceState.cheered(wolf, owner, now);
            var saved = owner.saveWithoutId(new CompoundTag()).copy();
            owner.removeData(HeyYaMod.ALLY_CHEER_UNTIL);
            owner.load(saved);
            helper.assertTrue(HeyYaState.encouraged(owner) && owner.getData(HeyYaMod.ALLY_CHEER_UNTIL) == now + 160,
                    "The native companion's Resolve bonus did not survive a save");
        } finally {
            wolf.discard();
            HeyYaGameTests.remove(owner);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, batch = "hey_ya_reissue")
    public static void recallAllowsANewPrivateHint(GameTestHelper helper) {
        var user = HeyYaGameTests.summon(helper);
        var ore = new BlockPos(3, 2, 2);
        try {
            helper.setBlock(ore, Blocks.DIAMOND_ORE);
            HeyYaGameTests.press(user, HeyYaMod.FORESIGHT.get());
            var provider = WriteFixture.provider(PRIVATE);
            var request = WriteFixture.request(user, PRIVATE, "reissue", user);
            var stale = (WritePlan.Ready) provider.plan(request);
            HeyYaMod.HEY_YA.get().forceUnsummon(user, StandPower.get(user));
            helper.assertTrue(ForesightPayload.current(user) == null
                    && provider.apply(WriteFixture.apply(request, stale), stale) instanceof Refusal,
                    "Recall kept an old hint or accepted its stale quote");
            var fresh = write(user, PRIVATE, "reissue", user);
            helper.assertTrue(ForesightPayload.current(user).block().orElseThrow().equals(helper.absolutePos(ore))
                    && fresh.undo() == RestoreOutcome.RESTORED && ForesightPayload.current(user) == null,
                    "Reissue required the recalled Stand or revived its hint");
        } finally {
            helper.setBlock(ore, Blocks.AIR);
            HeyYaGameTests.remove(user);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, batch = BATCH, timeoutTicks = 145)
    public static void privateAdviceKeepsOnlyTheRecipientsLiveHint(GameTestHelper helper) {
        var user = HeyYaGameTests.player(helper);
        var observer = HeyYaGameTests.player(helper);
        BlockPos ore = new BlockPos(3, 2, 2);
        Runnable cleanup = () -> {
            helper.setBlock(ore, Blocks.AIR);
            HeyYaGameTests.remove(user);
            HeyYaGameTests.remove(observer);
        };
        Applied marker;
        try {
            helper.setBlock(ore, Blocks.DIAMOND_ORE);
            var provider = WriteFixture.provider(PRIVATE);
            var request = WriteFixture.request(user, PRIVATE, "reissue", user);
            var preview = (WritePlan.Ready) provider.plan(request);
            helper.assertTrue(ForesightPayload.current(user) == null, "Preview sent advice");
            helper.setBlock(ore, Blocks.AIR);
            helper.assertTrue(provider.apply(WriteFixture.apply(request, preview), preview) instanceof Refusal
                    && ForesightPayload.current(user) == null, "A stale treasure was marked");
            helper.setBlock(ore, Blocks.DIAMOND_ORE);
            marker = write(user, PRIVATE, "reissue", user);
            var mark = ForesightPayload.current(user);
            helper.assertTrue(mark != null && mark.block().orElseThrow().equals(helper.absolutePos(ore))
                    && mark.owner().equals(user.getUUID()) && !mark.fromCompanion()
                    && ForesightPayload.current(observer) == null && !HeyYaState.view(user).active(),
                    "The direct marker required a Stand or reached a bystander");
            var clear = write(observer, PRIVATE, "clear", user);
            helper.assertTrue(ForesightPayload.current(user) == null && clear.undo() == RestoreOutcome.RESTORED
                    && ForesightPayload.current(user).pingAt() == mark.pingAt(), "Clear lost the original marker");
            user.setHealth(4);
            var whisper = write(observer, PRIVATE, "whisper", user);
            var spoken = AdviceState.current(user, AdviceState.WHISPER);
            helper.assertTrue(spoken.getString("Key").equals("courage")
                    && spoken.getLong("Until") == user.level().getGameTime() + 120
                    && AdviceState.current(observer, AdviceState.WHISPER).isEmpty(), "Wrong private whisper");
            var silence = write(observer, PRIVATE, "clear_whisper", user);
            helper.assertTrue(AdviceState.current(user, AdviceState.WHISPER).getBoolean("Cleared")
                    && silence.undo() == RestoreOutcome.RESTORED && spoken.equals(AdviceState.current(user, AdviceState.WHISPER)),
                    "The stored whisper did not survive undo");
            AdviceState.whispered(user, "gallop");
            helper.assertTrue(whisper.undo() == RestoreOutcome.SUPERSEDED
                    && AdviceState.current(user, AdviceState.WHISPER).getString("Key").equals("gallop"),
                    "An old receipt replaced a newer native whisper");
        } catch (RuntimeException | Error failure) {
            cleanup.run();
            throw failure;
        }
        boolean[] live = new boolean[1];
        helper.runAfterDelay(119, () -> live[0] = ForesightPayload.current(user) != null);
        helper.runAfterDelay(120, () -> {
            try {
                helper.assertTrue(live[0] && ForesightPayload.current(user) == null && marker.undo() == RestoreOutcome.FINISHED,
                        "The private hint did not expire after exactly six seconds");
            } finally { cleanup.run(); }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, batch = BATCH, timeoutTicks = 45)
    public static void borrowedAdviceChecksTheOriginalBondAndRecipient(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            var owner = HeyYaGameTests.player(helper);
            var writer = HeyYaGameTests.player(helper);
            var wolf = pet(helper, owner, 3);
            var ally = pet(helper, owner, 4);
            var threat = helper.spawnWithNoFreeWill(EntityType.HUSK, 5, 2, 5);
            try {
                var provider = WriteFixture.provider(BORROWED);
                var power = PowerClass.STAND.attachGet(wolf);
                helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(HeyYaMod.HEY_YA.get())).applied(),
                        "Could not grant the companion Hey Ya!");
                power.setStamina(power.getMaxStamina());
                var cheer = (HeyYaAbility) power.getAbility("cheer_on");
                var foresight = (HeyYaAbility) power.getAbility("foresight");
                cheer.advise(power, ally, null, null);
                var end = write(writer, BORROWED, "end", ally);
                helper.assertTrue(!HeyYaState.encouraged(ally) && !ally.hasEffect(MobEffects.DIG_SPEED)
                        && !HeyYaState.encouraged(writer), "Borrowed cheer was not ended for the ally alone");
                helper.assertTrue(end.undo() == RestoreOutcome.RESTORED && HeyYaState.encouraged(ally)
                        && ally.hasEffect(MobEffects.MOVEMENT_SPEED), "Undo lost the original borrowed window");
                var refresh = write(writer, BORROWED, "refresh", ally);
                helper.assertTrue(ally.getData(HeyYaMod.ALLY_CHEER_UNTIL) == helper.getLevel().getGameTime() + 160
                        && refresh.undo() == RestoreOutcome.RESTORED, "Wrong refreshed duration or restore");
                foresight.advise(power, owner, threat, null);
                var hint = write(writer, BORROWED, "refresh_hint", owner);
                var mark = ForesightPayload.current(owner);
                helper.assertTrue(mark != null && mark.fromCompanion()
                        && mark.contact().orElseThrow().uuid().equals(threat.getUUID())
                        && ForesightPayload.current(writer) == null && !threat.isCurrentlyGlowing(), "Private warning leaked");
                var clear = write(writer, BORROWED, "clear_hint", owner);
                helper.assertTrue(ForesightPayload.current(owner) == null && clear.undo() == RestoreOutcome.RESTORED
                        && hint.undo() == RestoreOutcome.RESTORED, "Lost the owner's active companion warning");
                threat.setPos(owner.position().add(25, 0, 0));
                helper.assertTrue(provider.plan(WriteFixture.request(writer, BORROWED, "refresh_hint", owner)) instanceof Refusal
                        && ForesightPayload.current(owner) == null, "A warning followed a threat beyond 24 blocks");
                var request = WriteFixture.request(writer, BORROWED, "end", ally);
                var plan = (WritePlan.Ready) provider.plan(request);
                wolf.setOwnerUUID(null);
                CreatureBonds.invalidate(wolf);
                helper.assertTrue(provider.apply(WriteFixture.apply(request, plan), plan) instanceof Refusal
                        && HeyYaState.encouraged(ally) && CreatureBonds.isBondedTo(ally, owner.getUUID()),
                        "A stale bond changed the ally's cheer or allegiance");
            } finally {
                wolf.discard();
                ally.discard();
                threat.discard();
                HeyYaGameTests.remove(owner);
                HeyYaGameTests.remove(writer);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, batch = BATCH, timeoutTicks = 180)
    public static void borrowedAdviceRejoinsOnlyUntilTheOriginalDeadline(GameTestHelper helper) {
        var owner = HeyYaGameTests.player(helper);
        var wolf = pet(helper, owner, 5);
        wolf.setNoGravity(true);
        Runnable cleanup = () -> {
            wolf.discard();
            HeyYaGameTests.remove(owner);
        };
        Applied refreshed;
        try {
            WindowEffects.cheer(owner, wolf, owner.level().getGameTime());
            AdviceState.cheered(wolf, owner, owner.level().getGameTime());
            refreshed = write(owner, BORROWED, "refresh", owner);
            owner.removeData(HeyYaMod.ALLY_CHEER_UNTIL);
            var ctx = WriteFixture.undo(refreshed.context(), refreshed.ready());
            helper.assertTrue(!HeyYaState.encouraged(owner)
                    && refreshed.provider().reconcile(ctx, refreshed.receipt()) == RestoreOutcome.ACTIVE
                    && HeyYaState.encouraged(owner), "The owner did not recover the live grant");
        } catch (RuntimeException | Error failure) {
            cleanup.run();
            throw failure;
        }
        boolean[] live = new boolean[1];
        helper.runAfterDelay(159, () -> live[0] = HeyYaState.encouraged(owner));
        helper.runAfterDelay(160, () -> {
            try {
                helper.assertTrue(live[0] && !HeyYaState.encouraged(owner)
                        && refreshed.undo() == RestoreOutcome.FINISHED
                        && !owner.hasEffect(MobEffects.DIG_SPEED), "Borrowed cheer exceeded its eight-second window");
            } finally { cleanup.run(); }
            helper.succeed();
        });
    }

    private static Wolf pet(GameTestHelper helper, ServerPlayer owner, int x) {
        var wolf = helper.spawnWithNoFreeWill(EntityType.WOLF, x, 2, 3);
        wolf.setOwnerUUID(owner.getUUID());
        wolf.setTame(true, false);
        CreatureBonds.invalidate(wolf);
        return wolf;
    }
}
