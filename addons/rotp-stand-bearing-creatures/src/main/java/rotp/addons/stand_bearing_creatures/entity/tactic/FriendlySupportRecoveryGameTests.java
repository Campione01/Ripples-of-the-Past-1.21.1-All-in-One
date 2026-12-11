package rotp.addons.stand_bearing_creatures.entity.tactic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.api.MobSupportInventories;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;
import rotp.addons.stand_bearing_creatures.gametest.TemplateChunkLayout;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.stand.StandStaminaModifiers;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.init.ModSpecialActions;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FriendlySupportRecoveryGameTests {
    private static final String BATCH = "mwp_friendly_support_recovery";
    private static final ResourceLocation POLICY = ResourceLocation.fromNamespaceAndPath(MobsWithPowersAddon.MOD_ID, BATCH);
    private static final String FREEZE_STAMINA = "rotp_mwp:support_recovery_test_freeze_stamina";
    private static final ResourceLocation DIAMOND = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "crazy_diamond");
    private static final ResourceLocation GOLD = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "gold_experience");
    private static final ResourceLocation CREAM = MobStandAdapters.CREAM_STARTER;
    private static final ResourceLocation PEARL = MobStandAdapters.PEARL_JAM;
    private static final ResourceLocation DISH = ResourceLocation.fromNamespaceAndPath("rotp_pj", "pearl_jam_dish");
    private static final Map<Mob, ItemStackHandler> TEST_INVENTORIES = new WeakHashMap<>();
    private static boolean registered;

    private FriendlySupportRecoveryGameTests() {}

    private static void registerFixtures() {
        if (!registered) {
            StandStaminaModifiers.registerTickGain(POLICY,
                    power -> power.getUser() != null && power.getUser().getPersistentData().getBoolean(FREEZE_STAMINA)
                            ? 0.0F : 1.0F);
            MobSupportInventories.register(POLICY, TEST_INVENTORIES::get);
            registered = true;
        }
    }

    @GameTest(template = "empty", batch = BATCH + "_diamond", timeoutTicks = 340)
    public static void crazyDiamondKeepsItsCombatManifestationAcrossLowStamina(GameTestHelper helper) {
        combatAcrossLowStamina(helper, DIAMOND, new float[] {0.45F, 0.379F, 0.30F});
    }

    @GameTest(template = "empty", batch = BATCH + "_gold", timeoutTicks = 340)
    public static void goldExperienceKeepsFightingAtThirtyThreePercent(GameTestHelper helper) {
        combatAcrossLowStamina(helper, GOLD, new float[] {0.33F, 0.329F, 0.33F});
    }

    private static void combatAcrossLowStamina(GameTestHelper helper, ResourceLocation standId, float[] stamina) {
        Scene scene = new Scene(helper);
        Wolf wolf = scene.healer(standId);
        StandPower power = StandPower.get(wolf);
        // Keep the actor's actual native click attack and remove the other moves from this fixture power only.
        var moves = power.getMoveset().abilities;
        var punch = moves.get("punch");
        scene.check(() -> helper.assertTrue(punch instanceof StandEntityPunchAbility,
                "Fixture combat Stand has no native light punch: " + standId));
        moves.keySet().removeIf(name -> !name.equals("punch"));
        scene.enemy(wolf);
        setRatio(power, stamina[0]);
        boolean[] nativeAttack = new boolean[stamina.length];
        String[] lastSample = new String[stamina.length];
        StandEntity[] previousStand = new StandEntity[1];
        EntityActionInstance[] previousAction = new EntityActionInstance[1];
        int[] manifests = {0};
        int[] recalls = {0};
        helper.onEachTick(() -> {
            long tick = helper.getTick();
            int band = tick < 102 ? 0 : tick < 202 ? 1 : 2;
            StandEntity stand = power.getSummonedStandEntity();
            if (stand != previousStand[0]) {
                if (previousStand[0] != null) {
                    recalls[0]++;
                }
                if (stand != null) {
                    manifests[0]++;
                }
                previousStand[0] = stand;
            }
            EntityActionInstance action = stand == null ? null : stand.getCurStandAction();
            if (action != previousAction[0] && action != null && !action.isOver() && action.ability == punch) {
                nativeAttack[band] = true;
            }
            if (!nativeAttack[band]) {
                var target = MobStandAI.target(wolf);
                lastSample[band] = "tick=" + tick + ", target=" + target
                        + ", stand-to-target distance=" + (stand == null || target == null ? "unavailable" : stand.distanceTo(target))
                        + ", action=" + (action == null ? "idle" : action.ability.getClass().getSimpleName() + "/" + action.getPhase());
            }
            previousAction[0] = action;
            // Maintain each input band while leaving native power costs, action timing and cooldowns in the tick path.
            setRatio(power, stamina[band]);
        });
        helper.runAfterDelay(318, () -> {
            try (scene) {
                helper.assertTrue(manifests[0] == 1 && recalls[0] == 0 && power.isSummoned(),
                        standId + " churned its manifestation in combat across the stamina bands: "
                                + manifests[0] + " manifests and " + recalls[0] + " recalls");
                helper.assertTrue(nativeAttack[0] && nativeAttack[1] && nativeAttack[2],
                        standId + " stopped making native targeted attacks at low stamina: "
                                + Arrays.toString(nativeAttack) + "; last samples before a punch: " + Arrays.toString(lastSample));
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_reload", timeoutTicks = 170)
    public static void creamRecoverySurvivesReconstructionAtThirtyPercent(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf wolf = scene.exhaustedCream();
        Wolf[] reconstructed = new Wolf[1];
        helper.runAfterDelay(52, () -> scene.check(() -> {
            StandPower exhausted = StandPower.get(wolf);
            helper.assertTrue(!exhausted.isSummoned(), "Cream Starter did not recall after real exhaustion");
            setRatio(exhausted, 0.30F);
            reconstructed[0] = scene.reconstruct(wolf);
            helper.assertTrue(atRatio(StandPower.get(reconstructed[0]), 0.30F),
                    "Fixture did not load Cream Starter at 30 percent stamina");
            scene.owner.setHealth(12);
        }));
        helper.runAfterDelay(105, () -> scene.check(() -> {
            StandPower recovery = StandPower.get(reconstructed[0]);
            helper.assertTrue(scene.owner.getHealth() == 12 && !recovery.isSummoned() && atRatio(recovery, 0.30F),
                    "Reconstructed Cream Starter escaped recovery and treated the ordinary wound at 30 percent");
            setRatio(recovery, 0.36F);
        }));
        helper.runAfterDelay(143, () -> {
            try (scene) {
                StandPower recovery = StandPower.get(reconstructed[0]);
                helper.assertTrue(scene.owner.getHealth() == 18 && visible(recovery) && atRatio(recovery, 0.285F),
                        "Reconstructed Cream Starter did not resume its six-point calm heal at 36 percent");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_calm", timeoutTicks = 445)
    public static void creamDefersCalmRecallAndPersistsItsSpentEmergency(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf wolf = scene.exhaustedCream();
        StandPower cream = StandPower.get(wolf);
        ManifestWindow window = new ManifestWindow(scene, cream, 11, 20);
        Wolf[] reconstructed = new Wolf[1];
        helper.runAfterDelay(50, () -> scene.check(() -> {
            helper.assertTrue(!cream.isSummoned(), "Fixture did not enter recovery before offering its emergency");
            setRatio(cream, 0.24F);
            scene.owner.setHealth(5);
        }));
        helper.runAfterDelay(150, () -> scene.check(window::verify));
        // The first cast occurred by tick 90, so the native 240-tick caster and 160-tick recipient cooldowns both expire.
        helper.runAfterDelay(337, () -> scene.check(() -> {
            setRatio(cream, 0.24F);
            reconstructed[0] = scene.reconstruct(wolf);
            helper.assertTrue(atRatio(StandPower.get(reconstructed[0]), 0.24F),
                    "Fixture did not load the still-exhausted Cream Starter at 24 percent stamina");
            scene.owner.setHealth(5);
        }));
        helper.runAfterDelay(384, () -> scene.check(() -> {
            StandPower power = StandPower.get(reconstructed[0]);
            helper.assertTrue(scene.owner.getHealth() == 5 && !power.isSummoned() && atRatio(power, 0.24F),
                    "Reload let Cream Starter spend its one recovery emergency a second time");
            setRatio(power, 0.36F);
        }));
        helper.runAfterDelay(423, () -> {
            try (scene) {
                helper.assertTrue(scene.owner.getHealth() == 11 && visible(StandPower.get(reconstructed[0])),
                        "Cream Starter could not heal once the persisted recovery ended");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_switch", timeoutTicks = 185)
    public static void exhaustedCreamDefersRecallThroughTheCombatSwitchLock(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf wolf = scene.healer(PEARL);
        StandPower pearl = StandPower.get(wolf);
        StandPower cream = scene.extra(wolf, CREAM);
        Husk enemy = scene.enemy(wolf);
        setRatio(cream, 0.05F);
        scene.owner.setHealth(5);
        helper.assertTrue(StandSlots.summon(wolf, 0), "Fixture did not start with Pearl Jam manifested");
        ManifestWindow window = new ManifestWindow(scene, cream, 9, 60);
        helper.runAfterDelay(48, () -> scene.check(() -> {
            helper.assertTrue(scene.owner.getHealth() == 9 && visible(pearl) && !cream.isSummoned(),
                    "Fixture Pearl Jam did not spend its own rescue while Cream Starter was exhausted"
                            + " (owner health " + scene.owner.getHealth() + ", Pearl manifested " + visible(pearl)
                            + ", Cream manifested " + cream.isSummoned() + ", enemy pursuing owner "
                            + (enemy.getTarget() == scene.owner) + ")");
            scene.owner.setHealth(5);
            setRatio(cream, 0.24F);
        }));
        helper.runAfterDelay(168, () -> {
            try (scene) {
                window.verify();
                helper.assertTrue(!pearl.isSummoned(), "Combat lock fixture manifested Pearl Jam a second time");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_replace", timeoutTicks = 130)
    public static void replacingAnExhaustedStandDoesNotTransferRecovery(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf wolf = scene.exhaustedCream();
        StandPower slot = StandPower.get(wolf);
        ItemStackHandler backpack = scene.backpack(wolf);
        helper.runAfterDelay(55, () -> scene.check(() -> {
            helper.assertTrue(!slot.isSummoned(), "Fixture Cream Starter did not enter recovery");
            helper.assertTrue(StandPowerTransitions.replace(slot, CREAM, stand(PEARL)).applied(),
                    "Fixture could not replace Cream Starter with Pearl Jam in the same slot");
            setRatio(slot, 0.31F);
        }));
        helper.runAfterDelay(109, () -> {
            try (scene) {
                helper.assertTrue(scene.hasDish() && backpack.getStackInSlot(0).getCount() == 1 && atRatio(slot, 0.21F),
                        "Pearl Jam inherited the exhausted Cream Starter's recovery in the same slot"
                                + " (dish " + scene.hasDish() + ", ingredients " + backpack.getStackInSlot(0).getCount()
                                + ", stamina ratio " + slot.getStaminaRatio() + ")");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_ravager", timeoutTicks = 100)
    public static void pearlOnlyCooksWhileARavagerApproachesTheDistantOwner(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Wolf wolf = scene.healer(PEARL);
        scene.owner.setPos(scene.center.add(6.9, 0, 0));
        scene.owner.getFoodData().setFoodLevel(20);
        scene.layFloor();
        Ravager ravager = EntityType.RAVAGER.create(scene.level);
        ravager.setPos(scene.center.add(12.7, 0, 0));
        ravager.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 200, 5));
        scene.add(ravager);
        ravager.setTarget(scene.owner);
        ItemStackHandler backpack = scene.backpack(wolf);
        int[] approachTicks = new int[1];
        boolean[] cookedDuringApproach = new boolean[1];
        helper.onEachTick(() -> {
            boolean ownerCircleOnly = ravager.getTarget() == scene.owner && ravager.distanceTo(wolf) > 10
                    && ravager.distanceTo(scene.owner) <= 6 && ravager.getAttackTick() == 0;
            boolean approaching = ravager.getDeltaMovement().multiply(1, 0, 1)
                    .dot(scene.owner.position().subtract(ravager.position())) > 0.001D;
            if (ownerCircleOnly && approaching && approachTicks[0]++ == 0) {
                scene.owner.getFoodData().setFoodLevel(10);
            }
            cookedDuringApproach[0] |= ownerCircleOnly && approaching && scene.hasDish() && visible(StandPower.get(wolf));
        });
        helper.runAfterDelay(75, () -> {
            try (scene) {
                helper.assertTrue(approachTicks[0] >= 25 && scene.owner.distanceTo(wolf) <= 7,
                        "Fixture never had a naturally approaching Ravager in the extended owner circle for 25 ticks: " + approachTicks[0]);
                helper.assertTrue(cookedDuringApproach[0] && backpack.getStackInSlot(0).getCount() == 1
                                && scene.owner.getHealth() == scene.owner.getMaxHealth()
                                && scene.owner.getFoodData().getFoodLevel() == 10,
                        "The distant Ravager prevented a Pearl Jam-only helper from cooking for its healthy hungry owner"
                                + " (dish " + scene.hasDish() + ", ingredients " + backpack.getStackInSlot(0).getCount()
                                + ", owner health " + scene.owner.getHealth() + ", hunger "
                                + scene.owner.getFoodData().getFoodLevel() + ", approach ticks " + approachTicks[0] + ", dish while approaching " + cookedDuringApproach[0] + ")");
            }
            helper.succeed();
        });
    }

    private static StandInstance stand(ResourceLocation id) {
        return new StandInstance(JojoRegistries.DEFAULT_STANDS_REG.get(id));
    }

    private static void setRatio(StandPower power, float ratio) {
        power.setStamina(power.getMaxStamina() * ratio);
    }

    private static boolean atRatio(StandPower power, float ratio) {
        return Math.abs(power.getStaminaRatio() - ratio) < 0.001F;
    }

    private static boolean visible(StandPower power) {
        StandEntity stand = power.getSummonedStandEntity();
        return stand != null && stand.isAddedToLevel()
                && (stand.getCurStandAction() == null || stand.getCurStandAction().ability != ModSpecialActions.STAND_UNSUMMON.get());
    }

    private static final class ManifestWindow {
        final Scene scene;
        long castAt = -1;
        StandEntity manifested;
        boolean recalledEarly;
        boolean recalledAfterWindow;

        ManifestWindow(Scene scene, StandPower power, float healedHealth, int minimumTicks) {
            this.scene = scene;
            scene.helper.onEachTick(() -> {
                long now = scene.level.getGameTime();
                if (castAt < 0 && scene.helper.getTick() > 50 && scene.owner.getHealth() == healedHealth && visible(power)) {
                    castAt = now;
                    manifested = power.getSummonedStandEntity();
                }
                if (castAt >= 0 && now < castAt + minimumTicks) {
                    recalledEarly |= !visible(power) || power.getSummonedStandEntity() != manifested;
                }
                if (castAt >= 0 && now >= castAt + minimumTicks) {
                    recalledAfterWindow |= !power.isSummoned();
                }
            });
        }

        void verify() {
            scene.helper.assertTrue(castAt >= 0, "Cream Starter did not manifest for its recovery emergency");
            scene.helper.assertTrue(!recalledEarly, "Cream Starter recalled during its protected manifestation window");
            scene.helper.assertTrue(recalledAfterWindow, "Cream Starter did not recall after its protected manifestation window");
        }
    }

    private static final class Scene implements AutoCloseable {
        final GameTestHelper helper;
        final ServerLevel level;
        final Vec3 center;
        final ServerPlayer owner;
        final List<Mob> mobs = new ArrayList<>();
        final Map<BlockPos, BlockState> floor = new HashMap<>();

        Scene(GameTestHelper helper) {
            // The fixtures fill most of a template chunk. Independent batches keep live threats out of other scenes.
            registerFixtures();
            this.helper = helper;
            level = helper.getLevel();
            center = TemplateChunkLayout.absolute(helper, new Vec3(2.5, 4, 2.5), 0.5, 15, 0.5, 5);
            UUID uuid = UUID.randomUUID();
            GameProfile profile = new GameProfile(uuid, "rec-" + uuid.toString().substring(0, 8));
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

        Wolf healer(ResourceLocation id) {
            Wolf wolf = EntityType.WOLF.create(level);
            wolf.setPos(center);
            wolf.setNoGravity(true);
            wolf.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            wolf.tame(owner);
            wolf.setHealth(wolf.getMaxHealth());
            wolf.getPersistentData().putBoolean(FREEZE_STAMINA, true);
            addWolf(wolf);
            helper.assertTrue(MobPowerUtil.grantStand(wolf, JojoRegistries.DEFAULT_STANDS_REG.get(id), true),
                    "Fixture could not give its wolf " + id);
            setRatio(StandPower.get(wolf), 1);
            return wolf;
        }

        private void addWolf(Wolf wolf) {
            add(wolf);
            helper.assertTrue(CreatureBonds.isBondedTo(wolf, owner.getUUID()) && !wolf.isNoAi()
                            && wolf.goalSelector.getAvailableGoals().stream().anyMatch(goal -> goal.getGoal() instanceof StandPowerMobGoal)
                            && level.isPositionEntityTicking(wolf.blockPosition()),
                    "Fixture needs a bonded, ticking wolf with the installed Stand goal and native AI");
        }

        Wolf exhaustedCream() {
            Wolf wolf = healer(CREAM);
            helper.assertTrue(StandSlots.summon(wolf, 0), "Fixture could not manifest Cream Starter before exhausting it");
            setRatio(StandPower.get(wolf), 0.05F);
            return wolf;
        }

        Wolf reconstruct(Wolf wolf) {
            CompoundTag saved = wolf.saveWithoutId(new CompoundTag());
            remove(wolf);
            Wolf loaded = EntityType.WOLF.create(level);
            loaded.load(saved);
            addWolf(loaded);
            helper.assertTrue(loaded != wolf && loaded.getUUID().equals(wolf.getUUID())
                            && StandPower.get(loaded) != null && StandPower.get(loaded).getPowerType() != null
                            && CREAM.equals(StandPower.get(loaded).getPowerType().getId()),
                    "The loaded wolf did not retain its UUID and Cream Starter");
            return loaded;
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

        StandPower extra(Wolf wolf, ResourceLocation id) {
            helper.assertTrue(StandSlots.enable(wolf, POLICY, 1), "Fixture could not enable an extra Stand slot");
            StandPower power = StandSlots.power(wolf, 1);
            helper.assertTrue(StandPowerTransitions.insert(power, stand(id)).applied(), "Fixture could not insert " + id);
            setRatio(power, 1);
            return power;
        }

        ItemStackHandler backpack(Wolf wolf) {
            ItemStackHandler backpack = new ItemStackHandler(1);
            backpack.setStackInSlot(0, new ItemStack(Items.COOKED_BEEF, 2));
            TEST_INVENTORIES.put(wolf, backpack);
            return backpack;
        }

        boolean hasDish() {
            var component = BuiltInRegistries.DATA_COMPONENT_TYPE.get(DISH);
            return component != null && owner.getInventory().getItem(0).has(component);
        }

        void layFloor() {
            BlockPos low = BlockPos.containing(center.add(-1, -1, -1));
            BlockPos high = BlockPos.containing(center.add(13, -1, 2));
            for (BlockPos pos : BlockPos.betweenClosed(low, high)) {
                floor.put(pos.immutable(), level.getBlockState(pos));
                level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            }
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

        private void remove(Mob mob) {
            TEST_INVENTORIES.remove(mob);
            MobStandAI.clear(mob, POLICY);
            StandSlots.unsummonAll(mob);
            mob.discard();
        }

        @Override
        public void close() {
            mobs.stream().filter(mob -> !mob.isRemoved()).forEach(this::remove);
            owner.connection.disconnect(Component.literal("Friendly support recovery test complete"));
            floor.forEach(level::setBlockAndUpdate);
        }
    }
}
