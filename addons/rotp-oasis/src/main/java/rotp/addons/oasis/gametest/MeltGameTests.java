package rotp.addons.oasis.gametest;

import static rotp.addons.oasis.OasisAddon.BARRAGE_MOVE;
import static rotp.addons.oasis.OasisAddon.GUARD_MOVE;
import static rotp.addons.oasis.OasisAddon.MOD_ID;
import static rotp.addons.oasis.OasisAddon.PUNCH_MOVE;

import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.neoforged.neoforge.common.ModConfigSpec.ConfigValue;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisConfig;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.gametest.OasisScene.Actor;
import rotp.core.powersystem.ability.controls.InputMethod;

/** Melting: who it comes to, what it takes, and that all of it is given back. */
@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class MeltGameTests {
    private static final float EAST = -90;
    private static final float HEALTH = 200;
    private static final String PUNCH_CHANCE = "melt.punchMeltChance";
    private static final String BARRAGE_CHANCE = "melt.barrageMeltChance";

    private MeltGameTests() {}

    /** @return what puts it back; the two chances are what a server has set */
    private static Runnable chance(String key, double value) {
        ConfigValue<Double> setting = OasisConfig.SPEC.getValues().get(key);
        double before = setting.get();
        setting.set(value);
        return () -> setting.set(before);
    }

    private static <M extends Mob> M tough(OasisScene s, EntityType<M> type, double dx, double dz) {
        M mob = s.mob(type, dx, dz);
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HEALTH);
        mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        mob.setHealth(HEALTH);
        return mob;
    }

    private static int stepOf(LivingEntity body) {
        MobEffectInstance melting = body.getEffect(OasisAddon.MELTING);
        return melting == null ? 0 : melting.getAmplifier() + 1;
    }

    private static void isAtStep(OasisScene s, LivingEntity body, int step, String when) {
        double most = HEALTH * (1 - OasisSpec.MELT_HEALTH_SHARE_PER_STEP * step);
        s.check(stepOf(body) == step && Math.abs(body.getMaxHealth() - most) < 0.01,
                () -> when + ": step " + stepOf(body) + " with " + body.getMaxHealth() + " health at most, not step " + step + " with " + most);
    }

    @GameTest(template = "empty", batch = "oasis_melt_punch", timeoutTicks = 420)
    public static void aPunchMeltsByItsChanceAndStepsWearOff(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Zombie[] zombie = new Zombie[1];
        Runnable[] restore = new Runnable[1];
        s.at(0, () -> {
            s.user.summon();
            s.user.look(EAST, 5);
            zombie[0] = tough(s, EntityType.ZOMBIE, 2, 0);
            ItemStack helmet = new ItemStack(Items.IRON_HELMET);
            helmet.enchant(s.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.PROTECTION), 2);
            zombie[0].setItemSlot(EquipmentSlot.HEAD, helmet);
            ItemStack boots = new ItemStack(Items.LEATHER_BOOTS);
            boots.setDamageValue(boots.getMaxDamage() - 1);
            zombie[0].setItemSlot(EquipmentSlot.FEET, boots);
            restore[0] = chance(PUNCH_CHANCE, 0);
        });
        s.at(4, () -> s.user.press(PUNCH_MOVE, InputMethod.CLICK));
        s.at(18, () -> {
            restore[0].run();
            s.check(zombie[0].getHealth() < HEALTH, "The punch missed");
            isAtStep(s, zombie[0], 0, "With a chance of 0");
            restore[0] = chance(PUNCH_CHANCE, 1);
            s.user.press(PUNCH_MOVE, InputMethod.CLICK);
        });
        s.at(32, () -> {
            isAtStep(s, zombie[0], 1, "After a punch");
            s.user.press(PUNCH_MOVE, InputMethod.CLICK);
        });
        s.at(46, () -> {
            restore[0].run();
            isAtStep(s, zombie[0], 2, "After two punches");
            ItemStack helmet = zombie[0].getItemBySlot(EquipmentSlot.HEAD);
            // Twice a twentieth of it, and what the fists themselves took.
            int melted = 2 * (int) Math.ceil(helmet.getMaxDamage() * OasisSpec.MELT_ARMOR_WEAR_SHARE);
            s.check(helmet.getDamageValue() >= melted && helmet.getDamageValue() <= melted + 6,
                    () -> "The helmet is worn by " + helmet.getDamageValue() + ", not by " + melted);
            s.check(helmet.getEnchantments().getLevel(s.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                    .getOrThrow(Enchantments.PROTECTION)) == 2, "The helmet lost of its enchantment");
        });
        // The second one met it between the ticks 32 and 46.
        s.at(150, () -> isAtStep(s, zombie[0], 1, "Five seconds later"));
        s.at(250, () -> {
            isAtStep(s, zombie[0], 0, "Ten seconds later");
            s.check(!zombie[0].getAttribute(Attributes.MAX_HEALTH).hasModifier(OasisAddon.id("melting")), "Something is left of it");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_melt_barrage", timeoutTicks = 200)
    public static void aBarrageMeltsNoFurtherThanFiveSteps(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Cow[] cow = new Cow[1];
        Runnable[] restore = new Runnable[1];
        s.at(0, () -> {
            s.user.summon();
            s.user.look(EAST, 12);
            cow[0] = tough(s, EntityType.COW, 2.5, 0);
            restore[0] = chance(BARRAGE_CHANCE, 1);
        });
        s.at(4, () -> s.user.press(BARRAGE_MOVE, InputMethod.HOLD));
        s.at(60, () -> {
            restore[0].run();
            s.user.letGo();
            isAtStep(s, cow[0], OasisSpec.MELT_STEPS, "After a barrage");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_melt_guard", timeoutTicks = 260)
    public static void whoStrikesTheGuardByHandIsMelted(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Actor user = s.user;
        Zombie[] zombie = new Zombie[3];
        s.at(0, () -> {
            user.summon();
            user.look(EAST, 0);
            // One before his face and close to it, one behind him, one who shoots.
            zombie[0] = tough(s, EntityType.ZOMBIE, 0.75, 0);
            zombie[1] = tough(s, EntityType.ZOMBIE, -1.2, 0);
            zombie[2] = tough(s, EntityType.ZOMBIE, 5, 2);
        });
        s.at(4, () -> user.press(GUARD_MOVE, InputMethod.HOLD));
        s.at(8, () -> {
            s.check(user.stand().isStandBlocking(), "The guard is not up");
            zombie[0].doHurtTarget(user.player);
            isAtStep(s, zombie[0], 1, "Before the guard");
            s.check(user.player.getHealth() == user.player.getMaxHealth(), () -> "The guard let through "
                    + (user.player.getMaxHealth() - user.player.getHealth()));
        });
        s.at(12, () -> {
            zombie[0].doHurtTarget(user.player);
            isAtStep(s, zombie[0], 1, "Four ticks later");
        });
        s.at(30, () -> {
            zombie[0].doHurtTarget(user.player);
            isAtStep(s, zombie[0], 2, "A second later");
            Arrow arrow = new Arrow(s.level, zombie[2], new ItemStack(Items.ARROW), new ItemStack(Items.BOW));
            user.player.hurt(s.level.damageSources().arrow(arrow, zombie[2]), 2);
            isAtStep(s, zombie[2], 0, "Who shoots");
        });
        s.at(52, () -> {
            zombie[1].doHurtTarget(user.player);
            isAtStep(s, zombie[1], 0, "Behind his back");
            s.check(user.player.getHealth() < user.player.getMaxHealth(), "The guard covers his back");
            user.letGo();
        });
        s.at(75, () -> {
            s.check(!user.stand().isStandBlocking(), "The guard is still up");
            int before = stepOf(zombie[0]);
            zombie[0].doHurtTarget(user.player);
            isAtStep(s, zombie[0], before, "Without a guard");
            helper.succeed();
        });
    }

    /** A chunk or a player that goes and comes back, and a creature a rewind makes anew: all of them out of what was saved. */
    @GameTest(template = "empty", batch = "oasis_melt_saved", timeoutTicks = 200)
    public static void loadedItMeltsOnAndCuredNothingIsLeft(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Cow[] cow = new Cow[2];
        Runnable[] restore = new Runnable[1];
        s.at(0, () -> {
            s.user.summon();
            s.user.look(EAST, 12);
            cow[0] = tough(s, EntityType.COW, 2, 0);
            restore[0] = chance(PUNCH_CHANCE, 1);
        });
        s.at(4, () -> s.user.press(PUNCH_MOVE, InputMethod.CLICK));
        s.at(18, () -> {
            restore[0].run();
            isAtStep(s, cow[0], 1, "Before it went");
            CompoundTag saved = new CompoundTag();
            s.check(cow[0].save(saved), "The cow cannot be saved");
            s.check(saved.getList("attributes", Tag.TAG_COMPOUND).stream().noneMatch(one -> one.toString().contains(MOD_ID)),
                    "The loss of health is saved by itself, and would outlive the effect");
            cow[0].discard();
            cow[1] = (Cow) EntityType.create(saved, s.level).orElseThrow();
            s.remember(cow[1]);
            s.check(s.level.addFreshEntity(cow[1]), "The cow was not loaded");
        });
        s.at(21, () -> {
            isAtStep(s, cow[1], 1, "Loaded");
            MobEffectInstance melting = cow[1].getEffect(OasisAddon.MELTING);
            s.check(melting.getDuration() <= OasisSpec.MELT_STEP_TICKS, () -> "It lasts another " + melting.getDuration());
            cow[1].removeEffect(OasisAddon.MELTING);
            isAtStep(s, cow[1], 0, "Cured");
            helper.succeed();
        });
    }
}
