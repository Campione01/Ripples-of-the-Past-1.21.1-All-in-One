package rotp.addons.mandom.state;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.mandom.MandomAddon;
import rotp.addons.mandom.MandomRollbackGate;
import rotp.addons.mandom.ability.TimeRewindAbility;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.api.time.event.RewindStartEvent;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(MandomAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MandomAnnouncementGameTests {
    private MandomAnnouncementGameTests() {}

    @GameTest(template = "empty", templateNamespace = MandomAddon.MOD_ID, batch = "mandom_announcement", timeoutTicks = 310)
    public static void twoPressesSixSecondsApartLeaveTheFirstMark(GameTestHelper helper) {
        new Scene(helper).play();
    }

    private static final class Scene implements GameTestListener {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final FakePlayer user;
        private final BlockPos place;
        private final List<Long> starts = new ArrayList<>();
        private final List<Long> points = new ArrayList<>();
        private final List<Integer> cooldowns = new ArrayList<>();
        private final Consumer<RewindStartEvent> start = this::start;
        private final Consumer<RewindAppliedEvent> applied = this::applied;
        private WholeWorldSession mark;
        private boolean restored;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            place = helper.absolutePos(new BlockPos(2, 3, 1));
            user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "MandomPress"));
            helper.testInfo.addListener(this);
            NeoForge.EVENT_BUS.addListener(RewindStartEvent.class, start);
            NeoForge.EVENT_BUS.addListener(RewindAppliedEvent.class, applied);
        }

        void play() {
            MandomRewindService.clear(level.getServer());
            user.setPos(helper.absoluteVec(new Vec3(1.5, 2, 2.5)));
            user.setInvulnerable(true);
            user.setNoGravity(true);
            level.addNewPlayer(user);
            PowerClass.STAND.attachGet(user).setStand(MandomAddon.MANDOM.get());
            level.setBlockAndUpdate(place, Blocks.STONE.defaultBlockState());
            helper.runAfterDelay(100, () -> level.setBlockAndUpdate(place, Blocks.GOLD_BLOCK.defaultBlockState()));
            helper.runAfterDelay(141, () -> press(Blocks.GOLD_BLOCK));
            helper.runAfterDelay(142, () -> landed(1));
            helper.runAfterDelay(200, () -> level.setBlockAndUpdate(place, Blocks.EMERALD_BLOCK.defaultBlockState()));
            helper.runAfterDelay(261, () -> press(Blocks.EMERALD_BLOCK));
            helper.runAfterDelay(262, () -> {
                landed(2);
                helper.assertTrue(starts.getLast() - starts.getFirst() == 120 && mark.markGameTime() == starts.getFirst(),
                        "the second press moved the first mark");
                WorldHistory.runAtSafePoint(level.getServer(), () -> restored = mark.prepareRewind(RewindRequest.EVERYTHING).run());
            });
            helper.runAfterDelay(263, () -> {
                helper.assertTrue(restored && level.getBlockState(place).is(Blocks.GOLD_BLOCK) && starts.size() == 2,
                        "the first press must still have its pre-rewind block");
                helper.succeed();
            });
        }

        private void press(Block before) {
            StandPower power = StandPower.get(user);
            if (!power.isSummoned()) helper.assertTrue(MandomAddon.MANDOM.get().summon(user, power), "no Mandom");
            var performer = power.getSummonedStandEntity();
            var ability = (TimeRewindAbility) power.getAbility("time_rewind");
            var action = ability.initActionOnAbilityUse(level, user, performer, null);
            var component = LivingComponentAction.getComponent(performer);
            component.setAction(action, user, SyncType.NO_SYNC);
            action.actionPerformStart();
            component.setAction(null, SyncType.NO_SYNC);
            helper.assertTrue(level.getBlockState(place).is(before) && starts.size() == points.size() + 1,
                    "the press must announce before any write");
            WorldHistory.runAtSafePoint(level.getServer(),
                    () -> cooldowns.add(StandPower.get(user).getAbilityCooldown("time_rewind")));
        }

        private void start(RewindStartEvent event) {
            if (!event.getSource().equals(MandomRewindService.REWIND_SOURCE)) return;
            helper.assertTrue(event.getLevel() == level && event.getRewinder() == user && user.position().equals(event.getOrigin())
                    && event.getRegion().equals(MandomRewindService.rewindRegion(user.position()))
                    && !WorldHistory.atSafePoint(level.getServer()), "wrong announcement");
            starts.add(level.getGameTime());
            if (mark == null) {
                mark = WorldHistory.openWholeWorld(level.getServer(), WholeWorldRequest.of(MandomAddon.id("test_mark"),
                        UUID.randomUUID(), new WholeWorldRequest.Square(level.dimension(), new ChunkPos(place), 1))
                        .surviveRewinds()).session();
            }
        }

        private void applied(RewindAppliedEvent event) {
            if (event.getSource().equals(MandomRewindService.REWIND_SOURCE) && WorldHistory.atSafePoint(level.getServer())
                    && mark != null && mark.state() == HistorySession.State.OPEN && level.getGameTime() == starts.getLast()) {
                points.add(event.getRewindPoint());
            }
        }

        private void landed(int count) {
            helper.assertTrue(points.size() == count && starts.size() == count && cooldowns.size() == count
                    && cooldowns.getLast() == MandomRollbackGate.COOLDOWN_TICKS && starts.getLast() - points.getLast() == 120
                    && level.getBlockState(place).is(Blocks.STONE), "start, point or cooldown: " + starts + points + cooldowns);
        }

        private void close() {
            NeoForge.EVENT_BUS.unregister(start);
            NeoForge.EVENT_BUS.unregister(applied);
            if (mark != null) mark.close();
            StandPower power = StandPower.get(user);
            if (power != null && power.isSummoned()) MandomAddon.MANDOM.get().forceUnsummon(user, power);
            user.discard();
            MandomRewindService.clear(level.getServer());
            level.setBlock(place, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
    }
}
