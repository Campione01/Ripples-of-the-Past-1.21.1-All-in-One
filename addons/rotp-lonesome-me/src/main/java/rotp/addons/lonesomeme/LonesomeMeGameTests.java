package rotp.addons.lonesomeme;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.lonesomeme.arm.ArmInputPayload;
import rotp.core.client.input.controlscheme.ClientControlScheme;
import rotp.core.powersystem.ability.controls.ControlSchemeTemplate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.lonesomeme.arm.RopeArmEntity;
import rotp.addons.lonesomeme.rope.LonesomeRopeEntity;
import rotp.addons.lonesomeme.rope.RopeBindEffect;
import rotp.addons.lonesomeme.rope.RopeCurve;
import rotp.addons.lonesomeme.travel.BodyTravelEffect;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.epitaph.EpitaphEnd;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.EpitaphSessions;
import rotp.addons.kingcrimson.epitaph.record.ActorKey;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;
import rotp.addons.kingcrimson.epitaph.sandbox.PhantomFactory;
import rotp.core.api.item.LivingHandUseBlockers;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.init.ModEntityTypeTags;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(LonesomeMeAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LonesomeMeGameTests {
    private static final short KEY = 1;
    private static final ResourceLocation NULLIFICATION_SOURCE = LonesomeMeAddon.id("test_nullification");

    private LonesomeMeGameTests() {}

    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 20)
    public static void registeredMovesCostsAndConditions(GameTestHelper helper) {
        Scene scene = new Scene(helper, 13, false);
        String[] moves = {"throw_rope", "bind_target", "body_travel", "reel_in", "rope_arm", "arm_view"};
        for (String move : moves) {
            scene.check(scene.power.getAbility("lonesome_me_" + move) != null, "Donor move is not registered: " + move);
        }
        scene.check(LonesomeMeAddon.ROPE.getId().equals(LonesomeMeAddon.id("lonesome_rope"))
                        && LonesomeMeAddon.ARM.getId().equals(LonesomeMeAddon.id("rope_arm"))
                        && BuiltInRegistries.ENTITY_TYPE.get(LonesomeMeAddon.id("rope_arm")) == LonesomeMeAddon.ARM.get(),
                "Donor entity ids are not registered");
        // With no rope out, the donor's conditions refuse every rope move but the throws.
        for (String move : new String[] {"body_travel", "reel_in", "rope_arm", "arm_view"}) {
            scene.check(!scene.passesConditions(move), "No-rope condition did not refuse " + move);
        }
        scene.check(scene.passesConditions("throw_rope") && scene.passesConditions("bind_target"),
                "Throw conditions refused a free user");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 55)
    public static void actualThrowAnchorsAndReelReleases(GameTestHelper helper) {
        Scene scene = new Scene(helper, 26, false);
        scene.wall();
        float before = scene.power.getStamina();
        scene.press("throw_rope", true);
        var rope = LonesomeRopeEntity.getRopeOf(scene.user);
        scene.check(rope != null && rope.getOwner() == scene.user && !scene.power.isSummoned(),
                "Throw did not create the exact owned, non-summoning rope");
        scene.check(scene.power.getStamina() == before - 20
                        && scene.power.getAbilityCooldown("lonesome_me_throw_rope") == 30,
                "Donor throw cost or cooldown was not charged once");
        helper.runAfterDelay(7, () -> {
            scene.check(scene.anchor() == rope, "Real projectile flight did not hit its wall");
            scene.press("reel_in", true);
            scene.check(rope.isRetracting() && !rope.isAttached() && rope.getBlockPosAttachedTo().isEmpty(),
                    "Reel retained the block attachment");
            helper.runAfterDelay(8, () -> {
                scene.check(LonesomeRopeEntity.getRopeOf(scene.user) == null,
                        "Reeled rope did not end at the user's hand");
                helper.succeed();
            });
        });
    }

    // The rope is 100 blocks long for a body of size 1; the user's body size scales it.
    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 20)
    public static void theRopeIsAsLongAsTheUsersBodySize(GameTestHelper helper) {
        Scene scene = new Scene(helper, 26, false);
        for (double size : new double[] {0.5D, 1.0D, 2.0D}) {
            scene.user.getAttribute(Attributes.SCALE).setBaseValue(size);
            boolean near = stillFlies(scene, 85);
            boolean far = stillFlies(scene, 120);
            scene.check(near == (size >= 1.0D) && far == (size > 1.0D), "At size " + size
                    + " the rope still flew 85 blocks out: " + near + ", 120 blocks out: " + far);
        }
        helper.succeed();
    }

    private static boolean stillFlies(Scene scene, double out) {
        scene.check(LonesomeRopeEntity.throwRope(scene.user, false), "The rope was not thrown");
        var rope = LonesomeRopeEntity.getRopeOf(scene.user);
        rope.setDeltaMovement(Vec3.ZERO);
        rope.setPos(scene.origin.add(0, out, 0));
        rope.tick();
        return rope.getRopeState() == LonesomeRopeEntity.State.FLYING;
    }

    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 55)
    public static void bindingHitDoesNotHurtAndReelClearsRestriction(GameTestHelper helper) {
        Scene scene = new Scene(helper, 39, false);
        Cow target = scene.ropeTarget();
        float health = target.getHealth();
        scene.press("bind_target", true);
        helper.runAfterDelay(7, () -> {
            var rope = LonesomeRopeEntity.getAttachedRope(scene.user);
            scene.check(rope != null && rope.getEntityAttachedTo() == target,
                    "Real binding projectile did not capture the living anchor");
            scene.check(RopeBindEffect.isBound(target) && target.getHealth() == health,
                    "Binding failed to restrict the exact target or unexpectedly damaged it");
            scene.check(!LivingHandUseBlockers.canUseHand(target, InteractionHand.MAIN_HAND)
                            && LivingHandUseBlockers.canUseHand(scene.user, InteractionHand.MAIN_HAND),
                    "A gun must not fire from a bound hand, and only from a free one");
            Vec3 before = target.getDeltaMovement();
            scene.press("reel_in", true);
            scene.check(!RopeBindEffect.isBound(target) && target.getDeltaMovement().equals(before),
                    "Reel still restricts or yanks its former target");
            scene.check(LivingHandUseBlockers.canUseHand(target, InteractionHand.MAIN_HAND), "The hand let go fires no gun");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 80)
    public static void bodyTravelWaitsForSplitAndRestoresPhysics(GameTestHelper helper) {
        Scene scene = new Scene(helper, 52, false);
        scene.wall();
        scene.press("throw_rope", true);
        helper.runAfterDelay(7, () -> {
            var rope = scene.anchor();
            Vec3 start = scene.user.position();
            scene.user.fallDistance = 7.0F;
            scene.press("body_travel", true);
            CompoundTag inFlight = scene.power.userStandEffects.serializeNBT(scene.level.registryAccess());
            BodyTravelEffect.end(scene.user);
            scene.check(scene.user.fallDistance == 7.0F && !scene.user.noPhysics,
                    "Cancelled Body Travel did not restore the original fall distance and collision");

            scene.user.noPhysics = true;
            scene.user.resetFallDistance();
            scene.power.userStandEffects.deserializeNBT(scene.level.registryAccess(), inFlight);
            scene.power.userStandEffects.tick();
            scene.check(!BodyTravelEffect.isTravelling(scene.user) && scene.user.position().equals(start)
                            && scene.user.fallDistance == 7.0F && !scene.user.noPhysics,
                    "Body Travel save recovery replayed the trip or failed to restore the original physics");

            scene.power.setAbilityCooldown("lonesome_me_body_travel", 0);
            scene.press("body_travel", true);
            BodyTravelEffect effect = BodyTravelEffect.current(scene.user);
            scene.check(effect != null && scene.user.position().equals(start), "Body Travel did not start or snapped early");
            float health = scene.user.getHealth();
            scene.user.hurt(scene.level.damageSources().generic(), 2);
            scene.check(scene.user.getHealth() == health, "Native damage was not suppressed during travel");
            helper.runAfterDelay(4, () ->
                    scene.check(scene.user.position().distanceToSqr(start) < 0.001,
                            "Body Travel moved before the donor split completed"));
            helper.runAfterDelay(effect.getTotalTicks() + 4, () -> {
                scene.check(!BodyTravelEffect.isTravelling(scene.user)
                                && scene.user.position().distanceToSqr(effect.getFeetEnd()) < 0.001,
                        "Natural Body Travel did not reach the safe endpoint and end");
                scene.check(scene.user.isNoGravity() && !scene.user.noPhysics
                                && LonesomeRopeEntity.getRopeOf(scene.user) == rope && rope.isAttached(),
                        "Body Travel leaked physics or recalled the original rope");
                scene.check(scene.user.fallDistance == 0.0F,
                        "Successful Body Travel restored the pre-travel fall distance: " + scene.user.fallDistance);
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 55)
    public static void occupiedTravelEndpointDoesNotChargeOrMove(GameTestHelper helper) {
        RecordingPlayer player = new RecordingPlayer(helper.getLevel());
        Scene scene = new Scene(helper, 65, player);
        scene.wall();
        scene.press("throw_rope", true);
        helper.runAfterDelay(7, () -> {
            var rope = scene.anchor();
            BlockPos anchor = rope.getBlockPosAttachedTo().orElseThrow();
            scene.check(rope.getAttachFace() == Direction.NORTH, "Wall fixture did not receive a face hit");
            for (int y = 0; y < 7; y++) {
                scene.putStone(anchor.relative(Direction.NORTH).above(y));
            }
            Vec3 start = scene.user.position();
            scene.check(!scene.power.isStaminaInfinite(), "Blocked travel fixture cannot spend stamina");
            float stamina = scene.power.getStamina();
            player.actionBar.clear();
            scene.press("body_travel", false);
            scene.check(scene.user.position().equals(start) && !BodyTravelEffect.isTravelling(scene.user)
                            && scene.power.getStamina() == stamina
                            && scene.power.getAbilityCooldown("lonesome_me_body_travel") == 0,
                    "Occupied endpoint admitted travel or charged for a denied route");
            scene.check(player.actionBar.equals(List.of(Component.translatable(
                            "jojo.message.action_condition.lonesome_me_destination_blocked"))),
                    "Occupied endpoint did not send one localized action-bar refusal: " + player.actionBar);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 90)
    public static void detachedArmActsFromRopeEndOnlyForItsOwnToken(GameTestHelper helper) {
        Scene scene = new Scene(helper, 78, true);
        ServerPlayer owner = (ServerPlayer) scene.user;
        scene.wall();
        scene.press("throw_rope", true);
        helper.runAfterDelay(7, () -> {
            var rope = scene.anchor();
            BlockPos anchorPos = rope.getBlockPosAttachedTo().orElseThrow();
            scene.press("rope_arm", true);
            RopeArmEntity arm = RopeArmEntity.getArmOf(owner);
            scene.check(arm != null && arm.getRope() == rope && !arm.isActive() && !arm.isReturning(),
                    "Rope Arm did not send one outbound arm along the attached rope");
            scene.check(!RopeArmEntity.acceptInput(owner, UUID.randomUUID(), true, false),
                    "A stale arm token was accepted");
            scene.check(!LivingHandUseBlockers.canUseHand(owner, InteractionHand.MAIN_HAND)
                            && !LivingHandUseBlockers.canUseHand(owner, InteractionHand.OFF_HAND),
                    "A gun can be fired from the body while its arm is out on the rope");
            helper.runAfterDelay(11, () -> {
                scene.check(arm.isActive() && scene.stonesLeft() == scene.stones.size(),
                        "The arm acted without input for its own token");
                scene.press("arm_view", true);
                scene.check(arm.isViewing(), "Arm View did not switch the arm's camera state");
                scene.check(RopeArmEntity.acceptInput(owner, arm.getUUID(), true, false),
                        "The arm refused its owner's input");
                helper.runAfterDelay(3, () -> {
                    scene.check(scene.stonesLeft() == scene.stones.size() - 1,
                            "The arm did not mine at the rope end, six blocks from its owner");
                    helper.runAfterDelay(3, () -> {
                        scene.check(!scene.level.getBlockState(anchorPos).isAir() || arm.isReturning() || arm.isRemoved(),
                                "The arm did not return once its anchor was gone");
                        helper.succeed();
                    });
                });
            });
        });
    }

    // Evidence pass 2, row 4: with the skill bar's mouse templates, the click meant to mine at the arm threw a new rope.
    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 90)
    public static void mouseButtonsDriveTheArmThroughItsPacket(GameTestHelper helper) {
        Scene scene = new Scene(helper, 91, true);
        ServerPlayer owner = (ServerPlayer) scene.user;
        var type = LonesomeMeAddon.STAND.get();
        List<ControlSchemeTemplate> schemes = new ArrayList<>(type.getDefaultMoveset().controlSchemes.values());
        schemes.add(type.makeDefaultControlSchemeTemplate());
        for (ControlSchemeTemplate scheme : schemes) {
            scheme.defaultGroup.separateBinds.forEach((move, bind) -> scene.check(
                    !ClientControlScheme.Bind.isAttackOrUseButton(bind.getSecond()),
                    "The attack/use button is bound to " + move + ", so a click at the arm presses it"));
            scheme.defaultGroup.additionalSeparateBinds.forEach(bind -> scene.check(
                    !ClientControlScheme.Bind.isAttackOrUseButton(bind.input()),
                    "The attack/use button is bound to " + bind.ability() + ", so a click at the arm presses it"));
        }
        scene.wall();
        scene.press("throw_rope", true);
        helper.runAfterDelay(7, () -> {
            var rope = scene.anchor();
            scene.press("rope_arm", true);
            RopeArmEntity arm = RopeArmEntity.getArmOf(owner);
            scene.check(arm != null, "Rope Arm did not detach the arm");
            helper.runAfterDelay(11, () -> {
                owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHIELD));
                scene.sendArmInput(owner, new ArmInputPayload(arm.getUUID(), false, true));
                helper.runAfterDelay(2, () -> {
                    scene.check(owner.isUsingItem() && LivingHandUseBlockers.canUseHand(owner, InteractionHand.MAIN_HAND)
                                    && !LivingHandUseBlockers.canUseHand(owner, InteractionHand.OFF_HAND),
                            "Only the use the arm has begun at the rope end may go on; using=" + owner.isUsingItem());
                    owner.stopUsingItem();
                    owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    scene.sendArmInput(owner, new ArmInputPayload(arm.getUUID(), true, false));
                    helper.runAfterDelay(3, () -> {
                        scene.check(scene.stonesLeft() == scene.stones.size() - 1,
                                "The attack packet did not mine at the rope end");
                        scene.check(rope.isAlive() && LonesomeRopeEntity.getRopeOf(owner) == rope,
                                "The attack click replaced the rope");
                        helper.succeed();
                    });
                });
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 90)
    public static void anArmUnderACeilingStrikesWhatItsOwnerSees(GameTestHelper helper) {
        Scene scene = new Scene(helper, 364, true);
        ServerPlayer owner = (ServerPlayer) scene.user;
        BlockPos above = owner.blockPosition().above(6);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) scene.putStone(above.offset(dx, 0, dz));
        }
        owner.setXRot(-90.0F);
        scene.press("throw_rope", true);
        helper.runAfterDelay(15, () -> {
            scene.check(scene.anchor().getAttachFace() == Direction.DOWN, "Setup: the rope does not hang from the ceiling");
            owner.setXRot(90.0F);
            // This player does not tick, so the strength of the blow has to be there at once.
            owner.getAttribute(Attributes.ATTACK_SPEED).setBaseValue(1000.0);
            scene.press("rope_arm", true);
            RopeArmEntity arm = RopeArmEntity.getArmOf(owner);
            scene.check(arm != null, "Rope Arm did not detach the arm");
            helper.runAfterDelay(11, () -> {
                scene.check(arm.isActive() && RopeCurve.isSolid(scene.level, BlockPos.containing(arm.getEyePosition(1.0F))),
                        "Setup: the arm's own eye is not in the ceiling");
                Cow cow = scene.ropeTarget();
                cow.setPos(arm.getX(), arm.getY() - 3.0, arm.getZ());
                scene.check(arm.pick(LonesomeMeAddon.armReach(owner), 1.0F, false).getType() == HitResult.Type.MISS,
                        "The crosshair of the arm is on the ceiling it hangs from");
                float before = cow.getHealth();
                scene.sendArmInput(owner, new ArmInputPayload(arm.getUUID(), true, false));
                helper.runAfterDelay(3, () -> {
                    scene.check(cow.getHealth() < before && scene.stonesLeft() == scene.stones.size(), "The blow left the cow at "
                            + cow.getHealth() + " of " + before + " and " + scene.stonesLeft() + " of " + scene.stones.size() + " stones");
                    helper.succeed();
                });
            });
        });
    }

    // King Crimson's Epitaph room ticks copies (EntitySimulations), loaded from their entity's saved data under a UUID of their
    // own and never in the level; its lookups answer only its copies, and a copy's removal is replayed on the real entity. The
    // copy of a rope whose owner is not in the room outwaits a restored rope's wait for its owner; a rope that is no copy does not.
    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 20)
    public static void aSimulatedCopyOfARopeWhoseOwnerIsNotInTheRoomStays(GameTestHelper helper) {
        Scene scene = new Scene(helper, 104, false);
        scene.press("throw_rope", true);
        LonesomeRopeEntity rope = LonesomeRopeEntity.getRopeOf(scene.user);
        scene.check(rope != null, "Setup: no real rope was thrown");
        CompoundTag saved = rope.saveWithoutId(new CompoundTag());
        UUID absent = UUID.randomUUID();
        LonesomeRopeEntity copy = loadedFor(scene.level, saved, absent);
        LonesomeRopeEntity restored = loadedFor(scene.level, saved, absent);
        ResourceLocation rule = LonesomeMeAddon.id("gametest_simulated_rope");
        EntitySimulations.register(rule, entity -> entity == copy);
        try {
            // past the 200 ticks a restored rope waits for its owner
            for (int tick = 0; tick < 250; tick++) {
                for (LonesomeRopeEntity loaded : List.of(copy, restored)) {
                    if (!loaded.isRemoved()) {
                        loaded.tick();
                    }
                }
            }
        }
        finally {
            EntitySimulations.unregister(rule);
        }
        scene.check(!copy.isRemoved(),
                "A copy of a rope whose owner is not in the room took itself away: its removal is replayed on the real rope");
        scene.check(restored.isRemoved(), "Control: a restored rope whose owner never came stayed");
        scene.check(rope.isAlive() && LonesomeRopeEntity.getRopeOf(scene.user) == rope, "The real rope went");
        helper.succeed();
    }

    // An arm discards itself whenever it is loaded and whenever it has no owner, and King Crimson's Epitaph room makes its
    // copies by loading them (simulated from before they read their saved data) and never gives an arm's copy its owner; the
    // room replays a copy's removal on the real arm. Through the room's own build and run, the copy of an arm stays. An arm
    // that is no copy still goes, loaded or left without its owner.
    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 40)
    public static void aSimulatedCopyOfAnArmTheRoomMakesStays(GameTestHelper helper) {
        helper.assertTrue(ModList.get().isLoaded("rotp_kingcrimson"), "Setup: King Crimson is not loaded in the test server");
        Scene scene = new Scene(helper, 117, true);
        ServerPlayer owner = (ServerPlayer) scene.user;
        scene.wall();
        scene.press("throw_rope", true);
        helper.runAfterDelay(7, () -> {
            scene.anchor();
            scene.press("rope_arm", true);
            RopeArmEntity arm = RopeArmEntity.getArmOf(owner);
            scene.check(arm != null, "Setup: Rope Arm did not detach the arm");
            String broken = Epitaph.foresee(scene, arm);
            scene.check(broken == null, broken);
            scene.check(arm.isAlive() && RopeArmEntity.getArmOf(owner) == arm, "The real arm went");
            RopeArmEntity loaded = LonesomeMeAddon.ARM.get().create(scene.level);
            loaded.load(arm.saveWithoutId(new CompoundTag()));
            RopeArmEntity ownerless = LonesomeMeAddon.ARM.get().create(scene.level);
            ownerless.moveTo(arm.getX(), arm.getY(), arm.getZ(), 0.0F, 0.0F);
            ownerless.tick();
            scene.check(loaded.isRemoved() && ownerless.isRemoved(),
                    "Control: an arm that is no copy stayed, loaded " + !loaded.isRemoved() + ", without its owner " + !ownerless.isRemoved());
            helper.succeed();
        });
    }

    // King Crimson's types stay out of the test class's own method signatures, which the game test registry reads.
    private static final class Epitaph {
        private Epitaph() {}

        /** A King Crimson user foresees the arm, through to the end of the foresight; what broke, or null. */
        static @Nullable String foresee(Scene scene, RopeArmEntity arm) {
            List<Runnable> restore = new ArrayList<>();
            List<RopeArmEntity> copies = new ArrayList<>();
            List<Boolean> simulatedAtLoad = new ArrayList<>();
            ServerPlayer user = null;
            EpitaphSession session = null;
            try {
                restore.add(KingCrimsonConfig.TestOverrides.form(KingCrimsonConfig.EpitaphForm.FULL_PREDICTION));
                int budget = KingCrimsonConfig.EPITAPH_SIM_BUDGET_MILLIS.get();
                boolean follows = KingCrimsonConfig.EPITAPH_USER_FOLLOWS_PHANTOM.get();
                restore.add(() -> KingCrimsonConfig.EPITAPH_SIM_BUDGET_MILLIS.set(budget));
                restore.add(() -> KingCrimsonConfig.EPITAPH_USER_FOLLOWS_PHANTOM.set(follows));
                KingCrimsonConfig.EPITAPH_SIM_BUDGET_MILLIS.set(0);
                KingCrimsonConfig.EPITAPH_USER_FOLLOWS_PHANTOM.set(false);
                user = player(scene.level, scene.origin.add(-3.0, 0.0, 0.0));
                StandPower power = PowerClass.STAND.attachGet(user);
                power.setStand(KingCrimsonAddon.KING_CRIMSON.get());
                power.skipProgression();
                power.setResolveLevel(2);
                if (!KingCrimsonAddon.KING_CRIMSON.get().summon(user, power)) return "Setup: King Crimson did not come out";
                power.setStamina(power.getMaxStamina());
                PhantomFactory.beforeLoad = copy -> {
                    if (copy instanceof RopeArmEntity armCopy) {
                        copies.add(armCopy);
                        simulatedAtLoad.add(EntitySimulations.isSimulated(copy));
                    }
                };
                session = EpitaphSessions.predict(user, List.of(arm));
                PhantomFactory.beforeLoad = null;
                if (session == null) return "Setup: no prediction began";
                if (copies.size() != 1 || simulatedAtLoad.contains(false)) {
                    return "Setup: the arm's copies were not simulated as they read their saved data: " + simulatedAtLoad;
                }
                session.foreseeAll();
                RopeArmEntity copy = copies.get(0);
                ActorKey key = ActorKey.of(arm);
                int removals = 0;
                for (int tick = 0; tick <= session.record().foresight(); tick++) {
                    for (RecordedOp op : session.record().ops(tick)) {
                        if (op instanceof RecordedOp.Remove removal && removal.actor().equals(key)) removals++;
                    }
                }
                if (copy.isRemoved() || removals > 0) {
                    return "A copy of an arm took itself away in the room: its removal is replayed on the real arm (removed "
                            + copy.getRemovalReason() + ", removals recorded " + removals + ")";
                }
                return null;
            }
            finally {
                PhantomFactory.beforeLoad = null;
                if (session != null && !session.ended()) session.end(EpitaphEnd.CANCELLED);
                if (user != null) {
                    StandEntity stand = StandPower.get(user) == null ? null : StandPower.get(user).getSummonedStandEntity();
                    if (stand != null) stand.discard();
                    if (!user.isRemoved()) scene.level.removePlayerImmediately(user, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
                }
                for (int i = restore.size() - 1; i >= 0; i--) restore.get(i).run();
            }
        }

        // A server player in the level, on a connection that sends nothing.
        private static ServerPlayer player(ServerLevel level, Vec3 at) {
            MinecraftServer server = level.getServer();
            GameProfile profile = new GameProfile(UUID.randomUUID(), "LonesomeEpitaphFixture");
            ServerPlayer user = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            new ServerGamePacketListenerImpl(server, connection, user, CommonListenerCookie.createInitial(profile, false)) {
                @Override public void send(Packet<?> packet) {}
                @Override public void send(Packet<?> packet, @Nullable PacketSendListener listener) {}
            };
            user.moveTo(at.x, at.y, at.z, -90.0F, 0.0F);
            level.addNewPlayer(user);
            user.setGameMode(GameType.SURVIVAL);
            return user;
        }
    }

    // As the room makes a copy: the rope's saved data under another UUID, its owner's UUID as given.
    private static LonesomeRopeEntity loadedFor(ServerLevel level, CompoundTag saved, UUID owner) {
        CompoundTag data = saved.copy();
        data.putUUID("UUID", UUID.randomUUID());
        data.putUUID("Owner", owner);
        data.putUUID("RopeOwner", owner);
        LonesomeRopeEntity loaded = LonesomeMeAddon.ROPE.get().create(level);
        loaded.load(data);
        return loaded;
    }

    // Alone: the range reaches into the fields beside this one.
    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, batch = "lonesome_nullification", timeoutTicks = 55)
    public static void standNullificationRangeFollowsAttachmentAndRestoresTravel(GameTestHelper helper) {
        Scene binder = new Scene(helper, 130, false);
        Scene traveller = new Scene(helper, 142, false);
        Scene holder = new Scene(helper, 150, false);
        Cow target = binder.ropeTarget();
        binder.press("bind_target", true);
        traveller.wall();
        traveller.press("throw_rope", true);
        holder.wall();
        holder.press("throw_rope", true);
        helper.runAfterDelay(7, () -> {
            LonesomeRopeEntity boundRope = LonesomeRopeEntity.getAttachedRope(binder.user);
            binder.check(boundRope != null && boundRope.getEntityAttachedTo() == target
                            && RopeBindEffect.isBoundTo(target, boundRope),
                    "Fixture did not bind the target through a real rope hit");

            // A target can move before the rope entity's next tick updates its tip.
            Vec3 oldTip = boundRope.getBoundingBox().getCenter();
            target.setPos(target.getX() + 2.0, target.getY(), target.getZ());
            binder.check(target.getBoundingBox().minX > oldTip.x + 0.25,
                    "Fixture did not move the target clear of the field around the stale tip");
            binder.check(boundRope.getType().is(ModEntityTypeTags.NULLIFICATION_EXEMPT),
                    "Fixture did not load Lonesome Me's nullification ownership tag");
            StandNullificationEvent.post(holder.user, oldTip, 0.25, NULLIFICATION_SOURCE);
            binder.check(boundRope.isAlive(), "Range nullification discarded a rope using its stale tip");
            binder.check(RopeBindEffect.isBoundTo(target, boundRope),
                    "Range nullification at a stale rope tip reached an out-of-range binding");

            target.addEffect(new MobEffectInstance(ModStatusEffects.IMMOBILIZE, 160, 1));
            target.fallDistance = 7.0F;
            StandNullificationEvent.post(holder.user, target.getBoundingBox().getCenter(), 0.5, NULLIFICATION_SOURCE);
            binder.check(boundRope.isRemoved() && LonesomeRopeEntity.getRopeOf(binder.user) == null
                            && binder.power.userStandEffects.getEffectsOfType(LonesomeMeAddon.ROPE_BIND.get()).findAny().isEmpty()
                            && !RopeBindEffect.isBound(target),
                    "Range nullification did not release the exact binding and its rope");
            var immobilize = target.getEffect(ModStatusEffects.IMMOBILIZE);
            binder.check(immobilize != null && immobilize.getAmplifier() == 1 && immobilize.getDuration() == 160,
                    "Range nullification removed the target's independent Immobilize");
            binder.check(target.fallDistance == 0 && target.hasEffect(MobEffects.SLOW_FALLING),
                    "Range nullification left the released target without landing protection");

            LonesomeRopeEntity blockRope = traveller.anchor();
            LonesomeRopeEntity holderRope = holder.anchor();
            startDispelTravel(traveller);
            startDispelTravel(holder);
            Vec3 centre = traveller.user.position().lerp(holder.user.position(), 0.5);
            StandNullificationEvent.post(holder.user, centre, 5.0, NULLIFICATION_SOURCE);
            assertDispelTravelEnded(traveller);
            holder.check(BodyTravelEffect.isTravelling(holder.user) && LonesomeRopeEntity.getRopeOf(holder.user) == holderRope,
                    "Range nullification ended the caster's own power");
            traveller.check(LonesomeRopeEntity.getAttachedRope(traveller.user) == blockRope,
                    "Range nullification reached the traveller's out-of-range block anchor");

            BlockPos block = blockRope.getBlockPosAttachedTo().orElseThrow();
            StandNullificationEvent.post(holder.user, Vec3.atCenterOf(block), 0.25, NULLIFICATION_SOURCE);
            traveller.check(blockRope.isRemoved() && traveller.level.getBlockState(block).is(Blocks.STONE),
                    "Range nullification did not end exactly the block attachment");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = LonesomeMeAddon.MOD_ID, timeoutTicks = 55)
    public static void standNullificationContactUsesExactBodyAndRecallsArm(GameTestHelper helper) {
        Scene binder = new Scene(helper, 163, true);
        Scene nearby = new Scene(helper, 176, false);
        Scene traveller = new Scene(helper, 189, false);
        Scene holder = new Scene(helper, 202, false);
        Cow target = binder.ropeTarget();
        Cow bystander = nearby.ropeTarget();
        binder.press("bind_target", true);
        nearby.press("bind_target", true);
        traveller.wall();
        traveller.press("throw_rope", true);
        holder.wall();
        holder.press("throw_rope", true);
        helper.runAfterDelay(7, () -> {
            LonesomeRopeEntity rope = LonesomeRopeEntity.getAttachedRope(binder.user);
            LonesomeRopeEntity otherRope = LonesomeRopeEntity.getAttachedRope(nearby.user);
            binder.check(rope != null && rope.getEntityAttachedTo() == target && RopeBindEffect.isBoundTo(target, rope),
                    "Fixture did not attach a binding rope to the contact body");
            nearby.check(otherRope != null && otherRope.getEntityAttachedTo() == bystander
                            && RopeBindEffect.isBoundTo(bystander, otherRope),
                    "Fixture did not attach a binding rope to the bystander");
            binder.press("rope_arm", true);
            RopeArmEntity arm = RopeArmEntity.getArmOf(binder.user);
            binder.check(arm != null && arm.getRope() == rope, "Fixture did not detach an arm along the exact rope");
            helper.runAfterDelay(11, () -> {
                binder.check(arm.isActive(), "Fixture arm did not reach the attached rope end");
                binder.press("arm_view", true);
                binder.check(arm.isViewing() && RopeArmEntity.blocksBodyInteraction(binder.user),
                        "Fixture arm did not take up remote interaction and view");
                startDispelTravel(traveller);
                startDispelTravel(holder);
                bystander.setPos(target.getX(), target.getY(), target.getZ());
                bystander.addEffect(new MobEffectInstance(ModStatusEffects.IMMOBILIZE, 160, 1));
                nearby.check(bystander.getBoundingBox().intersects(target.getBoundingBox()),
                        "Fixture bystander did not overlap the contact body");
                target.fallDistance = 7.0F;

                StandNullificationEvent.postContact(holder.user, List.of(target, traveller.user), NULLIFICATION_SOURCE);
                binder.check(rope.isRemoved() && !RopeBindEffect.isBound(target)
                                && binder.power.userStandEffects.getEffectsOfType(LonesomeMeAddon.ROPE_BIND.get()).findAny().isEmpty(),
                        "Contact did not release the selected body's binding and rope");
                binder.check(arm.isRemoved() && !RopeArmEntity.blocksBodyInteraction(binder.user),
                        "Contact left the bound rope's remote arm and body lock active");
                binder.check(target.fallDistance == 0 && target.hasEffect(MobEffects.SLOW_FALLING),
                        "Contact left the released target without landing protection");
                nearby.check(otherRope.isAlive() && RopeBindEffect.isBoundTo(bystander, otherRope),
                        "Contact ended a rope on an overlapping, unlisted body");
                nearby.check(bystander.hasEffect(ModStatusEffects.IMMOBILIZE),
                        "Contact removed the overlapping bystander's independent Immobilize");
                assertDispelTravelEnded(traveller);
                holder.check(BodyTravelEffect.isTravelling(holder.user), "Contact ended the holder's own Body Travel");
                helper.succeed();
            });
        });
    }

    private static void startDispelTravel(Scene scene) {
        scene.anchor();
        scene.user.setNoGravity(false);
        scene.user.fallDistance = 7.0F;
        scene.press("body_travel", true);
        scene.check(BodyTravelEffect.isTravelling(scene.user) && scene.user.noPhysics && scene.user.isNoGravity(),
                "Fixture did not start Body Travel and suspend physics");
    }

    private static void assertDispelTravelEnded(Scene scene) {
        scene.check(!BodyTravelEffect.isTravelling(scene.user) && !scene.user.noPhysics && !scene.user.isNoGravity(),
                "Nullification did not stop Body Travel through its physics restoration");
        scene.check(scene.user.fallDistance == 0 && scene.user.hasEffect(MobEffects.SLOW_FALLING),
                "Nullification left the traveller without landing protection");
    }

    private static final class RecordingPlayer extends FakePlayer {
        final List<Component> actionBar = new ArrayList<>();

        RecordingPlayer(ServerLevel level) {
            super(level, new GameProfile(UUID.randomUUID(), "LonesomeTravelFixture"));
            setGameMode(GameType.SURVIVAL);
        }

        @Override
        public void displayClientMessage(Component message, boolean actionBar) {
            if (actionBar) this.actionBar.add(message);
        }
    }

    static final class Scene implements GameTestListener {
        final GameTestHelper helper;
        final ServerLevel level;
        final Vec3 origin;
        final Player user;
        final StandPower power;
        final Set<BlockPos> stones = new HashSet<>();
        Cow cow;
        boolean closed;

        Scene(GameTestHelper helper, int height, boolean serverPlayer) {
            this(helper, height, serverPlayer ? armFixturePlayer(helper.getLevel()) : null);
        }

        private static ServerPlayer armFixturePlayer(ServerLevel level) {
            ServerPlayer player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "LonesomeArmFixture"));
            player.setGameMode(GameType.CREATIVE);
            return player;
        }

        Scene(GameTestHelper helper, int height, @Nullable ServerPlayer player) {
            this.helper = helper;
            level = helper.getLevel();
            BlockPos base = helper.absolutePos(BlockPos.ZERO);
            ChunkPos chunk = new ChunkPos(base);
            origin = new Vec3(chunk.getMiddleBlockX() + 0.5, base.getY() + height, chunk.getMiddleBlockZ() + 0.5);
            if (player != null) {
                user = player;
            }
            else {
                user = new Player(level, BlockPos.ZERO, 0, new GameProfile(UUID.randomUUID(), "LonesomeFixture")) {
                    @Override public boolean isCreative() { return false; }
                    @Override public boolean isSpectator() { return false; }
                };
            }
            helper.testInfo.addListener(this);
            user.moveTo(origin.x, origin.y, origin.z, 0, 0);
            check(level.addFreshEntity(user), "Could not add live owner");
            user.setNoGravity(true);
            power = PowerClass.STAND.attachGet(user);
            check(StandPowerTransitions.insert(power, new StandInstance(LonesomeMeAddon.STAND.get())).applied(),
                    "Could not grant the registered Stand");
            power.setStamina(power.getMaxStamina());
        }

        Cow ropeTarget() {
            Cow target = EntityType.COW.create(level);
            check(target != null, "Could not create living target");
            cow = target;
            target.setNoAi(true);
            target.setNoGravity(true);
            target.moveTo(origin.x - 0.35, origin.y, origin.z + 4, 0, 0);
            check(level.addFreshEntity(target), "Could not add living target");
            return target;
        }

        void wall() {
            BlockPos base = user.blockPosition().south(6);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = 0; dy <= 3; dy++) {
                    putStone(base.offset(dx, dy, 0));
                }
            }
        }

        void putStone(BlockPos pos) {
            check(level.isEmptyBlock(pos), "Fixture would overwrite a real block: " + pos);
            check(level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL), "Fixture block failed");
            stones.add(pos);
        }

        long stonesLeft() {
            return stones.stream().filter(pos -> level.getBlockState(pos).is(Blocks.STONE)).count();
        }

        LonesomeRopeEntity anchor() {
            var rope = LonesomeRopeEntity.getAttachedRope(user);
            check(rope != null && rope.getBlockPosAttachedTo().filter(stones::contains).isPresent(),
                    "No actual wall attachment on a fixture block");
            return rope;
        }

        boolean passesConditions(String move) {
            var ability = power.getAbility("lonesome_me_" + move);
            var selected = power.updateAvailableMoves().getContextVariationContainer(ability);
            return selected != null && AbilityInput.withConditionCheck(selected, user, InputMethod.CLICK);
        }

        void press(String move, boolean success) {
            var ability = power.getAbility("lonesome_me_" + move);
            var selected = power.updateAvailableMoves().getContextVariationContainer(ability);
            check(selected != null && AbilityInput.withConditionCheck(selected, user, InputMethod.CLICK),
                    "Input check failed before reaching " + move);
            BufferingState state = BufferingState.clickOnly();
            AbilityInput.keyPress(KEY, selected.ability, user, null, InputMethod.CLICK, 0, state, ability.getAbilityId());
            check(state.isActionSuccess == success, "Unexpected actual input result for " + move);
            AbilityInput.keyRelease(KEY, user);
        }

        // Through the payload's wire codec and its registered handler, with the sender as the handler's context player.
        void sendArmInput(ServerPlayer sender, ArmInputPayload payload) {
            RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
            try {
                ArmInputPayload.STREAM_CODEC.encode(buf, payload);
                ArmInputPayload decoded = ArmInputPayload.STREAM_CODEC.decode(buf);
                IPayloadContext context = (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
                        new Class<?>[] {IPayloadContext.class}, (proxy, method, args) -> switch (method.getName()) {
                            case "player" -> sender;
                            case "enqueueWork" -> {
                                ((Runnable) args[0]).run();
                                yield CompletableFuture.completedFuture(null);
                            }
                            default -> throw new UnsupportedOperationException(method.getName());
                        });
                ArmInputPayload.handle(decoded, context);
            }
            finally {
                buf.release();
            }
        }

        void check(boolean condition, String detail) {
            helper.assertTrue(condition, detail);
        }

        private void close() {
            if (closed) return;
            closed = true;
            BodyTravelEffect.end(user);
            RopeArmEntity.end(user);
            var rope = LonesomeRopeEntity.getRopeOf(user);
            if (rope != null) rope.discard();
            if (cow != null) cow.discard();
            user.discard();
            for (BlockPos pos : stones) {
                if (level.getBlockState(pos).is(Blocks.STONE)) level.removeBlock(pos, false);
            }
        }

        @Override public void testStructureLoaded(GameTestInfo info) {}
        @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo info, GameTestInfo rerun, GameTestRunner runner) { close(); }
    }
}
