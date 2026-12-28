package rotp.addons.kingcrimson.gametest;

import rotp.core.subsystems.timestop.TimeStopLearning;
import rotp.addons.kingcrimson.ability.KingCrimsonTimeEraseAbility;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import io.netty.buffer.Unpooled;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.ServerPayloadContext;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonPhase5Spec;
import rotp.addons.kingcrimson.network.BloodThrowSplashPayload;
import rotp.addons.kingcrimson.network.TimeEraseTransitionPayload;

import rotp.addons.kingcrimson.state.KingCrimsonBloodThrowService;

import rotp.addons.kingcrimson.state.KingCrimsonTemporalState;
import rotp.addons.kingcrimson.state.KingCrimsonTimeEraseShiftService;
import rotp.addons.kingcrimson.state.KingCrimsonTimeEraseStepService;
import rotp.core.api.time.event.TimeEraseRunningEvent;
import rotp.core.api.stand.BlinkLanding;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput.VariationKeyPacket;

/** Blood Throw input, costs, target selection, and impact timing. */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonBloodThrowGameTests {
    private static final String BLOOD = KingCrimsonBloodThrowService.ABILITY;
    private static final String ERASE = "kingcrimson_timeerase";
    private static final String STEP = KingCrimsonTimeEraseStepService.ABILITY;

    private KingCrimsonBloodThrowGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_blood_before_erase")
    public static void outsideThrowBlindsTheMobAndPaysForAStepBehindIt(GameTestHelper helper) {
        String title = "Blood Throw before any erase";
        Scene scene = new Scene(helper, "kc-blood-before", 14, 8);
        Pig pig = scene.place(EntityType.PIG.create(helper.getLevel()), 8.5D, 4.5D);
        helper.runAfterDelay(4, () -> scene.fixture.guarded(() -> {
            pig.setYBodyRot(0.0F);
            pig.setTarget(scene.eraser);
            scene.aim(pig);
            float stamina = scene.power.getStamina();
            Vec3 behind = pig.position().add(0.0D, 0.0D, -pig.getBbWidth() * 0.5D - 1.0D);
            int ticks = BlinkLanding.impliedTicks(scene.eraser, behind,
                    KingCrimsonTimeEraseStepService.maxTicks(scene.power));
            int stepCooldown = scene.power.getAbilityCooldownShare(
                    KingCrimsonTimeEraseStepService.cooldownTicks(scene.power, ticks));
            float cost = scene.power.getStaminaCostShare(StandAbilityStamina.effectiveCost(scene.power, 50.0F
                    + KingCrimsonTimeEraseStepService.cost(ticks)));
            scene.premise(scene.idle() && scene.throwByKey(), "the variation was refused before any erase", title);
            scene.rule(hasBriefBlindness(pig) && pig.getTarget() == null,
                    "the mob was not blinded for ten ticks and cleared of its target at the press");
            scene.rule(scene.eraser.position().distanceTo(behind) < 0.01D && scene.faces(pig),
                    "the caster did not land a block behind the mob's hitbox at its feet and face its centre");
            scene.rule(scene.idle() && scene.eraser.getHealth() == 18.0F
                            && Math.abs(stamina - scene.power.getStamina() - cost) < 0.01F
                            && scene.power.getAbilityCooldown(BLOOD) == 200
                            && stepCooldown > 0 && scene.power.getAbilityCooldown(STEP) == stepCooldown
                            && scene.power.getAbilityCooldown(ERASE) == stepCooldown,
                    "the variation did not charge Blood Throw and the linked Step's exact costs and cooldowns");
            scene.finish(title);
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_blood_step_player")
    public static void outsideThrowSplashesThePlayerForTenTicksAndStepsBehind(GameTestHelper helper) {
        String title = "Blood Throw at a player outside Time Erase";
        Scene scene = new Scene(helper, "kc-blood-step-player", 14, 8);
        ServerPlayer target = scene.fixture.player("kc-blood-step-target", 8.5D, 2.0D, 4.5D);
        helper.runAfterDelay(4, () -> scene.fixture.guarded(() -> {
            target.setYRot(0.0F);
            target.setYBodyRot(0.0F);
            scene.aim(target);
            int sent = KingCrimsonEraseFixture.listener(target).sentCount();
            int sentToCaster = KingCrimsonEraseFixture.listener(scene.eraser).sentCount();
            scene.premise(scene.throwByKey(), "the player-targeted variation was refused", title);
            var packets = KingCrimsonEraseFixture.listener(target).payloadsSince(sent, BloodThrowSplashPayload.class);
            scene.rule(packets.size() == 1 && splashTicks(target, packets.getFirst()) == 10,
                    "the target did not receive an immediate ten-tick blood screen");
            scene.rule(KingCrimsonEraseFixture.listener(scene.eraser)
                            .payloadsSince(sentToCaster, TimeEraseTransitionPayload.class).size() == 1
                            && KingCrimsonEraseFixture.listener(target)
                                    .payloadsSince(sent, TimeEraseTransitionPayload.class).isEmpty(),
                    "the Step's transition was missing for the caster or leaked to the target");
            Vec3 behind = target.position().add(0.0D, 0.0D, -target.getBbWidth() * 0.5D - 1.0D);
            scene.rule(scene.blindness(target) == null && !target.hasEffect(MobEffects.BLINDNESS)
                            && scene.eraser.position().distanceTo(behind) < 0.01D && scene.faces(target),
                    "the caster did not step behind and face the player, or the player was also blinded");
            scene.finish(title);
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_blood_step_miss")
    public static void outsideThrowWithNoTargetSpendsNothing(GameTestHelper helper) {
        String title = "Blood Throw outside Time Erase with no target";
        Scene scene = new Scene(helper, "kc-blood-step-miss", 14, 8);
        Pig pig = scene.place(EntityType.PIG.create(helper.getLevel()), 8.5D, 4.5D);
        helper.runAfterDelay(4, () -> scene.fixture.guarded(() -> {
            Vec3 before = scene.eraser.position();
            float stamina = scene.power.getStamina();
            float health = scene.eraser.getHealth();
            scene.aimAt(scene.eraser.getEyePosition().add(0.0D, 10.0D, 0.0D));
            scene.rule(!scene.throwByKey() && scene.unspent(before, stamina, health) && !hasBriefBlindness(pig),
                    "a miss moved the caster, cost resources or blinded a mob");
            scene.aim(pig);
            scene.rule(scene.throwByKey() && hasBriefBlindness(pig) && !scene.eraser.position().equals(before),
                    "reacquiring the target after a miss did not execute the immediate blood step");
            scene.finish(title);
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_blood_step_side")
    public static void outsideThrowFindsASideLandingWhenTheRearIsBlocked(GameTestHelper helper) {
        String title = "Blood Throw with a wall behind the target";
        Scene scene = new Scene(helper, "kc-blood-step-side", 14, 8);
        Pig pig = scene.place(EntityType.PIG.create(helper.getLevel()), 8.5D, 4.5D);
        for (int z = 0; z <= 3; z++) {
            helper.setBlock(new BlockPos(8, 2, z), Blocks.STONE);
            helper.setBlock(new BlockPos(8, 3, z), Blocks.STONE);
        }
        helper.runAfterDelay(4, () -> scene.fixture.guarded(() -> {
            pig.setYBodyRot(0.0F);
            scene.aim(pig);
            scene.premise(scene.throwByKey(), "the free side landing was refused", title);
            Vec3 offset = scene.eraser.position().subtract(pig.position());
            scene.rule(hasBriefBlindness(pig) && scene.faces(pig) && Math.abs(offset.y) < 0.001D
                            && offset.z < -1.0D && Math.abs(offset.x) >= 0.5D && Math.abs(offset.x) <= 1.51D
                            && helper.getLevel().noCollision(scene.eraser),
                    "the throw did not find the nearest free rear-side spot at the target's feet");
            scene.finish(title);
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_blood_step_blocked")
    public static void outsideThrowAtABoxedTargetIsRefusedWithoutCost(GameTestHelper helper) {
        String title = "Blood Throw without a legal landing";
        Scene scene = new Scene(helper, "kc-blood-step-blocked", 14, 8);
        Pig pig = scene.place(EntityType.PIG.create(helper.getLevel()), 8.5D, 4.5D);
        // Leave the aim ray open from the west. Fill every rear and rear-side landing at the target's feet.
        for (int x = 5; x <= 11; x++) {
            for (int z = 0; z <= 3; z++) {
                helper.setBlock(new BlockPos(x, 2, z), Blocks.STONE);
                helper.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
            }
        }
        helper.runAfterDelay(4, () -> scene.fixture.guarded(() -> {
            pig.setYBodyRot(0.0F);
            scene.aim(pig);
            scene.premise(KingCrimsonBloodThrowService.hasTarget(scene.eraser),
                    "the blocked landing test did not leave the target in sight", title);
            Vec3 before = scene.eraser.position();
            float stamina = scene.power.getStamina();
            float health = scene.eraser.getHealth();
            int sent = KingCrimsonEraseFixture.listener(scene.eraser).sentCount();
            scene.rule(!scene.throwByKey() && scene.unspent(before, stamina, health) && !hasBriefBlindness(pig)
                            && scene.blindness(pig) == null,
                    "a blocked landing moved the caster, spent a price or threw blood");
            scene.rule(messages(scene.eraser, sent, "rotp_kingcrimson.message.timeerase_step_blocked") == 1,
                    "the caster did not get the no-room hint");
            scene.finish(title);
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "kc_blood_key")
    public static void variationWithTheStepKeyThrowsBloodUntilAnInteractionEndsTheErase(
            GameTestHelper helper) {
        String title = "Blood Throw by the Step key";
        Scene scene = new Scene(helper, "kc-blood-key", 14, 8);
        ServerPlayer eraser = scene.eraser;
        StandPower power = scene.power;
        Pig pig = scene.place(EntityType.PIG.create(helper.getLevel()), 8.5D, 4.5D);
        helper.runAfterDelay(2, () -> scene.fixture.guarded(scene::press));
        helper.runAfterDelay(12, () -> scene.fixture.guarded(() -> {
            scene.premise(KingCrimsonEraseFixture.erasing(eraser), "no erase is running", title);
            scene.aim(pig);
            float stamina = power.getStamina();
            Vec3 beforeThrow = eraser.position();
            boolean thrown = scene.throwByKey();
            scene.rule(thrown && KingCrimsonEraseFixture.erasing(eraser) && eraser.position().equals(beforeThrow),
                    "Variation + Step during an erase moved the eraser or left " + scene.erase());
            scene.rule(eraser.getHealth() == 18.0F, "the throw took " + (20.0F - eraser.getHealth()) + " health, not 2");
            scene.rule(Math.abs(stamina - power.getStamina() - 50.0F) < 1.0F, "the throw took "
                    + (stamina - power.getStamina()) + " stamina, not 50");
            scene.rule(power.getAbilityCooldown(BLOOD) == 200, "the throw's cooldown is "
                    + power.getAbilityCooldown(BLOOD) + " ticks, not 200");
            scene.rule(scene.blindness(pig) == null, "the blood landed as it was thrown");
        }));
        helper.runAfterDelay(22, () -> scene.fixture.guarded(() -> {
            scene.premise(KingCrimsonEraseFixture.erasing(eraser), "ten ticks after the throw "
                    + "the erase is over", title);
            scene.rule(scene.blindness(pig) == null, "blood that had reached the pig landed inside the erased time");
            // On its cooldown the variation is refused, and nothing is taken.
            scene.rule(!scene.throwByKey() && eraser.getHealth() == 18.0F, "on its cooldown blood was thrown again "
                    + "(health " + eraser.getHealth() + ")");
            // With nothing under the crosshair it is refused with the message, and nothing is taken.
            power.setAbilityCooldown(BLOOD, 0, 0);
            scene.aimAt(eraser.getEyePosition().add(0.0D, 10.0D, 0.0D));
            int sent = KingCrimsonEraseFixture.listener(eraser).sentCount();
            float stamina = power.getStamina();
            boolean thrown = scene.throwByKey();
            scene.rule(!thrown && eraser.getHealth() == 18.0F && Math.abs(power.getStamina() - stamina) < 0.01F
                            && power.getAbilityCooldown(BLOOD) == 0,
                    "with nothing under the crosshair: thrown " + thrown + ", health " + eraser.getHealth()
                            + ", stamina taken " + (stamina - power.getStamina()) + ", cooldown "
                            + power.getAbilityCooldown(BLOOD));
            scene.rule(noTargetMessages(eraser, sent) == 1, "with nothing under the crosshair the eraser was told "
                    + noTargetMessages(eraser, sent) + " times that there is no target");
            // With a target again, the Step key with the variation key throws.
            scene.aim(pig);
            thrown = scene.throwByKey();
            scene.rule(thrown && eraser.getHealth() == 16.0F && power.getAbilityCooldown(BLOOD) == 200
                            && KingCrimsonEraseFixture.erasing(eraser),
                    "Variation + Step during Time Erase: thrown " + thrown
                            + ", health " + eraser.getHealth() + ", cooldown " + power.getAbilityCooldown(BLOOD) + ", "
                            + scene.erase());
            // Never the last point of his health.
            power.setAbilityCooldown(BLOOD, 0, 0);
            eraser.setHealth(2.5F);
            thrown = scene.throwByKey();
            scene.rule(thrown && eraser.getHealth() == 1.0F, "a throw at 2.5 health: thrown " + thrown + ", health left "
                    + eraser.getHealth() + ", not 1");
            power.setAbilityCooldown(BLOOD, 0, 0);
            thrown = scene.throwByKey();
            scene.rule(thrown && eraser.getHealth() == 1.0F, "a throw at 1 health: thrown " + thrown + ", health left "
                    + eraser.getHealth() + ", not 1");
        }));
        helper.runAfterDelay(28, () -> scene.fixture.guarded(() -> {
            scene.premise(KingCrimsonEraseFixture.erasing(eraser), "the erase ended before the interaction", title);
            float pigHealth = pig.getHealth();
            float stamina = power.getStamina();
            // Owner 2026-11-11: the end of an erase gives back what it did not use of its start, as a time stop does.
            KingCrimsonTemporalState running = KingCrimsonEraseFixture.state(eraser);
            float start = power.getStaminaCostShare(StandAbilityStamina.effectiveCost(power,
                    KingCrimsonPhase5Spec.TIME_ERASE_ACTIVATION_STAMINA));
            int total = running.eraseLengthTicks();
            int elapsed = running.elapsedWorldTicks(eraser.level().getGameTime());
            float shortest = TimeStopLearning.getReleasedTimeStopTicks(total, 1, KingCrimsonTimeEraseAbility.CHARGE_TICKS);
            float back = start * (1.0F - shortest / total) * (total - elapsed) / total;
            boolean taken = scene.endErase();
            scene.rule(taken && scene.idle(), "End Time Erase: taken " + taken + ", and it left " + scene.erase());
            scene.rule(back > 100.0F && Math.abs(power.getStamina() - stamina - back) < 0.01F, "the press that ended the"
                    + " erase left the bar " + (power.getStamina() - stamina) + " higher: not by the " + back
                    + " that the end of the erase gives back, and nothing else");
            scene.rule(power.getAbilityCooldown(ERASE) > 0, "the erase ended by its key has no cooldown");
            MobEffectInstance blind = scene.blindness(pig);
            scene.rule(blind != null && blind.getDuration() == 100,
                    "in the tick time came back the pig's half blindness is "
                            + (blind == null ? "none" : blind.getDuration() + " ticks") + ", not 100 ticks");
            scene.rule(pig.getHealth() == pigHealth, "the blood took " + (pigHealth - pig.getHealth())
                    + " health from the pig");
            scene.fixture.release(eraser, KingCrimsonEraseFixture.ERASE_KEY);
        }));
        helper.runAfterDelay(34, () -> scene.fixture.guarded(() -> {
            scene.premise(scene.idle(), "the erase goes on after its key ended it", title);
            power.setAbilityCooldown(BLOOD, 0, 0);
            eraser.setHealth(20.0F);
            scene.aim(pig);
            power._curAvailableMoves.update(power, power.getMoveset());
            scene.rule(scene.throwByKey() && scene.idle() && eraser.getHealth() == 18.0F
                            && power.getAbilityCooldown(BLOOD) == 200,
                    "Variation + Step while Step was cooling down after the erase did not throw");
            scene.finish(title);
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 260, batch = "kc_blood_player")
    public static void aPlayerIsAimedAtWhereTheEraserSeesHimAndTheBloodCoversHisScreenWhenHeCanSeeAgain(
            GameTestHelper helper) {
        String title = "Blood Throw at a player";
        Scene scene = new Scene(helper, "kc-blood-player", 24, 16);
        ServerPlayer eraser = scene.eraser;
        ServerLevel level = helper.getLevel();
        ServerPlayer target = scene.fixture.player("kc-blood-target", 14.5D, 2.0D, 1.5D);
        int[] sent = new int[1];
        int[] flight = new int[1];
        helper.runAfterDelay(2, () -> scene.fixture.guarded(scene::press));
        // He walks eight blocks across the eraser's view, and the eraser sees him ahead of where he is.
        for (int tick = 0; tick < 32; tick++) {
            helper.runAfterDelay(8 + tick, () -> target.setPos(target.getX(), target.getY(), target.getZ() + 0.25D));
        }
        helper.runAfterDelay(46, () -> scene.fixture.guarded(() -> {
            scene.premise(KingCrimsonEraseFixture.erasing(eraser), "no erase is running", title);
            Vec3 image = KingCrimsonTimeEraseShiftService.imageOf(eraser, target);
            scene.premise(image.distanceTo(target.position()) > 2.0D, "the other player is seen only "
                    + image.distanceTo(target.position()) + " blocks from where he is", title);
            scene.aimAt(target.getEyePosition());
            scene.rule(!KingCrimsonBloodThrowService.hasTarget(eraser), "the crosshair on where the other player is, "
                    + "and not on where the eraser sees him, has a target");
            Vec3 seenEyes = image.add(0.0D, target.getEyeHeight(), 0.0D);
            scene.aimAt(seenEyes);
            // A drop flies 1.6 blocks in a tick.
            flight[0] = Mth.ceil(eraser.getEyePosition().distanceTo(seenEyes) / 1.6D);
            scene.premise(flight[0] >= 9 && flight[0] <= 11, "the flight to his image is " + flight[0] + " ticks", title);
            sent[0] = KingCrimsonEraseFixture.listener(target).sentCount();
            scene.premise(scene.throwByKey(), "no blood was thrown at the other player's image", title);
        }));
        helper.runAfterDelay(49, () -> scene.fixture.guarded(() -> {
            scene.premise(scene.endErase() && scene.idle(), "the interaction did not end the erase", title);
            scene.fixture.release(eraser, KingCrimsonEraseFixture.ERASE_KEY);
            scene.rule(splashes(target, sent[0]) == 0, "blood three ticks into a flight of " + flight[0]
                    + " covered his screen as the erase ended");
        }));
        helper.runAfterDelay(53, () -> scene.fixture.guarded(() ->
                scene.rule(splashes(target, sent[0]) == 0, "blood seven ticks into a flight of " + flight[0]
                        + " covered his screen")));
        helper.runAfterDelay(61, () -> scene.fixture.guarded(() -> {
            scene.rule(splashes(target, sent[0]) == 1, "blood that arrived after the erase covered the other player's "
                    + "screen " + splashes(target, sent[0]) + " times, not once");
            scene.rule(scene.blindness(target) == null, "a player whose screen the blood covers is half blinded too");
            scene.rule(splashes(eraser, 0) == 0, "the eraser's own screen was covered");
            scene.rule(target.getHealth() == target.getMaxHealth(), "the blood took "
                    + (target.getMaxHealth() - target.getHealth()) + " health from the other player");
        }));
        // Blood that has arrived waits for time to come back, and lands in that tick.
        helper.runAfterDelay(66, () -> scene.fixture.guarded(scene::pressAgain));
        helper.runAfterDelay(76, () -> scene.fixture.guarded(() -> {
            scene.premise(KingCrimsonEraseFixture.erasing(eraser), "no second erase is running", title);
            scene.aimAt(KingCrimsonTimeEraseShiftService.imageOf(eraser, target).add(0.0D, target.getEyeHeight(), 0.0D));
            sent[0] = KingCrimsonEraseFixture.listener(target).sentCount();
            scene.premise(scene.throwByKey(), "no blood was thrown at the other player standing still", title);
        }));
        helper.runAfterDelay(92, () -> scene.fixture.guarded(() -> {
            scene.premise(KingCrimsonEraseFixture.erasing(eraser), "the second erase is over", title);
            scene.rule(splashes(target, sent[0]) == 0, "blood that had arrived covered his screen inside the erased time");
            scene.premise(scene.endErase() && scene.idle(), "the interaction did not end the second erase", title);
            scene.rule(splashes(target, sent[0]) == 1, "in the tick time came back the blood that had arrived covered "
                    + "his screen " + splashes(target, sent[0]) + " times, not once");
            scene.finish(title);
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 260, batch = "kc_blood_release")
    public static void releaseNeverThrowsAndAnInterruptedEraseBlindsNobody(
            GameTestHelper helper) {
        String title = "Release and interrupted Blood Throw";
        Scene scene = new Scene(helper, "kc-blood-release", 14, 8);
        ServerPlayer eraser = scene.eraser;
        StandPower power = scene.power;
        Pig pig = scene.place(EntityType.PIG.create(helper.getLevel()), 8.5D, 4.5D);
        boolean[] throwOut = {false};
        Consumer<TimeEraseRunningEvent> other = event -> {
            if (event.getEraser() == eraser && throwOut[0]) {
                throwOut[0] = false;
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, TimeEraseRunningEvent.class, other);
        scene.fixture.onClose(() -> NeoForge.EVENT_BUS.unregister(other));
        helper.runAfterDelay(2, () -> scene.fixture.guarded(scene::press));
        helper.runAfterDelay(12, () -> scene.fixture.guarded(() -> {
            scene.premise(KingCrimsonEraseFixture.erasing(eraser), "no erase is running", title);
            scene.aim(pig);
            for (boolean variation : new boolean[] {false, true}) {
                scene.fixture.variationKey(eraser, variation);
                scene.fixture.release(eraser, KingCrimsonEraseFixture.ERASE_KEY);
                scene.rule(!scene.idle() && eraser.getHealth() == 20.0F && power.getAbilityCooldown(BLOOD) == 0,
                        "X release changed the erase or threw blood, variation=" + variation);
            }
            scene.premise(scene.throwByKey(), "no blood was thrown at the pig", title);
            throwOut[0] = true;
        }));
        helper.runAfterDelay(16, () -> scene.fixture.guarded(() ->
                scene.premise(scene.idle() && !throwOut[0], "the eraser was not thrown out of his erase", title)));
        helper.runAfterDelay(96, () -> scene.fixture.guarded(() -> {
            scene.rule(scene.blindness(pig) == null, "thrown out of his erase a tick after the throw, his blood half "
                    + "blinded the pig all the same");
            scene.finish(title);
        }));
    }

    // The throw's 32 blocks are those of a user of size 1; the user's body size scales them.
    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_blood_size")
    public static void bloodIsThrownAsFarAsTheUsersBodySizeReaches(GameTestHelper helper) {
        String title = "Blood Throw's reach by body size";
        Scene scene = new Scene(helper, "kc-blood-size", 14, 8);
        Pig pig = scene.place(EntityType.PIG.create(helper.getLevel()), 2.5D, 4.5D);
        pig.setNoGravity(true);
        helper.runAfterDelay(4, () -> scene.fixture.guarded(() -> {
            Vec3 eyes = scene.eraser.getEyePosition();
            for (double size : new double[] {0.5D, 1.0D, 2.0D}) {
                scene.eraser.getAttribute(Attributes.SCALE).setBaseValue(size);
                pig.setPos(eyes.add(0.0D, 27.0D, 0.0D));
                scene.aim(pig);
                boolean near = KingCrimsonBloodThrowService.hasTarget(scene.eraser);
                pig.setPos(eyes.add(0.0D, 38.0D, 0.0D));
                scene.aim(pig);
                boolean far = KingCrimsonBloodThrowService.hasTarget(scene.eraser);
                scene.rule(near == (size >= 1.0D) && far == (size > 1.0D), "at size " + size
                        + " a pig 27 blocks away was in reach: " + near + ", 38 blocks away: " + far);
            }
            scene.finish(title);
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "kc_blood_targets")
    public static void bloodIsThrownOnlyAtALivingThingInReachWithNothingSolidBeforeIt(GameTestHelper helper) {
        String title = "What Blood Throw is thrown at";
        Scene scene = new Scene(helper, "kc-blood-targets", 40, 12);
        ServerPlayer eraser = scene.eraser;
        StandPower power = scene.power;
        ServerLevel level = helper.getLevel();
        Pig near = scene.place(EntityType.PIG.create(level), 8.5D, 1.5D);
        // 35 blocks from his eyes; the reach is 32.
        Pig far = scene.place(EntityType.PIG.create(level), 37.5D, 8.5D);
        Pig walled = scene.place(EntityType.PIG.create(level), 8.5D, 8.5D);
        ArmorStand stand = scene.place(EntityType.ARMOR_STAND.create(level), 4.5D, 9.5D);
        for (int z = 6; z <= 8; z++) {
            for (int y = 2; y <= 4; y++) {
                helper.setBlock(new BlockPos(5, y, z), Blocks.STONE);
            }
        }
        helper.runAfterDelay(2, () -> scene.fixture.guarded(scene::press));
        helper.runAfterDelay(12, () -> scene.fixture.guarded(() -> {
            scene.premise(KingCrimsonEraseFixture.erasing(eraser), "no erase is running", title);
            scene.aim(near);
            scene.premise(scene.throwByKey(), "no blood was thrown at the pig in plain sight", title);
            power.setAbilityCooldown(BLOOD, 0, 0);
            scene.aim(far);
            scene.rule(!scene.throwByKey(), "blood was thrown at a pig 35 blocks away");
            power.setAbilityCooldown(BLOOD, 0, 0);
            scene.aim(walled);
            scene.rule(!scene.throwByKey(), "blood was thrown at a pig behind a wall");
            power.setAbilityCooldown(BLOOD, 0, 0);
            scene.aim(stand);
            scene.rule(!scene.throwByKey(), "blood was thrown at an armour stand");
            // Each was aimed at truly: with the wall gone and the far pig brought into reach, both are thrown at.
            for (int z = 6; z <= 8; z++) {
                for (int y = 2; y <= 4; y++) {
                    helper.setBlock(new BlockPos(5, y, z), Blocks.AIR);
                }
            }
            power.setAbilityCooldown(BLOOD, 0, 0);
            scene.aim(walled);
            scene.premise(scene.throwByKey(), "with the wall gone no blood was thrown at the pig behind it", title);
            far.setPos(helper.absoluteVec(new Vec3(30.5D, 2.0D, 8.5D)));
            power.setAbilityCooldown(BLOOD, 0, 0);
            scene.aim(far);
            scene.premise(scene.throwByKey(), "no blood was thrown at the far pig brought to 28 blocks", title);
        }));
        helper.runAfterDelay(36, () -> scene.fixture.guarded(() -> {
            scene.premise(scene.endErase() && scene.idle(), "the interaction did not end the erase", title);
            scene.rule(scene.blindness(near) != null && scene.blindness(walled) != null && scene.blindness(far) != null,
                    "of the three pigs blood was thrown at, half blinded as time came back: the near one "
                            + (scene.blindness(near) != null) + ", the one that was behind the wall "
                            + (scene.blindness(walled) != null) + ", the one brought into reach "
                            + (scene.blindness(far) != null));
            scene.finish(title);
        }));
    }

    private static int splashes(ServerPlayer player, int index) {
        return KingCrimsonEraseFixture.listener(player).payloadsSince(index, BloodThrowSplashPayload.class).size();
    }

    private static int noTargetMessages(ServerPlayer player, int index) {
        return messages(player, index, "rotp_kingcrimson.message.bloodthrow_no_target");
    }

    private static int messages(ServerPlayer player, int index, String key) {
        int messages = 0;
        for (Packet<?> packet : KingCrimsonEraseFixture.listener(player).sentSince(index)) {
            if (packet instanceof ClientboundSystemChatPacket bar && bar.overlay()
                    && bar.content().getContents() instanceof TranslatableContents text
                    && text.getKey().equals(key)) {
                messages++;
            }
        }
        return messages;
    }

    private static boolean hasBriefBlindness(LivingEntity target) {
        MobEffectInstance blindness = target.getEffect(MobEffects.BLINDNESS);
        return blindness != null && blindness.getDuration() == 10;
    }

    private static int splashTicks(ServerPlayer target, BloodThrowSplashPayload payload) {
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), target.registryAccess());
        try {
            BloodThrowSplashPayload.STREAM_CODEC.encode(buffer, payload);
            return buffer.isReadable() ? buffer.readVarInt() : 0;
        } finally {
            buffer.release();
        }
    }

    private static final class Scene {
        private final GameTestHelper helper;
        private final KingCrimsonEraseFixture fixture;
        private final ServerPlayer eraser;
        private final StandPower power;
        private final List<String> broken = new ArrayList<>();
        private boolean finished;

        private Scene(GameTestHelper helper, String name, int length, int width) {
            this.helper = helper;
            fixture = new KingCrimsonEraseFixture(helper);
            fixture.floor(length, width);
            eraser = fixture.player(name, 2.5D, 2.0D, 4.5D);
            power = fixture.kingCrimson(eraser, 4);
            // Too hungry to heal by himself: the price is read off his health.
            eraser.getFoodData().setFoodLevel(10);
        }

        /** Something that stays where it is put. */
        private <T extends Entity> T place(T entity, double x, double z) {
            if (entity instanceof Mob mob) {
                mob.setNoAi(true);
            }
            entity.setPos(helper.absoluteVec(new Vec3(x, 2.0D, z)));
            helper.getLevel().addFreshEntity(entity);
            return fixture.track(entity);
        }

        private void press() {
            helper.assertTrue(fixture.startFullErase(eraser).isActionSuccess, "Setup: Time Erase did not start");
        }

        private void pressAgain() {
            if (finished) {
                return;
            }
            power.setAbilityCooldown(ERASE, 0, 0);
            power.setAbilityCooldown(BLOOD, 0, 0);
            power.setStamina(power.getMaxStamina());
            eraser.setHealth(eraser.getMaxHealth());
            press();
        }

        private void aim(Entity target) {
            aimAt(target.getBoundingBox().getCenter());
        }

        private void aimAt(Vec3 point) {
            eraser.lookAt(EntityAnchorArgument.Anchor.EYES, point);
        }

        /** The Step slot pressed with the reported rebindable Variation held, even without sneaking. */
        private boolean throwByKey() {
            eraser.setShiftKeyDown(false);
            var variation = new VariationKeyPacket(true);
            new VariationKeyPacket.Handler().handle(variation,
                    new ServerPayloadContext(eraser.connection, variation.type().id()));
            String selected = KingCrimsonControlsFlipGameTests.variation(power, STEP);
            var ability = selected != null ? power.getAbility(selected) : null;
            if (ability == null || ability != power.getAbility(BLOOD)) {
                return false;
            }
            // Some test presses change aim or reset cooldown in the same tick.
            power._curAvailableMoves.update(power, power.getMoveset());
            short key = KingCrimsonEraseFixture.OTHER_KEY;
            long generation = eraser.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get())
                    .latestInputGeneration(key) + 1;
            float health = eraser.getHealth();
            int cooldown = power.getAbilityCooldown(BLOOD);
            send(ClAbilityInputPacket.keyPress(key, generation, eraser, ability, ability,
                    InputEventType.PRESS_CLICK, 0.0F));
            send(ClAbilityInputPacket.releaseHold(key, generation));
            return eraser.getHealth() < health || power.getAbilityCooldown(BLOOD) > cooldown;
        }

        private void send(ClAbilityInputPacket packet) {
            var handler = new ClAbilityInputPacket.Handler(packet.type().id());
            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), eraser.registryAccess());
            try {
                handler.encode(packet, buffer);
                handler.handle(handler.decode(buffer), new ServerPayloadContext(eraser.connection, packet.type().id()));
            } finally {
                buffer.release();
            }
        }

        private boolean faces(LivingEntity target) {
            Vec3 toward = target.getBoundingBox().getCenter().subtract(eraser.getEyePosition()).normalize();
            return eraser.getLookAngle().dot(toward) > 0.998D;
        }

        private boolean unspent(Vec3 before, float stamina, float health) {
            return eraser.position().equals(before) && eraser.getHealth() == health && power.getStamina() == stamina
                    && power.getAbilityCooldown(BLOOD) == 0 && power.getAbilityCooldown(STEP) == 0
                    && power.getAbilityCooldown(ERASE) == 0;
        }

        private boolean endErase() {
            return fixture.endErase(eraser);
        }

        private boolean idle() {
            return KingCrimsonEraseFixture.state(eraser).isIdle();
        }

        private String erase() {
            KingCrimsonTemporalState state = KingCrimsonEraseFixture.state(eraser);
            return state.isIdle() ? "no erase" : "an active erase";
        }

        private MobEffectInstance blindness(LivingEntity entity) {
            MobEffectInstance left = entity.getEffect(KingCrimsonAddon.HALF_BLINDNESS_LEFT);
            return left != null ? left : entity.getEffect(KingCrimsonAddon.HALF_BLINDNESS_RIGHT);
        }

        private void rule(boolean holds, String broke) {
            if (!holds && !finished) {
                broken.add(broke);
            }
        }

        /** A step the rest of the test stands on: where it fails, the test ends with the rules broken before it. */
        private void premise(boolean holds, String what, String title) {
            if (!holds && !finished) {
                broken.add("Setup: " + what);
                finish(title);
            }
        }

        private void finish(String title) {
            if (finished) {
                return;
            }
            finished = true;
            fixture.guarded(() -> helper.assertTrue(broken.isEmpty(), title + ": " + String.join("; ", broken)));
            fixture.succeed();
        }
    }
}
