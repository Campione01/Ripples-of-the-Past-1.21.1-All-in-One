package rotp.addons.ultimate_lifeform;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.EffectCures;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ultimate_lifeform.action.UltimateLifeformCombat;
import rotp.addons.ultimate_lifeform.power.UltimateHamonForm;
import rotp.addons.ultimate_lifeform.power.UltimateLifeformData;
import rotp.addons.ultimate_lifeform.power.UltimateLifeformSpec;
import rotp.core.api.power.NativeGifts;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.impl.powers.vampirism.abilities.VampirismBloodDrainAbility;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.subsystems.target.ActionTarget;

/**
 * 1.16 rules of when an Ultimate Lifeform move fires and what it costs:
 * holdToFire(n, true) moves that do their work in perform fire on release,
 * held as long as the key is.
 */
@GameTestHolder(UltimateLifeformAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class UltimateReleaseAndCostGameTests {
    private UltimateReleaseAndCostGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 50)
    public static void bladeDashChargeIsHeldUntilTheReleaseFiresIt(
            GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateReleaseDash",
                "1f7c3a52-4b8e-4d61-9a2f-6c0e8b3d5a17");
        holder.data.setPreviousMode(holder.player, PillarmanMode.LIGHT);
        holder.data.setArmorType(
                holder.player, UltimateLifeformData.ArmorType.NORMAL);
        holder.data.setCommandEnergy(holder.player,
                UltimateLifeformData.MAX_ENERGY);
        short key = (short) 32_120;
        helper.runAfterDelay(1, () -> holder.press(
                helper, UltimateLifeformSpec.BLADE_DASH_ATTACK, key));
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(
                    holder.phase(UltimateLifeformSpec.BLADE_DASH_ATTACK)
                                    == ActionPhase.BUTTON_CHARGE
                            && holder.data.getHeldAbility() == null
                            && holder.data.getEnergy()
                                    == UltimateLifeformData.MAX_ENERGY,
                    "1.16 held the charged Blade Dash until the key was"
                            + " released; it dashed at the end of the"
                            + " charge: phase="
                            + holder.phase(
                                    UltimateLifeformSpec.BLADE_DASH_ATTACK)
                            + " held=" + holder.data.getHeldAbility()
                            + " energy=" + holder.data.getEnergy());
            AbilityInput.keyRelease(key, holder.player);
        });
        helper.runAfterDelay(34, () -> {
            helper.assertTrue(
                    holder.data.getHeldAbility()
                                    == UltimateLifeformSpec.BLADE_DASH_ATTACK
                            && holder.data.getEnergy()
                                    == UltimateLifeformData.MAX_ENERGY
                                            - 800.0F,
                    "1.16 dashed on the release of a charged Blade Dash"
                            + " and paid its 800: held="
                            + holder.data.getHeldAbility() + " energy="
                            + holder.data.getEnergy());
            holder.close(key);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void bladeDashHeldPastItsChargeStillNeedsItsEnergy(
            GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateReleaseDashCost",
                "2a8d4b63-5c9f-4e72-8b3a-7d1f9c4e6b28");
        holder.data.setPreviousMode(holder.player, PillarmanMode.LIGHT);
        holder.data.setArmorType(
                holder.player, UltimateLifeformData.ArmorType.NORMAL);
        holder.data.setCommandEnergy(holder.player,
                UltimateLifeformData.MAX_ENERGY);
        short key = (short) 32_121;
        helper.runAfterDelay(1, () -> holder.press(
                helper, UltimateLifeformSpec.BLADE_DASH_ATTACK, key));
        helper.runAfterDelay(20, () -> holder.data.setCommandEnergy(
                holder.player, 500.0F));
        helper.runAfterDelay(24, () -> {
            helper.assertTrue(
                    holder.data.getHeldAbility() == null
                            && !holder.isRunning(
                                    UltimateLifeformSpec.BLADE_DASH_ATTACK)
                            && holder.saw("no_energy_ultimate_lifeform"),
                    "1.16 kept asking for the Blade Dash's 800 energy on"
                            + " every held tick until the release; the hold"
                            + " 9 ticks past the charge went on: held="
                            + holder.data.getHeldAbility() + " messages="
                            + holder.messages);
            holder.close(key);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 30)
    public static void bladeDashReleasedWithAFilledHandDoesNotFire(
            GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateReleaseDashHand",
                "3b9e5c74-6d0a-4f83-9c4b-8e2a0d5f7c39");
        holder.data.setPreviousMode(holder.player, PillarmanMode.LIGHT);
        holder.data.setArmorType(
                holder.player, UltimateLifeformData.ArmorType.NORMAL);
        holder.data.setCommandEnergy(holder.player,
                UltimateLifeformData.MAX_ENERGY);
        short key = (short) 32_122;
        helper.runAfterDelay(1, () -> holder.press(
                helper, UltimateLifeformSpec.BLADE_DASH_ATTACK, key));
        helper.runAfterDelay(16, () -> {
            helper.assertTrue(
                    holder.phase(UltimateLifeformSpec.BLADE_DASH_ATTACK)
                            == ActionPhase.BUTTON_CHARGE,
                    "Premise: the Blade Dash is not charged and held: "
                            + holder.phase(
                                    UltimateLifeformSpec.BLADE_DASH_ATTACK));
            holder.player.setItemInHand(
                    InteractionHand.MAIN_HAND, new ItemStack(Items.STONE));
            AbilityInput.keyRelease(key, holder.player);
        });
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(
                    holder.data.getHeldAbility() == null
                            && !holder.isRunning(
                                    UltimateLifeformSpec.BLADE_DASH_ATTACK)
                            && holder.data.getEnergy()
                                    == UltimateLifeformData.MAX_ENERGY,
                    "1.16 stopHeldAction(true) checked the Blade Dash once"
                            + " more on release and did not dash with a"
                            + " filled hand: held="
                            + holder.data.getHeldAbility() + " energy="
                            + holder.data.getEnergy());
            holder.close(key);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 50)
    public static void ultimateHamonOverdriveStrikesOnTheRelease(
            GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateReleaseOverdrive",
                "4c0f6d85-7e1b-4a94-8d5c-9f3b1e6a8d40");
        holder.data.setArmorType(
                holder.player, UltimateLifeformData.ArmorType.NORMAL);
        holder.data.setCommandEnergy(holder.player,
                UltimateLifeformData.MAX_ENERGY);
        short key = (short) 32_123;
        String id = UltimateLifeformSpec.ULTIMATE_HAMON_OVERDRIVE.id;
        helper.runAfterDelay(1, () -> holder.press(
                helper, UltimateLifeformSpec.ULTIMATE_HAMON_OVERDRIVE, key));
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(
                    holder.phase(UltimateLifeformSpec
                                    .ULTIMATE_HAMON_OVERDRIVE)
                                    == ActionPhase.BUTTON_CHARGE
                            && !holder.data.isAbilityOnCooldown(id)
                            && holder.data.getEnergy()
                                    == UltimateLifeformData.MAX_ENERGY,
                    "1.16 held the charged Ultimate Hamon Overdrive until"
                            + " the key was released; it struck at the end"
                            + " of the charge: phase="
                            + holder.phase(UltimateLifeformSpec
                                    .ULTIMATE_HAMON_OVERDRIVE)
                            + " cooldown="
                            + holder.data.isAbilityOnCooldown(id));
            AbilityInput.keyRelease(key, holder.player);
        });
        helper.runAfterDelay(34, () -> {
            helper.assertTrue(
                    holder.data.isAbilityOnCooldown(id)
                            && holder.data.getEnergy()
                                    == UltimateLifeformData.MAX_ENERGY
                                            - 750.0F,
                    "1.16 struck on the release of a charged Ultimate Hamon"
                            + " Overdrive and paid its 750: cooldown="
                            + holder.data.isAbilityOnCooldown(id)
                            + " energy=" + holder.data.getEnergy());
            holder.close(key);
            helper.succeed();
        });
    }

    // 1.16 Action.checkHeldItems: "hand" for the moves that need only a free
    // main hand, at the press and on a held tick; the two-handed moves' own
    // checkHeldItems said "hands".
    @GameTest(template = "empty", timeoutTicks = 30)
    public static void mainHandOnlyMovesAskForTheHandAtThePressAndWhileHeld(
            GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateReleaseHand",
                "5d1a7e96-8f2c-4ba5-9e6d-0a4c2f7b9e51");
        holder.data.setCommandEnergy(holder.player,
                UltimateLifeformData.MAX_ENERGY);
        short key = (short) 32_124;
        holder.player.setItemInHand(
                InteractionHand.MAIN_HAND, new ItemStack(Items.STONE));
        for (UltimateLifeformSpec spec : new UltimateLifeformSpec[] {
                UltimateLifeformSpec.BUNNY_SUMMON,
                UltimateLifeformSpec.PHANTOM_SUMMON,
                UltimateLifeformSpec.OVERWHELMING_DESPAIR,
                UltimateLifeformSpec.ULTIMATE_BARRAGE}) {
            Ability ability = holder.power.getAbility(spec.id);
            helper.assertTrue(ability != null,
                    "Premise: no " + spec.id + " in the moveset");
            ConditionCheck press = ability.checkConditions(holder.power);
            String expected = spec.requiresBothHandsFree() ? "hands" : "hand";
            helper.assertTrue(
                    !press.isPositive() && isWarning(press, expected),
                    "1.16 refused " + spec.id + " with a filled main hand"
                            + " with the \"" + expected + "\" message, got "
                            + (press.isPositive() ? "admitted"
                                    : String.valueOf(press.getWarning())));
        }
        holder.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        helper.runAfterDelay(1, () -> holder.press(
                helper, UltimateLifeformSpec.BUNNY_SUMMON, key));
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(
                    holder.phase(UltimateLifeformSpec.BUNNY_SUMMON)
                            == ActionPhase.BUTTON_CHARGE,
                    "Premise: the Bunny Summon is not charging");
            holder.player.setItemInHand(
                    InteractionHand.MAIN_HAND, new ItemStack(Items.STONE));
        });
        helper.runAfterDelay(9, () -> {
            helper.assertTrue(
                    !holder.isRunning(UltimateLifeformSpec.BUNNY_SUMMON)
                            && holder.saw("hand") && !holder.saw("hands"),
                    "1.16 ended the held Bunny Summon with the \"hand\""
                            + " message once the main hand was filled, got "
                            + holder.messages);
            holder.close(key);
            helper.succeed();
        });
    }

    // 1.16 NonStandPowerType.consumeEnergy took nothing from a creative user,
    // so a creative hold never ran out of energy.
    @GameTest(template = "empty", timeoutTicks = 30)
    public static void creativeHoldPaysNoHeldTickEnergy(
            GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateReleaseCreative",
                "6e2b8fa7-9a3d-4cb6-8f7e-1b5d3a8c0f62", GameType.CREATIVE);
        holder.data.setArmorType(
                holder.player, UltimateLifeformData.ArmorType.NORMAL);
        holder.data.setCommandEnergy(holder.player, 50.0F);
        short key = (short) 32_125;
        helper.runAfterDelay(1, () -> holder.press(
                helper, UltimateLifeformSpec.ULTIMATE_BARRAGE, key));
        helper.runAfterDelay(12, () -> {
            helper.assertTrue(
                    holder.data.getHeldAbility()
                                    == UltimateLifeformSpec.ULTIMATE_BARRAGE
                            && holder.data.getEnergy() == 50.0F,
                    "1.16 took no held tick energy from a creative user; the"
                            + " creative Ultimate Barrage hold paid or ended:"
                            + " held=" + holder.data.getHeldAbility()
                            + " energy=" + holder.data.getEnergy());
            holder.close(key);
            helper.succeed();
        });
    }

    // 1.16 UltimateLifeformAbsorbtion.absorbEntity: each absorbed hit gave
    // bloodDrainMultiplier (the config value of the difficulty) * 70 energy.
    @GameTest(template = "empty", timeoutTicks = 30)
    public static void absorbedHitGivesSeventyTimesTheBloodDrainMultiplier(
            GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateReleaseAbsorb",
                "7f3c9ab8-0b4e-4dc7-9a8f-2c6e4b9d1a73");
        holder.data.setArmorType(
                holder.player, UltimateLifeformData.ArmorType.NORMAL);
        holder.data.setCommandEnergy(holder.player, 1_000.0F);
        float multiplier = VampirismBloodDrainAbility.bloodDrainMultiplier(
                helper.getLevel());
        helper.assertTrue(multiplier != 1.0F,
                "Premise: the blood drain multiplier of this difficulty is 1,"
                        + " which cannot tell the rules apart");
        Cow cow = cow(helper, new Vec3(2.5D, 2.0D, 3.75D));
        short key = (short) 32_126;
        helper.runAfterDelay(1, () -> {
            holder.aim(cow);
            holder.press(helper, UltimateLifeformSpec.ABSORPTION, key);
        });
        helper.runAfterDelay(6, () -> {
            float gained = holder.data.getEnergy() - 1_000.0F;
            helper.assertTrue(cow.getHealth() < 1_000.0F,
                    "Premise: Absorption did not drain the cow in reach");
            helper.assertTrue(
                    Math.abs(gained - multiplier * 70.0F) < 1.0E-3F,
                    "1.16 gave " + multiplier + " x 70 energy for an"
                            + " absorbed hit; got " + gained);
            cow.discard();
            holder.close(key);
            helper.succeed();
        });
    }

    // 1.16 rechecked the Hamon on every held tick: a charging Ultimate
    // Hamon Overdrive whose Hamon fell below 2000 ended silently.
    @GameTest(template = "empty", timeoutTicks = 30)
    public static void heldUltimateHamonOverdriveEndsSilentlyBelowItsRawCost(
            GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateHamonHeldCheck",
                "0c6f2de1-3e7b-4a0a-8dbc-5f9b7e2a4da6");
        holder.data.setArmorType(
                holder.player, UltimateLifeformData.ArmorType.NORMAL);
        holder.data.setCommandEnergy(holder.player,
                UltimateLifeformData.MAX_ENERGY);
        holder.setHamon(2_500);
        short key = (short) 32_129;
        String id = UltimateLifeformSpec.ULTIMATE_HAMON_OVERDRIVE.id;
        helper.runAfterDelay(1, () -> holder.press(
                helper, UltimateLifeformSpec.ULTIMATE_HAMON_OVERDRIVE, key));
        helper.runAfterDelay(6, () -> {
            helper.assertTrue(
                    holder.phase(UltimateLifeformSpec.ULTIMATE_HAMON_OVERDRIVE)
                            == ActionPhase.BUTTON_CHARGE,
                    "Premise: the Ultimate Hamon Overdrive is not charging");
            holder.setHamon(1_500);
        });
        helper.runAfterDelay(9, () -> {
            helper.assertTrue(
                    !holder.isRunning(
                                    UltimateLifeformSpec.ULTIMATE_HAMON_OVERDRIVE)
                            && holder.messages.isEmpty(),
                    "1.16 ended the held Ultimate Hamon Overdrive silently"
                            + " once the Hamon fell below 2000: phase="
                            + holder.phase(UltimateLifeformSpec
                                    .ULTIMATE_HAMON_OVERDRIVE)
                            + " messages=" + holder.messages);
            AbilityInput.keyRelease(key, holder.player);
        });
        helper.runAfterDelay(13, () -> {
            helper.assertTrue(
                    !holder.data.isAbilityOnCooldown(id)
                            && holder.hamon().getEnergy() >= 1_500.0F
                            && holder.data.getEnergy()
                                    == UltimateLifeformData.MAX_ENERGY,
                    "The ended hold still struck on the release: cooldown="
                            + holder.data.isAbilityOnCooldown(id) + " hamon="
                            + holder.hamon().getEnergy());
            holder.close(key);
            helper.succeed();
        });
    }

    // 1.16 Ultimate Hamon Overdrive spent getHamonCost() (1000) when it fired
    // and emptied the rest of the bar only on a living entity it struck.
    @GameTest(template = "empty", timeoutTicks = 50)
    public static void ultimateHamonOverdriveAtNothingSpendsHalfItsRawCost(
            GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateHamonSpent",
                "1d7a3ef2-4f8c-4b1b-9ecd-6a0c8f3b5eb7");
        holder.data.setArmorType(
                holder.player, UltimateLifeformData.ArmorType.NORMAL);
        holder.data.setCommandEnergy(holder.player,
                UltimateLifeformData.MAX_ENERGY);
        holder.setHamon(3_000);
        short key = (short) 32_130;
        float[] spent = hamonSpent(helper, holder);
        helper.runAfterDelay(1, () -> holder.press(
                helper, UltimateLifeformSpec.ULTIMATE_HAMON_OVERDRIVE, key));
        helper.runAfterDelay(16, () ->
                AbilityInput.keyRelease(key, holder.player));
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(Math.abs(spent[0] - 1_000.0F) < 0.5F,
                    "1.16 spent 1000 Hamon on an Ultimate Hamon Overdrive"
                            + " that struck nothing; spent " + spent[0]);
            holder.close(key);
            helper.succeed();
        });
    }

    // What is first taken from the Hamon bar in one tick (0 until then),
    // without what the bar breathes in by itself in that tick
    private static float[] hamonSpent(GameTestHelper helper, Holder holder) {
        float[] spent = {0.0F};
        float[] before = {Float.NaN};
        float breath = holder.hamon().getMaxEnergy()
                / UltimateHamonForm.FULL_BAR_TICKS;
        helper.onEachTick(() -> {
            // the closing task of the last tick may run before this one
            if (!holder.power.hasPower()) {
                return;
            }
            float now = holder.hamon().getEnergy();
            float taken = before[0] + breath - now;
            if (spent[0] == 0.0F && taken > 0.5F) {
                spent[0] = taken;
            }
            before[0] = now;
        });
        return spent;
    }

    // 1.16 UltimateLifeformAction.checkConditions asked for the raw hamonCost,
    // twice what the strike spends.
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void ultimateHamonOverdriveNeedsTwoThousandHamon(
            GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateHamonNeeded",
                "9b5e1cd0-2d6a-4fe9-9cab-4e8a6d1f3c95");
        holder.data.setCommandEnergy(holder.player,
                UltimateLifeformData.MAX_ENERGY);
        holder.setHamon(1_999);
        Ability ability = holder.power.getAbility(
                UltimateLifeformSpec.ULTIMATE_HAMON_OVERDRIVE.id);
        helper.assertTrue(ability != null,
                "Premise: no Ultimate Hamon Overdrive in the moveset");
        ConditionCheck below = ability.checkConditions(holder.power);
        helper.assertTrue(!below.isPositive()
                        && isWarning(below, "no_energy_hamon"),
                "1.16 refused the Ultimate Hamon Overdrive below 2000 Hamon"
                        + " (the core says \"no_energy_hamon\"); at 1999 got "
                        + (below.isPositive() ? "admitted"
                                : String.valueOf(below.getWarning())));
        holder.setHamon(2_000);
        helper.assertTrue(ability.checkConditions(holder.power).isPositive(),
                "1.16 admitted it at 2000 Hamon");
        holder.close((short) 32_128);
        helper.succeed();
    }

    // No move on the core's Hamon bar takes anything from a creative user.
    @GameTest(template = "empty", timeoutTicks = 50)
    public static void creativeUserPaysNoHamon(GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateHamonCreative",
                "2e8b4f03-5a9d-4c2c-8fde-7b1d9a4c6fc8", GameType.CREATIVE);
        holder.data.setArmorType(
                holder.player, UltimateLifeformData.ArmorType.NORMAL);
        float full = holder.hamon().getMaxEnergy();
        float[] least = {full};
        boolean[] struck = new boolean[1];
        short key = (short) 32_131;
        helper.onEachTick(() -> {
            if (!holder.power.hasPower()) {
                return;
            }
            least[0] = Math.min(least[0], holder.hamon().getEnergy());
            struck[0] |= holder.phase(
                    UltimateLifeformSpec.ULTIMATE_HAMON_OVERDRIVE)
                            == ActionPhase.PERFORM;
        });
        helper.runAfterDelay(1, () -> holder.press(
                helper, UltimateLifeformSpec.ULTIMATE_HAMON_OVERDRIVE, key));
        helper.runAfterDelay(16, () ->
                AbilityInput.keyRelease(key, holder.player));
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(struck[0] && least[0] == full,
                    "A creative user's Ultimate Hamon Overdrive cost Hamon:"
                            + " struck=" + struck[0] + " least=" + least[0]);
            holder.close(key);
            helper.succeed();
        });
    }

    // 1.16 NonStandPower.canLeap / onLeap (:202, :208) asked hasEnergy and
    // called consumeEnergy, both creative-exempt: a creative user leapt
    // without the 1200 energy and kept it.
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void creativeLeapNeedsAndTakesNoEnergy(GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateCreativeLeap",
                "4a0d6b25-7cbf-4e4e-8b0f-9d3fbc6e8bea");
        holder.data.setArmorType(
                holder.player, UltimateLifeformData.ArmorType.NORMAL);
        holder.data.setCommandEnergy(holder.player, 50.0F);
        helper.assertTrue(!holder.power.canLeap(),
                "Premise: a survival user leapt without the 1200 energy");
        holder.player.setGameMode(GameType.CREATIVE);
        helper.assertTrue(holder.power.canLeap(),
                "1.16 let a creative user leap with 50 of the 1200 energy");
        holder.data.setCommandEnergy(holder.player, 2_000.0F);
        holder.power.onLeap();
        helper.assertTrue(holder.data.getEnergy() == 2_000.0F,
                "1.16 took no leap energy from a creative user; energy="
                        + holder.data.getEnergy());
        holder.close((short) 32_133);
        helper.succeed();
    }

    // 1.16 NonStandAction.checkConditions (core :58-64) asked for the energy
    // right after UltimateLifeformAction's Hamon, then Action.checkConditions
    // the hands and the action's own conditions, and PowerBaseImpl
    // .checkRequirements isUnlocked (the mode) last.
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void energyIsAskedBeforeTheHandsAndTheMode(
            GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateEnergyOrder",
                "8e4b0f69-1af3-4c8c-8f4d-3b7dfc0c2f2e");
        holder.data.setCommandEnergy(holder.player, 0.0F);
        holder.data.setPreviousMode(holder.player, PillarmanMode.HEAT);
        holder.player.setItemInHand(
                InteractionHand.MAIN_HAND, new ItemStack(Items.STONE));
        Ability ability = holder.power.getAbility(
                UltimateLifeformSpec.BLADE_SLASH.id);
        helper.assertTrue(ability != null,
                "Premise: no Blade Slash in the moveset");
        String[] expected = {
                "no_energy_ultimate_lifeform",
                "hands",
                "wrong_ultimate_lifeform_mode"};
        for (int step = 0; step < expected.length; step++) {
            if (step == 1) {
                holder.data.setCommandEnergy(holder.player,
                        UltimateLifeformData.MAX_ENERGY);
            }
            else if (step == 2) {
                holder.player.setItemInHand(
                        InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            }
            ConditionCheck press = ability.checkConditions(holder.power);
            helper.assertTrue(
                    !press.isPositive() && isWarning(press, expected[step]),
                    "1.16 asked for the energy, then the hands, then the mode;"
                            + " step " + step + " expected \"" + expected[step]
                            + "\", got " + (press.isPositive() ? "admitted"
                                    : String.valueOf(press.getWarning())));
        }
        holder.data.setPreviousMode(holder.player, PillarmanMode.LIGHT);
        ConditionCheck admitted = ability.checkConditions(holder.power);
        helper.assertTrue(admitted.isPositive(),
                "Premise: the Blade Slash with energy, free hands and the"
                        + " light mode was refused: " + admitted.getWarning());
        holder.close((short) 32_137);
        helper.succeed();
    }

    // 1.16 UltimateLifeformFlightDash.checkConditions (:30-35) returned
    // ActionConditionResult.NEGATIVE when not gliding, before the energy; the
    // port's "ultimate_flight_dash" message is kept (owner 2026-10-19).
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void flightDashIsRefusedBeforeTheEnergyWhenNotGliding(
            GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateFlightDashGround",
                "2c8f4d0e-5e37-4a0c-8d81-7fb0a4a6d562");
        Ability ability = holder.power.getAbility(
                UltimateLifeformSpec.ULTIMATE_FLIGHT_DASH.id);
        helper.assertTrue(ability != null,
                "Premise: no Ultimate Flight Dash in the moveset");
        holder.data.setCommandEnergy(holder.player, 0.0F);
        ConditionCheck groundNoEnergy = ability.checkConditions(holder.power);
        helper.assertTrue(
                !groundNoEnergy.isPositive()
                        && isWarning(groundNoEnergy, "ultimate_flight_dash"),
                "1.16 refused the Ultimate Flight Dash when not gliding, before"
                        + " the energy (the port says \"ultimate_flight_dash\");"
                        + " got "
                        + (groundNoEnergy.isPositive() ? "admitted"
                                : String.valueOf(
                                        groundNoEnergy.getWarning())));
        holder.player.startFallFlying();
        helper.assertTrue(holder.player.isFallFlying(),
                "Premise: the test player is not gliding");
        ConditionCheck glidingNoEnergy = ability.checkConditions(holder.power);
        helper.assertTrue(
                !glidingNoEnergy.isPositive()
                        && isWarning(glidingNoEnergy,
                                "no_energy_ultimate_lifeform"),
                "Premise: a gliding Ultimate Flight Dash without energy did"
                        + " not ask for it: " + glidingNoEnergy.getWarning());
        holder.data.setCommandEnergy(holder.player,
                UltimateLifeformData.MAX_ENERGY);
        ConditionCheck gliding = ability.checkConditions(holder.power);
        helper.assertTrue(gliding.isPositive(),
                "Premise: a gliding Ultimate Flight Dash was refused: "
                        + gliding.getWarning());
        holder.player.stopFallFlying();
        ConditionCheck ground = ability.checkConditions(holder.power);
        helper.assertTrue(!ground.isPositive()
                        && isWarning(ground, "ultimate_flight_dash"),
                "1.16 refused the Ultimate Flight Dash when not gliding (the"
                        + " port says \"ultimate_flight_dash\"); got "
                        + (ground.isPositive() ? "admitted"
                                : String.valueOf(ground.getWarning())));
        holder.close((short) 32_141);
        helper.succeed();
    }

    // 1.16 UltimateLifeformProtectionArmor and FireProtectionArmor
    // .checkConditions (:39-44) returned ActionConditionResult.NEGATIVE while
    // the other armor's effect was on, whatever the stored armor type said;
    // the port's "other_armor_active" message is kept (owner 2026-10-19).
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void armorIsRefusedWhileTheOtherArmorEffectIsOn(
            GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateArmorEffect",
                "3d9a5e1f-6f48-4b1d-9e92-80c1b5b7e673");
        Ability armor = holder.power.getAbility(
                UltimateLifeformSpec.ARMOR_PROTECTION.id);
        Ability fireArmor = holder.power.getAbility(
                UltimateLifeformSpec.ARMOR_FIRE_PROTECTION.id);
        helper.assertTrue(armor != null && fireArmor != null,
                "Premise: no armor moves in the moveset");
        holder.data.setArmorType(
                holder.player, UltimateLifeformData.ArmorType.FIRE);
        helper.assertTrue(holder.data.isArmorOn(
                        UltimateLifeformData.ArmorType.FIRE),
                "1.16 setArmorType put the Fire Armor on at once");
        ConditionCheck underFire = armor.checkConditions(holder.power);
        helper.assertTrue(
                !underFire.isPositive()
                        && isWarning(underFire, "other_armor_active"),
                "1.16 refused Armor Protection while the Fire Armor effect was"
                        + " on (the port says \"other_armor_active\"); got "
                        + (underFire.isPositive() ? "admitted"
                                : String.valueOf(underFire.getWarning())));
        burnFireArmorOff(holder);
        ConditionCheck fireTypeNoArmor = armor.checkConditions(holder.power);
        helper.assertTrue(fireTypeNoArmor.isPositive()
                        && holder.data.getArmorType()
                                == UltimateLifeformData.ArmorType.FIRE,
                "1.16 asked whether the Fire Armor is on, not for the armor"
                        + " type: with it burnt off Armor Protection was"
                        + " admitted; got " + fireTypeNoArmor.getWarning());
        holder.data.setArmorType(
                holder.player, UltimateLifeformData.ArmorType.NONE);
        ConditionCheck free = fireArmor.checkConditions(holder.power);
        helper.assertTrue(free.isPositive(),
                "Premise: Fire Armor without any armor was refused: "
                        + free.getWarning());
        holder.data.setArmorType(
                holder.player, UltimateLifeformData.ArmorType.NORMAL);
        ConditionCheck underArmor = fireArmor.checkConditions(holder.power);
        helper.assertTrue(
                !underArmor.isPositive()
                        && isWarning(underArmor, "other_armor_active"),
                "1.16 refused Fire Armor while the Armor Protection effect was"
                        + " on (\"other_armor_active\"), armor type "
                        + holder.data.getArmorType() + "; got "
                        + (underArmor.isPositive() ? "admitted"
                                : String.valueOf(underArmor.getWarning())));
        holder.data.setArmorType(
                holder.player, UltimateLifeformData.ArmorType.NONE);
        holder.close((short) 32_142);
        helper.succeed();
    }

    /** As 1200 cancelled fire hits do: the armor goes, its type stays. */
    private static void burnFireArmorOff(Holder holder) {
        for (int hit = 0; hit < 1_200; hit++) {
            holder.data.addFireDamageCount();
        }
        holder.data.tick(holder.power);
    }

    private static double armor(ServerPlayer player) {
        return player.getAttributeValue(
                net.minecraft.world.entity.ai.attributes.Attributes.ARMOR);
    }

    // 1.16 UltimateLifeformData.setArmorType put the armor on once and nothing
    // refreshed it: UltimateArmorEffect took itself off after an in fire, on
    // fire or lava hit (not hot floor) and UltimateFireArmorEffect put the fire
    // out; tickUser took only the fire armor off after 1200 cancelled fire
    // hits, the armor type stayed; GameplayEventHandler.cancelDamage stopped
    // lava, hot floor, in fire and on fire hits only while the fire armor was
    // on; onLeap asked for the armors; tick set a dead user's armor type to
    // NONE. The owner, 2026-12-31: it is no potion effect, milk leaves it.
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void armorComesOffByFireAndDeathAndNotByMilk(
            GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateArmorLife",
                "a4c1d7e2-3b5f-4a60-9d1e-7f2b8c4e6a90");
        ServerPlayer player = holder.player;
        UltimateLifeformData data = holder.data;
        data.setCommandEnergy(player, UltimateLifeformData.MAX_ENERGY);
        double bare = armor(player);
        data.setArmorType(player, UltimateLifeformData.ArmorType.NORMAL);
        helper.assertTrue(data.isArmorOn() && armor(player) == bare + 20.0D,
                "Armor Protection gives " + (armor(player) - bare) + " armor");
        player.removeEffectsCuredBy(EffectCures.MILK);
        data.tick(holder.power);
        helper.assertTrue(data.isArmorOn() && armor(player) == bare + 20.0D,
                "Milk took the armor off: " + (armor(player) - bare));
        holder.power.onLeap();
        helper.assertTrue(!data.isFlying(),
                "1.16 onLeap asked for the armor: under it the Ultimate"
                        + " Lifeform took off gliding");
        holder.lastDamage[0] = damage(helper, DamageTypes.HOT_FLOOR);
        data.tick(holder.power);
        helper.assertTrue(data.isArmorOn(),
                "1.16 kept the armor after a hot floor hit");
        holder.lastDamage[0] = damage(helper, DamageTypes.IN_FIRE);
        data.tick(holder.power);
        helper.assertTrue(!data.isArmorOn() && armor(player) == bare
                        && data.getArmorType()
                                == UltimateLifeformData.ArmorType.NORMAL,
                "1.16 took the armor off after an in fire hit and kept the"
                        + " armor type: on=" + data.isArmorOn() + " armor="
                        + armor(player) + " type=" + data.getArmorType());
        holder.lastDamage[0] = null;
        holder.power.onLeap();
        helper.assertTrue(data.isFlying(),
                "1.16 onLeap asked for the armor: once fire had taken it the"
                        + " Ultimate Lifeform took off gliding; flying="
                        + data.isFlying());
        data.setFlying(player, false);
        player.stopFallFlying();
        data.setArmorType(player, UltimateLifeformData.ArmorType.FIRE);
        player.setRemainingFireTicks(100);
        holder.lastDamage[0] = damage(helper, DamageTypes.ON_FIRE);
        data.tick(holder.power);
        holder.lastDamage[0] = null;
        helper.assertTrue(player.getRemainingFireTicks() <= 0
                        && data.isArmorOn(UltimateLifeformData.ArmorType.FIRE)
                        && armor(player) == bare + 11.0D,
                "1.16 fire armor put the fire out after an on fire hit and"
                        + " stayed on: fire=" + player.getRemainingFireTicks()
                        + " armor=" + (armor(player) - bare));
        helper.assertTrue(cancels(player, damage(helper, DamageTypes.LAVA)),
                "Premise: the fire armor did not stop a lava hit");
        helper.assertTrue(!cancels(player, damage(helper, DamageTypes.FIREBALL)),
                "1.16 fire armor let a fireball hit through");
        burnFireArmorOff(holder);
        helper.assertTrue(!data.isArmorOn() && armor(player) == bare
                        && data.getArmorType()
                                == UltimateLifeformData.ArmorType.FIRE,
                "1.16 took only the fire armor off after 1200 cancelled fire"
                        + " hits: on=" + data.isArmorOn()
                        + " type=" + data.getArmorType());
        helper.assertTrue(!cancels(player, damage(helper, DamageTypes.LAVA)),
                "1.16 stopped lava only while the fire armor was on; armor"
                        + " type FIRE without it stopped it");
        data.setArmorType(player, UltimateLifeformData.ArmorType.NORMAL);
        player.setHealth(0.0F);
        data.tick(holder.power);
        player.setHealth(player.getMaxHealth());
        helper.assertTrue(
                data.getArmorType() == UltimateLifeformData.ArmorType.NONE,
                "1.16 set a dead user's armor type to NONE; got "
                        + data.getArmorType());
        holder.close((short) 32_149);
        helper.succeed();
    }

    // 1.16 UltimateLifeformProtectionArmor / FireProtectionArmor.perform
    // (:46-55) toggled by whether the armor is on, not by the stored type: a
    // press after fire had taken it off put it on.
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void armorPressTogglesByWhetherItIsOn(GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateArmorToggle",
                "b5d2e8f3-4c6a-4b71-8e2f-0a3c9d5f7b01");
        ServerPlayer player = holder.player;
        UltimateLifeformData data = holder.data;
        UltimateLifeformCombat.perform(player, data,
                UltimateLifeformSpec.ARMOR_PROTECTION, 0);
        helper.assertTrue(
                data.isArmorOn(UltimateLifeformData.ArmorType.NORMAL),
                "Premise: Armor Protection did not turn the armor on");
        holder.lastDamage[0] = damage(helper, DamageTypes.IN_FIRE);
        data.tick(holder.power);
        holder.lastDamage[0] = null;
        helper.assertTrue(!data.isArmorOn(),
                "Premise: fire did not take the armor off");
        UltimateLifeformCombat.perform(player, data,
                UltimateLifeformSpec.ARMOR_PROTECTION, 0);
        helper.assertTrue(
                data.isArmorOn(UltimateLifeformData.ArmorType.NORMAL),
                "1.16 put the armor back on with a press after fire had taken"
                        + " it off: type=" + data.getArmorType()
                        + " on=" + data.isArmorOn());
        UltimateLifeformCombat.perform(player, data,
                UltimateLifeformSpec.ARMOR_PROTECTION, 0);
        helper.assertTrue(
                data.getArmorType() == UltimateLifeformData.ArmorType.NONE
                        && !data.isArmorOn(),
                "Premise: a press with the armor on did not turn it off");
        UltimateLifeformCombat.perform(player, data,
                UltimateLifeformSpec.ARMOR_FIRE_PROTECTION, 0);
        burnFireArmorOff(holder);
        UltimateLifeformCombat.perform(player, data,
                UltimateLifeformSpec.ARMOR_FIRE_PROTECTION, 0);
        helper.assertTrue(
                data.isArmorOn(UltimateLifeformData.ArmorType.FIRE),
                "1.16 put the fire armor back on with a press after it had"
                        + " come off: type=" + data.getArmorType()
                        + " on=" + data.isArmorOn());
        data.setArmorType(player, UltimateLifeformData.ArmorType.NONE);
        holder.close((short) 32_150);
        helper.succeed();
    }

    // 1.16 put the armors (UltimateLifeformData.setArmorType :303-323) and what
    // the body does by itself (tickUser :115-126, tick :199-206) on as effects
    // with their icons. The owner, 2026-12-31: what helps its holder is no
    // potion effect; the price of the stone form, stun and blindness, still is.
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void whatTheBodyGivesIsNoPotionEffect(GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateEffectIcons",
                "d7f4a015-6e8c-4d93-a041-2c5ebf719d23");
        ServerPlayer player = holder.player;
        UltimateLifeformData data = holder.data;
        data.setArmorType(player, UltimateLifeformData.ArmorType.FIRE);
        data.tick(holder.power);
        helper.assertTrue(player.getMaxHealth() == 100.0F,
                "The body has " + player.getMaxHealth() + " health at most, not"
                        + " a human's 20 and 80 of its own");
        helper.assertTrue(NativeGifts.seesInTheDark(player),
                "The body does not see in the dark from the start");
        UltimateLifeformCombat.perform(player, data,
                UltimateLifeformSpec.NIGHT_VISION, 0);
        helper.assertTrue(!NativeGifts.seesInTheDark(player),
                "Its night vision cannot be turned off");
        UltimateLifeformCombat.perform(player, data,
                UltimateLifeformSpec.NIGHT_VISION, 0);
        helper.assertTrue(NativeGifts.seesInTheDark(player),
                "Its night vision cannot be turned on again");

        double walking = player.getAttributeValue(
                net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        player.setSprinting(true);
        double sprinting = player.getAttributeValue(
                net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        data.tick(holder.power);
        double body = player.getAttributeValue(
                net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        player.setSprinting(false);
        helper.assertTrue(sprinting > walking
                        && Math.abs(body - sprinting * 1.8D) < 1.0E-4D,
                "Its sprint is " + body / sprinting + " times a sprint, not"
                        + " Speed IV's 1.8");
        helper.assertTrue(player.getActiveEffects().isEmpty(),
                "The body still gives effects: " + player.getActiveEffects());

        data.toggleStoneForm(player);
        data.tick(holder.power);
        assertShownIcon(helper, player,
                rotp.core.init.ModStatusEffects.STUN, "stone form stun");
        assertShownIcon(helper, player,
                net.minecraft.world.effect.MobEffects.BLINDNESS,
                "stone form Blindness");
        helper.assertTrue(player.getActiveEffects().size() == 2
                        && NativeGifts.resistanceLevel(player) == 4
                        && NativeGifts.isFireProof(player),
                "The stone form protects at level "
                        + NativeGifts.resistanceLevel(player) + ", fire proof "
                        + NativeGifts.isFireProof(player) + ", effects "
                        + player.getActiveEffects());
        data.toggleStoneForm(player);

        holder.power.setPowerType(null);
        helper.assertTrue(player.getMaxHealth() == 20.0F
                        && player.getHealth() <= 20.0F && armor(player) == 0.0D
                        && !NativeGifts.seesInTheDark(player),
                "Something of the body is left without it: "
                        + player.getHealth() + " of " + player.getMaxHealth()
                        + " health, " + armor(player) + " armor");
        holder.close((short) 32_151);
        helper.succeed();
    }

    private static void assertShownIcon(GameTestHelper helper,
            ServerPlayer player,
            net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> effect,
            String what) {
        net.minecraft.world.effect.MobEffectInstance instance =
                player.getEffect(effect);
        helper.assertTrue(instance != null
                        && instance.showIcon()
                        && !instance.isVisible()
                        && !instance.isAmbient(),
                "1.16 showed the " + what + " icon without particles; got "
                        + (instance == null ? "no effect"
                                : "icon=" + instance.showIcon()
                                        + " particles=" + instance.isVisible()));
    }

    // 1.16 UltimateArmorEffect / UltimateFireArmorEffect.applyEffectTick set the
    // Caelus ELYTRA_FLIGHT base to 0 on every tick the user was fall flying
    // with the armor on, so a glide that began under it ended.
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void armorShutsTheGlideOffEveryTick(
            GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateArmorGlide",
                "e8a5b126-7f9d-4ea4-b152-3d6fc082ae34");
        ServerPlayer player = holder.player;
        UltimateLifeformData data = holder.data;
        holder.power.onLeap();
        data.tick(holder.power);
        helper.assertTrue(player.isFallFlying() && hasUltimateFlight(player),
                "Premise: a glide without armor lost its flight: gliding="
                        + player.isFallFlying()
                        + " flight=" + hasUltimateFlight(player));
        for (UltimateLifeformData.ArmorType type : List.of(
                UltimateLifeformData.ArmorType.NORMAL,
                UltimateLifeformData.ArmorType.FIRE)) {
            data.setArmorType(player, type);
            rotp.addons.ultimate_lifeform.power.UltimateLifeformPowerType
                    .enableFlight(player);
            player.startFallFlying();
            helper.assertTrue(player.isFallFlying()
                            && hasUltimateFlight(player),
                    "Premise: no glide under the armor " + type);
            data.tick(holder.power);
            helper.assertTrue(!hasUltimateFlight(player),
                    "1.16 shut the flight off on a tick the user glided with"
                            + " the armor " + type + " on");
        }
        data.setArmorType(player, UltimateLifeformData.ArmorType.NONE);
        player.stopFallFlying();
        holder.close((short) 32_152);
        helper.succeed();
    }

    private static boolean hasUltimateFlight(ServerPlayer player) {
        net.minecraft.world.entity.ai.attributes.AttributeInstance flight =
                player.getAttribute(com.illusivesoulworks.caelus.api.CaelusApi
                        .getInstance().getFallFlyingAttribute());
        return flight != null && flight.hasModifier(
                rotp.addons.ultimate_lifeform.power.UltimateLifeformPowerType
                        .FLIGHT_MODIFIER_ID);
    }

    // 1.16 GameplayEventHandler.cancelDamage (:310-316) ran on LivingAttackEvent,
    // which Forge posted at the head of PlayerEntity.hurt: a fire hit under the
    // fire armor effect counted toward the 1200 and was cancelled even when
    // Fire Resistance or the creative mode would have refused it right after.
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void fireArmorCountsHitsAtTheHeadOfPlayerHurt(
            GameTestHelper helper) {
        ServerPlayer player = new FakePlayer(helper.getLevel(),
                new GameProfile(UUID.fromString(
                        "f9b6c237-8a0e-4fb5-a263-4e7a0d93bf45"),
                        "UltimateFireArmorHurt")) {
            // reach Player.hurt the way a real player does
            @Override
            public boolean isInvulnerableTo(DamageSource source) {
                return false;
            }
        };
        try {
            java.lang.reflect.Field spawnInvulnerable = ServerPlayer.class
                    .getDeclaredField("spawnInvulnerableTime");
            spawnInvulnerable.setAccessible(true);
            spawnInvulnerable.setInt(player, 0);
        }
        catch (ReflectiveOperationException exception) {
            throw new IllegalStateException(
                    "Premise: no ServerPlayer.spawnInvulnerableTime", exception);
        }
        UltimateLifeformFixtures.claim(helper, player);
        player.setPos(Vec3.atBottomCenterOf(
                helper.absolutePos(new net.minecraft.core.BlockPos(2, 2, 2))));
        player.setGameMode(GameType.SURVIVAL);
        helper.assertTrue(helper.getLevel().addFreshEntity(player),
                "Premise: the fire armor test player could not be added");
        PlayerPower power = PowerClass.PLAYER_POWER.attachGet(player);
        helper.assertTrue(power.trySetPowerType(
                        UltimateLifeformAddon.ULTIMATE_LIFEFORM.get()),
                "Premise: the power grant failed");
        UltimateLifeformData data = power.getCurTypeData(
                UltimateLifeformAddon.ULTIMATE_LIFEFORM).orElseThrow();
        data.setArmorType(player, UltimateLifeformData.ArmorType.FIRE);
        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, 200));
        boolean resistedLava = player.hurt(
                damage(helper, DamageTypes.LAVA), 4.0F);
        helper.assertTrue(!resistedLava && data.getFireDamageCount() == 1,
                "1.16 counted a lava hit under the fire armor before the Fire"
                        + " Resistance check; hurt=" + resistedLava
                        + " count=" + data.getFireDamageCount());
        player.removeEffect(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE);
        player.setGameMode(GameType.CREATIVE);
        boolean creativeFire = player.hurt(
                damage(helper, DamageTypes.IN_FIRE), 1.0F);
        helper.assertTrue(!creativeFire && data.getFireDamageCount() == 2,
                "1.16 counted an in fire hit under the fire armor before the"
                        + " creative check; hurt=" + creativeFire
                        + " count=" + data.getFireDamageCount());
        player.setGameMode(GameType.SURVIVAL);
        float health = player.getHealth();
        boolean burning = player.hurt(
                damage(helper, DamageTypes.ON_FIRE), 1.0F);
        helper.assertTrue(!burning && data.getFireDamageCount() == 3
                        && player.getHealth() == health,
                "1.16 cancelled and counted an on fire hit under the fire armor;"
                        + " hurt=" + burning + " count="
                        + data.getFireDamageCount() + " health "
                        + health + " -> " + player.getHealth());
        power.setPowerType(null);
        player.discard();
        helper.succeed();
    }

    // 1.16 ran the aimed moves' checks, the HUD's and the client's own check
    // of a press, on the client's mouse target, as the server did with the
    // target the click sent. The user's copy on its own client never gets
    // the aim back (only a Stand's is sent), so the core's helper
    // (LivingComponentAction.getAimTarget) gives it the aim its client sends.
    // The holder stands in for that copy while its isLocalPlayer() is true
    // (LocalPlayer's), holding no aim, its client's aim in CLIENT_PLAYER_AIM,
    // which ClientsideAim.playerAim is. Its own batch: CLIENT_PLAYER_AIM is
    // global.
    @GameTest(template = "empty", timeoutTicks = 20,
            batch = "ulf_own_client_aim")
    public static void ownClientChecksReadTheAimItSendsAsIn116(
            GameTestHelper helper) {
        boolean[] local = {false};
        Holder holder = holder(helper, "UltimateOwnClientAim",
                "6f0b8d2e-3c1a-4c5e-9f7d-2b8a4e6c1d90", GameType.SURVIVAL,
                local);
        holder.data.setCommandEnergy(holder.player,
                UltimateLifeformData.MAX_ENERGY);
        Cow cow = cow(helper, new Vec3(2.5D, 2.0D, 4.0D));
        List<String> wrong = new ArrayList<>();
        try {
            // looking away, so that no fallback ray finds the cow: the moves'
            // own target reads (the press, the held recheck, Absorption's
            // client loop) on either side
            holder.player.setYRot(180.0F);
            holder.player.setYHeadRot(180.0F);
            for (boolean ownClient : new boolean[] {false, true}) {
                local[0] = ownClient;
                LivingComponentAction.CLIENT_PLAYER_AIM.setTarget(ownClient
                        ? new ActionTarget(cow) : ActionTarget.EMPTY);
                LivingComponentAction.getComponent(holder.player).entityAim
                        .setTarget(ownClient
                                ? ActionTarget.EMPTY : new ActionTarget(cow));
                Entity crosshair = UltimateLifeformCombat
                        .crosshairTarget(holder.player).getMainEntity();
                Entity current = UltimateLifeformCombat
                        .currentTarget(holder.player, 8.0D).getMainEntity();
                Entity absorbed = UltimateLifeformCombat.absorptionTarget(
                        holder.player, holder.data);
                local[0] = false;
                LivingComponentAction.CLIENT_PLAYER_AIM.setTarget(
                        ActionTarget.EMPTY);
                if (crosshair != cow || current != cow || absorbed != cow) {
                    wrong.add((ownClient ? "the user's own client" : "the server")
                            + " read crosshair " + crosshair + ", current "
                            + current + ", absorption " + absorbed
                            + " for the aimed cow");
                }
            }
        }
        finally {
            local[0] = false;
            LivingComponentAction.CLIENT_PLAYER_AIM.setTarget(ActionTarget.EMPTY);
            cow.discard();
            holder.close((short) 32_160);
        }
        helper.assertTrue(wrong.isEmpty(),
                "1.16 checked the aimed moves on the client's own mouse"
                        + " target: " + String.join("; ", wrong));
        helper.succeed();
    }

    // 1.16 UltimateLifeformEnderTeleport.checkSpecificConditions (:52-54)
    // refused in water with "not_underwater".
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void endermanTeleportInWaterSaysNotUnderwater(
            GameTestHelper helper) {
        Holder holder = holder(helper, "UltimateTeleportWater",
                "71de9253-a38c-4f51-9cc6-c405f9fb0ab7");
        holder.data.setCommandEnergy(holder.player,
                UltimateLifeformData.MAX_ENERGY);
        Ability ability = holder.power.getAbility(
                UltimateLifeformSpec.ENDERMAN_TELEPORT.id);
        helper.assertTrue(ability != null,
                "Premise: no Enderman Teleport in the moveset");
        ConditionCheck dry = ability.checkConditions(holder.power);
        helper.assertTrue(dry.isPositive(),
                "Premise: Enderman Teleport out of water was refused: "
                        + dry.getWarning());
        net.minecraft.core.BlockPos pool = pool(helper,
                new net.minecraft.core.BlockPos(2, 2, 2),
                net.minecraft.world.level.block.Blocks.WATER);
        holder.player.setPos(Vec3.atBottomCenterOf(pool));
        // a fake player does not tick; baseTick updates the water state
        holder.player.baseTick();
        helper.assertTrue(holder.player.isInWaterOrBubble(),
                "Premise: the test player is not in the water");
        ConditionCheck wet = ability.checkConditions(holder.power);
        helper.assertTrue(!wet.isPositive() && isWarning(wet, "not_underwater"),
                "1.16 refused Enderman Teleport in water with"
                        + " \"not_underwater\"; got " + (wet.isPositive()
                                ? "admitted" : String.valueOf(wet.getWarning())));
        holder.close((short) 32_146);
        helper.succeed();
    }

    // a fluid source in a stone basin, so it cannot flow away
    private static net.minecraft.core.BlockPos pool(GameTestHelper helper,
            net.minecraft.core.BlockPos relative,
            net.minecraft.world.level.block.Block fluid) {
        net.minecraft.core.BlockPos pos = helper.absolutePos(relative);
        net.minecraft.world.level.block.state.BlockState stone =
                net.minecraft.world.level.block.Blocks.STONE
                        .defaultBlockState();
        helper.getLevel().setBlockAndUpdate(pos.below(), stone);
        for (net.minecraft.core.Direction side
                : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            helper.getLevel().setBlockAndUpdate(pos.relative(side), stone);
        }
        helper.getLevel().setBlockAndUpdate(pos, fluid.defaultBlockState());
        return pos;
    }

    private static Cow cow(GameTestHelper helper, Vec3 relative) {
        Cow cow = EntityType.COW.create(helper.getLevel());
        if (cow == null) {
            throw new IllegalStateException("Cow fixture failed");
        }
        Vec3 position = Vec3.atBottomCenterOf(helper.absolutePos(
                net.minecraft.core.BlockPos.ZERO)).add(
                        relative.x - 0.5D, relative.y, relative.z - 0.5D);
        cow.setPos(position);
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1_000.0D);
        cow.setHealth(1_000.0F);
        helper.getLevel().addFreshEntity(cow);
        return cow;
    }

    private static boolean isWarning(ConditionCheck check, String postfix) {
        return check.getWarning() != null
                && check.getWarning().getContents()
                        instanceof TranslatableContents contents
                && ("jojo.message.action_condition." + postfix)
                        .equals(contents.getKey());
    }

    private static Holder holder(
            GameTestHelper helper, String name, String uuid) {
        return holder(helper, name, uuid, GameType.SURVIVAL);
    }

    private static Holder holder(
            GameTestHelper helper, String name, String uuid,
            GameType gameType) {
        return holder(helper, name, uuid, gameType, null);
    }

    // with a flag, the player is its own client's copy (LocalPlayer
    // .isLocalPlayer) while the flag is set
    private static Holder holder(
            GameTestHelper helper, String name, String uuid,
            GameType gameType, @javax.annotation.Nullable boolean[] local) {
        List<Component> messages = new ArrayList<>();
        DamageSource[] lastDamage = new DamageSource[1];
        ServerPlayer player = new FakePlayer(
                helper.getLevel(),
                new GameProfile(UUID.fromString(uuid), name)) {
            @Override
            public boolean isLocalPlayer() {
                return local != null && local[0];
            }

            @Override
            public void displayClientMessage(
                    Component message, boolean overlay) {
                if (overlay) {
                    messages.add(message);
                }
            }

            // a fake player takes no damage, so a test sets the last hit
            @Override
            public DamageSource getLastDamageSource() {
                return lastDamage[0] != null
                        ? lastDamage[0]
                        : super.getLastDamageSource();
            }
        };
        UltimateLifeformFixtures.claim(helper, player);
        player.setPos(Vec3.atBottomCenterOf(
                helper.absolutePos(new net.minecraft.core.BlockPos(2, 2, 2))));
        player.setGameMode(gameType);
        if (!helper.getLevel().addFreshEntity(player)) {
            throw new IllegalStateException(
                    "Release test player could not be added: " + name);
        }
        PlayerPower power = PowerClass.PLAYER_POWER.attachGet(player);
        if (!power.trySetPowerType(
                UltimateLifeformAddon.ULTIMATE_LIFEFORM.get())) {
            throw new IllegalStateException(
                    "Release test power grant failed: " + name);
        }
        power.updateAvailableMoves();
        UltimateLifeformData data = power.getCurTypeData(
                UltimateLifeformAddon.ULTIMATE_LIFEFORM).orElseThrow();
        return new Holder(player, power, data, messages, lastDamage);
    }

    private static DamageSource damage(GameTestHelper helper,
            net.minecraft.resources.ResourceKey<
                    net.minecraft.world.damagesource.DamageType> type) {
        return new DamageSource(helper.getLevel().registryAccess()
                .registryOrThrow(net.minecraft.core.registries.Registries
                        .DAMAGE_TYPE)
                .getHolderOrThrow(type));
    }

    // whether the add-on's fire armor hook at the head of Player.hurt cancels
    // the hit (a fake player never gets that far, see
    // fireArmorCountsHitsAtTheHeadOfPlayerHurt)
    private static boolean cancels(ServerPlayer player, DamageSource source) {
        return UltimateLifeformGameEvents.cancelFireArmorHit(player, source);
    }

    private record Holder(
            ServerPlayer player,
            PlayerPower power,
            UltimateLifeformData data,
            List<Component> messages,
            DamageSource[] lastDamage) {
        HamonData hamon() {
            return PlayerPower.getPowerData(
                    player, ModPlayerPowers.HAMON).orElseThrow();
        }

        void setHamon(float energy) {
            hamon().setEnergy(energy);
        }

        void press(GameTestHelper helper,
                UltimateLifeformSpec spec,
                short key) {
            Ability ability = power.getAbility(spec.id);
            helper.assertTrue(ability != null,
                    "Premise: no " + spec.id + " in the moveset");
            BufferingState buffering = BufferingState.clickCanBuffer();
            Object held;
            FriendlyByteBuf extra =
                    new FriendlyByteBuf(Unpooled.buffer());
            try {
                held = AbilityInput.keyPress(
                        key,
                        ability,
                        player,
                        extra,
                        InputMethod.HOLD,
                        0.0F,
                        buffering,
                        ability.getAbilityId());
            }
            finally {
                extra.release();
            }
            helper.assertTrue(held != null || buffering.isActionSuccess,
                    "Premise: the " + spec.id + " press was refused: "
                            + messages);
        }

        void aim(Entity target) {
            LivingComponentAction.getComponent(player)
                    .entityAim.setTarget(new ActionTarget(target));
            player.lookAt(EntityAnchorArgument.Anchor.EYES,
                    target.getBoundingBox().getCenter());
        }

        boolean isRunning(UltimateLifeformSpec spec) {
            return phase(spec) != null;
        }

        ActionPhase phase(UltimateLifeformSpec spec) {
            EntityActionInstance current =
                    LivingComponentAction.getCurEntityAction(player);
            return current != null
                            && !current.isOver()
                            && current.ability == power.getAbility(spec.id)
                    ? current.getPhase()
                    : null;
        }

        boolean saw(String postfix) {
            String key = "jojo.message.action_condition." + postfix;
            return messages.stream().anyMatch(message ->
                    message.getContents()
                                    instanceof TranslatableContents contents
                            && key.equals(contents.getKey()));
        }

        void close(short key) {
            AbilityInput.keyRelease(key, player);
            power.setPowerType(null);
            player.discard();
        }
    }
}
