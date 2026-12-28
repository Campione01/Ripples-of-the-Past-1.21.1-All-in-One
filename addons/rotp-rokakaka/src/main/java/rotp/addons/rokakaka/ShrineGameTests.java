package rotp.addons.rokakaka;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ShrineGameTests {
    private ShrineGameTests() {}

    @GameTest(template = "empty")
    public static void shrinePicksNearestMob(GameTestHelper helper) {
        try (Basin basin = new Basin(helper)) {
            var patient = basin.player(2);
            var far = basin.mob(EntityType.PIG, 1.4, 0);
            var higher = basin.mob(EntityType.PIG, 0.75, 2);
            var lower = basin.mob(EntityType.PIG, -0.75, 1);
            var before = lower.getAttributeValue(Attributes.MOVEMENT_SPEED);
            var state = RokakakaState.get(patient);
            state.zoneSeverities[2] = 2;
            state.neuroPetrification = 3;
            state.rockDiseaseOnlineTicks = 123;
            basin.press(patient);
            var received = RokakakaState.get(lower);
            helper.assertTrue(received.rockDiseaseStage == 2 && received.rockDiseaseOnlineTicks == 123
                    && stage(higher) == 0 && stage(far) == 0, "The nearest mob with the lower UUID must receive the disease");
            helper.assertTrue(state.rockDiseaseStage == 0 && state.rockDiseaseOnlineTicks == 0
                    && state.zoneSeverities[2] == 2 && state.neuroPetrification == 3
                    && received.zoneSeverities[2] == 0 && received.neuroPetrification == 0,
                    "The shrine must move only the disease and its clock");
            helper.assertTrue(Math.abs(lower.getAttributeValue(Attributes.MOVEMENT_SPEED) - before * 0.9) < 0.00001
                    && lower.getHealth() == lower.getMaxHealth(), "Stage two should slow the recipient without damage");
        }
        helper.succeed();
    }

    // In the vault the shrine stands on the hollow's floor, so everyone's feet are level with its base.
    @GameTest(template = "empty")
    public static void shrineServesThoseBesideIt(GameTestHelper helper) {
        try (Basin basin = new Basin(helper)) {
            var patient = basin.player(2);
            var pig = basin.mob(EntityType.PIG, 1.4, 0);
            patient.setPos(basin.stone.getBottomCenter().add(-1, 0, 0));
            pig.setPos(basin.stone.getBottomCenter().add(1, 0, 0));
            basin.press(patient);
            helper.assertTrue(stage(patient) == 0 && stage(pig) == 2 && basin.spent(),
                    "The shrine must serve those who stand beside it");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void shrinePrefersConsentingPlayer(GameTestHelper helper) {
        try (Basin basin = new Basin(helper)) {
            var patient = basin.player(3);
            var volunteer = basin.player(0);
            var pig = basin.mob(EntityType.PIG, 0.5, 1);
            basin.press(patient);
            helper.assertTrue(stage(patient) == 3 && stage(volunteer) == 0 && pig.isAlive() && stage(pig) == 0
                    && !basin.spent(), "A nearby player must be asked before any sacrifice");
            basin.press(volunteer);
            helper.assertTrue(stage(patient) == 0 && stage(volunteer) == 3 && stage(pig) == 0
                    && pig.isAlive() && basin.spent(), "The consenting player should receive the original stage");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void shrineRejectsConsentAfterFortyTicks(GameTestHelper helper) {
        checkWindow(helper, 41, false);
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void shrineAcceptsConsentAtFortyTicks(GameTestHelper helper) {
        checkWindow(helper, 40, true);
    }

    private static void checkWindow(GameTestHelper helper, int delay, boolean valid) {
        Basin basin = new Basin(helper);
        try {
            var patient = basin.player(2);
            var volunteer = basin.player(0);
            basin.press(patient);
            helper.runAfterDelay(delay, () -> {
                try (basin) {
                    basin.press(volunteer);
                    helper.assertTrue(stage(patient) == (valid ? 0 : 2) && stage(volunteer) == (valid ? 2 : 0)
                            && basin.spent() == valid, "Wrong shrine consent boundary at tick " + delay);
                }
                helper.succeed();
            });
        } catch (RuntimeException | Error failure) {
            basin.close();
            throw failure;
        }
    }

    @GameTest(template = "empty")
    public static void shrineChecksBothPlayersAtConsent(GameTestHelper helper) {
        try (Basin basin = new Basin(helper)) {
            var patient = basin.player(1);
            var volunteer = basin.player(0);
            basin.press(patient);
            volunteer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
            basin.press(volunteer);
            helper.assertTrue(!basin.spent() && stage(volunteer) == 0, "Consent needs an empty hand");
            volunteer.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            patient.setPos(basin.stone.getCenter().add(1.6, 0.5, 0));
            basin.press(volunteer);
            helper.assertTrue(!basin.spent() && stage(volunteer) == 0 && stage(patient) == 1,
                    "Consent cannot reach a patient outside the basin, even if their hitbox overlaps it");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void shrineEnforces7DayCooldown(GameTestHelper helper) {
        try (Basin basin = new Basin(helper)) {
            var patient = basin.player(1);
            var pig = basin.mob(EntityType.PIG, 0.75, 1);
            long now = basin.level.getGameTime();
            long key = basin.stone.asLong();
            basin.press(patient);
            helper.assertTrue(stage(pig) == 1 && basin.data.shrines.getOrDefault(key, -1L) == now + 168_000L,
                    "The shrine must record an absolute seven-day deadline");
            var registries = basin.level.registryAccess();
            var reloaded = RokakakaWorldData.load(basin.data.save(new CompoundTag(), registries), registries);
            helper.assertTrue(reloaded.shrines.getOrDefault(key, -1L) == now + 168_000L,
                    "Saving and reloading the world lost the shrine deadline");
            RokakakaState.get(patient).disease(2);
            basin.press(patient);
            helper.assertTrue(stage(patient) == 2 && stage(pig) == 1, "The cooldown was bypassed");
            basin.data.shrines.put(key, now);
            basin.data.setDirty();
            basin.press(patient);
            helper.assertTrue(stage(patient) == 0 && stage(pig) == 2, "The shrine was still blocked at the deadline");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void shrineRejectsBossAndOutsiderThenDealsFatalDamage(GameTestHelper helper) {
        try (Basin basin = new Basin(helper)) {
            var patient = basin.player(4);
            var boss = basin.mob(EntityType.ELDER_GUARDIAN, 0.2, 1);
            var outside = basin.mob(EntityType.PIG, 1.6, 2);
            basin.press(patient);
            helper.assertTrue(!basin.spent() && stage(patient) == 4 && stage(boss) == 0 && stage(outside) == 0,
                    "Neither a boss nor a mob outside the basin can receive a transfer");
            var pig = basin.mob(EntityType.PIG, 0.8, 3);
            basin.press(patient);
            helper.assertTrue(!pig.isAlive() && stage(patient) == 0 && pig.getKillCredit() == patient,
                    "The stage four sacrifice must take fatal damage credited to the patient");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void shrineRequiresRecalledStand(GameTestHelper helper) {
        try (Basin basin = new Basin(helper)) {
            var patient = basin.player(1);
            var pig = basin.mob(EntityType.PIG, 0.75, 1);
            var power = PowerClass.STAND.attachGet(patient);
            try {
                helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(ModStands.THE_WORLD.get())).applied()
                        && ModStands.THE_WORLD.get().summon(patient, power), "Could not summon the test Stand");
                basin.press(patient);
                helper.assertTrue(stage(patient) == 1 && stage(pig) == 0 && !basin.spent(),
                        "A summoned Stand bypassed the shrine's empty-hand routing");
            } finally {
                if (power.isSummoned()) power.getPowerType().forceUnsummon(patient, power);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void dormantCurseRequiresConfirmation(GameTestHelper helper) {
        Basin basin = new Basin(helper);
        try {
            var player = basin.player(0);
            basin.click(player);
            helper.assertTrue(stage(player) == 0 && !basin.spent(), "The warning alone must not curse a player");
            helper.runAfterDelay(10, () -> {
                try (basin) {
                    basin.click(player);
                    helper.assertTrue(stage(player) == 1 && basin.spent(), "The second press must take the dormant curse");
                }
                helper.succeed();
            });
        } catch (RuntimeException | Error failure) {
            basin.close();
            throw failure;
        }
    }

    // Holding the use button repeats the interaction every four ticks. That is one press, not a confirmation.
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void aHeldButtonDoesNotConfirmTheCurse(GameTestHelper helper) {
        Basin basin = new Basin(helper);
        try {
            var player = basin.player(0);
            basin.click(player);
            for (int tick = 4; tick <= 12; tick += 4) {
                helper.runAfterDelay(tick, () -> {
                    basin.click(player);
                    helper.assertTrue(stage(player) == 0 && !basin.spent(), "A held press confirmed the dormant curse");
                });
            }
            helper.runAfterDelay(22, () -> {
                try (basin) {
                    basin.click(player);
                    helper.assertTrue(stage(player) == 1 && basin.spent(), "A fresh press after the hold must confirm");
                }
                helper.succeed();
            });
        } catch (RuntimeException | Error failure) {
            basin.close();
            throw failure;
        }
    }

    // Another patient's invitation must not replace the offer this player is answering.
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void anInvitationDoesNotReplaceAPendingOffer(GameTestHelper helper) {
        Basin basin = new Basin(helper);
        try {
            var healthy = basin.player(0);
            var patient = basin.player(4);
            basin.press(healthy);
            basin.press(patient);
            helper.runAfterDelay(10, () -> {
                try (basin) {
                    basin.press(healthy);
                    helper.assertTrue(stage(healthy) == 1 && stage(patient) == 4,
                            "The confirmation took a replaced offer: " + stage(healthy) + "/" + stage(patient));
                }
                helper.succeed();
            });
        } catch (RuntimeException | Error failure) {
            basin.close();
            throw failure;
        }
    }

    @GameTest(template = "empty")
    public static void diseaseAdminCommandEnforcesPermissionAndStageBounds(GameTestHelper helper) {
        try (Basin basin = new Basin(helper)) {
            var player = basin.player(0);
            var source = player.createCommandSourceStack().withSuppressedOutput();
            var commands = basin.level.getServer().getCommands();
            // Selectors need level 2 on their own, so only a UUID target reaches the command's own permission check.
            String set = "rokakaka disease set " + player.getUUID() + " ";
            commands.performPrefixedCommand(source.withPermission(1), set + "3");
            helper.assertTrue(stage(player) == 0, "A non-operator could set the disease");
            commands.performPrefixedCommand(source.withPermission(2), set + "4");
            helper.assertTrue(stage(player) == 4, "An operator could not set the terminal stage");
            commands.performPrefixedCommand(source.withPermission(2), set + "5");
            helper.assertTrue(stage(player) == 4, "The command accepted an invalid stage");
            commands.performPrefixedCommand(source.withPermission(2), set + "0");
            helper.assertTrue(stage(player) == 0, "Stage zero must clear the disease");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void firstbornChanceRollsOnlyOnce(GameTestHelper helper) {
        try (Basin basin = new Basin(helper)) {
            var healthy = basin.player(0);
            var afflicted = basin.player(0);
            Shrine.firstLogin(healthy, 0);
            Shrine.firstLogin(healthy, 1);
            helper.assertTrue(stage(healthy) == 0, "A failed first roll retried on login");
            Shrine.firstLogin(afflicted, 1);
            helper.assertTrue(stage(afflicted) == 1, "A guaranteed first roll failed to apply stage one");
            RokakakaState.get(afflicted).disease(0);
            Shrine.firstLogin(afflicted, 1);
            helper.assertTrue(stage(afflicted) == 0, "A cured player was reinfected on login");
        }
        helper.succeed();
    }

    private static int stage(LivingEntity entity) {
        return RokakakaState.get(entity).rockDiseaseStage;
    }

    private static final class Basin implements AutoCloseable {
        final ServerLevel level;
        final BlockPos stone;
        final RokakakaWorldData data;
        final List<LivingEntity> occupants = new ArrayList<>();
        final List<EmbeddedChannel> channels = new ArrayList<>();
        final long group = UUID.randomUUID().getMostSignificantBits();

        Basin(GameTestHelper helper) {
            level = helper.getLevel();
            stone = helper.absolutePos(new BlockPos(1, 1, 1));
            level.setBlockAndUpdate(stone, Content.block(PlantBlock.SHRINE).defaultBlockState());
            data = RokakakaWorldData.get(level.getServer());
        }

        ServerPlayer player(int stage) {
            var profile = new GameProfile(UUID.randomUUID(), "Shrine%08x%d".formatted((int) group, occupants.size()));
            var cookie = CommonListenerCookie.createInitial(profile, false);
            var player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
            occupants.add(player);
            var connection = new Connection(PacketFlow.SERVERBOUND);
            channels.add(new EmbeddedChannel(connection));
            NetworkRegistry.configureMockConnection(connection);
            player.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, player, cookie) {
                @Override
                public void send(Packet<?> packet) {}

                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {}
            };
            player.setPos(stone.getCenter().add(0, 0.5, occupants.size() == 1 ? -0.9 : 0.9));
            player.setNoGravity(true);
            level.addNewPlayer(player);
            player.setGameMode(GameType.SURVIVAL);
            RokakakaState.get(player).disease(stage);
            return player;
        }

        Mob mob(EntityType<? extends Mob> type, double x, int order) {
            Mob mob = type.create(level);
            if (mob == null) throw new AssertionError("Cannot create shrine mob");
            occupants.add(mob);
            mob.setUUID(new UUID(group, order));
            mob.setPos(stone.getCenter().add(x, 0.5, 0));
            mob.setNoAi(true);
            if (!level.addFreshEntity(mob)) throw new AssertionError("Cannot add shrine mob");
            return mob;
        }

        void press(ServerPlayer player) {
            Shrine.use(player, stone);
        }

        void click(ServerPlayer player) {
            var hit = new BlockHitResult(stone.getCenter(), Direction.UP, stone, false);
            NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, stone, hit));
        }

        boolean spent() {
            return data.shrines.containsKey(stone.asLong());
        }

        @Override
        public void close() {
            if (data.shrines.remove(stone.asLong()) != null) data.setDirty();
            for (var occupant : occupants) {
                if (!occupant.isRemoved()) occupant.discard();
            }
            channels.forEach(EmbeddedChannel::finishAndReleaseAll);
        }
    }
}
