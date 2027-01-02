package rotp.addons.metallica.gametest;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.anubis.api.BladeBonds;
import rotp.addons.anubis.api.EndReason;
import rotp.addons.anubis.dwelling.Dwellings;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.ledger.Arrival;
import rotp.addons.anubis.ledger.SpiritLedger;
import rotp.addons.anubis.sword.AntiqueSwordState;
import rotp.addons.metallica.MetallicaAddon;
import rotp.addons.metallica.MetallicaPhase1Spec;
import rotp.addons.metallica.entity.MetallicaStandEntity;
import rotp.addons.metallica.state.MetallicaInvisibilityState;
import rotp.addons.metallica.state.MetallicaInvisibilityState.ClearReason;
import rotp.core.api.power.KeptUpEffects;
import rotp.core.config.client.PlayerClientBroadcastedSettings;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;

/**
 * 1.16 Metallica kept StandEntity.offsetDefault, StandRelativeOffset.withYOffset(-0.75, 0.2, -0.75): at view yaw 0
 * the idle Stand stood 0.75 to the right of the view, 0.75 behind it and 0.2 above its user's feet, the side setting
 * LEFT mirrored it, and a sneaking user with no task brought it down to the feet.
 */
@GameTestHolder(MetallicaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MetallicaIdleGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final double EPS = 1.0E-4D;

    private MetallicaIdleGameTests() {}

    @GameTestHolder(MetallicaAddon.MOD_ID)
    @PrefixGameTestTemplate(false)
    public static final class MetallicaBladeComparison {
        @GameTest(template = "empty", batch = "metallica_blows", timeoutTicks = 260)
        public static void compareMetallicaBlows(GameTestHelper helper) {
            rotp.addons.anubis.gametest.BladeComparison.compare(helper, "Metallica",
                    MetallicaAddon.METALLICA.get(), player -> {}, null, false);
        }
    }

    @GameTest(template = "empty", batch = "metallica_anubis", timeoutTicks = 20)
    public static void healAndIronControlReachTheSwordInHand(GameTestHelper helper) {
        var level = helper.getLevel();
        helper.assertTrue(SpiritLedger.get(level.getServer()).mayAppear(), "Fixture: another sword has the spirit");
        ServerPlayer user = MetallicaNoCapGameTests.makeServerPlayer(level, helper.absolutePos(new BlockPos(1, 2, 1)));
        var first = helper.spawn(EntityType.COW, new BlockPos(1, 2, 3));
        var second = helper.spawn(EntityType.COW, new BlockPos(3, 2, 1));
        StandPower power = PowerClass.STAND.attachGet(user);
        short key = 62;
        try {
            user.setGameMode(GameType.SURVIVAL);
            power.setStand(MetallicaAddon.METALLICA.get());
            power.skipProgression();
            helper.assertTrue(MetallicaAddon.METALLICA.get().summon(user, power), "Fixture: Metallica did not appear");
            MetallicaStandEntity stand = MetallicaAddon.controller(user);
            stand.summonLockTicks = 0;
            power.setStamina(power.getMaxStamina());
            ItemStack sword = Dwellings.bring(level, user.blockPosition(), Arrival.Way.HAND);
            AntiqueSwordState.of(sword).withRust(2).writeTo(sword);
            user.setItemInHand(InteractionHand.OFF_HAND, sword);
            user.setHealth(user.getMaxHealth());
            Ability heal = power.getAbility(MetallicaAddon.HEAL_NAME);
            helper.assertTrue(AbilityInput.withConditionCheck(heal, user), "Heal was refused at full health");
            float afterHeal = power.getStamina() - power.getStaminaCostShare(MetallicaPhase1Spec.HEAL_STAMINA);
            BufferingState pressed = BufferingState.clickCanBuffer();
            AbilityInput.keyPress(key, heal, user, null, InputMethod.CLICK, 0.0F, pressed, heal.getAbilityId());
            LivingComponentAction action = LivingComponentAction.getComponent(stand);
            action.tick();
            action.tick();
            helper.assertTrue(pressed.isActionSuccess && user.hasEffect(MobEffects.REGENERATION)
                            && AntiqueSwordState.of(sword).rustStage() == 1
                            && Math.abs(power.getStamina() - afterHeal) < EPS
                            && power.getAbilityCooldown(MetallicaAddon.HEAL_NAME) == MetallicaPhase1Spec.HEAL_COOLDOWN_TICKS,
                    "Heal must remove one stage of rust for its usual stamina and cooldown");

            user.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            helper.assertTrue(Grips.takeUp(user, InteractionHand.MAIN_HAND, sword, true).done()
                            && Grips.holdsBare(user, sword), "Fixture: the sword did not wake");
            var cloak = MetallicaAddon.invisibility(user);
            helper.assertTrue(!BladeBonds.isUnseen(user) && cloak.activate(user) && BladeBonds.isUnseen(user),
                    "The sword must disappear with the iron cloak");
            user.attack(first);
            MobEffectInstance iron = first.getEffect(MetallicaAddon.LACK_OF_IRON);
            helper.assertTrue(first.getHealth() < first.getMaxHealth() && iron != null && iron.getAmplifier() == 0
                            && iron.getDuration() == MetallicaPhase1Spec.LACK_OF_IRON_DURATION_TICKS
                            && MetallicaAddon.ironState(first).sourceOwner().filter(user.getUUID()::equals).isPresent(),
                    "A landed blow under active control must give Lack of Iron I from the wielder");

            MetallicaAddon.METALLICA.get().forceUnsummon(user, power);
            helper.assertTrue(MetallicaAddon.controller(user) == null && Grips.holdsBare(user, sword)
                            && BladeBonds.isUnseen(user), "Recall must leave the cloaked blade in hand");
            user.attack(second);
            helper.assertTrue(second.getHealth() < second.getMaxHealth() && !second.hasEffect(MetallicaAddon.LACK_OF_IRON)
                            && MetallicaAddon.ironState(second).sourceOwner().isEmpty(),
                    "A landed blow after recall must leave no iron effect or source");
            cloak.clear(user, ClearReason.USER_TOGGLE);
            helper.assertTrue(!BladeBonds.isUnseen(user), "The sword stayed hidden after the cloak ended");
        }
        finally {
            AbilityInput.keyRelease(key, user);
            Grips.release(user, EndReason.WENT_BACK);
            Dwellings.goBack(level.getServer());
            if (power.isSummoned()) {
                MetallicaAddon.METALLICA.get().forceUnsummon(user, power);
            }
            first.discard();
            second.discard();
            user.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "metallica_idle", timeoutTicks = 20)
    public static void lackOfIronIsTrackedForObservers(GameTestHelper helper) {
        helper.assertTrue(ModStatusEffects.TRACKED_EFFECTS.contains(MetallicaAddon.LACK_OF_IRON),
                "The core must send Lack of Iron to players tracking the victim");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "metallica_recall", timeoutTicks = 20)
    public static void invisibilityRenewsOnlyItsOwnSunResistance(GameTestHelper helper) {
        ServerPlayer user = MetallicaNoCapGameTests.makeServerPlayer(helper.getLevel(),
                helper.absolutePos(new BlockPos(1, 8, 1)));
        try {
            user.setGameMode(GameType.SURVIVAL);
            PowerClass.PLAYER_POWER.attachGet(user).setPowerType(ModPlayerPowers.VAMPIRISM.get());
            StandPower power = PowerClass.STAND.attachGet(user);
            power.setStand(MetallicaAddon.METALLICA.get());
            power.skipProgression();
            power.setStamina(power.getMaxStamina());
            MetallicaInvisibilityState state = MetallicaAddon.invisibility(user);
            helper.assertTrue(state.activate(user) && !user.hasEffect(ModStatusEffects.SUN_RESISTANCE),
                    "Sun resistance must wait for the first burn");
            helper.assertTrue(user.addEffect(new MobEffectInstance(ModStatusEffects.VAMPIRE_SUN_BURN, 60)),
                    "Fixture: the vampire could not receive sunburn");
            state.tickServer(user);
            helper.assertTrue(user.hasEffect(ModStatusEffects.SUN_RESISTANCE)
                            && !user.hasEffect(ModStatusEffects.VAMPIRE_SUN_BURN),
                    "Invisibility must replace the first burn with sun resistance");
            helper.assertTrue(user.hasEffect(MobEffects.INVISIBILITY)
                            && user.getActiveEffects().stream().noneMatch(effect -> KeptUpEffects.isListed(user, effect)),
                    "The inventory lists what Metallica gives its user: " + user.getActiveEffects());

            user.removeEffect(ModStatusEffects.SUN_RESISTANCE);
            user.addEffect(new MobEffectInstance(ModStatusEffects.SUN_RESISTANCE, 5,
                    MetallicaInvisibilityState.OWNED_AMPLIFIER, false, false, false));
            state.tickServer(user);
            MobEffectInstance renewed = user.getEffect(ModStatusEffects.SUN_RESISTANCE);
            helper.assertTrue(renewed != null && renewed.getDuration() > 10,
                    "Sun resistance must refresh before it expires without waiting for another burn");
            user.removeEffect(ModStatusEffects.SUN_RESISTANCE);
            state.tickServer(user);
            helper.assertTrue(user.hasEffect(ModStatusEffects.SUN_RESISTANCE),
                    "Missing owned sun resistance must return while invisible");
            state.clear(user, ClearReason.USER_TOGGLE);
            helper.assertTrue(!user.hasEffect(ModStatusEffects.SUN_RESISTANCE),
                    "Ending invisibility must remove its sun resistance");

            helper.assertTrue(state.activate(user), "Fixture: the second activation failed");
            user.addEffect(new MobEffectInstance(ModStatusEffects.VAMPIRE_SUN_BURN, 60));
            state.tickServer(user);
            helper.assertTrue(user.removeEffect(ModStatusEffects.SUN_RESISTANCE),
                    "Fixture: no owned sun resistance to replace");
            MobEffectInstance external = new MobEffectInstance(ModStatusEffects.SUN_RESISTANCE, 5);
            user.addEffect(external);
            state.tickServer(user);
            state.clear(user, ClearReason.USER_TOGGLE);
            helper.assertTrue(user.getEffect(ModStatusEffects.SUN_RESISTANCE) == external
                            && external.getDuration() == 5 && external.getAmplifier() == 0,
                    "Metallica must leave another source's sun resistance intact");

            // R775: another source's resistance running out does not end the protection the first burn turned on
            user.removeEffect(ModStatusEffects.SUN_RESISTANCE);
            helper.assertTrue(state.activate(user), "Fixture: the third activation failed");
            user.addEffect(new MobEffectInstance(ModStatusEffects.VAMPIRE_SUN_BURN, 60));
            state.tickServer(user);
            user.removeEffect(ModStatusEffects.SUN_RESISTANCE);
            user.addEffect(new MobEffectInstance(ModStatusEffects.SUN_RESISTANCE, 5));
            state.tickServer(user);
            user.removeEffect(ModStatusEffects.SUN_RESISTANCE);
            state.tickServer(user);
            MobEffectInstance back = user.getEffect(ModStatusEffects.SUN_RESISTANCE);
            helper.assertTrue(back != null && back.getAmplifier() == MetallicaInvisibilityState.OWNED_AMPLIFIER,
                    "Sun resistance must come back once another source's runs out, without another burn");
            state.clear(user, ClearReason.USER_TOGGLE);
        }
        finally {
            user.discard();
        }
        helper.succeed();
    }

    // R775: Metallica gives back the invisibility it took off together with a longer one vanilla hid under it
    @GameTest(template = "empty", batch = "metallica_recall", timeoutTicks = 40)
    public static void invisibilityGivesBackAHiddenInvisibilityToo(GameTestHelper helper) {
        ServerPlayer user = MetallicaNoCapGameTests.makeServerPlayer(helper.getLevel(),
                helper.absolutePos(new BlockPos(1, 8, 1)));
        boolean handedOver = false;
        try {
            user.setGameMode(GameType.SURVIVAL);
            StandPower power = PowerClass.STAND.attachGet(user);
            power.setStand(MetallicaAddon.METALLICA.get());
            power.skipProgression();
            power.setStamina(power.getMaxStamina());
            MetallicaInvisibilityState state = MetallicaAddon.invisibility(user);
            user.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 2000, 0));
            user.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 3, 1));
            MobEffectInstance before = user.getEffect(MobEffects.INVISIBILITY);
            helper.assertTrue(before != null && before.getAmplifier() == 1 && before.hiddenEffect != null,
                    "Fixture: vanilla did not hide the longer invisibility under the stronger one");
            helper.assertTrue(state.activate(user), "Fixture: Metallica's invisibility did not start");
            state.clear(user, ClearReason.USER_TOGGLE);
            MobEffectInstance back = user.getEffect(MobEffects.INVISIBILITY);
            helper.assertTrue(back != null && back.getAmplifier() == 1 && back.hiddenEffect != null
                            && back.hiddenEffect.getAmplifier() == 0 && back.hiddenEffect.getDuration() > 1900,
                    "The invisibility hidden under the one Metallica took off did not come back: " + back);
            helper.assertTrue(state.activate(user), "Fixture: the second activation failed");
            handedOver = true;
            helper.runAfterDelay(5, () -> {
                try {
                    state.clear(user, ClearReason.USER_TOGGLE);
                    MobEffectInstance left = user.getEffect(MobEffects.INVISIBILITY);
                    helper.assertTrue(left != null && left.getAmplifier() == 0 && left.getDuration() > 1900
                                    && left.hiddenEffect == null,
                            "The longer invisibility did not come back once the stronger one had run out: " + left);
                }
                finally {
                    user.discard();
                }
                helper.succeed();
            });
        }
        finally {
            if (!handedOver) {
                user.discard();
            }
        }
    }

    @GameTest(template = "empty", batch = "metallica_idle", timeoutTicks = 20)
    public static void theIdleStandKeepsThe116DefaultPlace(GameTestHelper helper) {
        // In the middle of the cell's chunk, so that every idle place lies in the user's own chunk: the core stands a Stand
        // on its user when its place is in a chunk that does not tick entities, and a cell can fall at a chunk's edge.
        BlockPos cell = helper.absolutePos(new BlockPos(0, 8, 0));
        ServerPlayer owner = MetallicaNoCapGameTests.makeServerPlayer(helper.getLevel(),
                new BlockPos(Math.floorDiv(cell.getX(), 16) * 16 + 8, cell.getY(), Math.floorDiv(cell.getZ(), 16) * 16 + 8));
        StandPower power = null;
        try {
            owner.setNoGravity(true);
            owner.setGameMode(GameType.SURVIVAL);
            // the summoned Stand keeps a reference to this attachment
            PlayerClientBroadcastedSettings settings =
                    owner.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get());
            settings.standSide = HumanoidArm.RIGHT;
            power = PowerClass.STAND.attachGet(owner);
            power.setStand(MetallicaAddon.METALLICA.get());
            power.skipProgression();
            helper.assertTrue(MetallicaAddon.METALLICA.get().summon(owner, power)
                            && power.getSummonedStandEntity() instanceof MetallicaStandEntity,
                    "Production Metallica summon failed");
            MetallicaStandEntity stand = (MetallicaStandEntity) power.getSummonedStandEntity();
            helper.assertTrue(stand.isFollowingUser() && !stand.isArmsOnlyMode() && stand.offsetFromUser.isIdle(),
                    "setup: the summoned Metallica is not an idle full Stand following its user");
            helper.assertTrue(stand.Y_OFFSET == 0.2D,
                    "1.16 Metallica's default y, which its tasks used, was 0.2: Y_OFFSET " + stand.Y_OFFSET);

            owner.setYRot(0.0F);
            owner.setYHeadRot(0.0F);
            Vec3 standing = idleAt(helper, owner, stand, -0.75D, 0.2D, -0.75D, "a standing user at view yaw 0");
            settings.standSide = HumanoidArm.LEFT;
            idleAt(helper, owner, stand, 0.75D, 0.2D, -0.75D, "view yaw 0, side LEFT");
            settings.standSide = HumanoidArm.RIGHT;
            owner.setShiftKeyDown(true);
            idleAt(helper, owner, stand, -0.75D, 0.0D, -0.75D, "a sneaking user with no task at view yaw 0");
            owner.setShiftKeyDown(false);
            LOGGER.info("R770_METALLICA_IDLE_PASS default offset={}", standing);
        }
        finally {
            if (power != null && power.hasPower() && power.isSummoned()) {
                MetallicaAddon.METALLICA.get().forceUnsummon(owner, power);
            }
            owner.discard();
        }
        helper.succeed();
    }

    // The owner's rule of 2026-11-05 (13.png), against the port's check for a Stand out: Invisibility goes on through a
    // recall, at the same stamina, and ends when its user loses the Stand.
    @GameTest(template = "empty", batch = "metallica_recall", timeoutTicks = 20)
    public static void invisibilityGoesOnThroughARecall(GameTestHelper helper) {
        ServerPlayer owner = net.neoforged.neoforge.common.util.FakePlayerFactory.get(helper.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "metallica-recall"));
        StandPower power = PowerClass.STAND.attachGet(owner);
        try {
            power.setStand(MetallicaAddon.METALLICA.get());
            power.skipProgression();
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(MetallicaAddon.METALLICA.get().summon(owner, power), "Fixture: the summon failed");
            var state = MetallicaAddon.invisibility(owner);
            helper.assertTrue(state.activate(owner) && state.active(), "Fixture: Invisibility did not start");

            MetallicaAddon.METALLICA.get().forceUnsummon(owner, power);
            helper.assertTrue(MetallicaAddon.controller(owner) == null, "Fixture: the Stand is still out");
            state.tickServer(owner);
            helper.assertTrue(state.active() && owner.hasEffect(MobEffects.INVISIBILITY),
                    "Invisibility ended with the recall: " + state.lastClearReason());

            power.setStand(null);
            state.tickServer(owner);
            helper.assertTrue(!state.active(), "Invisibility must end when its user loses the Stand");
            LOGGER.info("R772_METALLICA_RECALL_PASS invisibility");
            helper.succeed();
        }
        finally {
            if (power.hasPower() && power.isSummoned()) {
                power.getPowerType().forceUnsummon(owner, power);
            }
            owner.removeEffect(MobEffects.INVISIBILITY);
            owner.discard();
        }
    }

    private static Vec3 idleAt(GameTestHelper helper, ServerPlayer owner, MetallicaStandEntity stand,
            double dx, double dy, double dz, String when) {
        stand.updatePosition(owner);
        Vec3 actual = stand.position().subtract(owner.position());
        helper.assertTrue(Math.abs(actual.x - dx) < EPS && Math.abs(actual.y - dy) < EPS
                        && Math.abs(actual.z - dz) < EPS,
                "1.16 put the idle Metallica at its user's feet + (" + dx + ", " + dy + ", " + dz + ") with " + when
                        + ", got " + actual + " (offset " + stand.offsetFromUser.getRelativeOffset() + ")");
        return actual;
    }
}
