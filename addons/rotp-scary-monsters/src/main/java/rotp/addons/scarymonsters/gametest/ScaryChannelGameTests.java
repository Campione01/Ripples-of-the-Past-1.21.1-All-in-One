package rotp.addons.scarymonsters.gametest;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.skill.ChannelRules.Form;
import rotp.addons.scarymonsters.skill.MakeDinosaurChannel;
import rotp.addons.scarymonsters.skill.MakeDinosaurChannel.Broken;
import rotp.addons.scarymonsters.skill.MakeDinosaurChannel.Channel;
import rotp.addons.scarymonsters.skill.MakeDinosaurChannel.Progress;
import rotp.core.powersystem.standpower.StandPower;

/**
 * Phase L1 (owner 2026-11-25, design 0.6.4): Make Dinosaur is a channel on every target - a creature only under its
 * size's gate, for a time by its remaining health; an object for a time by its size; the user stands still on large
 * targets; it breaks when its rules break, costs nothing then but a short cooldown, and is paid when it succeeds.
 */
@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryChannelGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int OWN_TICKS = 200;

    private ScaryChannelGameTests() {}

    @GameTest(template = "empty", batch = "scary_l_gate", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aCreatureChannelWaitsForItsGateAndRunsByItsHealth(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "LGate");
            try {
                StandPower power = StandPower.get(f.owner);
                h.assertTrue(power != null, "fixture: the owner has no Stand power");
                Cow large = f.mob(EntityType.COW, f.at(2.0D, 0.0D, 0.0D));
                maxHealth(large, 120.0F);
                ScaryMakeDinosaurGameTests.aim(f, large.getBoundingBox().getCenter());
                h.assertTrue(!MakeDinosaurChannel.start(f.owner) && MakeDinosaurChannel.active(f.owner) == null,
                        "A large creature above a third of its health was channelled");
                large.setHealth(30.0F);
                h.assertTrue(MakeDinosaurChannel.start(f.owner), "A large creature under its gate was not channelled");
                Channel channel = MakeDinosaurChannel.active(f.owner);
                // 4 ticks a point: 30 of 120 health is 120 ticks, 6 s
                h.assertTrue(channel != null && channel.form() == Form.CREATURE && channel.size() == ScaryDinosaurType.LARGE
                                && channel.total() == 120,
                        "The large creature's channel is not 4 ticks a point of its health: " + channel);
                float stamina = power.getStamina();
                int running = 0;
                for (int tick = 0; tick < 119; tick++) {
                    if (MakeDinosaurChannel.tick(f.owner) == Progress.RUNNING) running++;
                }
                h.assertTrue(running == 119 && large.isAlive(), "The channel ended before its time: " + running);
                h.assertTrue(MakeDinosaurChannel.tick(f.owner) == Progress.DONE && large.isRemoved()
                                && f.dinosaurFrom(large) != null && MakeDinosaurChannel.active(f.owner) == null,
                        "The full channel did not make the dinosaur");
                h.assertTrue(power.isStaminaInfinite() || power.getStamina() < stamina,
                        "The conversion was not paid: " + stamina + " -> " + power.getStamina());

                Cow medium = f.mob(EntityType.COW, f.at(-2.0D, 0.0D, 0.0D));
                maxHealth(medium, 20.0F);
                medium.setHealth(14.0F);
                ScaryMakeDinosaurGameTests.aim(f, medium.getBoundingBox().getCenter());
                h.assertTrue(!MakeDinosaurChannel.start(f.owner), "A medium creature above two thirds was channelled");
                medium.setHealth(13.0F);
                h.assertTrue(MakeDinosaurChannel.start(f.owner) && MakeDinosaurChannel.active(f.owner).total() == 26,
                        "A medium creature's channel is not 2 ticks a point: " + MakeDinosaurChannel.active(f.owner));
                MakeDinosaurChannel.stop(f.owner, Broken.RELEASED);

                Chicken small = f.mob(EntityType.CHICKEN, f.at(0.0D, 0.0D, 2.0D));
                ScaryMakeDinosaurGameTests.aim(f, small.getBoundingBox().getCenter());
                // no gate for the small class; 1 tick a point, at least half a second
                h.assertTrue(MakeDinosaurChannel.start(f.owner) && MakeDinosaurChannel.active(f.owner).total() == 10,
                        "A small creature at full health is not channelled for its half second: "
                                + MakeDinosaurChannel.active(f.owner));
                MakeDinosaurChannel.stop(f.owner, Broken.RELEASED);

                // the gates replace the neutral-only rule
                Husk husk = f.mob(EntityType.HUSK, f.at(0.0D, 0.0D, -2.0D));
                husk.setHealth(5.0F);
                ScaryMakeDinosaurGameTests.aim(f, husk.getBoundingBox().getCenter());
                h.assertTrue(MakeDinosaurChannel.start(f.owner), "A hostile creature under its gate was not channelled");
                MakeDinosaurChannel.stop(f.owner, Broken.RELEASED);
                LOGGER.info("R773_SCARY_L_GATE_PASS");
            }
            finally {
                MakeDinosaurChannel.forget(f.owner);
                f.close();
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_l_breaks", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aChannelBreaksWhenItsRulesBreakAndCostsOnlyACooldown(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "LBreak");
            BlockPos chest = BlockPos.containing(f.at(0.0D, 0.0D, 2.0D));
            try {
                StandPower power = StandPower.get(f.owner);
                h.assertTrue(power != null, "fixture: the owner has no Stand power");
                Vec3 spot = f.owner.position();
                // a large target: the user must stand still
                Cow large = f.mob(EntityType.COW, f.at(2.0D, 0.0D, 0.0D));
                maxHealth(large, 120.0F);
                large.setHealth(30.0F);
                ScaryMakeDinosaurGameTests.aim(f, large.getBoundingBox().getCenter());
                h.assertTrue(MakeDinosaurChannel.start(f.owner), "fixture: no channel on the large cow");
                float stamina = power.getStamina();
                f.owner.teleportTo(spot.x, spot.y, spot.z - 0.5D);
                h.assertTrue(MakeDinosaurChannel.check(f.owner) == Broken.MOVED, "Moving did not break a large channel: "
                        + MakeDinosaurChannel.check(f.owner));
                h.assertTrue(MakeDinosaurChannel.tick(f.owner) == Progress.BROKEN && MakeDinosaurChannel.active(f.owner) == null
                                && large.isAlive(),
                        "A broken channel went on");
                h.assertTrue(power.getStamina() == stamina && power.isAbilityOnCooldown(MakeDinosaurChannel.ABILITY),
                        "A broken channel cost stamina, or started no cooldown");

                // a medium target: the user may move, but the target stays under his crosshair and near
                f.owner.teleportTo(spot.x, spot.y, spot.z);
                Cow medium = f.mob(EntityType.COW, f.at(-2.0D, 0.0D, 0.0D));
                maxHealth(medium, 20.0F);
                medium.setHealth(5.0F);
                ScaryMakeDinosaurGameTests.aim(f, medium.getBoundingBox().getCenter());
                h.assertTrue(MakeDinosaurChannel.start(f.owner), "fixture: no channel on the medium cow");
                f.owner.teleportTo(spot.x - 0.5D, spot.y, spot.z);
                ScaryMakeDinosaurGameTests.aim(f, medium.getBoundingBox().getCenter());
                h.assertTrue(MakeDinosaurChannel.check(f.owner) == null, "Moving broke a medium channel");
                ScaryMakeDinosaurGameTests.aim(f, f.owner.getEyePosition().add(0.0D, 10.0D, 0.0D));
                h.assertTrue(MakeDinosaurChannel.check(f.owner) == Broken.LOST_SIGHT,
                        "Looking away did not break the channel: " + MakeDinosaurChannel.check(f.owner));
                ScaryMakeDinosaurGameTests.aim(f, medium.getBoundingBox().getCenter());
                medium.teleportTo(medium.getX() - 3.0D, medium.getY(), medium.getZ());
                ScaryMakeDinosaurGameTests.aim(f, medium.getBoundingBox().getCenter());
                h.assertTrue(MakeDinosaurChannel.check(f.owner) == Broken.TOO_FAR,
                        "A target beyond reach did not break the channel: " + MakeDinosaurChannel.check(f.owner));
                medium.teleportTo(medium.getX() + 3.0D, medium.getY(), medium.getZ());
                ScaryMakeDinosaurGameTests.aim(f, medium.getBoundingBox().getCenter());
                medium.setHealth(18.0F);
                h.assertTrue(MakeDinosaurChannel.check(f.owner) == Broken.RECOVERED,
                        "A target that recovered above its gate did not break the channel: " + MakeDinosaurChannel.check(f.owner));
                medium.setHealth(5.0F);
                medium.discard();
                h.assertTrue(MakeDinosaurChannel.check(f.owner) == Broken.TARGET_GONE,
                        "A target that is gone did not break the channel: " + MakeDinosaurChannel.check(f.owner));
                MakeDinosaurChannel.stop(f.owner, Broken.TARGET_GONE);

                // a placed object: by its size, and it breaks when the block goes
                f.level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
                ScaryMakeDinosaurGameTests.aim(f, Vec3.atCenterOf(chest));
                h.assertTrue(MakeDinosaurChannel.start(f.owner), "fixture: no channel on the chest");
                Channel placed = MakeDinosaurChannel.active(f.owner);
                h.assertTrue(placed.form() == Form.PLACED && placed.size() == ScaryDinosaurType.MEDIUM && placed.total() == 40,
                        "A medium placed object is not channelled for 2 s: " + placed);
                f.level.setBlock(chest, Blocks.AIR.defaultBlockState(), 3);
                h.assertTrue(MakeDinosaurChannel.check(f.owner) == Broken.TARGET_GONE, "A broken block did not break the channel");
                MakeDinosaurChannel.stop(f.owner, Broken.TARGET_GONE);

                // a carried object: no crosshair, but the item stays in its hand
                f.owner.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.CHEST));
                ScaryMakeDinosaurGameTests.aim(f, f.owner.getEyePosition().add(0.0D, 10.0D, 0.0D));
                h.assertTrue(MakeDinosaurChannel.start(f.owner), "fixture: no channel on the carried chest");
                Channel carried = MakeDinosaurChannel.active(f.owner);
                h.assertTrue(carried.form() == Form.CARRIED && carried.total() == 20 && MakeDinosaurChannel.check(f.owner) == null,
                        "A carried medium object is not channelled for 1 s wherever he looks: " + carried);
                f.owner.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                h.assertTrue(MakeDinosaurChannel.check(f.owner) == Broken.LEFT_HAND,
                        "The carried item left the hand without breaking the channel");
                LOGGER.info("R773_SCARY_L_BREAKS_PASS");
            }
            finally {
                MakeDinosaurChannel.forget(f.owner);
                f.level.setBlock(chest, Blocks.AIR.defaultBlockState(), 3);
                f.close();
            }
            h.succeed();
        });
    }

    private static void maxHealth(LivingEntity entity, float maximum) {
        entity.getAttribute(Attributes.MAX_HEALTH).setBaseValue(maximum);
        entity.setHealth(maximum);
    }
}
