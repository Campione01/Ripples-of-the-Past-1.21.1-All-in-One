package rotp.addons.softandwet.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetPayloads.ShootingPose;
import rotp.addons.softandwet.entity.CombatBubbleEntity;
import rotp.addons.softandwet.entity.PlunderBubbleEntity;
import rotp.addons.softandwet.shooting.Shooting;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.gametest.GameTestChunkSending;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.network.s2c.PlayVoiceLinePacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

/** What the shooting takes: held fire gets dearer and never locks, a slower rhythm and rest bring the price back. */
@GameTestHolder(SoftAndWetAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ShootingStrainGameTests {
    private static final float BUBBLE = 15;
    private static final String TOO_LITTLE_STAMINA = "jojo.message.action_condition.not_enough_stamina";

    private ShootingStrainGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 330)
    public static void heldFireNeverLocksAndGetsDearerUntilTheStaminaIsGone(GameTestHelper test) {
        Shooter shooter = new Shooter(test, GameType.SURVIVAL);
        float full = shooter.power.getMaxStamina();
        shooter.user.press("rapid_fire", InputMethod.HOLD);
        test.runAfterDelay(300, () -> {
            List<Shot> shots = shooter.shots.fired;
            test.assertTrue(shots.size() == 70, "A full bar of " + full + " gave " + shots.size()
                    + " shots without letting go, expected 70; stamina left " + shooter.power.getStamina());
            for (int shot = 1; shot < 70; shot++) {
                test.assertTrue(shots.get(shot).tick() - shots.get(shot - 1).tick() == 4, "Held fire paused before shot " + (shot + 1));
            }
            near(test, shooter.paidFor(20), 20 * BUBBLE, 0.01, "paid for the first four seconds of held fire");
            near(test, shooter.paidFor(50), 963.6, 15, "paid for ten seconds of held fire");
            near(test, shooter.paidFor(65), 1576.8, 15, "paid for thirteen seconds of held fire");
            test.assertTrue(shooter.user.actionBar.isEmpty(), "Held fire told its user " + shooter.user.actionBar);

            shooter.power.setStamina(BUBBLE);
            test.assertTrue(!shooter.user.admits("rapid_fire", InputMethod.HOLD)
                    && shooter.user.actionBar.getLast().equals(TOO_LITTLE_STAMINA), "Dear fire went on with the stamina for a cheap shot");
            shooter.power.setStamina(full);
            test.assertTrue(shooter.user.admits("rapid_fire", InputMethod.HOLD), "Held fire stayed refused with a full bar");
            test.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 330)
    public static void aSlowerRhythmBringsThePriceDownAndRestFaster(GameTestHelper test) {
        Shooter slow = new Shooter(test, GameType.SURVIVAL);
        Shooter resting = new Shooter(test, GameType.SURVIVAL);
        slow.user.press("rapid_fire", InputMethod.HOLD);
        resting.user.press("rapid_fire", InputMethod.HOLD);
        List<Float> paid = new ArrayList<>();
        var sequence = test.startSequence().thenExecuteAfter(161, () -> {
            slow.user.release();
            resting.user.release();
            test.assertTrue(slow.price() > 1.5 && resting.price() > 1.5,
                    "Eight seconds of held fire left the next shot at " + slow.price() + " times its cost");
        });
        for (int tap = 1; tap <= 13; tap++) {
            float[] before = new float[1];
            sequence.thenExecuteAfter(7, () -> {
                before[0] = slow.power.getStamina();
                slow.user.press("explosive_bubble", InputMethod.CLICK);
            }).thenExecuteAfter(3, () -> paid.add(before[0] - slow.power.getStamina()));
            if (tap == 5) {
                sequence.thenExecute(() -> {
                    near(test, resting.price(), 1, 0, "the price after two and a half seconds of rest");
                    test.assertTrue(slow.price() > 1, "Two shots a second recovered as fast as rest");
                });
            }
        }
        sequence.thenExecute(() -> {
            for (int tap = 1; tap < paid.size(); tap++) {
                test.assertTrue(paid.get(tap) <= paid.get(tap - 1) + 0.01, "Two shots a second did not get cheaper: " + paid);
            }
            test.assertTrue(paid.getFirst() > 1.5 * BUBBLE, "The first slow shot after held fire was cheap: " + paid);
            near(test, paid.getLast(), BUBBLE, 0.01, "the thirteenth slow shot");
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void twoShootersEachTireOnTheirOwn(GameTestHelper test) {
        Shooter busy = new Shooter(test, GameType.SURVIVAL);
        Shooter fresh = new Shooter(test, GameType.SURVIVAL);
        busy.user.press("rapid_fire", InputMethod.HOLD);
        test.startSequence()
                .thenExecuteAfter(161, () -> {
                    test.assertTrue(busy.price() > 1.5, "Held fire did not get dearer: " + busy.price());
                    fresh.press("explosive_bubble");
                })
                .thenExecuteAfter(3, () -> {
                    near(test, fresh.paidSincePress(), BUBBLE, 0.01, "the other shooter's first shot");
                    near(test, fresh.price(), 1, 0, "the other shooter's price");
                    float told = busy.user.shootingStates.getLast().strain();
                    test.assertTrue(told > 0.5 && told == Shooting.state(busy.user.player).strain(),
                            "The tired shooter's client was told a strain of " + told);
                    test.assertTrue(fresh.user.shootingStates.stream().noneMatch(state -> state.strain() > 0.05),
                            "The other shooter's client was told a strain that is not its own");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 260)
    public static void heavyShotsGetDearerWithTheSameStrain(GameTestHelper test) {
        Shooter shooter = new Shooter(test, GameType.SURVIVAL);
        shooter.user.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK, 3));
        shooter.user.press("rapid_fire", InputMethod.HOLD);
        test.startSequence()
                .thenExecuteAfter(200, shooter.user::release)
                .thenExecuteAfter(6, () -> shooter.press("charged_bomb"))
                .thenExecuteAfter(20, () -> shooter.expectPaid(60, "charged bomb"))
                .thenExecuteAfter(6, () -> shooter.press("item_bubble"))
                .thenExecuteAfter(8, () -> shooter.expectPaid(20, "item bubble"))
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 360)
    public static void creativeShootersPayNothingAndNeverStop(GameTestHelper test) {
        Shooter shooter = new Shooter(test, GameType.CREATIVE);
        shooter.user.press("rapid_fire", InputMethod.HOLD);
        test.runAfterDelay(321, () -> {
            test.assertTrue(shooter.shots.fired.size() >= 80,
                    "Sixteen seconds of held fire in creative gave " + shooter.shots.fired.size() + " shots");
            test.assertTrue(shooter.power.getStamina() == shooter.power.getMaxStamina()
                    && shooter.user.admits("charged_bomb", InputMethod.CLICK), "A creative shooter paid or was refused");
            test.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 420)
    public static void theFirstShotOfASeriesAndAPlunderBubbleAreShouted(GameTestHelper test) {
        Shooter plunderer = new Shooter(test, GameType.CREATIVE);
        Shooter[] second = new Shooter[1];
        PlayVoiceLinePacket[] first = new PlayVoiceLinePacket[1];
        plunderer.user.press("plunder", InputMethod.CLICK);
        // One sequence, no runAfterDelay: a Shooter asks for every tick, and the test's own walk over its delayed steps does
        // not bear hundreds of new ones (a step ran twice, or the server fell).
        test.startSequence()
                .thenExecuteAfter(8, () -> {
                    test.assertTrue(!plunderer.user.bubbles().isEmpty(), "No plunder bubble was released");
                    test.assertTrue(saysBubbles(plunderer), "The plunder bubble was not shouted");
                    plunderer.user.bubbles().forEach(PlunderBubbleEntity::pop);
                    // only now: the two stand at one place, and a shot would meet the plunder bubble
                    second[0] = new Shooter(test, GameType.CREATIVE);
                    second[0].user.press("rapid_fire", InputMethod.HOLD);
                })
                .thenExecuteAfter(8, () -> {
                    test.assertTrue(!second[0].shots.fired.isEmpty() && saysBubbles(second[0]), "The first shot was not shouted");
                    first[0] = lastSaid(second[0]);
                })
                // the core lets the same line be said again after 200 ticks
                .thenExecuteAfter(212, () -> {
                    test.assertTrue(second[0].shots.fired.size() > 50 && lastSaid(second[0]) == first[0],
                            "Held fire shouted again at one of its " + second[0].shots.fired.size() + " shots");
                    second[0].user.release();
                })
                .thenExecuteAfter(150, () -> {
                    test.assertTrue(!Shooting.isStrained(second[0].user.player), "The pause did not end the series");
                    second[0].user.press("explosive_bubble", InputMethod.CLICK);
                })
                .thenExecuteAfter(4, () -> test.assertTrue(saysBubbles(second[0]) && lastSaid(second[0]) != first[0],
                        "The first shot after the pause was not shouted"))
                .thenSucceed();
    }

    private static PlayVoiceLinePacket lastSaid(Shooter shooter) {
        return shooter.user.player.getData(ModDataAttachmentTypes.PLAYER_VOICE_LINES.get()).getLastSaid();
    }

    private static boolean saysBubbles(Shooter shooter) {
        PlayVoiceLinePacket line = lastSaid(shooter);
        return line != null && line.sound() != null && line.sound().value() == SoftAndWetAddon.JOSUKE_BUBBLE_SHOOT.get();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void resolveModeFiresOnWithAnEmptyBar(GameTestHelper test) {
        Shooter shooter = new Shooter(test, GameType.SURVIVAL);
        shooter.user.player.addEffect(new MobEffectInstance(ModStatusEffects.RESOLVE, 600, 3));
        shooter.power.setStamina(100);
        shooter.user.press("rapid_fire", InputMethod.HOLD);
        test.runAfterDelay(161, () -> {
            test.assertTrue(shooter.shots.fired.size() >= 40 && shooter.power.getStamina() < BUBBLE, "Resolve Mode gave "
                    + shooter.shots.fired.size() + " shots in eight seconds, stamina " + shooter.power.getStamina());
            test.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 330)
    public static void theModeSwitchDeathAndLogoutDoNotResetThePrice(GameTestHelper test) {
        Shooter shooter = new Shooter(test, GameType.SURVIVAL);
        ServerPlayer player = shooter.user.player;
        shooter.user.press("rapid_fire", InputMethod.HOLD);
        float[] price = new float[1];
        ServerPlayer[] respawned = new ServerPlayer[1];
        test.startSequence()
                .thenExecuteAfter(240, shooter.user::release)
                .thenExecuteAfter(5, () -> shooter.user.press("shooting_mode", InputMethod.CLICK))
                .thenExecuteAfter(12, () -> {
                    test.assertTrue(!Shooting.isOn(player), "The mode switch did not turn shooting off");
                    shooter.user.press("shooting_mode", InputMethod.CLICK);
                })
                .thenExecuteAfter(8, () -> {
                    price[0] = shooter.price();
                    test.assertTrue(Shooting.isOn(player) && price[0] > 2, "Turning the mode off and on left the price at " + price[0]);
                    player.hurt(player.damageSources().genericKill(), Float.MAX_VALUE);
                    test.assertTrue(!player.isAlive(), "The shooter did not die");
                })
                .thenExecuteAfter(4, () -> {
                    ServerPlayer back = player.server.getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
                    back.connection.player = back;
                    respawned[0] = back;
                    float afterDeath = price(back);
                    test.assertTrue(afterDeath > price[0] - 0.25 && afterDeath < price[0],
                            "A death changed the price from " + price[0] + " to " + afterDeath);
                    test.assertTrue(!Shooting.isOn(back), "Shooting mode outlived the death");
                    price[0] = afterDeath;
                })
                .thenExecuteAfter(3, () -> {
                    float told = shooter.user.shootingStates.getLast().strain();
                    float rested = price(respawned[0]);
                    test.assertTrue(rested < price[0] && told == Shooting.state(respawned[0]).strain(),
                            "After the death the client was told a strain of " + told + " at " + rested + " times the cost");

                    var players = player.server.getPlayerList();
                    players.remove(respawned[0]);
                    ServerPlayer back = logIn(respawned[0]);
                    float afterLogin = price(back);
                    boolean shooting = Shooting.isOn(back);
                    players.remove(back);
                    near(test, afterLogin, rested, 0.001, "the price after leaving and coming back");
                    test.assertTrue(!shooting, "Shooting mode outlived the logout");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty")
    public static void onlookersHearOnceOfEveryEndOfTheMode(GameTestHelper test) {
        Shooter onlooker = new Shooter(test, GameType.SURVIVAL);
        GameTestChunkSending.markSentAround(onlooker.user.player);
        Shooter shooter = new Shooter(test, GameType.SURVIVAL);
        ServerPlayer player = shooter.user.player;
        StandPower power = shooter.power;
        GameTestChunkSending.assertTracks(test, onlooker.user.player, player, "the shooter");
        Consumer<String> expectOnAndOff = end -> {
            // the shooters of the tests beside this one are in sight too
            List<Boolean> told = onlooker.user.shootingPoses.stream().filter(pose -> pose.entityId() == player.getId())
                    .map(ShootingPose::shooting).toList();
            test.assertTrue(told.equals(List.of(true, false)), "When " + end + " the onlooker had been told " + told);
            onlooker.user.shootingPoses.clear();
        };
        Runnable turnOnAgain = () -> test.assertTrue(Shooting.toggle(player), "Could not turn on shooting mode again");
        test.startSequence()
                .thenExecuteAfter(2, () -> shooter.user.press("shooting_mode", InputMethod.CLICK))
                .thenExecuteAfter(12, () -> {
                    expectOnAndOff.accept("the shooter ended the mode");
                    turnOnAgain.run();
                    power.getPowerType().unsummon(player, power);
                })
                .thenWaitUntil(() -> test.assertTrue(!power.isSummoned(), "The Stand stayed out"))
                .thenExecuteAfter(3, () -> {
                    expectOnAndOff.accept("the Stand was withdrawn");
                    shooter.user.summon(test);
                    turnOnAgain.run();
                    test.assertTrue(StandPowerTransitions.extract(power, SoftAndWetAddon.SOFT_AND_WET.getId()).status()
                            == StandPowerTransitions.Status.APPLIED, "Could not take Soft & Wet away");
                })
                .thenExecuteAfter(3, () -> {
                    expectOnAndOff.accept("the Stand was taken away");
                    test.assertTrue(StandPowerTransitions.insert(power, new StandInstance(SoftAndWetAddon.SOFT_AND_WET.get())).status()
                            == StandPowerTransitions.Status.APPLIED, "Could not give Soft & Wet back");
                    shooter.user.summon(test);
                    turnOnAgain.run();
                    player.hurt(player.damageSources().genericKill(), Float.MAX_VALUE);
                    test.assertTrue(!player.isAlive(), "The shooter did not die");
                })
                .thenExecuteAfter(3, () -> expectOnAndOff.accept("the shooter died"))
                .thenSucceed();
    }

    @GameTest(template = "empty")
    public static void aSavedStrainComesBackAndUnreadableOnesCountAsNone(GameTestHelper test) {
        CompoundTag tired = new CompoundTag();
        tired.putInt("strain", 25000);
        CompoundTag oldHeat = new CompoundTag();
        oldHeat.putInt("heat", 9000);
        oldHeat.putBoolean("overheated", true);
        CompoundTag words = new CompoundTag();
        words.putString("strain", "much");
        CompoundTag beyondTheTop = new CompoundTag();
        beyondTheTop.putInt("strain", Integer.MAX_VALUE);
        test.assertTrue(reload(test, tired).equals(tired), "A saved strain came back as " + reload(test, tired));
        test.assertTrue(reload(test, oldHeat).isEmpty() && reload(test, words).isEmpty(), "Unreadable data became a strain");
        test.assertTrue(reload(test, beyondTheTop).getInt("strain") == 30000, "A saved strain went over the top");
        test.succeed();
    }

    /** What is saved again for a husk that was loaded with {@code shooting} as its saved shooting data. */
    private static CompoundTag reload(GameTestHelper test, CompoundTag shooting) {
        CompoundTag attachments = new CompoundTag();
        attachments.put("rotp_sw:shooting", shooting.copy());
        CompoundTag saved = new CompoundTag();
        saved.put(AttachmentHolder.ATTACHMENTS_NBT_KEY, attachments);
        Husk husk = EntityType.HUSK.create(test.getLevel());
        husk.load(saved);
        return husk.saveWithoutId(new CompoundTag()).getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY).getCompound("rotp_sw:shooting");
    }

    @GameTest(template = "empty", timeoutTicks = 330)
    public static void aMobShootsOnAndIsToldThePriceOfItsStrain(GameTestHelper test) {
        Husk mob = EntityType.HUSK.create(test.getLevel());
        Vec3 at = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(0, 5, 0)));
        mob.moveTo(at.x, at.y, at.z, 0, -90);
        mob.setNoAi(true);
        mob.setNoGravity(true);
        mob.setPersistenceRequired();
        test.assertTrue(test.getLevel().addFreshEntity(mob), "Could not add the shooting husk");
        StandPower power = PowerClass.STAND.attachGet(mob);
        Shots shots = new Shots(test, mob, () -> {
            power.getPowerType().forceUnsummon(mob, power);
            mob.discard();
        });
        power.setStand(SoftAndWetAddon.SOFT_AND_WET.get());
        power.setResolveLevel(4);
        power.setStamina(power.getMaxStamina());
        test.assertTrue(power.getPowerType().summon(mob, power), "The husk did not summon Soft & Wet");
        power.getSummonedStandEntity().summonLockTicks = 0;
        pressAsMob(power, "shooting_mode", InputMethod.CLICK);
        test.startSequence()
                .thenExecuteAfter(12, () -> {
                    test.assertTrue(Shooting.isOn(mob), "The husk could not turn shooting on");
                    near(test, price(mob), 1, 0, "a fresh husk's price");
                    pressAsMob(power, "rapid_fire", InputMethod.HOLD);
                })
                .thenExecuteAfter(161, () -> {
                    test.assertTrue(shots.fired.size() >= 40, "The husk's held fire stopped after " + shots.fired.size() + " shots");
                    test.assertTrue(price(mob) > 1.5, "The tired husk still counts on a price of " + price(mob));
                    Map.of("rapid_fire", 15F, "charged_bomb", 60F, "item_bubble", 20F).forEach((name, cost) -> near(test,
                            power.getAbility(name).getStaminaCost(power), cost * price(mob), 0.01, "what the husk is told of " + name));
                    near(test, power.getAbility("go_beyond").getStaminaCost(power), 300, 0, "what the husk is told of go_beyond");
                })
                .thenSucceed();
    }

    private static void pressAsMob(StandPower power, String name, InputMethod method) {
        AbilityInput.keyPressMob(power.getAbility(name), power.getUser(), new FriendlyByteBuf(Unpooled.EMPTY_BUFFER), method);
    }

    /** The next shot's price as a multiple of its own cost, from what the ability tells a mob. */
    private static float price(LivingEntity user) {
        StandPower power = StandPower.get(user);
        return power.getAbility("explosive_bubble").getStaminaCost(power) / BUBBLE;
    }

    private static ServerPlayer logIn(ServerPlayer gone) {
        var server = gone.getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(gone.getGameProfile(), false);
        ServerPlayer player = new ServerPlayer(server, server.overworld(), gone.getGameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        return player;
    }

    private static void near(GameTestHelper test, double actual, double expected, double margin, String what) {
        test.assertTrue(Math.abs(actual - expected) <= margin, what + ": " + actual + ", expected " + expected);
    }

    private record Shot(long tick, float price) {}

    /** A user's shots as they enter the world, each with the price just before it. */
    private static final class Shots implements GameTestListener {
        final List<Shot> fired = new ArrayList<>();
        private final GameTestHelper test;
        private final LivingEntity user;
        private final Runnable cleanUp;
        private final Consumer<EntityJoinLevelEvent> joined = this::joined;

        Shots(GameTestHelper test, LivingEntity user, Runnable cleanUp) {
            this.test = test;
            this.user = user;
            this.cleanUp = cleanUp;
            NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, joined);
            test.testInfo.addListener(this);
        }

        private void joined(EntityJoinLevelEvent event) {
            if (event.getEntity() instanceof CombatBubbleEntity bubble && user.getUUID().equals(bubble.ownerId())) {
                fired.add(new Shot(test.getTick(), price(user)));
            }
        }

        private void close() {
            NeoForge.EVENT_BUS.unregister(joined);
            Shooting.bubbles(test.getLevel(), user.getUUID()).forEach(Entity::discard);
            cleanUp.run();
        }

        @Override public void testStructureLoaded(GameTestInfo info) {}
        @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo oldInfo, GameTestInfo newInfo, GameTestRunner runner) { close(); }
    }

    /** A player in shooting mode with a full bar who aims at the sky. */
    private static final class Shooter {
        final SoftAndWetGameTests.User user;
        final StandPower power;
        final Shots shots;
        private final GameTestHelper test;
        private final List<Float> leftAfter = new ArrayList<>();
        private float atPress;

        Shooter(GameTestHelper test, GameType mode) {
            this.test = test;
            user = new SoftAndWetGameTests.User(test);
            power = user.power;
            shots = new Shots(test, user.player, user::close);
            user.player.setGameMode(mode);
            user.summon(test);
            user.aim(new Vec3(0, 1, 0));
            power.setStamina(power.getMaxStamina());
            test.assertTrue(Shooting.toggle(user.player), "Could not turn on shooting mode");
            test.onEachTick(() -> {
                while (leftAfter.size() <= shots.fired.size()) {
                    leftAfter.add(0F);
                }
                leftAfter.set(shots.fired.size(), power.getStamina());
            });
        }

        /** What the first {@code count} shots took: read just before the next one, the held fire lets nothing come back. */
        float paidFor(int count) {
            return power.getMaxStamina() - leftAfter.get(count);
        }

        float price() {
            return ShootingStrainGameTests.price(user.player);
        }

        void press(String ability) {
            atPress = power.getStamina();
            user.press(ability, InputMethod.CLICK);
        }

        float paidSincePress() {
            return atPress - power.getStamina();
        }

        void expectPaid(float cost, String shot) {
            float price = shots.fired.getLast().price();
            test.assertTrue(price > 1.5, "The " + shot + " after ten seconds of fire went at " + price + " times its cost");
            near(test, paidSincePress(), cost * price, 0.01, "paid for the " + shot);
        }
    }
}
