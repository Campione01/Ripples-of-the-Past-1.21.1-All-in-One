package rotp.addons.scarymonsters.gametest;

import java.util.Set;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.google.gson.JsonParser;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.command.DinosaurCommand;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.kind.SourceClass;
import rotp.addons.scarymonsters.object.ExplosivePower;
import rotp.addons.scarymonsters.object.ObjectSources;
import rotp.addons.scarymonsters.skill.CostClass;
import rotp.addons.scarymonsters.state.SkillDinosaurData;
import rotp.core.api.creature.CreatureBackpacks;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.CreatureOrderType;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.OrderResult;

@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScarySelfDestructGameTests {
    private static final int TIMEOUT = 500 + GameTestChunkTickets.WAIT_TICKS;
    private ScarySelfDestructGameTests() {}

    @GameTest(template = "empty", batch = "scary_p_run", timeoutTicks = TIMEOUT)
    public static void tntRunsToItsEnemyAndExplodesAtSourcePower(GameTestHelper helper) {
        run(helper, "Run", f -> {
            var dino = dinosaur(f, f.at(1, 0, 0), true);
            var enemy = f.mob(EntityType.ZOMBIE, f.at(6, 0, 0));
            var start = dino.position();
            var enemyStart = enemy.position();
            var blast = new Blast(f, dino);
            issue(f, dino, enemy);
            untilBlast(f, blast, () -> {
                f.helper.assertTrue(blast.value.radius() == 4.0F
                        && blast.value.center().distanceTo(enemyStart) <= 1.5D
                        && blast.value.center().distanceTo(start) >= 2.5D, "TNT did not run and explode beside its target at power four");
                f.helper.assertTrue(dino.isRemoved() && enemy.getHealth() < enemy.getMaxHealth(),
                        "The explosion did not consume the dinosaur and hurt the enemy");
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_p_friends", timeoutTicks = TIMEOUT)
    public static void theExplosionSparesItsOwnerAndTamedWolf(GameTestHelper helper) {
        run(helper, "Friends", f -> {
            var dino = dinosaur(f, f.at(2, 0, 0), true);
            dino.setNoAi(true);
            var dog = f.mob(EntityType.WOLF, f.at(2, 0, 1));
            dog.setTame(true, true);
            dog.setOwnerUUID(f.owner.getUUID());
            var enemy = f.mob(EntityType.HUSK, f.at(3, 0, 0));
            float ownerHealth = f.owner.getHealth();
            float wolfHealth = dog.getHealth();
            var blast = new Blast(f, dino);
            f.helper.runAfterDelay(65, () -> {
                issue(f, dino, enemy);
                untilBlast(f, blast, () -> f.helper.assertTrue(f.owner.getHealth() == ownerHealth
                                && dog.getHealth() == wolfHealth && enemy.getHealth() < enemy.getMaxHealth(),
                        "The explosion did not spare both the owner and his wolf"));
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_p_griefing", timeoutTicks = TIMEOUT)
    public static void mobGriefingOffProtectsBlocks(GameTestHelper helper) {
        run(helper, "Grief", f -> checkProtection(f, false, true));
    }

    @GameTest(template = "empty", batch = "scary_p_config", timeoutTicks = TIMEOUT)
    public static void breaksBlocksOffProtectsBlocksEvenWithMobGriefing(GameTestHelper helper) {
        run(helper, "Config", f -> checkProtection(f, true, false));
    }

    @GameTest(template = "empty", batch = "scary_p_refuse", timeoutTicks = TIMEOUT)
    public static void aNonExplosiveDinosaurIsRefused(GameTestHelper helper) {
        run(helper, "Refuse", f -> {
            var ordinary = dinosaur(f, f.at(2, 0, 0), false);
            var foe = f.mob(EntityType.HUSK, f.at(4, 0, 0));
            String reason = CreatureOrders.refusal(f.owner, ordinary, type(f), OrderParam.entity(foe));
            String expected = rotp.core.api.creature.OrderResult.REFUSAL_PREFIX + CreatureOrders.REFUSED_NOT_FOR_KIND;
            f.helper.assertTrue(expected.equals(reason), "A non-explosive dinosaur was not refused: " + reason);
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_p_refuse", timeoutTicks = TIMEOUT)
    public static void theTargetRefusalDistinguishesBossesRaresFriendsAndMissingTargets(GameTestHelper helper) {
        run(helper, "Boss", f -> {
            var dino = dinosaur(f, f.at(2, 0, 0), true);
            var foe = f.mob(EntityType.WARDEN, f.at(5, 0, 0));
            var rare = ScaryInstinctGameTests.made(f, EntityType.CHICKEN, "skull_raptor", f.at(4, 0, 2));
            rare.setOwnerUuid(UUID.randomUUID());
            try {
                String tooStrong = "jojo_ripples.order.refused.self_destruct_too_strong";
                f.helper.assertTrue(tooStrong.equals(CreatureOrders.refusal(f.owner, dino, type(f), OrderParam.entity(foe))),
                        "Self-Destruct did not identify a boss target as too strong");
                f.helper.assertTrue(tooStrong.equals(CreatureOrders.refusal(f.owner, dino, type(f), OrderParam.entity(rare))),
                        "Self-Destruct did not identify a rare target as too strong");
                var friendly = OrderResult.REFUSAL_PREFIX + CreatureOrders.REFUSED_FRIENDLY_TARGET;
                f.helper.assertTrue(friendly.equals(CreatureOrders.refusal(f.owner, dino, type(f), OrderParam.entity(f.owner))),
                        "Self-Destruct did not retain the friendly-target refusal");
                OrderParam missing = OrderParam.entity(foe);
                foe.discard();
                var invalid = OrderResult.REFUSAL_PREFIX + CreatureOrders.REFUSED_NO_TARGET;
                f.helper.assertTrue(invalid.equals(CreatureOrders.refusal(f.owner, dino, type(f), missing)),
                        "Self-Destruct did not identify the invalid target");
                f.owner.setXRot(-90.0F);
                String noTarget = "jojo_ripples.order.refused.self_destruct_no_target";
                f.helper.assertTrue(noTarget.equals(DinosaurCommand.order(f.owner, List.of(dino.getId()),
                        type(f).id(), "").refusalKey()), "The dinosaur page did not explain the missing target");
            } finally {
                rare.discard();
            }
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_p_timeout", timeoutTicks = TIMEOUT)
    public static void theTwentySecondTimeoutExplodesInPlace(GameTestHelper helper) {
        run(helper, "Clock", f -> {
            var dino = dinosaur(f, f.at(3, 0, 0), true);
            dino.setNoAi(true);
            dino.setNoGravity(true);
            var foe = f.mob(EntityType.HUSK, f.at(4, 30, 0));
            var start = dino.position();
            var blast = new Blast(f, dino);
            long time = f.level.getGameTime();
            issue(f, dino, foe);
            untilBlast(f, blast, () -> f.helper.assertTrue(blast.tick - time >= 399 && blast.tick - time <= 401
                            && blast.value.center().distanceTo(start) < 0.5D,
                    "The unreachable target did not cause an in-place explosion after twenty seconds: " + (blast.tick - time)));
        });
    }

    @GameTest(template = "empty", batch = "scary_p_drops", timeoutTicks = TIMEOUT)
    public static void theSourceAndTheSkillEntryAreConsumedWithoutDrops(GameTestHelper helper) {
        run(helper, "Drops", f -> {
            type(f);
            var dino = dinosaur(f, f.at(2, 0, 0), true, "table_ankylo");
            var foe = f.mob(EntityType.HUSK, f.at(3, 0, 0));
            var data = SkillDinosaurData.get(f.level);
            data.add(dino.getUUID(), f.owner.getUUID(), Set.of(CostClass.EXPLOSIVE));
            CreatureBackpacks.items(dino).setItem(0, new ItemStack(Items.DIAMOND));
            var blast = new Blast(f, dino);
            issue(f, dino, foe);
            untilBlast(f, blast, () -> {
                f.helper.assertTrue(data.count(f.owner.getUUID(), CostClass.EXPLOSIVE) == 0,
                        "Self-destruct left a counted skill dinosaur behind");
                f.helper.assertTrue(f.level.getEntitiesOfClass(ItemEntity.class, new AABB(blast.value.center(), blast.value.center()).inflate(4))
                                .stream().noneMatch(item -> item.getItem().is(Items.TNT) || item.getItem().is(Items.DIAMOND)),
                        "Self-destruct dropped its source or backpack");
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_p_data", timeoutTicks = TIMEOUT)
    public static void aDatapackPowerIsParsedAndCapped(GameTestHelper helper) {
        run(helper, "Data", f -> {
            var parsed = ExplosivePower.parse(JsonParser.parseString("{\"fixture:charge\":9.5}").getAsJsonObject());
            float resolved = ExplosivePower.resolve(ResourceLocation.parse("fixture:charge"), parsed, 6.0D);
            float fallback = ExplosivePower.resolve(ResourceLocation.parse("fixture:unknown"), parsed, 6.0D);
            f.helper.assertTrue(resolved == 6.0F && fallback == 3.0F, "The explosive map value or its fallback was wrong");
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_p_route", timeoutTicks = TIMEOUT)
    public static void theDisguiseSlotSendsTheNearestExplosiveDinosaurAtTheAimedFoe(GameTestHelper helper) {
        run(helper, "Slot", f -> {
            var far = dinosaur(f, f.at(2, 0, 2), true);
            var near = dinosaur(f, f.at(5, 0, 2), true);
            var foe = f.mob(EntityType.HUSK, f.at(7, 0, 0));
            var id = type(f).id();
            ScaryMakeDinosaurGameTests.aim(f, foe.getBoundingBox().getCenter());
            ScaryMonstersService.disguiseDinosaur(f.owner);
            f.helper.assertTrue(!CreatureOrders.has(far, id) && CreatureOrders.active(near).stream()
                            .anyMatch(order -> order.id().equals(id) && foe.getUUID().equals(order.param().entityId())),
                    "The slot did not send the closest explosive dinosaur at the aimed foe");
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_p_target", timeoutTicks = TIMEOUT)
    public static void losingTheTargetCancelsWithoutDetonating(GameTestHelper helper) {
        run(helper, "Lost", f -> {
            var dino = dinosaur(f, f.at(2, 0, 0), true);
            var foe = f.mob(EntityType.HUSK, f.at(4, 0, 0));
            var blast = new Blast(f, dino);
            issue(f, dino, foe);
            foe.discard();
            f.helper.runAfterDelay(4, () -> {
                f.helper.assertTrue(dino.isAlive() && blast.value == null && !CreatureOrders.has(dino, type(f).id()),
                        "Self-destruct remained active or detonated after losing its target");
                f.helper.succeed();
            });
        });
    }

    private static void run(GameTestHelper helper, String name, Consumer<Fixture> body) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> body.accept(new Fixture(h, "P" + name)));
    }

    private static ScaryDinosaurEntity dinosaur(Fixture f, Vec3 pos, boolean explosive) {
        return dinosaur(f, pos, explosive, "blast_raptor");
    }

    private static ScaryDinosaurEntity dinosaur(Fixture f, Vec3 pos, boolean explosive, String id) {
        for (var bedrock : BlockPos.betweenClosed(BlockPos.containing(f.at(0, -1, -1)),
                BlockPos.containing(f.at(8, -1, 3)))) f.level.setBlockAndUpdate(bedrock, Blocks.STONE.defaultBlockState());
        var kind = DinosaurKinds.get(false, DinosaurKinds.id(id));
        var dino = ScaryMonstersAddon.DINOSAUR.get().create(f.level);
        dino.initialize(ScaryDinosaurType.MEDIUM, kind, 1, 1);
        dino.setPos(pos);
        dino.setOwnerUuid(f.owner.getUUID());
        var block = new CompoundTag();
        block.put("State", NbtUtils.writeBlockState(Blocks.TNT.defaultBlockState()));
        dino.setObjectSource(ObjectSources.BLOCK, block);
        if (explosive) dino.setSourceClasses(Set.of(SourceClass.EXPLOSIVE));
        f.helper.assertTrue(f.level.addFreshEntity(dino), "Could not spawn the test dinosaur");
        return dino;
    }

    private static CreatureOrderType type(Fixture f) {
        var order = CreatureOrders.type(ScaryMonstersAddon.id("self_destruct"));
        f.helper.assertTrue(order != null, "The explosive-source order is missing");
        return order;
    }

    private static void issue(Fixture f, ScaryDinosaurEntity dinosaur, LivingEntity target) {
        var type = type(f);
        var result = CreatureOrders.issue(f.owner, dinosaur, type, OrderParam.entity(target));
        f.helper.assertTrue(CreatureOrders.has(dinosaur, type.id()), "Self-destruct was not issued: " + result.message());
    }

    private static void checkProtection(Fixture f, boolean mobGriefing, boolean breaksBlocks) {
        var dino = dinosaur(f, f.at(2, 0, 0), true);
        var foe = f.mob(EntityType.HUSK, f.at(3, 0, 0));
        BlockPos protectedBlock = BlockPos.containing(f.at(2, 0, -1));
        f.level.setBlockAndUpdate(protectedBlock, Blocks.WHITE_WOOL.defaultBlockState());
        var rule = f.level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING);
        var setting = ScaryMonstersConfig.SELF_DESTRUCT_BREAKS_BLOCKS;
        boolean oldRule = rule.get();
        boolean oldSetting = setting.get();
        var blast = new Blast(f, dino, () -> {
            rule.set(oldRule, f.level.getServer());
            setting.set(oldSetting);
        });
        rule.set(mobGriefing, f.level.getServer());
        setting.set(breaksBlocks);
        issue(f, dino, foe);
        untilBlast(f, blast, () -> f.helper.assertTrue(blast.value.getBlockInteraction() == Explosion.BlockInteraction.KEEP
                        && f.level.getBlockState(protectedBlock).is(Blocks.WHITE_WOOL),
                "The disabled block destruction gate allowed an explosion to break blocks"));
    }

    private static void untilBlast(Fixture f, Blast blast, Runnable check) {
        f.helper.startSequence().thenWaitUntil(() -> f.helper.assertTrue(blast.value != null, "No explosion occurred"))
                .thenExecute(() -> {
                    check.run();
                    f.helper.succeed();
                });
    }

    public static final class Blast implements GameTestListener {
        private final ScaryDinosaurEntity dino;
        private final Runnable after;
        Explosion value;
        long tick;

        Blast(Fixture f, ScaryDinosaurEntity dinosaur) {
            this(f, dinosaur, () -> {});
        }

        Blast(Fixture f, ScaryDinosaurEntity dinosaur, Runnable after) {
            this.dino = dinosaur;
            this.after = after;
            f.helper.testInfo.addListener(this);
            NeoForge.EVENT_BUS.register(this);
        }

        @SubscribeEvent
        public void onStart(ExplosionEvent.Start event) {
            if (event.getExplosion().getDirectSourceEntity() == dino) {
                value = event.getExplosion();
                tick = dino.level().getGameTime();
            }
        }

        @Override public void testStructureLoaded(GameTestInfo info) {}
        @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }

        private void close() {
            NeoForge.EVENT_BUS.unregister(this);
            after.run();
        }
        @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) {}
    }
}
