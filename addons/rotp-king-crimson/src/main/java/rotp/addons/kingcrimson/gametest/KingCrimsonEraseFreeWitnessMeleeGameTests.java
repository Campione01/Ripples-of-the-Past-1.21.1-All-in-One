package rotp.addons.kingcrimson.gametest;

import io.netty.buffer.Unpooled;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.ServerPayloadContext;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.core.api.time.TimeEraseWitnesses;
import rotp.core.network.c2s.ClAimTargetPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;

/**
 * UF4-CG-D03: a player whom a witness rule lets act freely in another's erase wherever he is (The World Over Heaven's
 * holder in King Crimson's) hits the eraser as a player hits anyone: with his Stand's punch at the aims his client sends,
 * the Stand that punch calls out included, and with a vanilla attack, bare-handed or with a sword, at what his crosshair
 * picks. A player no rule lets in does none of it.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEraseFreeWitnessMeleeGameTests {
    private static final String WITNESS = "kc_test_melee_witness";
    private static final String ERASER = "kc_test_melee_eraser";
    private static final short ATTACK_KEY = 33;
    private static boolean ruleRegistered;

    private KingCrimsonEraseFreeWitnessMeleeGameTests() {}

    // The World Over Heaven's answers for its holder: all three questions, for any eraser but himself.
    private static synchronized void registerRule() {
        if (ruleRegistered) {
            return;
        }
        TimeEraseWitnesses.register(KingCrimsonAddon.id("gametest_free_witness_melee"),
                (witness, eraser, question) -> witness.getTags().contains(WITNESS) && eraser.getTags().contains(ERASER),
                TimeEraseWitnesses.Question.SEES_ERASER, TimeEraseWitnesses.Question.KEEPS_PLACE,
                TimeEraseWitnesses.Question.ACTS_FREELY);
        ruleRegistered = true;
    }

    @GameTest(template = "empty", timeoutTicks = 160, batch = "kc_free_witness_punch")
    public static void aFreeWitnessPunchesTheEraserWithTheStandHeAims(GameTestHelper helper) {
        punch(helper, true, true);
    }

    @GameTest(template = "empty", timeoutTicks = 160, batch = "kc_free_witness_called_out")
    public static void aFreeWitnessPunchCallsOutHisStandAndHitsTheEraser(GameTestHelper helper) {
        punch(helper, true, false);
    }

    @GameTest(template = "empty", timeoutTicks = 160, batch = "kc_free_witness_punch_none")
    public static void aPlayerNoRuleLetsInStillMissesTheEraserWithTheStandHeAims(GameTestHelper helper) {
        punch(helper, false, true);
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_free_witness_hand")
    public static void aFreeWitnessPicksAndHitsTheEraserBareHanded(GameTestHelper helper) {
        attack(helper, true, ItemStack.EMPTY);
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_free_witness_sword")
    public static void aFreeWitnessPicksAndHitsTheEraserWithASword(GameTestHelper helper) {
        attack(helper, true, new ItemStack(Items.DIAMOND_SWORD));
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "kc_free_witness_hand_none")
    public static void aPlayerNoRuleLetsInNeitherPicksNorHitsTheEraser(GameTestHelper helper) {
        attack(helper, false, ItemStack.EMPTY);
    }

    private static void punch(GameTestHelper helper, boolean witness, boolean summoned) {
        Scene scene = scene(helper, witness);
        ServerPlayer striker = scene.striker;
        StandPower power = summoned ? scene.fixture.kingCrimson(striker, 4) : standIn(helper, striker);
        scene.fixture.onClose(() -> {
            AbilityInput.keyRelease(ATTACK_KEY, striker);
            StandEntity stand = power.getSummonedStandEntity();
            if (stand != null) {
                LivingComponentAction.getComponent(stand).setAction(null, SyncType.NO_SYNC);
                stand.discard();
            }
        });
        EntityActionInstance[] action = new EntityActionInstance[1];
        StandEntity[] stand = new StandEntity[1];
        float[] health = new float[1];
        boolean[] performed = new boolean[1];
        boolean[] done = new boolean[1];
        helper.runAfterDelay(1, () -> scene.fixture.guarded(() -> helper.assertTrue(
                scene.fixture.startFullErase(scene.eraser).isActionSuccess, "Setup: Time Erase did not start")));
        helper.runAfterDelay(8, () -> scene.fixture.guarded(() -> {
            scene.comeBefore(helper, witness);
            helper.assertTrue((power.getSummonedStandEntity() != null) == summoned,
                    "Setup: the Stand is " + (summoned ? "not out" : "out") + " before the punch");
            if (summoned) {
                power.getSummonedStandEntity().setFinisherMeter(0);
            }
            // what his client sends as he clicks: his crosshair's aim and, with the Stand out, the Stand's, both on him
            aim(striker, scene.eraser, ClAimTargetPacket.PacketType.PLAYER);
            if (summoned) {
                aim(striker, scene.eraser, ClAimTargetPacket.PacketType.STAND);
            }
            health[0] = scene.eraser.getHealth();
            action[0] = press(helper, striker, "punch");
            stand[0] = power.getSummonedStandEntity();
            helper.assertTrue(stand[0] != null && action[0] != null,
                    "Setup: the punch did not bring out the Stand or start: Stand " + stand[0] + ", action " + action[0]);
        }));
        helper.onEachTick(() -> {
            if (action[0] == null || done[0]) {
                return;
            }
            scene.fixture.guarded(() -> {
                EntityActionInstance strike = action[0];
                if (scene.eraser.getHealth() < health[0]) {
                    done[0] = true;
                    helper.assertTrue(witness, "The punch of a player no rule lets in hit the eraser");
                    Entity struck = strike.punchedTarget != null ? strike.punchedTarget.getMainEntity() : null;
                    helper.assertTrue(struck == scene.eraser, "The eraser was hurt, but the punch struck " + struck);
                    scene.fixture.succeed();
                    return;
                }
                boolean current = LivingComponentAction.getCurEntityAction(stand[0]) == strike;
                performed[0] |= current && strike.getPhase() == ActionPhase.PERFORM;
                if (current && strike.getPhase() != ActionPhase.RECOVERY) {
                    return;
                }
                done[0] = true;
                helper.assertTrue(performed[0], "Setup: the punch ended before it struck");
                helper.assertTrue(!witness, "The punch of the witness who acts freely missed the eraser: struck "
                        + (strike.punchedTarget != null ? strike.punchedTarget.getMainEntity() : null)
                        + ", eraser health " + scene.eraser.getHealth() + " of " + health[0]
                        + ", Stand " + String.format("%.2f", stand[0].distanceTo(scene.eraser)) + " from him");
                helper.assertTrue(KingCrimsonEraseFixture.erasing(scene.eraser), "The eraser's erase ended");
                scene.fixture.succeed();
            });
        });
    }

    private static void attack(GameTestHelper helper, boolean witness, ItemStack weapon) {
        Scene scene = scene(helper, witness);
        ServerPlayer striker = scene.striker;
        striker.setItemInHand(InteractionHand.MAIN_HAND, weapon);
        helper.runAfterDelay(1, () -> scene.fixture.guarded(() -> helper.assertTrue(
                scene.fixture.startFullErase(scene.eraser).isActionSuccess, "Setup: Time Erase did not start")));
        // a weapon taken in hand charges its swing again: the attack waits for the full swing
        helper.runAfterDelay(20, () -> scene.fixture.guarded(() -> {
            scene.comeBefore(helper, witness);
            helper.assertTrue(striker.getAttackStrengthScale(0.5F) == 1.0F, "Setup: the swing is not charged");
            HitResult picked = crosshair(striker);
            Entity pickedEntity = picked instanceof EntityHitResult hit ? hit.getEntity() : null;
            float before = scene.eraser.getHealth();
            // the attack packet his client sends for the entity it picked
            striker.connection.handleInteract(ServerboundInteractPacket.createAttackPacket(scene.eraser, false));
            float dealt = before - scene.eraser.getHealth();
            if (witness) {
                helper.assertTrue(pickedEntity == scene.eraser,
                        "The crosshair of the witness who acts freely did not pick the eraser: " + picked.getType()
                                + " " + pickedEntity);
                helper.assertTrue(dealt > 0.0F, "The attack of the witness who acts freely did not hurt the eraser: health "
                        + scene.eraser.getHealth() + " of " + before);
                helper.assertTrue(weapon.isEmpty() || dealt > 1.0F, "The sword struck as a bare hand: " + dealt);
            }
            else {
                helper.assertTrue(pickedEntity != scene.eraser, "The crosshair of a player no rule lets in picked the eraser");
                helper.assertTrue(dealt == 0.0F, "The attack of a player no rule lets in hurt the eraser by " + dealt);
            }
            helper.assertTrue(KingCrimsonEraseFixture.erasing(scene.eraser), "The eraser's erase ended");
            scene.fixture.succeed();
        }));
    }

    private static Scene scene(GameTestHelper helper, boolean witness) {
        registerRule();
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(12, 8);
        ServerPlayer eraser = fixture.player("kc-melee-eraser", 8.5D, 2.0D, 2.5D);
        ServerPlayer striker = fixture.player("kc-melee-striker", 4.5D, 2.0D, 5.5D);
        fixture.kingCrimson(eraser, 4);
        eraser.addTag(ERASER);
        if (witness) {
            striker.addTag(WITNESS);
        }
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        server.setPvpAllowed(true);
        fixture.onClose(() -> server.setPvpAllowed(pvp));
        return new Scene(fixture, eraser, striker);
    }

    /** The World Over Heaven's holder in these tests: a Stand of his own, which no key has called out yet. */
    private static StandPower standIn(GameTestHelper helper, ServerPlayer player) {
        StandPower power = PowerClass.STAND.attachGet(player);
        power.setStand(KingCrimsonAddon.KING_CRIMSON.get());
        power.skipProgression();
        power.setResolveLevel(4);
        helper.assertTrue(power.getResolveLevel() == 4, "Setup: the Resolve level is " + power.getResolveLevel());
        power.setStamina(power.getMaxStamina());
        return power;
    }

    // The key as a client presses it, through the production input path.
    private static EntityActionInstance press(GameTestHelper helper, ServerPlayer user, String name) {
        StandPower power = StandPower.get(user);
        Ability base = power.getAbility(name);
        helper.assertTrue(base != null, "Setup: no ability " + name);
        var selected = power.updateAvailableMoves().getContextVariationContainer(base);
        helper.assertTrue(selected != null && selected.ability.name().equals(name)
                && AbilityInput.withConditionCheck(selected, user, InputMethod.CLICK),
                "Setup: " + name + " is not what the key presses");
        BufferingState buffer = BufferingState.clickOnly();
        var input = AbilityInput.keyPress(ATTACK_KEY, selected.ability, user, null, InputMethod.CLICK, 0, buffer,
                base.getAbilityId());
        helper.assertTrue(buffer.isActionSuccess, "Setup: the press of " + name + " failed");
        StandEntity stand = power.getSummonedStandEntity();
        return input != null && input.action instanceof EntityActionInstance action ? action
                : stand != null ? LivingComponentAction.getCurEntityAction(stand) : null;
    }

    // An aim packet his client sends, written and read as on the wire.
    private static void aim(ServerPlayer player, Entity target, ClAimTargetPacket.PacketType type) {
        ClAimTargetPacket packet = new ClAimTargetPacket(new ActionTarget(target), type);
        var handler = new ClAimTargetPacket.Handler(packet.type().id());
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), player.registryAccess());
        try {
            handler.encode(packet, buffer);
            handler.handle(handler.decode(buffer), new ServerPayloadContext(player.connection, packet.type().id()));
        }
        finally {
            buffer.release();
        }
    }

    /** What GameRenderer.pick makes the client's crosshair target, by the same calls, the player as the camera. */
    private static HitResult crosshair(ServerPlayer player) {
        double blockRange = player.blockInteractionRange();
        double entityRange = player.entityInteractionRange();
        double range = Math.max(blockRange, entityRange);
        double rangeSqr = Mth.square(range);
        Vec3 eyes = player.getEyePosition(1.0F);
        HitResult block = player.pick(range, 1.0F, false);
        double blockSqr = block.getLocation().distanceToSqr(eyes);
        if (block.getType() != HitResult.Type.MISS) {
            rangeSqr = blockSqr;
            range = Math.sqrt(blockSqr);
        }
        Vec3 view = player.getViewVector(1.0F);
        Vec3 end = eyes.add(view.x * range, view.y * range, view.z * range);
        AABB box = player.getBoundingBox().expandTowards(view.scale(range)).inflate(1.0D, 1.0D, 1.0D);
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(player, eyes, end, box,
                candidate -> !candidate.isSpectator() && candidate.isPickable(), rangeSqr);
        return entity != null && entity.getLocation().distanceToSqr(eyes) < blockSqr
                ? within(entity, eyes, entityRange) : within(block, eyes, blockRange);
    }

    private static HitResult within(HitResult hit, Vec3 eyes, double range) {
        Vec3 at = hit.getLocation();
        return at.closerThan(eyes, range) ? hit
                : BlockHitResult.miss(at, Direction.getNearest(at.x - eyes.x, at.y - eyes.y, at.z - eyes.z),
                        BlockPos.containing(at));
    }

    private record Scene(KingCrimsonEraseFixture fixture, ServerPlayer eraser, ServerPlayer striker) {
        // In his erase he walks off the body he left, to two blocks before the striker, who looks at him.
        void comeBefore(GameTestHelper helper, boolean witness) {
            helper.assertTrue(KingCrimsonEraseFixture.erasing(eraser), "Setup: the eraser is not erasing");
            helper.assertTrue(TimeEraseWitnesses.actsFreely(striker, eraser) == witness,
                    "Setup: the rule answers " + !witness + " for the striker");
            Vec3 to = helper.absoluteVec(new Vec3(6.5D, 2.0D, 5.5D));
            eraser.moveTo(to.x, to.y, to.z, 90.0F, 0.0F);
            eraser.setYHeadRot(90.0F);
            striker.lookAt(EntityAnchorArgument.Anchor.EYES, eraser.getBoundingBox().getCenter());
        }
    }
}
