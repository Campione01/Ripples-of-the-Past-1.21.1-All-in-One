package rotp.addons.echoes.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.echoes.EchoesGameEvents;
import rotp.addons.echoes.RotpEchoes;
import rotp.addons.echoes.ability.EchoesGravityAbility.Mode;
import rotp.addons.echoes.block.EchoesSoundMarkBlockEntity;
import rotp.addons.echoes.entity.EchoesTailNeedleEntity;
import rotp.addons.echoes.init.EchoesAttachments;
import rotp.addons.echoes.init.EchoesStands;
import rotp.addons.echoes.network.EchoesOnomatopoeiaPayloads;
import rotp.addons.echoes.state.EchoesAct0Awakening;
import rotp.addons.echoes.state.EchoesGravityService;
import rotp.addons.echoes.state.EchoesOnomatopoeia;
import rotp.addons.echoes.state.EchoesOnomatopoeiaService;
import rotp.addons.echoes.state.EchoesSoundService;
import rotp.addons.echoes.state.EchoesUserState;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.ProofItems;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandPower;

/** R775: the author's commands, the needle's slot and the cancel of his own gravity, as his 1.16.5 source has them. */
@GameTestHolder("rotp_echoes_pilot")
@PrefixGameTestTemplate(false)
public final class EchoesAuthorActionsGameTests {
    private static final String MESSAGE = "rotp_echoes.message.";
    // 0.9^400 to miss every one
    private static final int SLIP_TRIES = 400;

    private EchoesAuthorActionsGameTests() {}

    // ChatCommand.toggleEvolve, EchoesAct0Config
    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot", timeoutTicks = 60,
            batch = "rotpEchoesEvolveCommand")
    public static void echoEvolveHoldsTheEggBackUntilItIsSwitchedOn(GameTestHelper helper) {
        Listener user = listener(helper, "EchoesEvolve");
        StandPower power = PowerClass.STAND.attachGet(user);
        power.setStand(EchoesStands.ECHOES_ACT0.get());
        EchoesUserState state = RotpEchoes.userState(user);
        helper.startSequence()
                // the egg looks once a second
                .thenWaitUntil(() -> helper.assertTrue(helper.getLevel().getGameTime() % 20L == 0L, "not the egg's tick"))
                .thenExecute(() -> {
                    try {
                        state.setAct0Since(helper.getLevel().getGameTime() - EchoesAct0Awakening.GUARANTEE_TICKS);
                        helper.assertTrue(run(user, 0, "echo evolve") == 1 && user.said(true, MESSAGE + "echo0_evolve_off"),
                                "/echo evolve must say off above the hotbar, said " + user.lines);
                        EchoesAct0Awakening.tick(user);
                        helper.assertTrue(power.getPowerType() == EchoesStands.ECHOES_ACT0.get(),
                                "Switched off, the egg must not hatch, not even after its ten minutes");
                        HolderLookup.Provider registries = helper.getLevel().registryAccess();
                        EchoesUserState nextLogin = new EchoesUserState();
                        nextLogin.deserializeNBT(registries, state.serializeNBT(registries));
                        helper.assertTrue(!nextLogin.act0AwakeningDisabled(), "The switch must not outlive the logout");

                        helper.assertTrue(run(user, 0, "echo evolve") == 1 && user.said(true, MESSAGE + "echo0_evolve_on"),
                                "The second /echo evolve must say on, said " + user.lines);
                        EchoesAct0Awakening.tick(user);
                        helper.assertTrue(power.getPowerType() == EchoesStands.ECHOES_ACT1.get(),
                                "Switched on again, the egg must hatch after its ten minutes");
                    } catch (CommandSyntaxException e) {
                        helper.fail("A command was refused: " + e.getMessage());
                    } finally {
                        EchoesPilotGameTests.remove(helper, user);
                    }
                })
                .thenSucceed();
    }

    // EchoProbabilityCommand, EchoesAct0AwakeningHandler.sendProbabilityInfo
    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot", timeoutTicks = 40,
            batch = "rotpEchoesProbabilityCommand")
    public static void echoProbabilityTellsTheChanceTheEggIsReckonedWith(GameTestHelper helper) {
        Listener user = listener(helper, "EchoesProbability");
        StandPower power = PowerClass.STAND.attachGet(user);
        List<Zombie> zombies = new ArrayList<>();
        try {
            power.setStand(EchoesStands.ECHOES_ACT0.get());
            user.setHealth(2.0F);
            for (int i = 0; i < 4; i++) {
                Zombie zombie = new Zombie(EntityType.ZOMBIE, helper.getLevel());
                zombie.setNoAi(true);
                zombie.setNoGravity(true);
                zombie.moveTo(user.getX() + i - 1.5D, user.getY(), user.getZ() + 2.0D, 0.0F, 0.0F);
                helper.getLevel().addFreshEntity(zombie);
                zombies.add(zombie);
            }
            EchoesUserState state = RotpEchoes.userState(user);
            state.setAct0FailCount(2);
            state.setAct0Since(helper.getLevel().getGameTime() - 100L);

            int answer = run(user, 0, "echoprobability");
            List<String> expected = List.of("health[2.0, 20.0]", "full_health[false]", "enemies[4]", "fail_count[2]",
                    "fail_bonus[10.00]", "base[36.67]", "current[46.67]", "cooldown[0.00]", "guarantee[595]",
                    "current_tier[tier_1_3_many]", "tier_total[55.00, 3]", "tier_parts[2, 3]", "tier_actual[36.67]");
            List<String> told = user.lines.stream().map(line -> plain(line.text())).toList();
            helper.assertTrue(answer == 1 && told.equals(expected) && user.lines.stream().noneMatch(Line::actionBar),
                    "Two of three parts of 55% and two misses; told " + told);

            user.lines.clear();
            power.setStand(EchoesStands.ECHOES_ACT1.get());
            helper.assertTrue(run(user, 0, "echoprobability") == 0 && user.lines.size() == 1
                            && user.said(false, MESSAGE + "echo_prob_no_stand"),
                    "Without the egg there is no chance to tell, told " + user.lines);
        } catch (CommandSyntaxException e) {
            helper.fail("A command was refused: " + e.getMessage());
        } finally {
            zombies.forEach(Zombie::discard);
            EchoesPilotGameTests.remove(helper, user);
        }
        helper.succeed();
    }

    // EchoDevCommand, SoundClearCommand
    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot", timeoutTicks = 40,
            batch = "rotpEchoesSoundCommands")
    public static void echodevLiftsTheMarkLimitAndEchosoundclearTakesOnlyOnesOwn(GameTestHelper helper) {
        Listener user = listener(helper, "EchoesSoundCommands");
        ServerPlayer other = EchoesPilotGameTests.freezer(helper, "EchoesOtherMarks");
        ServerLevel level = helper.getLevel();
        BlockPos[] stones = new BlockPos[6];
        Pig pig = null;
        try {
            for (ServerPlayer player : new ServerPlayer[] {user, other}) {
                PowerClass.STAND.attachGet(player).setStand(EchoesStands.ECHOES_ACT1.get());
                EchoesSoundService.select(player, ResourceLocation.withDefaultNamespace("entity.zombie.ambient"));
            }
            for (int i = 0; i < stones.length; i++) {
                stones[i] = user.blockPosition().below(2).south().east(i - 2);
                level.setBlock(stones[i], Blocks.STONE.defaultBlockState(), 3);
            }
            try {
                run(user, 1, "echodev infinite_marks");
                helper.fail("/echodev must need permission level 2");
            } catch (CommandSyntaxException expected) {
                helper.assertTrue(!RotpEchoes.userState(user).infiniteSoundMarks(), "A refused /echodev switched the limit");
            }
            helper.assertTrue(run(user, 2, "echodev infinite_marks") == 1
                            && user.said(false, MESSAGE + "echodev_infinite_marks_on"),
                    "/echodev infinite_marks must say on in the chat, said " + user.lines);
            for (int i = 0; i < 4; i++) {
                helper.assertTrue(EchoesSoundService.markBlock(user, stones[i], Direction.UP), "Setup: no mark " + i);
            }
            helper.assertTrue(marks(user) == 4, "Without the limit the fourth mark must take none away: " + marks(user));
            helper.assertTrue(run(user, 2, "echodev infinite_marks") == 1
                            && user.said(false, MESSAGE + "echodev_infinite_marks_off")
                            && EchoesSoundService.markBlock(user, stones[4], Direction.UP)
                            && marks(user) == EchoesSoundService.MAX_MARKS,
                    "Switched off, the next mark must bring the limit back: " + marks(user));

            helper.assertTrue(EchoesSoundService.markBlock(other, stones[5], Direction.UP), "Setup: no mark of the other");
            pig = EchoesPilotGameTests.pig(helper, user.position().add(0.0D, 0.0D, -2.0D));
            helper.assertTrue(EchoesSoundService.give(user, pig), "Setup: the sound was not given");
            helper.assertTrue(run(user, 0, "echosoundclear") == 1 && marks(user) == 0
                            && !EchoesSoundService.hasGiven(user, pig) && marks(other) == 1,
                    "/echosoundclear must take the user's marks and given sounds and nobody else's; his " + marks(user)
                            + ", the other's " + marks(other));
            Line last = user.lines.getLast();
            helper.assertTrue(last.actionBar() && last.text().getString().equals("Cleared your sound marks and attachments"),
                    "/echosoundclear must say so above the hotbar, said " + last);
        } catch (CommandSyntaxException e) {
            helper.fail("A command was refused: " + e.getMessage());
        } finally {
            for (ServerPlayer player : new ServerPlayer[] {user, other}) {
                EchoesSoundService.clearMarks(player);
                EchoesSoundService.cancelAllGives(player);
                EchoesPilotGameTests.remove(helper, player);
            }
            if (pig != null) {
                pig.discard();
            }
            for (BlockPos stone : stones) {
                if (stone != null) {
                    level.setBlock(stone, Blocks.AIR.defaultBlockState(), 3);
                }
            }
        }
        helper.succeed();
    }

    // EchoesTailNeedleAction.replaceAction and EchoesTailNeedleRecallAction.checkConditions
    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot", timeoutTicks = 40,
            batch = "rotpEchoesNeedleSlot")
    public static void theNeedlesSlotCallsTheTailBackWhileItIsOut(GameTestHelper helper) {
        ServerPlayer user = EchoesPilotGameTests.connectedFreezer(helper, "EchoesNeedleSlot");
        StandPower power = PowerClass.STAND.attachGet(user);
        EchoesTailNeedleEntity needle = null;
        try {
            power.setStand(EchoesStands.ECHOES_ACT2.get());
            EchoesOnomatopoeiaService.select(user, EchoesOnomatopoeia.RERE);
            tailsTold(user);
            helper.assertTrue("tail_needle".equals(needleSlot(power).name()), "With the tail in the slot is the needle");
            EchoesPilotGameTests.refuses(helper, power.getAbility("tail_needle_recall"), power, MESSAGE + "needle_not_fired");

            helper.assertTrue(EchoesOnomatopoeiaService.shootNeedle(user), "Setup: the needle did not fly");
            needle = helper.getLevel().getEntitiesOfClass(EchoesTailNeedleEntity.class,
                    user.getBoundingBox().inflate(4.0D), found -> found.getOwner() == user).getFirst();
            List<Boolean> told = tailsTold(user);
            helper.assertTrue("tail_needle_recall".equals(needleSlot(power).name()) && told.equals(List.of(true)),
                    "With the tail out the slot must be the recall and the client know it; slot "
                            + needleSlot(power).name() + ", told " + told);
            EchoesGameEvents.onPlayerChangedDimension(
                    new PlayerEvent.PlayerChangedDimensionEvent(user, Level.OVERWORLD, Level.NETHER));
            told = tailsTold(user);
            helper.assertTrue(told.equals(List.of(true)), "A client in a new level must be told again, told " + told);

            EchoesPilotGameTests.press(helper, user, needleSlot(power));
            helper.assertTrue(needle.isReturning(), "The slot's press must turn the needle back");
            needle.releaseTail();
            told = tailsTold(user);
            helper.assertTrue("tail_needle".equals(needleSlot(power).name()) && told.equals(List.of(false)),
                    "With the tail back the slot must be the needle again; slot " + needleSlot(power).name() + ", told " + told);
        } finally {
            if (needle != null) {
                needle.discard();
            }
            EchoesPilotGameTests.disconnect(user);
        }
        helper.succeed();
    }

    // GravityInfuseCancelAction
    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot", timeoutTicks = 40,
            batch = "rotpEchoesOwnGravityCancel")
    public static void theCancelLiftsOnlyTheGravityHeGaveHimself(GameTestHelper helper) {
        ServerPlayer user = EchoesPilotGameTests.freezer(helper, "EchoesOwnGravity");
        StandPower power = PowerClass.STAND.attachGet(user);
        try {
            power.setStand(EchoesStands.ECHOES_ACT3.get());
            power.setResolveLevel(4);
            ItemStack others = new ItemStack(Items.GRANITE);
            EchoesGravityService.infuse(others, UUID.randomUUID());
            ItemStack own = new ItemStack(Items.STONE);
            EchoesGravityService.infuse(own, user.getUUID());
            user.setItemInHand(InteractionHand.MAIN_HAND, others);
            user.setItemInHand(InteractionHand.OFF_HAND, own);
            Ability cancel = power.getAbility("gravity_infuse_cancel");
            helper.assertTrue(cancel.checkSpecificConditions(power).isPositive(), "His own item must open the cancel");
            EchoesPilotGameTests.press(helper, user, cancel);
            helper.assertTrue(EchoesGravityService.isInfused(others) && !EchoesGravityService.isInfused(own),
                    "The cancel must lift his own item's gravity and leave another's in the main hand");
            EchoesPilotGameTests.refuses(helper, cancel, power, MESSAGE + "need_own_gravity_item");
        } finally {
            EchoesPilotGameTests.remove(helper, user);
        }
        helper.succeed();
    }

    // A living body is put back without leaving the world, where nothing but the freeze itself takes its holds off.
    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot", timeoutTicks = 40,
            batch = "rotpEchoesBodyPutBack")
    public static void aBodyPutBackToBeforeItsFreezeMovesAgain(GameTestHelper helper) {
        ServerPlayer user = EchoesPilotGameTests.connectedFreezer(helper, "EchoesPutBack");
        Pig pig = EchoesPilotGameTests.pig(helper, user.position().add(0.0D, 0.0D, 2.0D));
        try {
            StandPower power = PowerClass.STAND.attachGet(user);
            power.setStand(EchoesStands.ECHOES_ACT3.get());
            power.setStamina(power.getMaxStamina());
            double pigJump = pig.getAttributeValue(Attributes.JUMP_STRENGTH);
            for (boolean frozenBefore : new boolean[] {false, true}) {
                if (frozenBefore) {
                    RotpEchoes.freezeState(pig);
                }
                helper.assertTrue(pig.hasData(EchoesAttachments.FREEZE_STATE) == frozenBefore, "Setup: the pig's freeze");
                EntityStateRestore.Snapshot before = EntityStateRestore.capture(pig);
                EchoesGravityService.freezeFinisherTarget(user, pig);
                helper.assertTrue(pig.getAttributeValue(Attributes.JUMP_STRENGTH) == 0.0D, "Setup: the pig is not frozen");
                EntityStateRestore.restore(pig, before, ProofItems.STAY);
                EchoesGameEvents.onEntityTick(new EntityTickEvent.Post(pig));
                helper.assertTrue(!EchoesGravityService.isFrozen(pig)
                                && pig.getAttributeValue(Attributes.JUMP_STRENGTH) == pigJump,
                        "The pig put back to before its freeze (one before that: " + frozenBefore + ") jumps with "
                                + pig.getAttributeValue(Attributes.JUMP_STRENGTH) + " of " + pigJump);
            }

            double jump = user.getAttributeValue(Attributes.JUMP_STRENGTH);
            double speed = user.getAttributeValue(Attributes.MOVEMENT_SPEED);
            RotpEchoes.userState(user).clearActiveSkill();
            for (Mode freeze : new Mode[] {Mode.FREEZE_SELF, Mode.HAND_FREEZE_SELF}) {
                EntityStateRestore.Snapshot before = EntityStateRestore.capture(user);
                EchoesGravityService.perform(user, freeze);
                helper.assertTrue(EchoesGravityService.keptFromLeaping(user), "Setup: no " + freeze);
                EntityStateRestore.restore(user, before, ProofItems.STAY);
                EchoesGameEvents.onPlayerTick(new PlayerTickEvent.Post(user));
                EchoesGameEvents.onEntityTick(new EntityTickEvent.Post(user));
                helper.assertTrue(!EchoesGravityService.isFrozen(user) &&!EchoesGravityService.keptFromLeaping(user)
                                && user.getAttributeValue(Attributes.JUMP_STRENGTH) == jump
                                && user.getAttributeValue(Attributes.MOVEMENT_SPEED) == speed,
                        "The user put back to before " + freeze + " jumps with "
                                + user.getAttributeValue(Attributes.JUMP_STRENGTH) + " of " + jump + " and walks at "
                                + user.getAttributeValue(Attributes.MOVEMENT_SPEED) + " of " + speed);
            }
        } finally {
            pig.discard();
            EchoesPilotGameTests.disconnect(user);
        }
        helper.succeed();
    }

    // OnomatopoeiaAttachedEntity.tickWet: 0.1 a tick to slip, then 60 ticks without a sprint
    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot", timeoutTicks = 40,
            batch = "rotpEchoesShiluSlip")
    public static void shiluMakesASprintingPlayerSlipAndHoldsHimForThreeSeconds(GameTestHelper helper) {
        ServerPlayer user = EchoesPilotGameTests.connectedFreezer(helper, "EchoesShilu");
        StandPower power = PowerClass.STAND.attachGet(user);
        try {
            power.setStand(EchoesStands.ECHOES_ACT2.get());
            EchoesOnomatopoeiaService.select(user, EchoesOnomatopoeia.SHILU);
            EchoesPilotGameTests.press(helper, user, power.getAbility("onomatopoeia_self"));
            helper.assertTrue(EchoesOnomatopoeiaService.hasSelfMark(user), "Setup: the self word did not land");

            for (int tick = 0; tick < SLIP_TRIES; tick++) {
                helper.assertTrue(sprintTick(user, false), "In the air nobody slips");
            }
            int tries = 0;
            while (tries < SLIP_TRIES && sprintTick(user, true)) {
                tries++;
            }
            helper.assertTrue(tries < SLIP_TRIES, "A sprint on the ground never slipped");
            for (int tick = 1; tick <= 60; tick++) {
                helper.assertTrue(!sprintTick(user, true) && user.getDeltaMovement().horizontalDistanceSqr() == 0.0D,
                        "The slip must hold for 60 ticks, ended at " + tick);
            }
            sprintTick(user, true);
            helper.assertTrue(user.getDeltaMovement().horizontalDistanceSqr() > 0.0D, "The slip must end after 60 ticks");
        } finally {
            EchoesPilotGameTests.disconnect(user);
        }
        helper.succeed();
    }

    // one tick of a player who runs; whether he still sprints after it
    private static boolean sprintTick(ServerPlayer user, boolean onGround) {
        user.setOnGround(onGround);
        user.setSprinting(true);
        user.setDeltaMovement(0.3D, 0.0D, 0.3D);
        EchoesGameEvents.onEntityTick(new EntityTickEvent.Post(user));
        return user.isSprinting();
    }

    private static Ability needleSlot(StandPower power) {
        return power.recomputeAvailableMoves().getContextVariation("tail_needle");
    }

    // what the server told this player's client about his tail since the last call
    private static List<Boolean> tailsTold(ServerPlayer player) {
        EmbeddedChannel channel = (EmbeddedChannel) player.connection.getConnection().channel();
        channel.flushOutbound();
        List<Boolean> told = new ArrayList<>();
        for (Object sent = channel.readOutbound(); sent != null; sent = channel.readOutbound()) {
            if (sent instanceof ClientboundCustomPayloadPacket packet
                    && packet.payload() instanceof EchoesOnomatopoeiaPayloads.Tail tail) {
                told.add(tail.out());
            }
        }
        return told;
    }

    private static int marks(ServerPlayer player) {
        return EchoesSoundMarkBlockEntity.marksOf(player.getUUID()).size();
    }

    private static int run(ServerPlayer player, int permission, String command) throws CommandSyntaxException {
        CommandSourceStack source = player.createCommandSourceStack().withPermission(permission);
        return player.getServer().getCommands().getDispatcher().execute(command, source);
    }

    private static String plain(Component line) {
        TranslatableContents text = (TranslatableContents) line.getContents();
        List<String> values = new ArrayList<>();
        for (Object value : text.getArgs()) {
            values.add(value instanceof Component part && part.getContents() instanceof TranslatableContents key
                    ? key.getKey().substring((MESSAGE + "echo_prob_").length()) : String.valueOf(value));
        }
        return text.getKey().substring((MESSAGE + "echo_prob_").length()) + values;
    }

    private record Line(Component text, boolean actionBar) {}

    private static Listener listener(GameTestHelper helper, String name) {
        Listener player = new Listener(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        player.setPos(SectionPos.sectionToBlockCoord(SectionPos.blockToSectionCoord(origin.getX())) + 8.5D,
                origin.getY() + 5.0D,
                SectionPos.sectionToBlockCoord(SectionPos.blockToSectionCoord(origin.getZ())) + 8.5D);
        player.setNoGravity(true);
        helper.getLevel().addNewPlayer(player);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private static final class Listener extends FakePlayer {
        private final List<Line> lines = new ArrayList<>();

        private Listener(ServerLevel level, GameProfile profile) {
            super(level, profile);
        }

        @Override
        public void displayClientMessage(Component line, boolean actionBar) {
            lines.add(new Line(line, actionBar));
        }

        private boolean said(boolean actionBar, String key) {
            return !lines.isEmpty() && lines.getLast().actionBar() == actionBar
                    && lines.getLast().text().getContents() instanceof TranslatableContents text
                    && text.getKey().equals(key);
        }
    }
}
