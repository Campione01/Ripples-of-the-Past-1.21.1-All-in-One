package rotp.addons.oasis.gametest;

import static rotp.addons.oasis.OasisAddon.LISTEN_MOVE;
import static rotp.addons.oasis.OasisAddon.MOD_ID;
import static rotp.addons.oasis.OasisAddon.SPIKES_MOVE;
import static rotp.addons.oasis.OasisAddon.SPIT_MOVE;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.entity.SpatStoneEntity;
import rotp.addons.oasis.entity.StoneSpikeEntity;
import rotp.addons.oasis.gametest.OasisScene.Actor;
import rotp.core.powersystem.ability.controls.InputMethod;

/** What comes out of his mouth, and what goes into his ears. */
@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class SpitAndListenGameTests {
    private static final float EAST = -90;
    private static final float HEALTH = 200;

    private SpitAndListenGameTests() {}

    private static Cow toughCow(OasisScene s, double dx, double dz) {
        Cow cow = s.mob(EntityType.COW, dx, dz);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HEALTH);
        cow.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        cow.setHealth(HEALTH);
        return cow;
    }

    private static AABB round(OasisScene s) {
        return AABB.ofSize(Vec3.atCenterOf(s.feet), 60, 60, 60);
    }

    @GameTest(template = "empty", batch = "oasis_stones", timeoutTicks = 200)
    public static void twoOfThreeStonesHitAndTheyAreOfTheGround(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper, Blocks.SANDSTONE);
        Cow[] cow = new Cow[1];
        s.at(0, () -> {
            s.user.summon();
            s.user.look(EAST, 12);
            cow[0] = toughCow(s, 3, 0);
        });
        s.at(4, () -> s.user.press(SPIT_MOVE, InputMethod.CLICK));
        s.at(6, () -> {
            List<SpatStoneEntity> stones = s.level.getEntitiesOfClass(SpatStoneEntity.class, round(s));
            s.check(stones.stream().allMatch(stone -> stone.getBlock().is(Blocks.SANDSTONE)), "He spits something else than his ground");
        });
        s.at(14, () -> {
            float lost = HEALTH - cow[0].getHealth();
            s.check(Math.abs(lost - 6) < 0.01F, () -> "Three stones took " + lost + ", not two times three");
            for (BlockPos pos : BlockPos.betweenClosed(s.feet.offset(-1, -1, -1), s.feet.offset(1, -1, 1))) {
                s.place(pos.immutable(), Blocks.OBSIDIAN);
            }
        });
        s.at(30, () -> {
            s.check(!s.user.power().isAbilityOnCooldown(SPIT_MOVE), "The scene did not come about");
            s.check(!s.user.tries(SPIT_MOVE, InputMethod.CLICK), "He spits obsidian");
        });
        s.at(33, () -> {
            s.check(s.level.getEntitiesOfClass(SpatStoneEntity.class, round(s)).isEmpty(), "Refused, he spat all the same");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_stones_back", timeoutTicks = 200)
    public static void aStoneSendsAnArrowBackToTheArcher(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Skeleton[] archer = new Skeleton[1];
        Arrow[] arrow = new Arrow[1];
        s.at(0, () -> {
            s.user.summon();
            s.user.look(EAST, 0);
            archer[0] = s.mob(EntityType.SKELETON, 6, 0);
            archer[0].setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        });
        s.at(4, () -> {
            arrow[0] = new Arrow(s.level, archer[0], new ItemStack(Items.ARROW), new ItemStack(Items.BOW));
            arrow[0].setPos(s.user.player.getEyePosition().add(5, 0, 0));
            arrow[0].setDeltaMovement(-1, 0, 0);
            s.remember(arrow[0]);
            s.user.press(SPIT_MOVE, InputMethod.CLICK);
            s.level.addFreshEntity(arrow[0]);
        });
        s.at(24, () -> {
            s.check(s.user.player.getHealth() == s.user.player.getMaxHealth(), "The arrow hit him");
            s.check(archer[0].getHealth() < archer[0].getMaxHealth() && archer[0].getLastHurtByMob() == s.user.player,
                    "The arrow did not come back to the archer");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_stones_stuck", timeoutTicks = 200)
    public static void anArrowThatSticksStopsNoStone(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Cow[] cow = new Cow[1];
        Arrow[] arrow = new Arrow[1];
        s.at(0, () -> {
            s.user.summon();
            s.user.look(EAST, 25);
            cow[0] = toughCow(s, 3, 0);
            arrow[0] = new Arrow(s.level, cow[0], new ItemStack(Items.ARROW), new ItemStack(Items.BOW));
            arrow[0].setPos(Vec3.atBottomCenterOf(s.feet).add(2.2, 0.8, 0));
            arrow[0].setDeltaMovement(0, -1, 0);
            s.remember(arrow[0]);
            s.level.addFreshEntity(arrow[0]);
        });
        s.at(10, () -> {
            s.check(arrow[0].inGround && arrow[0].getDeltaMovement().lengthSqr() > 0.01, "The arrow does not stick as arrows do");
            s.user.press(SPIT_MOVE, InputMethod.CLICK);
        });
        s.at(20, () -> {
            float lost = HEALTH - cow[0].getHealth();
            s.check(Math.abs(lost - 6) < 0.01F, () -> "Over a stuck arrow the stones took " + lost);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_spikes", timeoutTicks = 300)
    public static void spikesFallLateStandAndCrumbleAndARoofHoldsThem(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Cow[] cow = new Cow[2];
        s.at(0, () -> {
            s.user.summon();
            s.user.put(-5, 0);
            s.user.look(EAST, 12);
            cow[0] = toughCow(s, 0, 0);
            cow[1] = toughCow(s, 2, 0);
            for (BlockPos pos : BlockPos.betweenClosed(s.feet.offset(2, 3, -1), s.feet.offset(3, 3, 1))) {
                s.place(pos.immutable(), Blocks.STONE);
            }
        });
        s.at(4, () -> s.user.press(SPIKES_MOVE, InputMethod.HOLD));
        s.at(44, () -> {
            s.user.letGo();
            s.check(cow[0].getHealth() == HEALTH, "They fell before a second and a half was over");
            s.check(s.level.getEntitiesOfClass(StoneSpikeEntity.class, round(s)).size() == OasisSpec.SPIKES,
                    () -> "There are " + s.level.getEntitiesOfClass(StoneSpikeEntity.class, round(s)).size() + " spikes");
        });
        s.at(62, () -> {
            float lost = HEALTH - cow[0].getHealth();
            s.check(lost >= 7 && lost <= 21 && lost % 7 < 0.01F, () -> "The spikes took " + lost + " from the cow in the middle");
            s.check(cow[1].getHealth() == HEALTH, "They went through the roof");
            s.check(s.level.getEntitiesOfClass(StoneSpikeEntity.class, round(s)).stream().filter(StoneSpikeEntity::stands).count() >= 6,
                    "None stands in the ground");
        });
        s.at(130, () -> {
            s.check(s.level.getEntitiesOfClass(StoneSpikeEntity.class, round(s)).isEmpty(), "They do not crumble");
            helper.succeed();
        });
    }

    /** Under a ceiling they start below it, need as long as from the sky, and stay out of the room next door. */
    @GameTest(template = "empty", batch = "oasis_spikes_indoors", timeoutTicks = 300)
    public static void indoorsSpikesStartUnderTheCeilingAndStayInTheRoom(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Cow[] cow = new Cow[2];
        double ceiling = s.feet.getY() + 3;
        double wall = s.feet.getZ() + 1;
        s.at(0, () -> {
            s.user.summon();
            s.user.put(-5, 0);
            s.user.look(EAST, 12);
            for (BlockPos pos : BlockPos.betweenClosed(s.feet.offset(-6, 3, -5), s.feet.offset(6, 3, 5))) {
                s.place(pos.immutable(), Blocks.STONE);
            }
            for (BlockPos pos : BlockPos.betweenClosed(s.feet.offset(-6, 0, 1), s.feet.offset(6, 2, 1))) {
                s.place(pos.immutable(), Blocks.STONE);
            }
            cow[0] = toughCow(s, 0, 0);
            cow[1] = toughCow(s, 0, 2.2);
        });
        s.at(4, () -> s.user.press(SPIKES_MOVE, InputMethod.HOLD));
        s.at(44, () -> {
            s.user.letGo();
            s.check(cow[0].getHealth() == HEALTH, "They fell before a second and a half was over");
            List<StoneSpikeEntity> spikes = s.level.getEntitiesOfClass(StoneSpikeEntity.class, round(s));
            s.check(spikes.size() == OasisSpec.SPIKES, () -> "There are " + spikes.size() + " spikes");
            s.check(spikes.stream().allMatch(spike -> spike.getY() < ceiling && spike.getY() > ceiling - 1 && spike.getZ() < wall),
                    () -> "They gather at " + spikes.stream().map(spike -> spike.position().subtract(Vec3.atLowerCornerOf(s.feet))).toList());
        });
        s.at(62, () -> {
            float lost = HEALTH - cow[0].getHealth();
            s.check(lost >= 7 && lost <= 21 && lost % 7 < 0.01F, () -> "The spikes took " + lost + " from the cow in the room");
            s.check(cow[1].getHealth() == HEALTH, "They went through the wall");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "oasis_listen", timeoutTicks = 300)
    public static void heHearsStepsButNoCreepingAndAnExplosionDeafensHim(GameTestHelper helper) {
        OasisScene s = new OasisScene(helper);
        Actor user = s.user;
        Actor other = s.player(-4, 3);
        s.at(0, user::summon);
        s.clientsFrom(1, 150);
        s.at(2, () -> {
            other.look(EAST, 0);
            other.forward = 1;
        });
        s.at(20, () -> {
            s.check(user.heard.isEmpty(), "He hears without listening");
            user.press(LISTEN_MOVE, InputMethod.HOLD);
        });
        s.at(40, () -> {
            s.check(!user.heard.isEmpty(), "He does not hear steps");
            s.check(user.heard.stream().allMatch(at -> at.distanceTo(other.player.position()) < 6), "He hears them somewhere else");
            other.forward = 0;
        });
        s.at(46, () -> {
            user.heard.clear();
            other.look(-EAST, 0);
            other.sneak(true);
            other.forward = 1;
        });
        s.at(70, () -> {
            s.check(user.heard.isEmpty(), "He hears who creeps");
            other.sneak(false);
        });
        s.at(80, () -> {
            s.check(!user.heard.isEmpty(), "He has stopped listening");
            Vec3 near = Vec3.atCenterOf(s.feet.offset(0, 6, 0));
            s.level.explode(null, near.x, near.y, near.z, 0.1F, Level.ExplosionInteraction.NONE);
            user.heard.clear();
            other.look(EAST, 0);
        });
        s.at(95, () -> {
            s.check(user.heard.isEmpty(), "The explosion did not deafen him");
            user.letGo();
            helper.succeed();
        });
    }
}
