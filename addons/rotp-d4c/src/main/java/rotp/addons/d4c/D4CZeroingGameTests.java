package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.SaintCorpseHolders;
import rotp.core.api.stand.ZeroingEvent;
import rotp.core.api.stand.ZeroingStartEvent;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CZeroingGameTests {
    private static final Vec3 USER = new Vec3(1.5D, 2.0D, 1.5D);
    private static final Vec3 HOLDER = new Vec3(4.5D, 2.0D, 1.5D);
    private static final int TIME = 100 + GameTestChunkTickets.WAIT_TICKS;

    private D4CZeroingGameTests() {}

    @GameTest(template = "empty", batch = "d4cZeroInside", timeoutTicks = TIME)
    public static void wholeHolderInTheSquareStopsTheZero(GameTestHelper helper) {
        play(helper, Case.INSIDE);
    }

    @GameTest(template = "empty", batch = "d4cZeroAway", timeoutTicks = TIME)
    public static void wholeHolderWhoLeftTheSquareStopsTheZero(GameTestHelper helper) {
        play(helper, Case.AWAY);
    }

    @GameTest(template = "empty", batch = "d4cZeroCreature", timeoutTicks = TIME)
    public static void wholeHostileCreatureStopsTheZero(GameTestHelper helper) {
        play(helper, Case.CREATURE);
    }

    @GameTest(template = "empty", batch = "d4cZeroUser", timeoutTicks = TIME)
    public static void theUserAndAFriendlyHolderLetTheZeroHappen(GameTestHelper helper) {
        play(helper, Case.USER);
    }

    @GameTest(template = "empty", batch = "d4cZeroNine", timeoutTicks = TIME)
    public static void ninePartsLetTheZeroHappen(GameTestHelper helper) {
        play(helper, Case.NINE);
    }

    private enum Case { INSIDE, AWAY, CREATURE, USER, NINE }

    private static void play(GameTestHelper helper, Case which) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> new Scene(h).run(which));
    }

    private static final class Scene implements GameTestListener {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final BlockPos block;
        private final BlockState before;
        private final List<UUID> players = new ArrayList<>();
        private final List<ZeroingStartEvent> starts = new ArrayList<>();
        private final List<ZeroingEvent> ends = new ArrayList<>();
        private final Consumer<ZeroingStartEvent> start = starts::add;
        private final Consumer<ZeroingEvent> end = ends::add;
        private ServerPlayer user;
        private LivingEntity holder;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            block = helper.absolutePos(new BlockPos(2, 3, 3));
            before = level.getBlockState(block);
            helper.testInfo.addListener(this);
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, ZeroingStartEvent.class, start);
            NeoForge.EVENT_BUS.addListener(ZeroingEvent.class, end);
        }

        private ServerPlayer online(String name, Vec3 relative) {
            var seed = D4CCorpseTestPlayers.silent(helper, name, relative);
            players.add(seed.getUUID());
            var player = level.getServer().getPlayerList().respawn(seed, true, Entity.RemovalReason.CHANGED_DIMENSION);
            player.connection.player = player;
            Vec3 at = helper.absoluteVec(relative);
            player.teleportTo(level, at.x, at.y, at.z, 0.0F, 0.0F);
            player.setGameMode(GameType.SURVIVAL);
            player.setNoGravity(true);
            return player;
        }

        void run(Case which) {
            user = online("d4c-zero-user", USER);
            StandPower power = PowerClass.STAND.attachGet(user);
            power.setStand(JojoRegistries.DEFAULT_STANDS_REG.get(ResourceLocation.parse("geraddon:ger_stand")));
            power.skipProgression();
            helper.assertTrue(power.getPowerType().summon(user, power), "The Requiem did not appear");
            power.getSummonedStandEntity().summonLockTicks = 0;
            power.setStamina(power.getMaxStamina());

            holder = switch (which) {
                case CREATURE -> helper.spawnWithNoFreeWill(EntityType.HUSK, HOLDER);
                case USER -> helper.spawnWithNoFreeWill(EntityType.COW, HOLDER);
                default -> online("d4c-zero-holder", HOLDER);
            };
            holder.setNoGravity(true);
            PowerClass.STAND.attachGet(holder).setStand(D4CAddon.D4C.get());
            parts(holder, which == Case.NINE);
            if (which == Case.USER) parts(user, false);

            level.setBlockAndUpdate(block, Blocks.STONE.defaultBlockState());
            helper.startSequence()
                    .thenExecute(() -> press(false))
                    .thenWaitUntil(() -> helper.assertTrue(ask("isRunning"), "The first use did not begin"))
                    .thenExecuteAfter(2, () -> {
                        level.setBlockAndUpdate(block, Blocks.GOLD_BLOCK.defaultBlockState());
                        if (which == Case.AWAY) {
                            Vec3 at = firstChunkOutside();
                            ((ServerPlayer) holder).teleportTo(level, at.x, at.y, at.z, 0.0F, 0.0F);
                        }
                    })
                    .thenExecuteAfter(10, () -> press(true))
                    .thenWaitUntil(() -> helper.assertFalse(ends.isEmpty(), "The second use was not answered"))
                    .thenExecute(() -> verify(which, power))
                    .thenSucceed();
        }

        private Vec3 firstChunkOutside() {
            try {
                int radius = Class.forName("rotp.addons.ger.ability.GerReturnToZeroAbility").getField("CHUNK_RADIUS").getInt(null);
                return user.position().add(16 * (radius + 1), 0, 0);
            }
            catch (ReflectiveOperationException error) {
                throw new AssertionError("Could not read the reach of Return to Zero", error);
            }
        }

        private void parts(LivingEntity body, boolean nine) {
            D4CSaintCorpse.setAbsorbed(body, D4CSaintCorpse.parts().stream().skip(nine ? 1 : 0)
                    .map(D4CSaintCorpse::id).collect(Collectors.toSet()));
            helper.assertTrue(SaintCorpseHolders.isStandUserWithAll(body) == !nine, "Wrong holder before the mark");
        }

        private void verify(Case which, StandPower power) {
            boolean stopped = which != Case.USER && which != Case.NINE;
            helper.assertTrue(starts.size() == 1 && starts.getFirst().isCanceled() == stopped,
                    "Wrong cancellation for " + which + ", starts " + starts.size());
            var event = starts.getFirst();
            if (which == Case.AWAY) {
                helper.assertTrue(!event.getRegion().contains(holder.position()) && event.getPlayers().contains(holder.getUUID()),
                        "The holder did not leave the square as a reached player");
            }
            helper.assertTrue(ends.size() == 1 && ends.getFirst().getUser() == user && !ends.getFirst().isAutomatic(),
                    "Expected one manual self-defence event");
            helper.assertTrue(level.getBlockState(block).is(stopped ? Blocks.GOLD_BLOCK : Blocks.STONE),
                    "Wrong block after the second use for " + which);
            int cooldown = power.getAbilityCooldown("ger_return_to_zero");
            helper.assertTrue(stopped ? cooldown == 0 && power.getStamina() == power.getMaxStamina() : cooldown > 0,
                    "Wrong price for " + which + ", cooldown " + cooldown + ", stamina " + power.getStamina());
            boolean stands = ask("isRunning");
            helper.assertTrue(stands == stopped, "Only a zero that happens uses up its mark; after " + which + " it stands: " + stands);
        }

        private void press(boolean second) {
            try {
                Class.forName("rotp.addons.ger.gametest.GerRtzTimeStatesGameTests")
                        .getMethod("pressReturnToZero", GameTestHelper.class, ServerPlayer.class, boolean.class)
                        .invoke(null, helper, user, second);
            }
            catch (ReflectiveOperationException error) {
                throw new AssertionError("Return to Zero press failed", error);
            }
        }

        private boolean ask(String method) {
            try {
                return (boolean) Class.forName("rotp.addons.ger.state.GerRtzRewindService")
                        .getMethod(method, ServerPlayer.class).invoke(null, user);
            }
            catch (ReflectiveOperationException error) {
                throw new AssertionError(method, error);
            }
        }

        private void close() {
            NeoForge.EVENT_BUS.unregister(start);
            NeoForge.EVENT_BUS.unregister(end);
            if (user != null) ask("forceClosePresentation");
            var list = level.getServer().getPlayerList();
            for (UUID id : players) {
                ServerPlayer player = list.getPlayer(id);
                if (player != null) list.remove(player);
            }
            if (holder != null && !(holder instanceof ServerPlayer)) holder.discard();
            D4CCorpseTestPlayers.discardCreated();
            level.setBlockAndUpdate(block, before);
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { close(); }
    }
}
