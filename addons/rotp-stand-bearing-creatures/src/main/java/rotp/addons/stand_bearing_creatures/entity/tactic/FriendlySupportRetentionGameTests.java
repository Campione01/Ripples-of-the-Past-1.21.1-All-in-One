package rotp.addons.stand_bearing_creatures.entity.tactic;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;
import rotp.addons.stand_bearing_creatures.gametest.TemplateChunkLayout;
import rotp.addons.stand_bearing_creatures.gametest.MobStandPoolGameTests;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.stand.StandStaminaModifiers;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModSpecialActions;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FriendlySupportRetentionGameTests {
    private static final String BATCH = "mwp_friendly_support_retention";
    private static final ResourceLocation POLICY = ResourceLocation.fromNamespaceAndPath(MobsWithPowersAddon.MOD_ID, BATCH);
    private static final String FREEZE_STAMINA = "rotp_mwp:support_retention_test_freeze_stamina";
    private static final ResourceLocation STAR = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "star_platinum");
    private static final FriendlyStandSupport.Kind CREAM = FriendlyStandSupport.Kind.CREAM_STARTER;
    private static final FriendlyStandSupport.Kind PEARL = FriendlyStandSupport.Kind.PEARL_JAM;
    private static final int CREAM_COMBAT_COOLDOWN = 200;
    private static final int CREAM_CALM_COOLDOWN = 240;
    private static final int PEARL_COMBAT_COOLDOWN = 320;
    private static boolean registered;

    private FriendlySupportRetentionGameTests() {}

    @GameTest(template = "empty", batch = BATCH + "_extracted", timeoutTicks = 190)
    public static void nativeRecallReturnsAfterExtractingLastSupportSlot(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf wolf = scene.wolf(STAR);
        StandPower star = StandPower.get(wolf);
        star.getMoveset().abilities.clear();
        StandPower pearl = scene.extra(wolf, PEARL.id);
        Husk enemy = scene.enemy(wolf);
        scene.owner.setHealth(5);

        long[] pearlCast = {-1};
        StandEntity[] battleStand = new StandEntity[1];
        boolean[] sawNativeRecall = {false};
        helper.onEachTick(() -> {
            if (pearlCast[0] < 0 && visible(pearl) && scene.owner.getHealth() == 9
                    && MobStandAI.target(wolf) == enemy && enemy.getTarget() == scene.owner) {
                pearlCast[0] = cooldownUntil(wolf, PEARL) - PEARL_COMBAT_COOLDOWN;
            }
            if (battleStand[0] != null) {
                sawNativeRecall[0] |= recalling(battleStand[0]);
            }
        });
        helper.runAfterDelay(124, () -> scene.check(() -> {
            helper.assertTrue(pearlCast[0] >= 0 && scene.level.getGameTime() - pearlCast[0] < PEARL_COMBAT_COOLDOWN
                            && scene.owner.getHealth() == 9,
                    "Fixture did not witness Pearl Jam's combat emergency while the Husk targeted its owner");
            helper.assertTrue(visible(star) && !pearl.isSummoned() && MobStandAI.target(wolf) == enemy
                            && enemy.getTarget() == scene.owner,
                    "Fixture lacked a naturally returned battle Stand and a live hostile target before extraction");
            battleStand[0] = star.getSummonedStandEntity();
            helper.assertTrue(StandPowerTransitions.extract(pearl, PEARL.id).applied() && !pearl.hasPower(),
                    "The normal power transition did not extract the last support Stand");
            scene.endFight(wolf, enemy);
        }));
        helper.runAfterDelay(172, () -> {
            try (scene) {
                helper.assertTrue(MobStandAI.target(wolf) == null && sawNativeRecall[0]
                                && !star.isSummoned() && battleStand[0].isRemoved(),
                        "Star Platinum did not run and complete native recall after its last support slot and target were gone"
                                + " (native recall seen " + sawNativeRecall[0] + ", still summoned " + star.isSummoned() + ")");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_emergency", timeoutTicks = 370)
    public static void recoveringSoloCreamDisplaysTwentyTicksAndCannotCastTwice(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf wolf = scene.wolf(CREAM.id);
        StandPower cream = StandPower.get(wolf);
        Husk enemy = scene.enemy(wolf);
        cream.setStamina(cream.getMaxStamina() * 0.05F);
        scene.owner.setHealth(5);
        DisplayWindow window = new DisplayWindow(scene, cream);

        helper.runAfterDelay(48, () -> scene.check(() -> {
            helper.assertTrue(!cream.isSummoned() && scene.owner.getHealth() == 5
                            && cooldownUntil(wolf, CREAM) == 0 && StandSlots.extraSlots(wolf) == 0,
                    "The exhausted solo Cream Starter fixture spent stamina or cast before it could afford rescue");
            cream.setStamina(cream.getMaxStamina() * 0.24F);
        }));

        boolean[] woundedAgain = {false};
        boolean[] repeatedAfterCooldown = {false};
        helper.onEachTick(() -> scene.check(() -> {
            long now = scene.level.getGameTime();
            long cooldownUntil = cooldownUntil(wolf, CREAM);
            if (window.castAt < 0 && cooldownUntil > 0 && visible(cream) && scene.owner.getHealth() == 9) {
                window.capture(cooldownUntil - CREAM_COMBAT_COOLDOWN);
            }
            window.sample(now);
            if (window.castAt >= 0 && !woundedAgain[0] && now >= window.castAt + CREAM_COMBAT_COOLDOWN) {
                helper.assertTrue(TacticCooldowns.ready(wolf, CREAM.casterKey)
                                && TacticCooldowns.ready(scene.owner, CREAM.recipientKey),
                        "The two native emergency cooldowns had not expired before the repeat wound");
                helper.assertTrue(MobStandAI.target(wolf) == enemy && enemy.getTarget() == scene.owner,
                        "The original combat threat had ended before the second emergency");
                cream.setStamina(cream.getMaxStamina() * 0.24F);
                scene.owner.setHealth(5);
                woundedAgain[0] = true;
            }
            if (woundedAgain[0]) {
                repeatedAfterCooldown[0] |= cream.isSummoned() || scene.owner.getHealth() != 5
                        || cooldownUntil != window.castAt + CREAM_COMBAT_COOLDOWN;
            }
        }));
        helper.runAfterDelay(350, () -> {
            try (scene) {
                window.verify(20);
                helper.assertTrue(woundedAgain[0] && scene.level.getGameTime() >= window.castAt + CREAM_COMBAT_COOLDOWN + 40
                                && MobStandAI.target(wolf) == enemy && enemy.getTarget() == scene.owner
                                && !repeatedAfterCooldown[0] && !cream.isSummoned()
                                && Math.abs(cream.getStaminaRatio() - 0.24F) < 0.001F,
                        "Recovering Cream Starter spent a second emergency after both cooldowns had naturally expired");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_refusal", timeoutTicks = 150)
    public static void calmExtraCreamRecallsWhileMainRefusesNativeRecall(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf wolf = scene.wolf(STAR);
        StandPower main = StandPower.get(wolf);
        StandPower cream = scene.extra(wolf, CREAM.id);
        scene.owner.setHealth(12);
        DisplayWindow window = new DisplayWindow(scene, cream);
        RefusingStand[] refusing = new RefusingStand[1];

        helper.onEachTick(() -> scene.check(() -> {
            long now = scene.level.getGameTime();
            long cooldownUntil = cooldownUntil(wolf, CREAM);
            if (window.castAt < 0 && cooldownUntil > 0 && visible(cream) && scene.owner.getHealth() == 18) {
                window.capture(cooldownUntil - CREAM_CALM_COOLDOWN);
                // Establish simultaneous manifestations after the real support cast has selected its own slot.
                refusing[0] = scene.manifestRefusingMain(wolf, main);
            }
            window.sample(now);
        }));
        helper.runAfterDelay(130, () -> {
            try (scene) {
                window.verify(50);
                helper.assertTrue(refusing[0] != null && refusing[0].refusedRecalls >= 2
                                && main.getSummonedStandEntity() == refusing[0] && visible(main)
                                && !cream.isSummoned() && MobStandAI.target(wolf) == null,
                        "The extra Cream Starter did not finish its own calm recall with the refusing main Stand still out");
            }
            helper.succeed();
        });
    }

    private static long cooldownUntil(Wolf wolf, FriendlyStandSupport.Kind kind) {
        return wolf.getPersistentData().getLong(kind.casterKey);
    }

    private static boolean recalling(StandEntity stand) {
        var action = stand.getCurStandAction();
        return action != null && action.ability == ModSpecialActions.STAND_UNSUMMON.get();
    }

    private static boolean visible(StandPower power) {
        StandEntity stand = power.getSummonedStandEntity();
        return stand != null && stand.isAddedToLevel() && stand.isAlive() && !recalling(stand);
    }

    private static final class DisplayWindow {
        final Scene scene;
        final StandPower power;
        long castAt = -1;
        long recalledAt = -1;
        StandEntity stand;

        DisplayWindow(Scene scene, StandPower power) {
            this.scene = scene;
            this.power = power;
        }

        void capture(long castAt) {
            long observedDelay = scene.level.getGameTime() - castAt;
            scene.helper.assertTrue(observedDelay >= 0 && observedDelay <= 1,
                    "The visible heal did not match the native caster cooldown for this encounter");
            this.castAt = castAt;
            stand = power.getSummonedStandEntity();
        }

        void sample(long now) {
            if (castAt >= 0 && recalledAt < 0 && (!visible(power) || power.getSummonedStandEntity() != stand)) {
                recalledAt = now;
            }
        }

        void verify(int ticks) {
            scene.helper.assertTrue(castAt >= 0, "The installed goal never manifested Cream Starter for the treatment");
            long displayed = recalledAt < 0 ? -1 : recalledAt - castAt;
            scene.helper.assertTrue(displayed >= ticks && displayed <= ticks + 1
                            && !power.isSummoned() && stand.isRemoved(),
                    "Cream Starter did not keep its cast manifestation through the display and recall at expiry"
                            + " (expected " + ticks + " ticks, first recall after " + displayed + " ticks, still summoned "
                            + power.isSummoned() + ")");
        }
    }

    private static final class RefusingStand extends StandEntity {
        int refusedRecalls;

        RefusingStand(ServerLevel level) {
            super(ModEntityTypes.STAR_PLATINUM_STAND.get(), level);
        }

        @Override
        public void onUnsummonUserInput() {
            refusedRecalls++;
        }
    }

    private static final class Scene implements AutoCloseable {
        final GameTestHelper helper;
        final ServerLevel level;
        final Vec3 center;
        final ServerPlayer owner;
        final List<Mob> mobs = new ArrayList<>();

        Scene(GameTestHelper helper) {
            if (!registered) {
                StandStaminaModifiers.registerTickGain(POLICY,
                        power -> power.getUser() != null && power.getUser().getPersistentData().getBoolean(FREEZE_STAMINA)
                                ? 0.0F : 1.0F);
                registered = true;
            }
            this.helper = helper;
            level = helper.getLevel();
            center = TemplateChunkLayout.absolute(helper, new Vec3(2.5, 4, 2.5), 0.5, 15, 0.5, 5);
            UUID uuid = UUID.randomUUID();
            GameProfile profile = new GameProfile(uuid, "ret-" + uuid.toString().substring(0, 8));
            CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
            owner = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            NetworkRegistry.configureMockConnection(connection);
            level.getServer().getPlayerList().placeNewPlayer(connection, owner, cookie);
            owner.setGameMode(GameType.SURVIVAL);
            owner.setNoGravity(true);
            owner.setPos(center.add(2, 0, 0));
            owner.getFoodData().setFoodLevel(10);
            owner.getFoodData().setSaturation(0);
        }

        Wolf wolf(ResourceLocation id) {
            Wolf wolf = EntityType.WOLF.create(level);
            wolf.setPos(center);
            wolf.setNoGravity(true);
            wolf.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            wolf.tame(owner);
            wolf.setHealth(wolf.getMaxHealth());
            wolf.getPersistentData().putBoolean(FREEZE_STAMINA, true);
            add(wolf);
            helper.assertTrue(MobStandPoolGameTests.grantForTest(wolf, JojoRegistries.DEFAULT_STANDS_REG.get(id)),
                    "Fixture could not give its wolf " + id);
            StandPower power = StandPower.get(wolf);
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(CreatureBonds.isBondedTo(wolf, owner.getUUID()) && !wolf.isNoAi()
                            && wolf.goalSelector.getAvailableGoals().stream()
                                    .anyMatch(goal -> goal.getGoal() instanceof StandPowerMobGoal)
                            && level.isPositionEntityTicking(wolf.blockPosition()),
                    "Fixture needs a ticking bonded wolf with the installed native Stand goal");
            return wolf;
        }

        StandPower extra(Wolf wolf, ResourceLocation id) {
            helper.assertTrue(StandSlots.enable(wolf, POLICY, 1), "Fixture could not enable the extra Stand slot");
            StandPower power = StandSlots.power(wolf, 1);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(JojoRegistries.DEFAULT_STANDS_REG.get(id))).applied(),
                    "Fixture could not insert " + id);
            power.setStamina(power.getMaxStamina());
            return power;
        }

        Husk enemy(Wolf wolf) {
            Husk enemy = EntityType.HUSK.create(level);
            owner.setPos(center.add(2, 0, 2.5));
            enemy.setPos(center.add(3, 0, 0));
            enemy.setNoGravity(true);
            enemy.setInvulnerable(true);
            enemy.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            enemy.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(0);
            add(enemy);
            enemy.setTarget(owner);
            wolf.setTarget(enemy);
            MobStandAI.setTargetSupplier(wolf, POLICY, ignored -> enemy);
            return enemy;
        }

        void endFight(Wolf wolf, Husk enemy) {
            MobStandAI.clear(wolf, POLICY);
            wolf.setTarget(null);
            enemy.discard();
        }

        RefusingStand manifestRefusingMain(Wolf wolf, StandPower main) {
            helper.assertTrue(!main.isSummoned(), "Fixture needs the main slot free for the refusal probe");
            RefusingStand stand = new RefusingStand(level);
            EntityStandType type = (EntityStandType) main.getPowerType();
            stand.withStandType(type);
            stand.refreshDimensions();
            stand.copyPosition(wolf);
            stand.copyStandUserRotation(wolf);
            main.setSummonedStand(stand);
            type.finalizeStandSummonFromAction(wolf, main, stand, true);
            helper.assertTrue(visible(main), "Fixture could not manifest a live main Stand that refuses ordinary recall");
            return stand;
        }

        void add(Mob mob) {
            mob.getPersistentData().putBoolean(MobPowerUtil.PROCESSED_TAG, true);
            helper.assertTrue(level.addFreshEntity(mob), "Fixture could not add " + mob);
            mobs.add(mob);
        }

        void check(Runnable check) {
            try {
                check.run();
            }
            catch (RuntimeException failure) {
                close();
                throw failure;
            }
        }

        @Override
        public void close() {
            for (Mob mob : mobs) {
                if (!mob.isRemoved()) {
                    MobStandAI.clear(mob, POLICY);
                    StandSlots.unsummonAll(mob);
                    mob.discard();
                }
            }
            owner.connection.disconnect(Component.literal("Friendly support retention test complete"));
        }
    }
}
