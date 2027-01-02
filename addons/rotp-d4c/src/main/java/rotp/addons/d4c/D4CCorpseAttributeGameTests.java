package rotp.addons.d4c;

import java.util.List;
import java.util.Set;

import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandStaminaCostFactors;
import rotp.core.init.ModEntityAttributes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseAttributeGameTests {
    private static final Vec3 HERE = new Vec3(2.5, 2, 2.5);

    private D4CCorpseAttributeGameTests() {}

    @GameTest(template = "empty", batch = "d4c_part_attributes")
    public static void eachPartAppliesOnceAndLeavesOnTheNextRefresh(GameTestHelper helper) {
        var player = D4CCorpseTestPlayers.silent(helper, "CorpseStats", HERE);
        try {
            var power = PowerClass.STAND.attachGet(player);
            power.setStand(ModStands.STAR_PLATINUM.get());
            player.getAttribute(Attributes.ARMOR).setBaseValue(8);
            player.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(5);
            double attack = player.getAttributeValue(Attributes.ATTACK_SPEED);
            double range = player.getAttributeValue(ModEntityAttributes.STAND_MAX_RANGE);
            double speed = player.getAttributeValue(ModEntityAttributes.STAND_SPEED);
            double strength = player.getAttributeValue(ModEntityAttributes.STAND_STRENGTH);
            double blockReach = player.blockInteractionRange();
            double entityReach = player.entityInteractionRange();
            var left = D4CAddon.SAINT_CORPSE_LEFT_ARM.get();
            var right = D4CAddon.SAINT_CORPSE_RIGHT_ARM.get();
            var leftLeg = D4CAddon.SAINT_CORPSE_LEFT_LEG.get();
            var rightLeg = D4CAddon.SAINT_CORPSE_RIGHT_LEG.get();
            var head = D4CAddon.SAINT_CORPSE_HEAD.get();
            var heart = D4CAddon.SAINT_CORPSE_HEART.get();
            var thorax = D4CAddon.SAINT_CORPSE_THORAX.get();
            helper.assertTrue(range > 0 && speed > 0, "Missing Stand stats");
            // Nothing in hand: the whole Corpse, in the bag.
            for (Item part : List.of(left, right, leftLeg, rightLeg, head, heart, thorax, Items.AIR)) {
                boolean whole = part == Items.AIR;
                player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(part));
                if (whole) D4CCorpseTestPlayers.giveWhole(player, 0);
                D4CCorpseService.tickPlayer(player);
                D4CCorpseService.tickPlayer(player);
                boolean arm = part == left || whole;
                boolean punches = part == right || whole;
                boolean armor = part == thorax || whole;
                boolean walking = part == leftLeg || whole;
                boolean falling = part == rightLeg || whole;
                value(helper, player, ModEntityAttributes.STAND_MAX_RANGE, range * (arm ? 1.2 : 1));
                value(helper, player, Attributes.BLOCK_INTERACTION_RANGE, blockReach + (arm ? 1.5 : 0));
                value(helper, player, Attributes.ENTITY_INTERACTION_RANGE, entityReach + (arm ? 1.5 : 0));
                value(helper, player, Attributes.ATTACK_SPEED, attack * (punches ? 1.1 : 1));
                value(helper, player, ModEntityAttributes.STAND_SPEED, speed);
                value(helper, player, ModEntityAttributes.STAND_STRENGTH, strength);
                helper.assertTrue(Math.abs(StandEntity.punchSpeed(player, speed) - speed * (punches ? 1.2 : 1)) < 1e-6,
                        "Wrong punch timing for " + part);
                value(helper, player, Attributes.ARMOR, armor ? 10 : 8);
                value(helper, player, Attributes.ARMOR_TOUGHNESS, armor ? 6 : 5);
                value(helper, player, Attributes.KNOCKBACK_RESISTANCE, armor ? 0.25 : 0);
                value(helper, player, Attributes.SAFE_FALL_DISTANCE, falling ? 7 : 3);
                value(helper, player, Attributes.FALL_DAMAGE_MULTIPLIER, falling ? 0.5 : 1);
                value(helper, player, Attributes.MOVEMENT_EFFICIENCY, walking ? 1 : 0);
                power.setAbilityCooldown("corpse_test", 100, 200);
                helper.assertTrue(power.getAbilityCooldown("corpse_test") == (part == heart || whole ? 85 : 100)
                        && power.getAbilityCooldownTotal("corpse_test") == (part == heart || whole ? 170 : 200),
                        "Wrong cooldown for " + part);
                power.restoreAbilityCooldown("corpse_test", 0);
                for (boolean ticking : new boolean[] {false, true}) {
                    helper.assertTrue(StandStaminaCostFactors.apply(null, power, 100, ticking) == (part == head || whole ? 80 : 100),
                            "Wrong stamina cost for " + part);
                }
                player.getInventory().clearContent();
                D4CCorpseService.tickPlayer(player);
                value(helper, player, ModEntityAttributes.STAND_MAX_RANGE, range);
                value(helper, player, ModEntityAttributes.STAND_PUNCH_RATE, 1);
                value(helper, player, Attributes.ATTACK_SPEED, attack);
                value(helper, player, Attributes.BLOCK_INTERACTION_RANGE, blockReach);
                value(helper, player, Attributes.ENTITY_INTERACTION_RANGE, entityReach);
                value(helper, player, Attributes.ARMOR, 8);
                value(helper, player, Attributes.ARMOR_TOUGHNESS, 5);
                value(helper, player, Attributes.KNOCKBACK_RESISTANCE, 0);
                value(helper, player, Attributes.SAFE_FALL_DISTANCE, 3);
                value(helper, player, Attributes.FALL_DAMAGE_MULTIPLIER, 1);
                value(helper, player, Attributes.MOVEMENT_EFFICIENCY, 0);
                helper.assertTrue(power.getAbilityCooldownShare(100) == 100
                        && StandStaminaCostFactors.apply(null, power, 100, false) == 100, "A discount outlived " + part);
            }
        } finally {
            D4CCorpseTestPlayers.discardCreated();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_part_attribute_load")
    public static void twoWaysOfHoldingOneArmSurviveReloadAndWorldChangeOnce(GameTestHelper helper) {
        var player = D4CCorpseTestPlayers.silent(helper, "CorpseTravelArm", HERE);
        try {
            var arm = D4CAddon.SAINT_CORPSE_LEFT_ARM.get();
            double reach = player.blockInteractionRange();
            var attribute = player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
            var plain = attribute.save();
            player.getInventory().setItem(0, new ItemStack(arm));
            D4CSaintCorpse.setAbsorbed(player, Set.of(D4CSaintCorpse.id(arm)));
            D4CCorpseService.tickPlayer(player);
            value(helper, player, Attributes.BLOCK_INTERACTION_RANGE, reach + 1.5);
            helper.assertTrue(attribute.save().equals(plain), "The arm modifier was saved");
            CompoundTag saved = player.saveWithoutId(new CompoundTag());
            player.discard();
            var back = D4CCorpseTestPlayers.silent(helper, player.getGameProfile(), HERE);
            back.load(saved);
            D4CCorpseEvents.onLoggedIn(new PlayerEvent.PlayerLoggedInEvent(back));
            value(helper, back, Attributes.BLOCK_INTERACTION_RANGE, reach + 1.5);
            back.getInventory().clearContent();
            var nether = back.server.getLevel(Level.NETHER);
            helper.assertTrue(back.changeDimension(new DimensionTransition(nether, new Vec3(0.5, 100, 0.5),
                    Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING)) == back && back.level() == nether,
                    "Dimension change failed");
            value(helper, back, Attributes.BLOCK_INTERACTION_RANGE, reach + 1.5);
            D4CSaintCorpse.setAbsorbed(back, Set.of());
            D4CCorpseService.tickPlayer(back);
            value(helper, back, Attributes.BLOCK_INTERACTION_RANGE, reach);
        } finally {
            D4CCorpseTestPlayers.discardCreated();
        }
        helper.succeed();
    }

    private static void value(GameTestHelper helper, ServerPlayer player, Holder<Attribute> attribute, double expected) {
        double actual = player.getAttributeValue(attribute);
        helper.assertTrue(Math.abs(actual - expected) < 1e-6, attribute + " expected " + expected + ", got " + actual);
    }
}
