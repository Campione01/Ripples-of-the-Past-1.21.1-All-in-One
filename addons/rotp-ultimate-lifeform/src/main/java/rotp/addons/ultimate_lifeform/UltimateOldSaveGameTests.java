package rotp.addons.ultimate_lifeform;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ultimate_lifeform.power.UltimateLifeformData;
import rotp.core.api.power.NativeGifts;
import rotp.core.impl.powers.hamon.EntityHamonChargeState;
import rotp.core.impl.powers.hamon.HamonCharge;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.HamonSkillDefinition;
import rotp.core.impl.powers.hamon.HamonSkillDefinition.HamonSkillBranch;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.hamon.entity.HamonBlockChargeEntity;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;

/**
 * Worlds and players saved up to R777, when the Ultimate Lifeform had a Hamon of its own: a second bar, thirteen moves
 * and charges on bodies and blocks. The tags are written out here as those versions wrote them.
 */
@GameTestHolder(UltimateLifeformAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class UltimateOldSaveGameTests {
    private static final String POWER = "rotp_ul:ultimate_lifeform";
    private static final UUID INFUSER = UUID.fromString("0f6a3c1e-7b52-4d8a-9c40-51d2e8b7a613");
    private static final float CHARGE_DAMAGE = 50.0F;
    private static final int CHARGE_TICKS_INITIAL = 802_183;
    private static final int CHARGE_TICKS = 700_000;

    private UltimateOldSaveGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void anOldUltimateLifeformGetsTheCoresHamonAndKeepsTheRest(GameTestHelper helper) {
        ServerPlayer player = load(helper, "UlfOldSave", "6d1f0a52-3e94-4b7c-a8d1-90c2f4e6b735", oldPower());
        PlayerPower power = PlayerPower.get(player);
        player.tickCount++;
        power.tick();

        helper.assertTrue(power.getPowerType() == UltimateLifeformAddon.ULTIMATE_LIFEFORM.get(),
                "The Ultimate Lifeform is no longer the main power, but " + power.getPowerType());
        UltimateLifeformData data = PlayerPower.getPowerData(player, UltimateLifeformAddon.ULTIMATE_LIFEFORM).orElseThrow();
        // one tick of daylight may have added its 12
        helper.assertTrue(data.getEnergy() >= 4321.0F && data.getEnergy() <= 4333.0F
                        && data.getPreviousMode() == PillarmanMode.LIGHT && data.getHealthDebuff() == 3
                        && data.getFireDamageCount() == 7 && NativeGifts.seesInTheDark(player),
                "The old save lost something of the power: energy " + data.getEnergy() + ", mode " + data.getPreviousMode()
                        + ", debuff " + data.getHealthDebuff() + ", fire " + data.getFireDamageCount()
                        + ", night vision " + NativeGifts.seesInTheDark(player));
        helper.assertTrue(data.getAbilityCooldownTicks("phantom_summon") == 299
                        && data.getAbilityCooldownTotalTicks("phantom_summon") == 600,
                "The cooldown of a move that stayed is " + data.getAbilityCooldownTicks("phantom_summon") + " of "
                        + data.getAbilityCooldownTotalTicks("phantom_summon") + ", not 299 of 600");
        helper.assertTrue(data.getAbilityCooldownsSnapshot().keySet().equals(Set.of("phantom_summon")),
                "Cooldowns of moves that are gone were kept: " + data.getAbilityCooldownsSnapshot());

        HamonData hamon = PlayerPower.getPowerData(player, ModPlayerPowers.HAMON).orElse(null);
        helper.assertTrue(hamon != null, "The old Ultimate Lifeform has no Hamon beside it");
        helper.assertTrue(hamon.getHamonStrengthLevel() == HamonData.MAX_STAT_LEVEL
                        && hamon.getHamonControlLevel() == HamonData.MAX_STAT_LEVEL
                        && hamon.getBreathingLevel() == HamonData.MAX_BREATHING_LEVEL
                        && hamon.getEnergy() == hamon.getMaxEnergy(),
                "Its Hamon is not full: strength " + hamon.getHamonStrengthLevel() + ", control "
                        + hamon.getHamonControlLevel() + ", breathing " + hamon.getBreathingLevel() + ", energy "
                        + hamon.getEnergy() + " of " + hamon.getMaxEnergy());
        List<String> missing = ModHamonSkills.SKILL_DEFINITIONS.stream()
                .filter(skill -> skill.branch() != HamonSkillBranch.CHARACTER_TECHNIQUE)
                .map(HamonSkillDefinition::name)
                .filter(skill -> !hamon.isSkillUnlocked(skill))
                .toList();
        helper.assertTrue(missing.isEmpty(), "Basic Hamon skills it has not learned: " + missing);

        helper.assertTrue(player.getAttribute(Attributes.ATTACK_DAMAGE).hasModifier(UltimateLifeformData.ATTACK_MODIFIER_ID),
                "After a login it strikes like a human");

        CompoundTag saved = data.serializeNBT(helper.getLevel().registryAccess());
        helper.assertTrue(!saved.contains("HamonCharge"), "The second Hamon bar is saved again: " + saved);
        helper.succeed();
    }

    /** Up to R777 its health and its armor were effects on the body; fire may have taken the armor and left its type. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void anOldBodysHealthAndArmorAreTakenOver(GameTestHelper helper) {
        for (boolean armorOn : new boolean[] {true, false}) {
            CompoundTag old = oldPower();
            CompoundTag body = old.getCompound("powersData").getCompound(POWER);
            body.putString("ArmorType", "NORMAL");
            body.putInt("HealthDebuff", 0);
            ServerPlayer player = load(helper, "UlfOldArmor" + armorOn, armorOn ? "6d1f0a52-3e94-4b7c-a8d1-90c2f4e6b736"
                    : "6d1f0a52-3e94-4b7c-a8d1-90c2f4e6b737", old);
            player.addEffect(new MobEffectInstance(UltimateLifeformAddon.ULTIMATE_HEALTH_BOOST, 20, 19, false, false, false));
            if (armorOn) {
                player.addEffect(new MobEffectInstance(UltimateLifeformAddon.ULTIMATE_ARMOR, 900_000, 0, false, false, true));
            }
            player.setHealth(95.0F);
            PlayerPower power = PlayerPower.get(player);
            player.tickCount++;
            power.tick();

            UltimateLifeformData data = PlayerPower.getPowerData(player, UltimateLifeformAddon.ULTIMATE_LIFEFORM).orElseThrow();
            helper.assertTrue(player.getMaxHealth() == 100.0F && player.getHealth() == 95.0F,
                    "With 95 of 100 health in the old save the body has " + player.getHealth() + " of " + player.getMaxHealth());
            helper.assertTrue(data.isArmorOn() == armorOn && data.getArmorType() == UltimateLifeformData.ArmorType.NORMAL
                            && player.getAttributeValue(Attributes.ARMOR) == (armorOn ? 20.0D : 0.0D),
                    "The armor was on: " + armorOn + ", and is " + data.isArmorOn() + " with "
                            + player.getAttributeValue(Attributes.ARMOR));
            helper.assertTrue(player.getActiveEffects().isEmpty(), "Old effects are left: " + player.getActiveEffects());
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void anOldChargedBlockCarriesTheCoresCharge(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos block = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(block, Blocks.OAK_LEAVES.defaultBlockState());
        CompoundTag saved = new CompoundTag();
        saved.putString("id", "rotp_ul:hamon_block_charge");
        saved.put("Pos", position(Vec3.atBottomCenterOf(block)));
        saved.putInt("Age", 1200);
        saved.putFloat("MoveScale", 1.0F);
        saved.putFloat("ChargeStrength", 1.0F);
        saved.putInt("LifeTicks", 1);
        saved.putBoolean("Hamon", true);
        saved.putLong("ChargedBlock", block.asLong());
        saved.putInt("BlockChargeAge", 1200);
        saved.put("UltimateHamonCharge", oldCharge());
        Entity loaded = EntityType.loadEntityRecursive(saved, level, entity -> entity);
        helper.assertTrue(loaded != null && level.addFreshEntity(loaded), "The old block charge could not be loaded");

        helper.runAfterDelay(3, () -> {
            List<HamonBlockChargeEntity> charges = level.getEntitiesOfClass(HamonBlockChargeEntity.class, new AABB(block));
            helper.assertTrue(loaded.isRemoved() && charges.size() == 1,
                    "The old block charge is " + (loaded.isRemoved() ? "gone" : "still there") + " and the core has "
                            + charges.size() + " charges on the block");
            CompoundTag charge = charges.get(0).saveWithoutId(new CompoundTag()).getCompound("HamonCharge");
            int ticks = charge.getInt("ChargeTicks");
            helper.assertTrue(charge.getFloat("Charge") == CHARGE_DAMAGE && ticks <= CHARGE_TICKS && ticks > CHARGE_TICKS - 10
                            && charge.getInt("ChargeTicksInitial") == CHARGE_TICKS_INITIAL
                            && charge.hasUUID("HamonUser") && charge.getUUID("HamonUser").equals(INFUSER)
                            && charge.getBoolean("LargeDmg"),
                    "The core's charge is not the old one: " + charge);
            charges.forEach(Entity::discard);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void anOldChargedAnimalCarriesTheCoresCharge(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Cow cow = EntityType.COW.create(level);
        helper.assertTrue(cow != null, "fixture: no cow");
        cow.setNoAi(true);
        cow.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2))));
        CompoundTag saved = cow.saveWithoutId(new CompoundTag());
        CompoundTag attachment = new CompoundTag();
        attachment.put("HamonCharge", oldCharge());
        attachments(saved).put("rotp_ul:entity_ultimate_hamon", attachment);
        cow.load(saved);
        helper.assertTrue(level.addFreshEntity(cow), "The charged cow could not be added");

        helper.runAfterDelay(3, () -> {
            HamonCharge charge = EntityHamonChargeState.get(cow).getHamonCharge();
            helper.assertTrue(charge != null, "The cow lost the charge it was saved with");
            helper.assertTrue(charge.getDamage() == CHARGE_DAMAGE && charge.getInitialTicks() == CHARGE_TICKS_INITIAL
                            && charge.getTicks() <= CHARGE_TICKS && charge.getTicks() > CHARGE_TICKS - 10,
                    "The core's charge is not the old one: " + charge.toNBT());
            CompoundTag savedAgain = attachments(cow.saveWithoutId(new CompoundTag()))
                    .getCompound("rotp_ul:entity_ultimate_hamon");
            helper.assertTrue(!savedAgain.contains("HamonCharge"), "The old charge is saved a second time: " + savedAgain);
            cow.discard();
            helper.succeed();
        });
    }

    /** A player read from a save whose only power beside the Stand is the given one. */
    private static ServerPlayer load(GameTestHelper helper, String name, String uuid, CompoundTag playerPower) {
        ServerPlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.fromString(uuid), name));
        UltimateLifeformFixtures.claim(helper, player);
        player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2))));
        player.setGameMode(GameType.SURVIVAL);
        CompoundTag saved = player.saveWithoutId(new CompoundTag());
        attachments(saved).put("jojo_ripples:player_power", playerPower);
        player.load(saved);
        helper.assertTrue(helper.getLevel().addFreshEntity(player), "The loaded player could not be added");
        helper.assertTrue(PowerClass.PLAYER_POWER.get(player) != null, "The loaded player has no power attachment");
        return player;
    }

    private static CompoundTag oldPower() {
        CompoundTag data = new CompoundTag();
        ListTag skills = new ListTag();
        for (String move : List.of("heavy_punch", "hamon_overdrive", "ultimate_hamon_sendo_overdrive", "phantom_summon")) {
            skills.add(StringTag.valueOf("rotp_ul_" + move));
        }
        data.put("skills", skills);
        data.putFloat("Energy", 4321.0F);
        data.putInt("HamonCharge", 5000);
        data.putString("PillarmanMode", "LIGHT");
        data.putString("ArmorType", "NONE");
        data.putBoolean("NightVision", true);
        data.putInt("FireDamageTaken", 7);
        data.putInt("HealthDebuff", 3);
        CompoundTag cooldowns = new CompoundTag();
        cooldowns.putIntArray("ultimate_hamon_sendo_overdrive", new int[] {60, 100});
        cooldowns.putIntArray("hypnotize", new int[] {4000, 8000});
        cooldowns.putIntArray("phantom_summon", new int[] {300, 600});
        data.put("AbilityCooldowns", cooldowns);

        CompoundTag powers = new CompoundTag();
        powers.put(POWER, data);
        CompoundTag power = new CompoundTag();
        power.put("powersData", powers);
        power.putString("PowerType", POWER);
        power.putInt("LeapCd", 0);
        return power;
    }

    private static CompoundTag oldCharge() {
        CompoundTag charge = new CompoundTag();
        charge.putFloat("ULFCharge", CHARGE_DAMAGE);
        charge.putInt("ULFChargeTicksInitial", CHARGE_TICKS_INITIAL);
        charge.putInt("ULFChargeTicks", CHARGE_TICKS);
        charge.putUUID("ULFUser", INFUSER);
        charge.putFloat("ULFEnergySpent", 500.0F);
        charge.putBoolean("ULFLargeDmg", true);
        return charge;
    }

    private static CompoundTag attachments(CompoundTag entity) {
        if (!entity.contains(Entity.ATTACHMENTS_NBT_KEY)) {
            entity.put(Entity.ATTACHMENTS_NBT_KEY, new CompoundTag());
        }
        return entity.getCompound(Entity.ATTACHMENTS_NBT_KEY);
    }

    private static ListTag position(Vec3 at) {
        ListTag pos = new ListTag();
        pos.add(DoubleTag.valueOf(at.x));
        pos.add(DoubleTag.valueOf(at.y));
        pos.add(DoubleTag.valueOf(at.z));
        return pos;
    }
}
