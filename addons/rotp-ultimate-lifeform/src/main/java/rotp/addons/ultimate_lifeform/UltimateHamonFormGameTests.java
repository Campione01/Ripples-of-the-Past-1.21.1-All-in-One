package rotp.addons.ultimate_lifeform;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

import com.illusivesoulworks.caelus.api.CaelusApi;
import com.mojang.authlib.GameProfile;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ultimate_lifeform.action.UltimateLifeformCombat;
import rotp.addons.ultimate_lifeform.entity.UltimateScaleProjectileEntity;
import rotp.addons.ultimate_lifeform.power.UltimateLifeformData;
import rotp.addons.ultimate_lifeform.power.UltimateLifeformPowerType;
import rotp.addons.ultimate_lifeform.power.UltimateLifeformSpec;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.hamon.HamonForm;
import rotp.core.api.playerpower.PlayerPowerTransitions;
import rotp.core.api.playerpower.PlayerPowerTransitions.SlotSnapshot;
import rotp.core.api.power.NativeGift;
import rotp.core.api.power.NativeGifts;
import rotp.core.impl.powers.hamon.EntityHamonChargeState;
import rotp.core.impl.powers.hamon.HamonCharge;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.HamonData.HamonStat;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.hamon.ProjectileHamonChargeState;
import rotp.core.impl.powers.hamon.entity.HamonBlockChargeEntity;
import rotp.core.impl.powers.pillarman.PillarmanData;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.impl.powers.vampirism.VampirismData;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.mechanics.UndeadBody;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;
import rotp.core.subsystems.target.ActionTarget;

/** The core's Hamon in the Ultimate Lifeform's body: how it comes, what it does while the body lasts, what stays after. */
@GameTestHolder(UltimateLifeformAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class UltimateHamonFormGameTests {
    private static final short KEY = 32_730;
    // what the add-on's own moves dealt to the living until the core's Hamon took their place
    private static final float OLD_SCALE_DAMAGE = 18.0F;

    private UltimateHamonFormGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void thePillarManBecomesItAndKeepsTheOtherPowers(GameTestHelper helper) {
        Scene s = new Scene(helper, "UlfFormMask", "a7c2e1d4-5b60-4f19-8c33-2d4e6f8a0b01");
        s.power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
        s.power.givePower(ModPlayerPowers.PILLAR_MAN.get());
        PlayerPower.getPowerData(s.player, ModPlayerPowers.PILLAR_MAN).map(PillarmanData.class::cast).orElseThrow()
                .setMode(PillarmanMode.WIND, s.player);
        helper.assertTrue(s.power.replacePower(ModPlayerPowers.PILLAR_MAN.get(), UltimateLifeformAddon.ULTIMATE_LIFEFORM.get()),
                "The Pillar Man did not become an Ultimate Lifeform");
        List<PlayerPowerType<?>> held = s.power.heldTypes();
        helper.assertTrue(held.size() == 3 && s.power.holds(ModPlayerPowers.VAMPIRISM.get())
                        && s.power.holds(ModPlayerPowers.HAMON.get()) && !s.power.holds(ModPlayerPowers.PILLAR_MAN.get())
                        && s.power.getPowerType() == UltimateLifeformAddon.ULTIMATE_LIFEFORM.get(),
                "It must stand for the Pillar Man, with Hamon and everything else beside it: " + held);
        helper.assertTrue(s.data().getPreviousMode() == PillarmanMode.WIND, "The Pillar Man's mode is lost");
        HamonData hamon = s.hamon();
        helper.assertTrue(hamon.getHamonStrengthLevel() == HamonData.MAX_STAT_LEVEL
                        && hamon.getHamonControlLevel() == HamonData.MAX_STAT_LEVEL
                        && hamon.getBreathingLevel() == HamonData.MAX_BREATHING_LEVEL && hamon.getEnergy() == 7000.0F,
                "The Hamon it brings is not full");
        helper.assertTrue(UndeadBody.of(s.player) == null, "The vampire beside it still fears the sun and its own Hamon");
        s.close();
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void hamonStrikesTwentyFivefoldAndLeavesTheBurn(GameTestHelper helper) {
        Scene s = new Scene(helper, "UlfFormStrike", "a7c2e1d4-5b60-4f19-8c33-2d4e6f8a0b02").ultimate();
        Zombie zombie = s.mob(EntityType.ZOMBIE);
        helper.assertTrue(s.press("hamon_overdrive", InputMethod.CLICK, new ActionTarget(zombie)),
                "Hamon Overdrive was refused beside the Ultimate Lifeform's own moves");
        s.act(3);
        float lost = zombie.getMaxHealth() - zombie.getHealth();
        MobEffectInstance burn = zombie.getEffect(UltimateLifeformAddon.HAMON_SPREAD);
        helper.assertTrue(lost >= 50.0F && lost < 70.0F && s.hamon().getEnergy() == 6400.0F,
                "2 x 25 and the fist on an undead for 600: dealt " + lost + ", left " + s.hamon().getEnergy());
        helper.assertTrue(burn != null && burn.getAmplifier() == 0 && burn.getDuration() > 11_000,
                "1.16's Hamon Overdrive burned an undead 12000 ticks at level I: " + burn);
        zombie.discard();

        Cow cow = s.mob(EntityType.COW);
        s.stop();
        for (int strike = 0; strike < 2; strike++) {
            cow.invulnerableTime = 0;
            helper.assertTrue(s.press("hamon_overdrive", InputMethod.CLICK, new ActionTarget(cow)), "Strike " + strike + " refused");
            s.act(3);
            s.stop();
        }
        burn = cow.getEffect(UltimateLifeformAddon.HAMON_SPREAD);
        helper.assertTrue(burn != null && burn.getAmplifier() == 1 && burn.getDuration() == 200,
                "1.16 burned the living 200 ticks, one level up with each hit: " + burn);
        float before = cow.getHealth();
        cow.invulnerableTime = 0;
        for (int tick = 0; tick < 5; tick++) {
            UltimateLifeformAddon.HAMON_SPREAD.get().applyEffectTick(cow, 0);
        }
        helper.assertTrue(Math.abs(before - cow.getHealth() - 2.0F) < 1.0E-4F,
                "The burn respects the hurt cooldown: 5 ticks in a row deal one hit of 2, not " + (before - cow.getHealth()));
        s.close();
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void infusionsKeepTheirOldStrengthAndTime(GameTestHelper helper) {
        Scene s = new Scene(helper, "UlfFormInfusion", "a7c2e1d4-5b60-4f19-8c33-2d4e6f8a0b03").ultimate();
        BlockPos block = helper.absolutePos(new BlockPos(4, 2, 4));
        helper.getLevel().setBlockAndUpdate(block, Blocks.PUMPKIN.defaultBlockState());
        helper.assertTrue(s.press("plant_infusion", InputMethod.CLICK, new ActionTarget(block, Direction.UP)),
                "A pumpkin took the Ultimate Lifeform's infusion in 1.16");
        s.act(3);
        s.stop();
        List<HamonBlockChargeEntity> charges = helper.getLevel().getEntitiesOfClass(HamonBlockChargeEntity.class, new AABB(block));
        CompoundTag plant = charges.isEmpty() ? new CompoundTag()
                : charges.get(0).saveWithoutId(new CompoundTag()).getCompound("HamonCharge");
        helper.assertTrue(plant.getFloat("Charge") >= 50.0F && plant.getInt("ChargeTicksInitial") == 802_183
                        && plant.getInt("ShockTicks") == 60 && "rotp_ul:rainbow_spark".equals(plant.getString("Spark")),
                "The infused block is weaker than 1.16's (50 for 802183 ticks): " + plant);
        charges.forEach(Entity::discard);
        // living in 1.16's add-on or of their kind since, not all of them in the core
        for (Block living : List.of(Blocks.TURTLE_EGG, Blocks.DRAGON_EGG, Blocks.SNIFFER_EGG, Blocks.FROGSPAWN, Blocks.MELON,
                Blocks.HAY_BLOCK, Blocks.TARGET, Blocks.FERN, Blocks.POTTED_DANDELION, Blocks.MOSS_BLOCK, Blocks.SPORE_BLOSSOM,
                Blocks.BIG_DRIPLEAF, Blocks.CHERRY_LEAVES, Blocks.OAK_LOG)) {
            helper.getLevel().setBlock(block, living.defaultBlockState(), Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_CLIENTS);
            helper.assertTrue(s.accepts("plant_infusion", InputMethod.CLICK, new ActionTarget(block, Direction.UP)),
                    living + " can no longer be infused");
        }
        helper.getLevel().setBlockAndUpdate(block, Blocks.STONE.defaultBlockState());
        helper.assertTrue(!s.accepts("plant_infusion", InputMethod.CLICK, new ActionTarget(block, Direction.UP)), "A stone took it");
        helper.getLevel().setBlockAndUpdate(block, Blocks.AIR.defaultBlockState());

        Cow cow = s.mob(EntityType.COW);
        helper.assertTrue(s.press("organism_infusion", InputMethod.CLICK, new ActionTarget(cow)), "The animal was refused");
        s.act(3);
        HamonCharge charge = EntityHamonChargeState.get(cow).getHamonCharge();
        helper.assertTrue(charge != null && charge.getDamage() >= 50.0F && charge.getInitialTicks() == 802_183,
                "The infused animal is weaker than 1.16's: " + (charge != null ? charge.toNBT() : null));
        s.close();
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void scalesShareOneChargeAndAreNoWeakerThanBefore(GameTestHelper helper) {
        Scene s = new Scene(helper, "UlfFormScales", "a7c2e1d4-5b60-4f19-8c33-2d4e6f8a0b04").ultimate();
        s.data().setCommandEnergy(s.player, UltimateLifeformData.MAX_ENERGY);
        UltimateLifeformCombat.perform(s.player, s.data(), UltimateLifeformSpec.SCALE_SPLIT_SHOT, 0);
        List<UltimateScaleProjectileEntity> volley = s.scales();
        helper.assertTrue(volley.size() == 5 && Math.abs(s.hamon().getEnergy() - 6000.0F) < 0.5F,
                "Five scales for the price of one arrow's charge: " + volley.size() + " scales, "
                        + s.hamon().getEnergy() + " Hamon left");
        for (UltimateScaleProjectileEntity scale : volley) {
            float hamonDamage = s.hamonOf(scale);
            helper.assertTrue(hamonDamage >= OLD_SCALE_DAMAGE - 0.01F && hamonDamage < 22.5F,
                    "A split scale's Hamon must be at least the old 18 on the living and less than a whole charge: " + hamonDamage);
            scale.discard();
        }

        UltimateLifeformCombat.tickHeld(s.player, s.data(), UltimateLifeformSpec.SCALE_SHOT, 5);
        List<UltimateScaleProjectileEntity> single = s.scales();
        helper.assertTrue(single.size() == 1 && Math.abs(s.hamon().getEnergy() - 5000.0F) < 0.5F,
                "A single scale takes a whole charge: " + single.size() + " scales, " + s.hamon().getEnergy() + " Hamon left");
        float whole = s.hamonOf(single.get(0));
        helper.assertTrue(Math.abs(whole - 22.5F) < 0.01F, "A single scale's Hamon on the living: " + whole);
        single.get(0).discard();
        s.close();
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void ordinaryHamonIsLeftWhenTheBodyIsLost(GameTestHelper helper) {
        Scene s = new Scene(helper, "UlfFormLost", "a7c2e1d4-5b60-4f19-8c33-2d4e6f8a0b05").ultimate();
        HamonData hamon = s.hamon();
        s.tick();
        helper.assertTrue(hamon.getHamonDamageMultiplier() == 25.0F && hamon.getForm().breathesByItself()
                && hamon.isTechniqueLimitLifted(), "The body does not raise its Hamon: " + hamon.getHamonDamageMultiplier());
        s.power.takePower(UltimateLifeformAddon.ULTIMATE_LIFEFORM.get());
        s.tick();
        helper.assertTrue(s.power.holds(ModPlayerPowers.HAMON.get()) && hamon.getForm() == HamonForm.ORDINARY
                        && hamon.getHamonDamageMultiplier() == HamonData.MAX_HAMON_STRENGTH_MULTIPLIER
                        && hamon.getHamonStrengthLevel() == HamonData.MAX_STAT_LEVEL && !hamon.isTechniqueLimitLifted(),
                "Its full Hamon must stay as ordinary Hamon: factor " + hamon.getHamonDamageMultiplier());
        hamon.setEnergy(0.0F);
        s.tick();
        helper.assertTrue(hamon.getEnergy() == 0.0F, "The bar still fills by itself");

        // Hamon given up by itself is not given back; learned anew it is full at once
        s.power.setPowerType(UltimateLifeformAddon.ULTIMATE_LIFEFORM.get());
        s.power.takePower(ModPlayerPowers.HAMON.get());
        s.tick();
        helper.assertTrue(!s.power.holds(ModPlayerPowers.HAMON.get()), "Hamon came back although it was given up");
        s.power.givePower(ModPlayerPowers.HAMON.get());
        helper.assertTrue(s.hamon().getHamonStrengthLevel() == HamonData.MAX_STAT_LEVEL, "Hamon learned in this body is not full");
        s.close();
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void anUndoneRaceChangeGivesBackTheHamonAsItWas(GameTestHelper helper) {
        PlayerPowerType<?> ultimate = UltimateLifeformAddon.ULTIMATE_LIFEFORM.get();
        Scene none = new Scene(helper, "UlfFormNone", "a7c2e1d4-5b60-4f19-8c33-2d4e6f8a0b06");
        PlayerPowerTransitions.exchangeFresh(none.power, null, ultimate).orElseThrow();
        helper.assertTrue(none.power.holds(ultimate) && none.hamon().getHamonStrengthLevel() == HamonData.MAX_STAT_LEVEL,
                "The overwritten race has no full Hamon");
        none.tick();
        helper.assertTrue(none.hasFist(), "The overwritten race strikes like a human");
        PlayerPowerTransitions.exchangeFresh(none.power, ultimate.getId(), null).orElseThrow();
        helper.assertTrue(none.power.heldTypes().isEmpty(), "Undone, it left " + none.power.heldTypes());
        helper.assertTrue(!none.hasFist(), "Undone, it left the Ultimate Lifeform's strength");
        PlayerPowerTransitions.exchangeFresh(none.power, null, ultimate).orElseThrow();
        helper.assertTrue(none.power.takePower(ultimate) && none.power.heldTypes().isEmpty(),
                "Taken away by itself, it left " + none.power.heldTypes());
        none.close();

        Scene trained = new Scene(helper, "UlfFormTrained", "a7c2e1d4-5b60-4f19-8c33-2d4e6f8a0b07");
        trained.power.setPowerType(ModPlayerPowers.HAMON.get());
        trained.hamon().setHamonStatPoints(HamonStat.STRENGTH, HamonData.pointsAtLevel(20), true, true);
        helper.assertTrue(trained.hamon().learnSkill(ModHamonSkills.ZOOM_PUNCH.get()), "fixture: Zoom Punch");
        PlayerPowerTransitions.exchangeFresh(trained.power, null, ultimate).orElseThrow();
        helper.assertTrue(trained.hamon().getHamonStrengthLevel() == HamonData.MAX_STAT_LEVEL, "Trained Hamon was not raised");
        PlayerPowerTransitions.exchangeFresh(trained.power, ultimate.getId(), null).orElseThrow();
        trained.tick();
        helper.assertTrue(trained.power.heldTypes().equals(List.of(ModPlayerPowers.HAMON.get()))
                        && trained.hamon().getHamonStrengthLevel() == 20 && trained.hamon().getHamonControlLevel() == 0
                        && trained.hamon().isSkillUnlocked("zoom_punch") && !trained.hamon().isSkillUnlocked("sendo_overdrive"),
                "Undone, the Hamon is not the one from before: strength " + trained.hamon().getHamonStrengthLevel());
        PlayerPowerTransitions.exchangeFresh(trained.power, null, ultimate).orElseThrow();
        helper.assertTrue(trained.power.takePower(ultimate), "fixture: the power was not taken");
        trained.tick();
        helper.assertTrue(trained.power.heldTypes().equals(List.of(ModPlayerPowers.HAMON.get()))
                        && trained.hamon().getHamonStrengthLevel() == 20 && trained.hamon().getHamonControlLevel() == 0
                        && trained.hamon().isSkillUnlocked("zoom_punch") && !trained.hamon().isSkillUnlocked("sendo_overdrive"),
                "Taken away by itself, it did not leave the Hamon from before: strength " + trained.hamon().getHamonStrengthLevel());
        trained.close();
        helper.succeed();
    }

    /** The Pillar Man of a rewind's moment, who had put on the Aja mask since. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void aBodyPutBackHasNothingOfTheUltimateLifeform(GameTestHelper helper) {
        Scene s = new Scene(helper, "UlfFormPutBack", "a7c2e1d4-5b60-4f19-8c33-2d4e6f8a0b11");
        s.power.setPowerType(ModPlayerPowers.PILLAR_MAN.get());
        s.tick();
        List<Double> pillarMan = s.body();
        EntityStateRestore.Snapshot before = EntityStateRestore.capture(s.player);
        helper.assertTrue(s.power.replacePower(ModPlayerPowers.PILLAR_MAN.get(), UltimateLifeformAddon.ULTIMATE_LIFEFORM.get()),
                "The Pillar Man did not become an Ultimate Lifeform");
        s.data().setArmorType(s.player, UltimateLifeformData.ArmorType.NORMAL);
        // its Hamon's training is put on by the tick
        s.tick();
        List<Double> standing = s.body();
        EntityStateRestore.Snapshot after = EntityStateRestore.capture(s.player);
        UltimateLifeformPowerType.enableFlight(s.player);
        List<Double> ultimate = s.body();
        for (int i = 0; i < ultimate.size(); i++) {
            helper.assertTrue(ultimate.get(i) > pillarMan.get(i), "fixture: it is no better than a Pillar Man, " + ultimate);
        }
        EntityStateRestore.restore(s.player, before);
        PlayerPower power = PlayerPower.get(s.player);
        helper.assertTrue(power.heldTypes().equals(List.of(ModPlayerPowers.PILLAR_MAN.get())), "fixture: " + power.heldTypes());
        power.tick();
        helper.assertTrue(s.body().equals(pillarMan), "The Pillar Man put back is " + s.body() + " instead of " + pillarMan);
        EntityStateRestore.restore(s.player, after);
        PlayerPower.get(s.player).tick();
        helper.assertTrue(s.body().equals(standing), "The Ultimate Lifeform put back is " + s.body() + " instead of " + standing);
        s.close();
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void aFailedRaceChangeLeavesTheLentHamonLent(GameTestHelper helper) {
        PlayerPowerType<?> ultimate = UltimateLifeformAddon.ULTIMATE_LIFEFORM.get();
        Scene s = new Scene(helper, "UlfFormFailed", "a7c2e1d4-5b60-4f19-8c33-2d4e6f8a0b09");
        PlayerPowerTransitions.exchangeFresh(s.power, null, ultimate).orElseThrow();
        s.tick();
        // a cooldown name that is legal in a save and too long for the packet: the exchange fails after both callbacks
        CompoundTag cooldowns = new CompoundTag();
        cooldowns.putIntArray("a".repeat(257), new int[] {3, 3});
        CompoundTag vampire = new CompoundTag();
        vampire.put("VampirismAbilityCooldowns", cooldowns);
        helper.assertTrue(PlayerPowerTransitions.exchangeArchived(s.power, ultimate.getId(),
                        SlotSnapshot.of(ModPlayerPowers.VAMPIRISM.get().getId(), vampire)).isEmpty(),
                "fixture: the exchange must fail");
        s.tick();
        helper.assertTrue(s.power.holds(ultimate) && s.hasFist()
                        && s.hamon().getHamonStrengthLevel() == HamonData.MAX_STAT_LEVEL
                        && s.hamon().getHamonDamageMultiplier() == 25.0F,
                "After a failed race change the Ultimate Lifeform is not as before: " + s.power.heldTypes());
        PlayerPowerTransitions.exchangeFresh(s.power, ultimate.getId(), null).orElseThrow();
        helper.assertTrue(s.power.heldTypes().isEmpty() && !s.hasFist(),
                "The Hamon that was lent became the user's own: " + s.power.heldTypes());
        s.close();
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void aVampiresNatureOutlastsTheUltimateLifeformBesideIt(GameTestHelper helper) {
        Scene s = new Scene(helper, "UlfFormVampire", "a7c2e1d4-5b60-4f19-8c33-2d4e6f8a0b08");
        s.power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
        VampirismData vampire = PlayerPower.getPowerData(s.player, ModPlayerPowers.VAMPIRISM).orElseThrow();
        s.tick();
        vampire.consumeBlood(s.player, vampire.getBloodLevel());
        vampire.addBlood(s.player, vampire.getMaxBlood(s.player) * 0.5F);
        s.tick();
        int healing = NativeGifts.level(s.player, NativeGift.HEALING);
        float vampireHealth = s.player.getMaxHealth();
        helper.assertTrue(healing > 0 && healing < 3 && vampireHealth > 20.0F && NativeGifts.seesInTheDark(s.player),
                "fixture: the vampire must heal by itself below level III and see in the dark: " + healing);

        s.player.setRemainingFireTicks(-20);
        s.ultimate();
        helper.assertTrue(NativeGifts.level(s.player, NativeGift.HEALING) == 3 && NativeGifts.seesInTheDark(s.player),
                "Of two healings the stronger counts: " + NativeGifts.level(s.player, NativeGift.HEALING));
        helper.assertTrue(s.player.getMaxHealth() == vampireHealth + 80.0F,
                "Beside a vampire's " + vampireHealth + " health the body's 80 give " + s.player.getMaxHealth());

        s.power.takePower(UltimateLifeformAddon.ULTIMATE_LIFEFORM.get());
        helper.assertTrue(NativeGifts.level(s.player, NativeGift.HEALING) == healing && NativeGifts.seesInTheDark(s.player)
                        && s.player.getMaxHealth() == vampireHealth,
                "The vampire's nature is not as before: healing " + NativeGifts.level(s.player, NativeGift.HEALING)
                        + ", " + s.player.getMaxHealth() + " health");
        s.power.takePower(ModPlayerPowers.VAMPIRISM.get());
        helper.assertTrue(NativeGifts.level(s.player, NativeGift.HEALING) == 0 && !NativeGifts.seesInTheDark(s.player)
                        && s.player.getMaxHealth() == 20.0F && s.player.getActiveEffects().isEmpty(),
                "Something is left of bodies that are gone: " + s.player.getMaxHealth() + " health, "
                        + s.player.getActiveEffects());
        s.close();
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void theBodyHealsWithoutTheBloodOfTheVampireBesideIt(GameTestHelper helper) {
        Scene s = new Scene(helper, "UlfFormHeal", "a7c2e1d4-5b60-4f19-8c33-2d4e6f8a0b10");
        s.power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
        VampirismData vampire = PlayerPower.getPowerData(s.player, ModPlayerPowers.VAMPIRISM).orElseThrow();
        s.tick();
        vampire.consumeBlood(s.player, vampire.getBloodLevel());
        helper.assertTrue(s.healthAfterPotion() == 5.0F, "A vampire without blood healed to " + s.player.getHealth());
        vampire.addBlood(s.player, 100.0F);
        float blood = vampire.getBloodLevel();
        helper.assertTrue(s.healthAfterPotion() == 9.0F && vampire.getBloodLevel() < blood,
                "A vampire heals on blood: health " + s.player.getHealth() + ", blood " + blood + " -> " + vampire.getBloodLevel());

        s.ultimate();
        blood = vampire.getBloodLevel();
        helper.assertTrue(s.healthAfterPotion() == 9.0F && vampire.getBloodLevel() == blood,
                "The Ultimate Lifeform paid with the vampire's blood: health " + s.player.getHealth() + ", blood "
                        + blood + " -> " + vampire.getBloodLevel());
        vampire.consumeBlood(s.player, blood);
        helper.assertTrue(s.healthAfterPotion() == 9.0F,
                "The Ultimate Lifeform does not heal without the vampire's blood: " + s.player.getHealth());
        s.close();
        helper.succeed();
    }

    /** In lava or above Y 256 a death takes the body; the Hamon an overwritten race had lent goes with it. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void aDeathThatTakesALentBodyTakesItsHamonAlong(GameTestHelper helper) {
        PlayerPowerType<?> ultimate = UltimateLifeformAddon.ULTIMATE_LIFEFORM.get();
        Scene none = new Scene(helper, "UlfFormDeath1", "a7c2e1d4-5b60-4f19-8c33-2d4e6f8a0b11");
        PlayerPowerTransitions.exchangeFresh(none.power, null, ultimate).orElseThrow();
        none.dieAt(200.0D, reborn -> helper.assertTrue(reborn.holds(ultimate) && reborn.holds(ModPlayerPowers.HAMON.get()),
                "An ordinary death left " + reborn.heldTypes()));
        none.dieAt(257.0D, reborn -> helper.assertTrue(reborn.heldTypes().isEmpty(),
                "The lent Hamon outlasted the body: " + reborn.heldTypes()));
        none.close();

        Scene trained = new Scene(helper, "UlfFormDeath2", "a7c2e1d4-5b60-4f19-8c33-2d4e6f8a0b12");
        trained.power.setPowerType(ModPlayerPowers.HAMON.get());
        trained.hamon().setHamonStatPoints(HamonStat.STRENGTH, HamonData.pointsAtLevel(20), true, true);
        PlayerPowerTransitions.exchangeFresh(trained.power, null, ultimate).orElseThrow();
        trained.dieAt(257.0D, reborn -> helper.assertTrue(reborn.heldTypes().equals(List.of(ModPlayerPowers.HAMON.get()))
                        && strengthOf(reborn) == 20, "The user's own Hamon is not the one from before: " + strengthOf(reborn)));
        trained.close();

        Scene own = new Scene(helper, "UlfFormDeath3", "a7c2e1d4-5b60-4f19-8c33-2d4e6f8a0b13").ultimate();
        own.dieAt(257.0D, reborn -> helper.assertTrue(reborn.heldTypes().equals(List.of(ModPlayerPowers.HAMON.get()))
                        && strengthOf(reborn) == HamonData.MAX_STAT_LEVEL,
                "The Hamon of a body that was gained is the user's own: " + reborn.heldTypes()));
        own.close();
        helper.succeed();
    }

    private static int strengthOf(PlayerPower power) {
        return power.getCurTypeData(ModPlayerPowers.HAMON).map(HamonData::getHamonStrengthLevel).orElse(-1);
    }

    private static final class Scene {
        private final GameTestHelper helper;
        private final ServerPlayer player;
        private final PlayerPower power;

        Scene(GameTestHelper helper, String name, String uuid) {
            this.helper = helper;
            player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.fromString(uuid), name));
            UltimateLifeformFixtures.claim(helper, player);
            player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2))));
            player.setOnGround(true);
            player.setGameMode(GameType.SURVIVAL);
            // a fake player's hand never gets ready again by itself
            player.getAttribute(Attributes.ATTACK_SPEED).setBaseValue(1024.0D);
            helper.assertTrue(helper.getLevel().addFreshEntity(player), "The player could not be added");
            power = PowerClass.PLAYER_POWER.attachGet(player);
        }

        Scene ultimate() {
            helper.assertTrue(power.trySetPowerType(UltimateLifeformAddon.ULTIMATE_LIFEFORM.get()), "The power was not given");
            tick();
            return this;
        }

        UltimateLifeformData data() {
            return PlayerPower.getPowerData(player, UltimateLifeformAddon.ULTIMATE_LIFEFORM).orElseThrow();
        }

        HamonData hamon() {
            return PlayerPower.getPowerData(player, ModPlayerPowers.HAMON).orElseThrow();
        }

        void tick() {
            player.tickCount++;
            power.tick();
        }

        boolean hasFist() {
            return player.getAttribute(Attributes.ATTACK_DAMAGE).hasModifier(UltimateLifeformData.ATTACK_MODIFIER_ID);
        }

        List<Double> body() {
            return Stream.of(Attributes.ATTACK_DAMAGE, Attributes.MOVEMENT_SPEED, Attributes.ARMOR, Attributes.MAX_HEALTH,
                    CaelusApi.getInstance().getFallFlyingAttribute()).map(player::getAttributeValue).toList();
        }

        /** From 5, after a whole potion of Healing, which gives 4. */
        float healthAfterPotion() {
            player.setHealth(5.0F);
            PotionContents.createItemStack(Items.POTION, Potions.HEALING).finishUsingItem(helper.getLevel(), player);
            return player.getHealth();
        }

        /** The power of the new body after a death at this height, as the game makes it. */
        void dieAt(double y, Consumer<PlayerPower> look) {
            FakePlayer reborn = new FakePlayer(helper.getLevel(), player.getGameProfile());
            player.setPos(player.getX(), y, player.getZ());
            NeoForge.EVENT_BUS.post(new PlayerEvent.Clone(reborn, player, true));
            look.accept(PowerClass.PLAYER_POWER.attachGet(reborn));
            reborn.discard();
        }

        <T extends Mob> T mob(EntityType<T> type) {
            T mob = type.create(helper.getLevel());
            helper.assertTrue(mob != null, "fixture: no " + type);
            mob.setNoAi(true);
            mob.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 4))));
            mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0D);
            mob.setHealth(mob.getMaxHealth());
            helper.assertTrue(helper.getLevel().addFreshEntity(mob), "fixture: could not add " + type);
            return mob;
        }

        /** Whether the server admits this press with this under the crosshair. */
        boolean accepts(String name, InputMethod method, ActionTarget aim) {
            if (aim.getMainEntity() != null) {
                player.lookAt(EntityAnchorArgument.Anchor.EYES, aim.getMainEntity().getBoundingBox().getCenter());
            }
            LivingComponentAction.getComponent(player).entityAim.setTarget(aim);
            PlayerPower hamon = power.heldPower(ModPlayerPowers.HAMON.get());
            AvailableAbilities available = new AvailableAbilities();
            available.update(hamon, hamon.getMoveset());
            var slot = available.getContextVariationContainer(name);
            helper.assertTrue(slot != null, name + " is not among the moves");
            return AbilityInput.withConditionCheck(slot, player, method);
        }

        /** The same, and the key's press when it is admitted. */
        boolean press(String name, InputMethod method, ActionTarget aim) {
            if (!accepts(name, method, aim)) {
                return false;
            }
            Ability ability = power.heldPower(ModPlayerPowers.HAMON.get()).getAbility(name);
            AbilityInput.keyPress(KEY, ability, player, null, method, 0.0F, BufferingState.clickOnly(), ability.getAbilityId());
            return true;
        }

        void act(int ticks) {
            for (int i = 0; i < ticks; i++) {
                player.tickCount++;
                LivingComponentAction.getComponent(player).tick();
            }
        }

        void stop() {
            AbilityInput.keyRelease(KEY, player);
            LivingComponentAction.getComponent(player).setAction(null,
                    rotp.core.powersystem.entityaction.netcode.SyncType.NO_SYNC);
        }

        List<UltimateScaleProjectileEntity> scales() {
            return helper.getLevel().getEntitiesOfClass(UltimateScaleProjectileEntity.class,
                    player.getBoundingBox().inflate(8.0D), scale -> scale.getOwner() == player);
        }

        /** What the charge of this scale alone takes from a living target. */
        float hamonOf(UltimateScaleProjectileEntity scale) {
            LivingEntity cow = mob(EntityType.COW);
            ProjectileHamonChargeState.get(scale).onTargetHit(new EntityHitResult(cow));
            float lost = cow.getMaxHealth() - cow.getHealth();
            cow.discard();
            return lost;
        }

        void close() {
            stop();
            helper.getLevel().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(8.0D),
                    mob -> mob.getMaxHealth() == 1000.0F).forEach(Entity::discard);
            power.setPowerType(null);
            player.discard();
        }
    }
}
