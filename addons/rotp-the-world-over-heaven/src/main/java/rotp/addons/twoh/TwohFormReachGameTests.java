package rotp.addons.twoh;

import java.util.Arrays;
import java.util.function.Supplier;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads.Arm;
import rotp.addons.twoh.net.OverwriteWire.ChargePhase;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;
import rotp.core.api.entity.PlayerForms;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.impl.stands._entitybase.StandMeleeReach;

/** How far a player reaches in the body of another creature. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohFormReachGameTests {
    private static final String BATCH = "twoh_form_reach";
    private static final TargetRef HIMSELF = new TargetRef(TargetKind.SELF, -1);
    private static final double BLOCK_REACH = 4.5, ENTITY_REACH = 3;

    private TwohFormReachGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void aBodyReachesPastItsOwnFeetAsFarAsAPersonDoes(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        var person = EntityType.PLAYER.getDimensions();
        reaches(helper, player, 0, "A person");
        for (var small : new EntityType<?>[] {EntityType.SILVERFISH, EntityType.COW}) {
            helper.assertTrue(ConversionMorphs.apply(player, small, false), "He cannot be " + small);
            reaches(helper, player, 0, small + "");
        }
        for (var large : new EntityType<?>[] {EntityType.GHAST, EntityType.GIANT, EntityType.ENDER_DRAGON}) {
            helper.assertTrue(ConversionMorphs.apply(player, large, false), "He cannot be " + large);
            reaches(helper, player, toGround(large.getDimensions()) - toGround(person), large + "");
        }
        helper.assertTrue(ConversionMorphs.apply(player, EntityType.GIANT, false), "He cannot be a giant");
        double giant = player.blockInteractionRange();
        for (int percent : new int[] {-50, 100}) {
            double size = 1 + percent / 100.0;
            helper.assertTrue(TwohBodyScaleGameTests.write(player, player, percent), "His size could not be changed by " + percent);
            ConversionMorphs.refresh(player);
            near(helper, toGround(player.getDimensions(Pose.STANDING)), size * toGround(EntityType.GIANT.getDimensions()), "The body at " + size);
            near(helper, player.blockInteractionRange(), size * giant, "The reach of a giant at " + size);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_ends", timeoutTicks = 300)
    public static void theReachComesAndGoesWithTheForm(GameTestHelper helper) {
        var scene = new TwohPageAnswersGameTests.Scene(helper);
        var player = scene.player;
        TwohMaterialAreaRuntimeGameTests.giveFullCorpse(player);
        // the Corpse's left arm lengthens his reach
        double blocks = player.blockInteractionRange(), beings = player.entityInteractionRange();
        double[] stand = new double[3];
        var sequence = helper.startSequence();
        writes(sequence, scene, () -> scene.operation("attr/interaction_range", TargetMode.SELF, 50), () -> {
            near(helper, player.blockInteractionRange(), blocks * 1.5, "What he wrote on his reach");
            System.arraycopy(ofStand(scene), 0, stand, 0, stand.length);
        });
        for (var type : new EntityType<?>[] {EntityType.GIANT, EntityType.ENDER_DRAGON}) {
            writes(sequence, scene, () -> himselfAs(scene, type), () -> {
                double extra = toGround(type.getDimensions()) - toGround(EntityType.PLAYER.getDimensions());
                near(helper, player.blockInteractionRange(), (blocks + extra) * 1.5, type + ", blocks");
                near(helper, player.entityInteractionRange(), (beings + extra) * 1.5, type + ", beings");
                helper.assertTrue(Arrays.equals(stand, ofStand(scene)), type + " gave its reach to the Stand");
                helper.assertTrue(player.mayFly() == (type == EntityType.ENDER_DRAGON), type + " flies or not: " + player.mayFly());
                var written = ConversionService.recordsFor(player).getFirst();
                helper.assertTrue(ConversionService.restore(player, written.id(), () -> true).success(), type + " could not be undone");
                near(helper, player.blockInteractionRange(), blocks * 1.5, "After " + type + ", blocks");
                near(helper, player.entityInteractionRange(), beings * 1.5, "After " + type + ", beings");
            });
        }
        sequence.thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_death")
    public static void aDragonDiesAsHimselfAndKeepsItsReach(GameTestHelper helper) {
        var online = new TwohOnlinePlayer(helper, new BlockPos(1, 2, 1));
        var him = online.player();
        var dragon = ConversionResult.entity(him.serverLevel(), EntityType.ENDER_DRAGON).orElseThrow();
        var form = ConversionService.convert(him, him, dragon, 580, null, () -> true);
        helper.assertTrue(form.success() && form.representation() == him, "He did not become a dragon: " + form.code());
        double worn = him.blockInteractionRange();
        helper.assertTrue(worn > BLOCK_REACH, "The dragon does not reach farther");
        him.setHealth(0);
        him.die(him.damageSources().genericKill());
        var next = online.respawn();
        helper.assertTrue(helper.getLevel().getEntitiesOfClass(EnderDragon.class, AABB.ofSize(him.position(), 64, 64, 64)).isEmpty(),
                "A dragon was left where he died");
        helper.runAfterDelay(2, () -> {
            near(helper, next.blockInteractionRange(), worn, "After his death");
            online.logout();
            var back = online.login();
            near(helper, back.blockInteractionRange(), worn, "After he came back into the game");
            helper.assertTrue(ConversionService.restore(back, form.recordId(), () -> true).success() && PlayerForms.form(back).isEmpty(),
                    "The dragon could not be undone");
            reaches(helper, back, 0, "Himself again");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_feet", timeoutTicks = 200)
    public static void aGiantAndADragonStrikeAtTheirFeet(GameTestHelper helper) {
        var scene = new TwohPageAnswersGameTests.Scene(helper);
        TwohMaterialAreaRuntimeGameTests.giveFullCorpse(scene.player);
        var sequence = helper.startSequence();
        writes(sequence, scene, () -> himselfAs(scene, EntityType.GIANT), () -> {
            var giant = scene.player;
            Vec3 beside = giant.position().add(-giant.getBbWidth() / 2 - 0.5, 0, 0);
            BlockPos under = BlockPos.containing(beside).below();
            var before = scene.level.getBlockState(under);
            scene.onEnd(() -> scene.level.setBlockAndUpdate(under, before));
            scene.level.setBlockAndUpdate(under, Blocks.SLIME_BLOCK.defaultBlockState());
            giant.connection.handlePlayerAction(new ServerboundPlayerActionPacket(
                    ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, under, Direction.UP));
            helper.assertTrue(scene.level.getBlockState(under).isAir(), "The giant did not dig up the ground beside his feet");

            hitsBeside(scene, 50);
        });
        writes(sequence, scene, () -> himselfAs(scene, EntityType.ENDER_DRAGON), () -> hitsBeside(scene, 10));
        sequence.thenSucceed();
    }

    /** One blow of his own, as his client sends it, at what stands at his feet. */
    private static void hitsBeside(TwohPageAnswersGameTests.Scene scene, double damage) {
        var player = scene.player;
        var helper = scene.helper;
        near(helper, player.getAttributeValue(Attributes.ATTACK_DAMAGE), damage, "The strength of his blow");
        Vec3 beside = player.position().add(-player.getBbWidth() / 2 - 0.5, 0, 0);
        LivingEntity golem = EntityType.IRON_GOLEM.create(scene.level);
        golem.setNoGravity(true);
        golem.setPos(beside);
        scene.onEnd(golem::discard);
        helper.assertTrue(scene.level.addFreshEntity(golem), "Could not place the golem");
        float health = golem.getHealth();
        player.connection.handleInteract(ServerboundInteractPacket.createAttackPacket(golem, false));
        helper.assertTrue(golem.getHealth() < health, "He did not hit what stands at his feet with " + damage);
        golem.discard();
    }

    private static Operation himselfAs(TwohPageAnswersGameTests.Scene scene, EntityType<?> type) {
        return scene.form(TargetMode.SELF, FormKind.ENTITY, BuiltInRegistries.ENTITY_TYPE.getId(type), 1);
    }

    /** He presses this on the page for himself, and what follows comes when he has said his line. */
    private static void writes(GameTestSequence sequence, TwohPageAnswersGameTests.Scene scene, Supplier<Operation> operation, Runnable then) {
        sequence.thenExecute(() -> scene.dispatch(new Arm(scene.open().nonce(), HIMSELF, operation.get(), -1)))
                .thenExecuteAfter(SelfOverwriteAct.LONG.lengthTicks() + 1, () -> {
                    var end = scene.last(OverwriteChargeV2Payload.class);
                    scene.helper.assertTrue(end != null && end.phase() == ChargePhase.END && end.results().size() == 1
                            && end.results().getFirst().code() == ResultCode.SUCCESS, "He could not write this on himself: " + end);
                    then.run();
                });
    }

    /** How far the Stand strikes in full, how far at all, and how far it aims. */
    private static double[] ofStand(TwohPageAnswersGameTests.Scene scene) {
        return new double[] {StandMeleeReach.baseReach(scene.stand, scene.player), StandMeleeReach.maxReach(scene.stand, scene.player, false),
                StandEntityPunchAbility.userAimReach(scene.player, scene.stand)};
    }

    private static double toGround(EntityDimensions body) {
        return Math.hypot(body.eyeHeight(), body.width() / 2);
    }

    private static void reaches(GameTestHelper helper, ServerPlayer player, double extra, String who) {
        near(helper, player.blockInteractionRange(), BLOCK_REACH + extra, who + ", blocks");
        near(helper, player.entityInteractionRange(), ENTITY_REACH + extra, who + ", beings");
    }

    private static void near(GameTestHelper helper, double got, double expected, String what) {
        helper.assertTrue(Math.abs(got - expected) < 1.0E-4, what + ": " + got + " instead of " + expected);
    }
}
