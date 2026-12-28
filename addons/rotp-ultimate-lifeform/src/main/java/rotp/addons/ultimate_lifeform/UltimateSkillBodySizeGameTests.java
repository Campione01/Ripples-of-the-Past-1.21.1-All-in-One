package rotp.addons.ultimate_lifeform;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrownEgg;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ultimate_lifeform.entity.SendoRingOptions;
import rotp.addons.ultimate_lifeform.entity.UltimateAreaEffectEntity;
import rotp.addons.ultimate_lifeform.entity.UltimateProjectileEntity;
import rotp.addons.ultimate_lifeform.entity.UltimateScaleProjectileEntity;
import rotp.addons.ultimate_lifeform.power.UltimateLifeformData;
import rotp.addons.ultimate_lifeform.power.UltimateLifeformSpec;
import rotp.core.JojoModConfig;
import rotp.core.impl.powers.pillarman.PillarmanDivineSandstormEntity;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModSoundEvents;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInputState.HeldInputEntry;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.subsystems.scale.EntityBodyScaleApplier;
import rotp.core.subsystems.target.ActionTarget;

/**
 * Reach, area, projectile size and flat damage of the Ultimate Lifeform's own moves at the natural size, at half and at
 * double of it. The factors are written out, so that the natural size is held to the numbers the moves always had and
 * not to a formula. Every quantity of a test is measured before it fails, so one run names all that are wrong.
 */
@GameTestHolder(UltimateLifeformAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class UltimateSkillBodySizeGameTests {
    // reach: areas, projectiles and melee reach; range: long ranges; strength: flat damage and Hamon knockback
    private record Size(double body, double reach, double range, double strength) {
        // the block the wave was sent into keeps its size: only the half block to each side of it follows the user
        double waveWidth() {
            return 1.0D + reach;
        }
    }

    private static final List<Size> SIZES = List.of(
            new Size(1.0D, 1.0D, 1.0D, 1.0D),
            new Size(0.5D, 0.59460356D, 0.70710677D, 0.5D),
            new Size(2.0D, 1.6817928D, 1.4142135D, 1.8528482D));
    private static final double COW_HALF_WIDTH = 0.45D;
    private static final double COW_HEIGHT = 1.4D;
    // Hamon does a fifth of its damage to a target that is not undead
    private static final double HAMON_ON_COW = 0.2D;
    private static final double LEAP_PITCH = Math.cos(Math.toRadians(18.0D));

    private UltimateSkillBodySizeGameTests() {}

    @GameTest(template = "empty", batch = "ulf_own_size_target_reach")
    public static void targetReachOfOverdriveHypnosisAndAbsorption(GameTestHelper helper) {
        atEverySize(helper, scene -> {
            double reach = scene.size.reach();
            scene.data.addHamonCharge(UltimateLifeformData.MAX_HAMON_CHARGE);
            double half = scene.user.getBbWidth() / 2.0D;

            Mob far = scene.above(EntityType.COW, 8.0D * reach + half + 0.1D);
            Mob near = scene.above(EntityType.COW, 8.0D * reach + half - 0.1D);
            scene.aim(far);
            scene.check(!scene.accepts(UltimateLifeformSpec.HAMON_OVERDRIVE), "Overdrive took a target out of reach");
            scene.perform(UltimateLifeformSpec.HAMON_OVERDRIVE);
            scene.damage(far, "Overdrive beyond its reach");
            scene.aim(near);
            scene.check(scene.accepts(UltimateLifeformSpec.HAMON_OVERDRIVE), "Overdrive refused a target in reach");
            scene.perform(UltimateLifeformSpec.HAMON_OVERDRIVE);
            scene.damage(near, "Overdrive", 16.0D * HAMON_ON_COW * scene.size.strength());

            Mob farWolf = scene.above(EntityType.WOLF, 8.0D * reach + half + 0.1D);
            Mob nearWolf = scene.above(EntityType.WOLF, 8.0D * reach + half - 0.1D);
            int charge = scene.data.getHamonCharge();
            scene.aim(farWolf);
            scene.check(!scene.accepts(UltimateLifeformSpec.HYPNOTIZE), "Hypnotize took a target out of reach");
            scene.perform(UltimateLifeformSpec.HYPNOTIZE);
            scene.check(scene.data.getHamonCharge() == charge, "Hypnotize spent its charge beyond its reach");
            scene.aim(nearWolf);
            scene.check(scene.accepts(UltimateLifeformSpec.HYPNOTIZE), "Hypnotize refused a target in reach");
            scene.perform(UltimateLifeformSpec.HYPNOTIZE);
            scene.check(scene.data.getHamonCharge() == charge - 50, "Hypnotize did not go off within its reach");

            Mob farFood = scene.above(EntityType.COW, 2.0D * reach + half + 0.1D);
            Mob nearFood = scene.above(EntityType.COW, 2.0D * reach + half - 0.1D);
            scene.aim(farFood);
            scene.check(!scene.accepts(UltimateLifeformSpec.ABSORPTION), "Absorption took a target out of reach");
            scene.aim(nearFood);
            scene.check(scene.accepts(UltimateLifeformSpec.ABSORPTION), "Absorption refused a target in reach");
            scene.perform(UltimateLifeformSpec.ABSORPTION);
            scene.tick(1);
            scene.damage(nearFood, "Absorption", 2.0D * scene.size.strength());
            scene.aim(farFood);
            scene.tick(1);
            scene.damage(farFood, "Absorption beyond its reach");
        });
    }

    @GameTest(template = "empty", batch = "ulf_own_size_absorption")
    public static void absorptionAreaAndPullDistance(GameTestHelper helper) {
        atEverySize(helper, scene -> {
            double reach = scene.size.reach();
            Vec3 feet = scene.user.position();
            Mob pulled = scene.cow(feet.add(0.0D, 0.0D, 1.5D * reach + 0.05D));
            Mob left = scene.cow(feet.add(0.0D, 0.0D, 1.5D * reach - 0.05D));
            scene.aim(pulled);
            scene.perform(UltimateLifeformSpec.ABSORPTION);
            scene.tick(1);
            scene.check(pulled.getDeltaMovement().distanceTo(feet.subtract(pulled.position()).scale(0.25D)) < 1.0E-6D,
                    "Absorption did not pull a target from its edge: " + pulled.getDeltaMovement());
            scene.aim(left);
            scene.tick(1);
            scene.check(left.getDeltaMovement().distanceTo(feet.subtract(left.position()).scale(0.25D)) > 0.01D,
                    "Absorption pulled a target it already holds: " + left.getDeltaMovement());
            pulled.discard();

            double edge = scene.user.getBbWidth() / 2.0D + 1.5D * reach + COW_HALF_WIDTH;
            Mob inside = scene.cow(feet.add(edge - 0.05D, 0.0D, 0.0D));
            Mob outside = scene.cow(feet.add(-edge - 0.05D, 0.0D, 0.0D));
            scene.data.toggleStoneForm(scene.user);
            scene.tick(1);
            scene.damage(inside, "Stone Form absorption", 2.0D * scene.size.strength());
            scene.damage(outside, "Stone Form absorption beyond its area");
        });
    }

    @GameTest(template = "empty", batch = "ulf_own_size_sendo")
    public static void sendoOverdriveReachRadiusAndWidth(GameTestHelper helper) {
        atEverySize(helper, scene -> {
            double reach = scene.size.reach();
            scene.data.addHamonCharge(UltimateLifeformData.MAX_HAMON_CHARGE);
            BlockPos wall = scene.user.blockPosition().above(24);
            scene.put(wall, Blocks.STONE.defaultBlockState());
            scene.user.setXRot(-90.0F);
            scene.aim(wall, Direction.DOWN);
            scene.eyesBelow(wall, 10.0D * reach + 0.1D);
            scene.check(!scene.accepts(UltimateLifeformSpec.ULTIMATE_HAMON_SENDO_OVERDRIVE),
                    "Sendo Overdrive took a block out of reach");
            scene.perform(UltimateLifeformSpec.ULTIMATE_HAMON_SENDO_OVERDRIVE);
            scene.check(scene.areas().isEmpty(), "Sendo Overdrive went off beyond its reach");
            scene.eyesBelow(wall, 10.0D * reach - 0.1D);
            scene.check(scene.accepts(UltimateLifeformSpec.ULTIMATE_HAMON_SENDO_OVERDRIVE),
                    "Sendo Overdrive refused a block in reach");
            scene.perform(UltimateLifeformSpec.ULTIMATE_HAMON_SENDO_OVERDRIVE);
            List<UltimateAreaEffectEntity> waves = scene.areas();
            scene.check(waves.size() == 1, "Sendo Overdrive started " + waves.size() + " areas");
            if (waves.size() != 1) {
                return;
            }
            UltimateAreaEffectEntity wave = waves.getFirst();
            scene.around(wave, wall, "Sendo Overdrive");
            double half = scene.size.waveWidth() / 2.0D;
            Mob inside = scene.cow(wave.position().add(0.0D, half - 0.05D, 0.0D));
            Mob outside = scene.cow(wave.position().add(0.0D, -half - 0.05D - COW_HEIGHT, 0.0D));
            for (int i = 0; i < 4; i++) {
                wave.tick();
            }
            scene.wave(wave, "Sendo Overdrive", 9.0D, 1.125D);
            scene.damage(inside, "Sendo Overdrive wave", 1.125D * scene.size.strength());
            scene.damage(outside, "Sendo Overdrive wave beside its width");

            CompoundTag saved = wave.saveWithoutId(new CompoundTag());
            scene.near(reloaded(wave, saved).getBoundingBox().getYsize(), 2.0D * half, "Reloaded Sendo wave width");
            saved.remove("MoveScale");
            scene.near(reloaded(wave, saved).getBoundingBox().getYsize(), 2.0D, "Sendo wave width of an older save");
            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), scene.level.registryAccess());
            try {
                wave.writeSpawnData(buffer);
                UltimateAreaEffectEntity seen = create(wave);
                seen.readSpawnData(buffer);
                seen.tick();
                scene.check(!buffer.isReadable(), "The Sendo wave's spawn data was not read to its end");
                scene.wave(seen, "Sendo Overdrive of a client", 9.0D, 1.125D);
            }
            finally {
                buffer.release();
            }
        });
    }

    // Who stands on the aimed floor or beside the aimed wall is outside the block: the wave has to come out of it.
    @GameTest(template = "empty", batch = "ulf_own_size_sendo_block")
    public static void sendoOverdriveComesOutOfTheAimedBlock(GameTestHelper helper) {
        List<Size> sizes = new ArrayList<>(SIZES);
        sizes.add(new Size(0.2D, 0.3D, 0.4472136D, 0.2D));
        atSizes(helper, sizes, scene -> {
            scene.data.addHamonCharge(UltimateLifeformData.MAX_HAMON_CHARGE);
            BlockPos floor = scene.user.blockPosition().below(2);
            scene.put(floor, Blocks.STONE.defaultBlockState());
            scene.user.setXRot(90.0F);
            scene.aim(floor, Direction.UP);
            scene.wavedAt(Vec3.atBottomCenterOf(floor.above()), "standing on the floor");

            BlockPos wall = BlockPos.containing(scene.user.getEyePosition()).south(2);
            scene.put(wall, Blocks.STONE.defaultBlockState());
            scene.user.setXRot(0.0F);
            scene.aim(wall, Direction.NORTH);
            scene.wavedAt(Vec3.atBottomCenterOf(wall).add(0.0D, 0.0D, -0.5D - COW_HALF_WIDTH), "beside the wall");
        });
    }

    @GameTest(template = "empty", batch = "ulf_own_size_turquoise")
    public static void turquoiseBlueRadiusAndDamage(GameTestHelper helper) {
        atEverySize(helper, scene -> {
            scene.data.addHamonCharge(UltimateLifeformData.MAX_HAMON_CHARGE);
            scene.perform(UltimateLifeformSpec.ULTIMATE_HAMON_TURQUOISE_BLUE_OVERDRIVE);
            List<UltimateAreaEffectEntity> spheres = scene.areas();
            scene.check(spheres.size() == 1, "Turquoise Blue started " + spheres.size() + " areas");
            for (UltimateAreaEffectEntity sphere : spheres) {
                scene.near(sphere.getEffectRadius(), 6.0D * scene.size.reach(), "Turquoise Blue radius");
                scene.near(sphere.getBoundingBox().getXsize(), 12.0D * scene.size.reach(), "Turquoise Blue width");
                scene.near(scene.user.getEyeY() - sphere.getY(), 6.0D * scene.size.reach(), "Turquoise Blue drop");
                scene.near(sphere.getEffectDamage(), 10.0D * scene.size.strength(), "Turquoise Blue damage");
                scene.near(sphere.getDeltaMovement().length(), 1.5D, "Turquoise Blue speed");
                scene.near(sphere.getEffectLifeTicks(), 190.0D, "Turquoise Blue life");
            }
        });
    }

    @GameTest(template = "empty", batch = "ulf_own_size_kick")
    public static void hamonKickSweepAndEndWave(GameTestHelper helper) {
        atEverySize(helper, scene -> {
            scene.data.addHamonCharge(UltimateLifeformData.MAX_HAMON_CHARGE);
            Mob inside = scene.underfoot(0.02D);
            Mob outside = scene.underfoot(-0.02D);
            scene.perform(UltimateLifeformSpec.ULTIMATE_HAMON_KICK);
            scene.tick(1);
            scene.near(scene.user.getDeltaMovement().horizontalDistance(), scene.leap(10.0D), "Kick leap");
            scene.damage(inside, "Kick", 1.0D * scene.size.strength());
            scene.pushed(inside, "Kick", 0.75D * scene.size.strength());
            scene.damage(outside, "Kick below its sweep");
            scene.user.setOnGround(true);
            scene.tick(1);
            List<UltimateAreaEffectEntity> waves = scene.areas();
            scene.check(waves.size() == 1, "The Kick ended with " + waves.size() + " areas");
            for (UltimateAreaEffectEntity wave : waves) {
                wave.tick();
                scene.wave(wave, "Kick wave", 4.0D, 1.0D);
                // 1.16 sent it into the floor under the feet: half a block of it stands out, not the whole wave
                scene.around(wave, scene.user.blockPosition().below(), "Kick wave");
            }
        });
    }

    // 1.16 drew a ring only along the faces of blocks: it broke off over a hole and past an edge.
    @GameTest(template = "empty", batch = "ulf_own_sendo_ring_faces")
    public static void sendoRingsAreDrawnOnlyAlongBlockFaces(GameTestHelper helper) {
        atSizes(helper, List.of(SIZES.getFirst()), scene -> {
            scene.check(new SendoRingOptions(Direction.Axis.Y).getType() == UltimateLifeformAddon.RAINBOW_SENDO.get(),
                    "The ring's sparks lost their registered type");
            BlockPos aimed = scene.user.blockPosition().above(6);
            BlockState stone = Blocks.STONE.defaultBlockState();
            // a floor, or a wall, of two blocks, a hole and a third block
            for (Direction.Axis axis : Direction.Axis.values()) {
                Direction along = axis == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
                scene.put(aimed, stone);
                scene.put(aimed.relative(along), stone);
                scene.put(aimed.relative(along, 3), stone);
                scene.rings(aimed, axis, along, 0.0D, true, true);
                scene.rings(aimed, axis, along, 0.45D, true, true);
                scene.rings(aimed, axis, along, 1.4D, true, true);
                scene.rings(aimed, axis, along, 1.6D, false, false);
                scene.rings(aimed, axis, along, 2.4D, false, false);
                scene.rings(aimed, axis, along, 3.0D, true, true);
                scene.rings(aimed, axis, along, 3.6D, false, false);
                scene.rings(aimed, axis, along.getOpposite(), 0.6D, false, false);
                scene.clearBlocks();
            }
            // a half slab has no face where the ring over it runs, and a cobweb has none at all
            scene.put(aimed, Blocks.STONE_SLAB.defaultBlockState());
            scene.rings(aimed, Direction.Axis.Y, Direction.EAST, 0.0D, false, true);
            scene.clearBlocks();
            scene.put(aimed, Blocks.COBWEB.defaultBlockState());
            scene.rings(aimed, Direction.Axis.Y, Direction.EAST, 0.0D, false, false);
            scene.clearBlocks();
            // the ring before the aimed block runs on along a block that stands on the floor
            scene.put(aimed.above(), stone);
            scene.rings(aimed, Direction.Axis.Y, Direction.EAST, 0.0D, true, false);
        });
    }

    @GameTest(template = "empty", batch = "ulf_own_size_blade_dash")
    public static void bladeDashLeapAndSweep(GameTestHelper helper) {
        atEverySize(helper, scene -> {
            Mob inside = scene.underfoot(0.02D);
            Mob outside = scene.underfoot(-0.02D);
            scene.perform(UltimateLifeformSpec.BLADE_DASH_ATTACK);
            scene.tick(1);
            scene.near(scene.user.getDeltaMovement().horizontalDistance(), scene.leap(20.0D) * scene.size.reach(),
                    "Blade Dash leap");
            scene.damage(inside, "Blade Dash", 10.0D * scene.size.strength());
            scene.pushed(inside, "Blade Dash", 0.75D);
            scene.damage(outside, "Blade Dash below its sweep");
        });
    }

    @GameTest(template = "empty", batch = "ulf_own_size_flat_hits")
    public static void flatDamageOfTheFistsAndBlades(GameTestHelper helper) {
        atEverySize(helper, scene -> {
            double strength = scene.size.strength();
            scene.data.addHamonCharge(UltimateLifeformData.MAX_HAMON_CHARGE);
            Mob punched = scene.struckBy(UltimateLifeformSpec.HEAVY_PUNCH, 5);
            scene.damage(punched, "Heavy Punch", 12.0D * strength);
            scene.pushed(punched, "Heavy Punch", 2.0D);
            Mob slashed = scene.struckBy(UltimateLifeformSpec.BLADE_SLASH, 8);
            scene.damage(slashed, "Blade Slash", 6.0D * strength);
            scene.pushed(slashed, "Blade Slash", 0.75D);
            scene.damage(scene.struckBy(UltimateLifeformSpec.BLADE_BARRAGE, 1), "Blade Barrage", 6.0D * strength);
            Mob beaten = scene.struckBy(UltimateLifeformSpec.HAMON_OVERDRIVE_BEAT, 5);
            scene.addedDamage(beaten, "Beat", 0, 3.0D * HAMON_ON_COW * strength);
            scene.pushed(beaten, "Beat", 1.25D * strength);
            // the player's own blow comes first and reads the attack attribute
            scene.addedDamage(scene.struckBy(UltimateLifeformSpec.ULTIMATE_BARRAGE, 1), "Barrage", 1, 3.0D * strength);
            scene.addedDamage(scene.struckBy(UltimateLifeformSpec.ULTIMATE_HAMON_BARRAGE, 1), "Hamon Barrage", 1,
                    3.0D * strength);
        });
    }

    @GameTest(template = "empty", batch = "ulf_own_size_ultimate_overdrive")
    public static void ultimateOverdriveReachAndDamage(GameTestHelper helper) {
        atEverySize(helper, scene -> {
            scene.data.addHamonCharge(UltimateLifeformData.MAX_HAMON_CHARGE);
            scene.user.setXRot(-90.0F);
            Mob far = scene.above(EntityType.COW, 5.0D * scene.size.reach() + 0.1D);
            scene.perform(UltimateLifeformSpec.ULTIMATE_HAMON_OVERDRIVE);
            scene.tick(5);
            scene.damage(far, "Ultimate Overdrive beyond its reach");
            scene.data.releaseHeld(scene.user);
            Mob near = scene.above(EntityType.COW, 5.0D * scene.size.reach() - 0.1D);
            scene.perform(UltimateLifeformSpec.ULTIMATE_HAMON_OVERDRIVE);
            scene.tick(5);
            scene.damage(near, "Ultimate Overdrive", 100.0D * scene.size.strength());
            scene.pushed(near, "Ultimate Overdrive", 2.0D * scene.size.strength());
        });
    }

    @GameTest(template = "empty", batch = "ulf_own_size_sandstorms")
    public static void sandstormAndRiftRadiusAndDamage(GameTestHelper helper) {
        atEverySize(helper, scene -> {
            scene.perform(UltimateLifeformSpec.SMALL_SANDSTORM);
            scene.sandstorm("Small Sandstorm", 1.5D, 6.0D, 40);
            scene.perform(UltimateLifeformSpec.DIVINE_SANDSTORM);
            scene.tick(2);
            scene.sandstorm("Divine Sandstorm", 1.5D, 2.0D, 10);
            scene.data.releaseHeld(scene.user);
            scene.perform(UltimateLifeformSpec.ATMOSPHERIC_RIFT);
            scene.tick(2);
            scene.sandstorm("Atmospheric Rift", 0.5D, 2.0D, 60);
        });
    }

    @GameTest(template = "empty", batch = "ulf_own_size_light_flash")
    public static void lightFlashBothRangesAndItsSound(GameTestHelper helper) {
        atEverySize(helper, scene -> {
            double range = scene.size.range();
            Vec3 feet = scene.user.position();
            Vec3 head = feet.add(0.0D, scene.user.getBbHeight(), 0.0D);
            Mob close = scene.cow(feet.add(0.0D, 5.0D * range - 0.1D, 0.0D));
            Mob middle = scene.cow(feet.add(0.0D, 5.0D * range + 0.1D, 0.0D));
            Mob edge = scene.cow(head.add(0.0D, 16.0D * range - 0.1D, 0.0D));
            Mob outside = scene.cow(head.add(0.0D, 16.0D * range + 0.1D, 0.0D));
            scene.perform(UltimateLifeformSpec.LIGHT_FLASH);
            scene.blinded(close, 200, "Light Flash up close");
            scene.blinded(middle, 80, "Light Flash past its inner range");
            scene.blinded(edge, 80, "Light Flash at its edge");
            scene.blinded(outside, 0, "Light Flash beyond its range");
            scene.perform(UltimateLifeformSpec.LIGHT_FLASH_DECOY);
            scene.check(scene.volumes.size() == 2, "The two flashes sounded " + scene.volumes.size() + " times");
            if (scene.volumes.size() == 2) {
                scene.near(scene.volumes.get(0), 1.0D + range, "Light Flash volume");
                scene.near(scene.volumes.get(1), 2.0D, "Light Flash Decoy volume");
            }
        });
    }

    @GameTest(template = "empty", batch = "ulf_own_size_despair")
    public static void overwhelmingDespairRange(GameTestHelper helper) {
        atEverySize(helper, scene -> {
            Vec3 center = scene.user.getBoundingBox().getCenter();
            Mob inside = scene.cow(center.add(0.0D, 32.0D * scene.size.range() - 0.1D, 0.0D));
            Mob outside = scene.cow(center.add(0.0D, 32.0D * scene.size.range() + 0.1D, 0.0D));
            scene.perform(UltimateLifeformSpec.OVERWHELMING_DESPAIR);
            scene.check(inside.hasEffect(MobEffects.WEAKNESS), "Overwhelming Despair missed a target at its edge");
            scene.check(!outside.hasEffect(MobEffects.WEAKNESS), "Overwhelming Despair went beyond its range");
        });
    }

    @GameTest(template = "empty", batch = "ulf_own_size_detonation")
    public static void selfDetonationRadiusAndDamage(GameTestHelper helper) {
        atEverySize(helper, scene -> {
            double blast = 6.0D * scene.size.reach();
            Vec3 feet = scene.user.position();
            Mob middle = scene.cow(feet.add(0.0D, blast / 2.0D, 0.0D));
            Mob edge = scene.cow(feet.add(0.0D, blast - 0.1D, 0.0D));
            Mob outside = scene.cow(feet.add(0.0D, blast + 0.1D, 0.0D));
            try {
                scene.perform(UltimateLifeformSpec.SELF_DETONATION);
            }
            finally {
                clearBlast(scene.level, scene.user.blockPosition());
            }
            scene.damage(middle, "Self Detonation half way", 16.75D * scene.size.strength());
            scene.check(scene.hits(edge).size() == 1, "Self Detonation missed a target at its edge");
            scene.damage(outside, "Self Detonation beyond its blast");
        });
    }

    @GameTest(template = "empty", batch = "ulf_own_size_tentacles")
    public static void tentacleReachThicknessAndDamage(GameTestHelper helper) {
        atEverySize(helper, scene -> {
            scene.perform(UltimateLifeformSpec.TENTACLES);
            List<UltimateProjectileEntity> tentacles = scene.sent(UltimateProjectileEntity.class);
            scene.check(tentacles.size() == 8, "Expected 8 tentacles, got " + tentacles.size());
            tentacles.forEach(Entity::tick);
            tentacles.forEach(Entity::tick);
            scene.tentacles(tentacles, 2, scene.size);
            // they stay bound to the user, so a size that changes meanwhile counts
            scene.resize(SIZES.getFirst());
            tentacles.forEach(Entity::tick);
            scene.tentacles(tentacles, 3, SIZES.getFirst());
            scene.resize(scene.size);
            tentacles.forEach(Entity::tick);
            scene.tentacles(tentacles, 4, scene.size);
            Mob target = scene.cow(new Vec3(scene.user.getX(),
                    scene.user.getEyeY() - 0.7D * scene.size.body() - 0.3D - COW_HEIGHT / 2.0D, scene.user.getZ() + 3.4D));
            for (int i = 0; i < 14; i++) {
                tentacles.forEach(Entity::tick);
            }
            scene.check(scene.hits(target).size() == 8, "Tentacle hits: " + scene.hits(target).size());
            for (float hit : scene.hits(target)) {
                scene.near(hit, 0.5D * scene.size.strength(), "Tentacle damage");
            }
        });
    }

    @GameTest(template = "empty", batch = "ulf_own_size_guardian")
    public static void guardianLaserLengthMarginAndDamage(GameTestHelper helper) {
        atEverySize(helper, scene -> {
            scene.user.setXRot(-90.0F);
            scene.perform(UltimateLifeformSpec.GUARDIAN_LASER);
            scene.tick(1);
            UltimateProjectileEntity beam = scene.data.getGuardianEndpoint(scene.level);
            scene.check(beam != null, "The laser did not start");
            if (beam == null) {
                return;
            }
            scene.owned.add(beam);
            scene.near(beam.getY() - scene.user.getEyeY(), 0.2D * scene.size.body(), "Laser height over the eyes");
            // the end is kept in floats, which far from the origin round x and z to half blocks
            scene.near(beam.getBeamEnd().y - beam.getY(), 24.0D * scene.size.range(), "Laser length");
            scene.near(beam.getBbWidth(), 0.35D * scene.size.reach(), "Laser width");
            double side = COW_HALF_WIDTH + 0.3D * scene.size.reach();
            Mob inside = scene.cow(beam.position().add(side - 0.02D, 6.0D, 0.0D));
            Mob outside = scene.cow(beam.position().add(-side - 0.02D, 4.0D, 0.0D));
            scene.tick(1);
            scene.damage(inside, "Laser", 0.25D * scene.size.strength());
            scene.damage(outside, "Laser beside its margin");
        });
    }

    @GameTest(template = "empty", batch = "ulf_own_size_scales")
    public static void scaleShotSizeMarginAndDamage(GameTestHelper helper) {
        atEverySize(helper, scene -> {
            double reach = scene.size.reach();
            scene.perform(UltimateLifeformSpec.SCALE_SHOT);
            scene.tick(5);
            List<UltimateScaleProjectileEntity> shots = scene.sent(UltimateScaleProjectileEntity.class);
            scene.check(shots.size() == 1, "The fifth tick shot " + shots.size() + " scales");
            if (shots.size() != 1) {
                return;
            }
            UltimateScaleProjectileEntity shot = shots.getFirst();
            scene.near(shot.getBbWidth(), 0.6D * reach, "Scale width");
            scene.near(shot.getBbHeight(), 0.4D * reach, "Scale height");
            scene.near(scene.user.getEyeY() - shot.getY(), 0.3D * scene.size.body(), "Scale height under the eyes");
            CompoundTag saved = shot.saveWithoutId(new CompoundTag());
            scene.near(reloaded(shot, saved).getBbWidth(), 0.6D * reach, "Reloaded scale width");
            saved.remove("SizeScale");
            scene.near(reloaded(shot, saved).getBbWidth(), 0.6D, "Scale width of an older save");

            Vec3 start = scene.user.position().add(0.0D, 10.0D, 0.0D);
            double side = COW_HALF_WIDTH + 0.3D * reach;
            Mob inside = scene.cow(start.add(side - 0.02D, 1.0D, 0.0D));
            Mob outside = scene.cow(start.add(-side - 0.02D, 0.5D, 0.0D));
            shot.setPos(start);
            shot.setDeltaMovement(0.0D, 2.0D, 0.0D);
            shot.tick();
            scene.damage(inside, "Scale", 5.0D * scene.size.strength());
            scene.damage(outside, "Scale beside its margin");

            scene.data.releaseHeld(scene.user);
            scene.perform(UltimateLifeformSpec.SCALE_SPLIT_SHOT);
            List<UltimateScaleProjectileEntity> split = scene.sent(UltimateScaleProjectileEntity.class);
            scene.check(split.size() == 5, "The split shot sent " + split.size() + " scales");
            for (UltimateScaleProjectileEntity scale : split) {
                scene.near(scale.getBbWidth(), 0.6D * reach, "Split scale width");
                scene.near(scale.getProjectileDamage(), 5.0D * scene.size.strength(), "Split scale damage");
            }
        });
    }

    @GameTest(template = "empty", batch = "ulf_own_size_infusions")
    public static void infusionAndProjectileCharges(GameTestHelper helper) {
        atEverySize(helper, scene -> {
            double strength = scene.size.strength();
            double reach = scene.size.reach();
            Vec3 feet = scene.user.position();
            scene.data.addHamonCharge(UltimateLifeformData.MAX_HAMON_CHARGE);
            Mob host = scene.cow(feet.add(0.0D, 0.0D, 1.5D));
            scene.aim(host);
            scene.perform(UltimateLifeformSpec.HAMON_ORGANISM_INFUSION);
            UltimateHamonCharge infused = UltimateHamonEntityCharge.get(host).getHamonCharge();
            scene.near(infused != null ? infused.getDamage() : 0.0D, 50.0D * strength, "Organism Infusion charge");
            BlockPos plant = scene.user.blockPosition().above(6);
            scene.put(plant, Blocks.MOSS_BLOCK.defaultBlockState());
            scene.aim(plant, Direction.DOWN);
            scene.perform(UltimateLifeformSpec.HAMON_PLANT_INFUSION);
            List<UltimateAreaEffectEntity> charges = scene.areas();
            scene.check(charges.size() == 1, "The plant holds " + charges.size() + " charges");
            for (UltimateAreaEffectEntity charge : charges) {
                scene.near(charge.getBlockChargeDamage(), 50.0D * strength, "Plant Infusion charge");
            }

            Vec3 sky = feet.add(0.0D, 12.0D, 0.0D);
            Mob target = scene.cow(sky.add(0.0D, 1.0D, 0.0D));
            Snowball snowball = scene.charged(new Snowball(scene.level, scene.user), sky);
            snowball.setDeltaMovement(0.0D, 1.5D, 0.0D);
            snowball.tick();
            scene.check(scene.hits(target).stream().anyMatch(hit -> Scene.close(hit, 9.0D * strength)),
                    "Snowball charge expected " + 9.0D * strength + ", got " + scene.hits(target));

            ThrownPotion bottle = new ThrownPotion(scene.level, scene.user);
            bottle.setItem(PotionContents.createItemStack(Items.SPLASH_POTION, Potions.WATER));
            scene.charged(bottle, sky.add(0.0D, 6.0D, 0.0D));
            Vec3 splash = bottle.getBoundingBox().getCenter();
            Mob middle = scene.cow(splash.add(0.0D, 0.0D, 2.0D * reach));
            Mob edge = scene.cow(splash.add(4.0D * reach - 0.1D, 0.0D, 0.0D));
            Mob outside = scene.cow(splash.add(-4.0D * reach - 0.1D, 0.0D, 0.0D));
            impact(bottle);
            scene.damage(middle, "Water bottle half way", 9.0D * strength);
            scene.check(scene.hits(edge).size() == 1, "The water bottle missed a target at its edge");
            scene.damage(outside, "Water bottle beyond its splash");

            ThrownEgg egg = scene.charged(new ThrownEgg(scene.level, scene.user), sky.add(0.0D, 12.0D, 0.0D));
            impact(egg);
            Mob chicken = scene.add(EntityType.CHICKEN, egg.position());
            UltimateHamonCharge hatched = UltimateHamonEntityCharge.get(chicken).getHamonCharge();
            scene.near(hatched != null ? hatched.getDamage() : 0.0D, 18.0D * strength, "Charge of the hatched chicken");
        });
    }

    // The user is back at the natural size when the cactus bursts, and the charge has been saved and loaded meanwhile.
    @GameTest(template = "empty", batch = "ulf_own_size_burst")
    public static void chargedCactusBurstsByTheSizeOfWhoChargedIt(GameTestHelper helper) {
        atEverySize(helper, scene -> {
            scene.burst(scene.size, false);
            scene.burst(SIZES.getFirst(), true);
        });
    }

    @GameTest(template = "empty", batch = "ulf_own_size_switches")
    public static void theConfigSwitchesOfNonStandPowersCount(GameTestHelper helper) {
        ModConfigSpec.ConfigValue<Boolean> scalePowers = bodyScaleSwitch("scaleNonStandPowers");
        ModConfigSpec.ConfigValue<Boolean> scaleDamage = bodyScaleSwitch("scaleNonStandSkillDamage");
        boolean powers = scalePowers.get();
        boolean damage = scaleDamage.get();
        Size giant = SIZES.getLast();
        List<String> wrong = new ArrayList<>();
        try {
            scaleDamage.set(false);
            try (Scene scene = new Scene(helper, giant, wrong)) {
                scene.perform(UltimateLifeformSpec.SMALL_SANDSTORM);
                scene.sandstorm("Sandstorm without scaled damage", 1.5D, 6.0D / giant.strength(), 40);
            }
            scalePowers.set(false);
            try (Scene scene = new Scene(helper, giant, wrong)) {
                scene.perform(UltimateLifeformSpec.SMALL_SANDSTORM);
                scene.sandstorm("Sandstorm of an unscaled power", 1.5D / giant.reach(), 6.0D / giant.strength(), 40);
            }
        }
        finally {
            scalePowers.set(powers);
            scaleDamage.set(damage);
        }
        helper.assertTrue(wrong.isEmpty(), wrong.size() + " wrong: " + String.join("; ", wrong));
        helper.succeed();
    }

    private static ModConfigSpec.ConfigValue<Boolean> bodyScaleSwitch(String key) {
        return JojoModConfig.COMMON_SPEC.getValues().get(List.of("standBodyScale", key));
    }

    private static void atEverySize(GameTestHelper helper, Consumer<Scene> test) {
        atSizes(helper, SIZES, test);
    }

    private static void atSizes(GameTestHelper helper, List<Size> sizes, Consumer<Scene> test) {
        List<String> wrong = new ArrayList<>();
        for (Size size : sizes) {
            try (Scene scene = new Scene(helper, size, wrong)) {
                test.accept(scene);
            }
        }
        helper.assertTrue(wrong.isEmpty(), wrong.size() + " wrong: " + String.join("; ", wrong));
        helper.succeed();
    }

    private static void impact(Projectile projectile) {
        Vec3 at = projectile.position();
        NeoForge.EVENT_BUS.post(new ProjectileImpactEvent(projectile,
                BlockHitResult.miss(at, Direction.UP, BlockPos.containing(at))));
    }

    @SuppressWarnings("unchecked")
    private static <T extends Entity> T create(T like) {
        return (T) like.getType().create(like.level());
    }

    // Not added to the level: only what the save says about its box is read.
    private static <T extends Entity> T reloaded(T saved, CompoundTag tag) {
        T entity = create(saved);
        entity.load(tag);
        if (entity instanceof UltimateAreaEffectEntity) {
            entity.tick();
        }
        return entity;
    }

    // The blast leaves fire and boiling blood in the air around it.
    private static void clearBlast(ServerLevel level, BlockPos center) {
        BlockState air = Blocks.AIR.defaultBlockState();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-10, -10, -10), center.offset(10, 10, 10))) {
            if (!level.getBlockState(pos).isAir()) {
                level.setBlock(pos, air, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
    }

    private record Hit(Entity target, float amount) {}

    // One user of one size in the air over the template's chunk. Nothing runs but the power, its move and what the
    // test ticks itself; targets stand in the same column or a few blocks from it, all in that chunk.
    private static final class Scene implements AutoCloseable {
        private static final short KEY = (short) 32_711;
        final ServerLevel level;
        final Size size;
        final ServerPlayer user;
        final PlayerPower power;
        final UltimateLifeformData data;
        final LivingComponentAction actions;
        final List<Entity> owned = new ArrayList<>();
        final List<Float> volumes = new ArrayList<>();
        private final GameTestHelper helper;
        private final List<String> wrong;
        private final List<Hit> hits = new ArrayList<>();
        private final List<Hit> pushes = new ArrayList<>();
        private final List<BlockPos> blocks = new ArrayList<>();
        private final List<Consumer<?>> listeners = new ArrayList<>();

        Scene(GameTestHelper helper, Size size, List<String> wrong) {
            this.helper = helper;
            this.size = size;
            this.wrong = wrong;
            level = helper.getLevel();
            BlockPos origin = helper.absolutePos(BlockPos.ZERO);
            ChunkPos chunk = new ChunkPos(origin);
            user = UltimateLifeformFixtures.claim(helper,
                    new FakePlayer(level, new GameProfile(UUID.randomUUID(), "UltimateSize")));
            user.moveTo(chunk.getMinBlockX() + 8.5D, origin.getY() + 40.0D, chunk.getMinBlockZ() + 4.5D, 0.0F, 0.0F);
            user.setYHeadRot(0.0F);
            user.setYBodyRot(0.0F);
            user.setNoGravity(true);
            user.setGameMode(GameType.SURVIVAL);
            helper.assertTrue(level.addFreshEntity(user), "Could not add the user");
            power = PowerClass.PLAYER_POWER.attachGet(user);
            helper.assertTrue(power.trySetPowerType(UltimateLifeformAddon.ULTIMATE_LIFEFORM.get()),
                    "Could not grant Ultimate Lifeform");
            data = power.getCurTypeData(UltimateLifeformAddon.ULTIMATE_LIFEFORM).orElseThrow();
            data.setCommandEnergy(user, UltimateLifeformData.MAX_ENERGY);
            actions = LivingComponentAction.getComponent(user);
            resize(size);
            listen(LivingIncomingDamageEvent.class, event -> hits.add(new Hit(event.getEntity(), event.getAmount())));
            listen(LivingKnockBackEvent.class, event -> pushes.add(new Hit(event.getEntity(), event.getStrength())));
            listen(PlayLevelSoundEvent.AtEntity.class, event -> {
                if (event.getEntity() == user && event.getSound().value() == ModSoundEvents.AJA_STONE_BEAM.get()) {
                    volumes.add(event.getNewVolume());
                }
            });
        }

        private <T extends Event> void listen(Class<T> type, Consumer<T> listener) {
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, type, listener);
            listeners.add(listener);
        }

        // A modifier, because the power itself brings a changed base value back to the natural size.
        void resize(Size to) {
            AttributeInstance scale = user.getAttribute(Attributes.SCALE);
            scale.addOrUpdateTransientModifier(new AttributeModifier(UltimateLifeformAddon.id("gametest_body_size"),
                    to.body() - 1.0D, AttributeModifier.Operation.ADD_VALUE));
            user.refreshDimensions();
            EntityBodyScaleApplier.tickLiving(user);
            near(user.getBbHeight(), 1.8D * to.body(), "Body height");
        }

        Mob add(EntityType<? extends Mob> type, Vec3 feet) {
            Mob mob = type.create(level);
            mob.moveTo(feet.x, feet.y, feet.z, 0.0F, 0.0F);
            mob.setNoAi(true);
            mob.setNoGravity(true);
            mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1_000.0D);
            mob.setHealth(1_000.0F);
            helper.assertTrue(level.addFreshEntity(mob), "Could not add a target");
            owned.add(mob);
            return mob;
        }

        Mob cow(Vec3 feet) {
            return add(EntityType.COW, feet);
        }

        // with the bottom of its box this far over the user's eyes
        Mob above(EntityType<? extends Mob> type, double distance) {
            return add(type, user.getEyePosition().add(0.0D, distance, 0.0D));
        }

        // with the top of its box this far inside the bottom margin of a sweep
        Mob underfoot(double depth) {
            return cow(user.position().add(0.0D, -0.125D * size.reach() + depth - COW_HEIGHT, 0.0D));
        }

        void put(BlockPos pos, BlockState state) {
            helper.assertTrue(level.getBlockState(pos).isAir(), "The place of a test block is taken: " + pos);
            level.setBlockAndUpdate(pos, state);
            blocks.add(pos);
        }

        void eyesBelow(BlockPos block, double distance) {
            user.setPos(user.getX(), block.getY() - distance - user.getEyeHeight(), user.getZ());
        }

        void aim(Entity target) {
            actions.entityAim.setTarget(new ActionTarget(target));
        }

        void aim(BlockPos target, Direction face) {
            actions.entityAim.setTarget(new ActionTarget(target, face));
        }

        private EntityActionAbility ability(UltimateLifeformSpec spec) {
            if (spec.requiredMode != null) {
                data.setPreviousMode(user, spec.requiredMode);
            }
            return (EntityActionAbility) power.getAbility(spec.id);
        }

        boolean accepts(UltimateLifeformSpec spec) {
            return ability(spec).checkSpecificConditions(power).isPositive();
        }

        // from the end of its charge, as the key's release or the press lets it go off
        void perform(UltimateLifeformSpec spec) {
            var held = user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).heldKeys;
            held.clear();
            var action = ability(spec).initActionOnAbilityUse(level, user, user, null);
            action.setPhaseStart(ActionPhase.PERFORM);
            actions.setAction(action, user, SyncType.NO_SYNC);
            if (spec.held) {
                held.put(KEY, new HeldInputEntry(KEY, 1L, PowerClass.PLAYER_POWER, action));
            }
            actions.tick();
        }

        void tick(int count) {
            for (int i = 0; i < count; i++) {
                user.tickCount++;
                power.tick();
            }
        }

        // A target of its own in front of the user, struck until the given tick of the move.
        Mob struckBy(UltimateLifeformSpec spec, int ticks) {
            Mob target = cow(user.position().add(0.0D, 0.0D, 1.2D));
            aim(target);
            perform(spec);
            tick(ticks);
            data.releaseHeld(user);
            target.discard();
            return target;
        }

        <T extends Projectile> T charged(T projectile, Vec3 at) {
            projectile.setPos(at);
            helper.assertTrue(level.addFreshEntity(projectile), "Could not add a projectile");
            owned.add(projectile);
            check(UltimateHamonProjectileCharge.hasCharge(projectile), "The projectile took no charge");
            return projectile;
        }

        double leap(double speedFactor) {
            return (1.0D + user.getAttributeValue(Attributes.MOVEMENT_SPEED) * speedFactor) * LEAP_PITCH;
        }

        List<UltimateAreaEffectEntity> areas() {
            return found(UltimateAreaEffectEntity.class, area -> area.getOwner() == user);
        }

        <T extends Projectile> List<T> sent(Class<T> type) {
            return found(type, projectile -> projectile.getOwner() == user);
        }

        private <T extends Entity> List<T> found(Class<T> type, Predicate<T> test) {
            List<T> entities = level.getEntitiesOfClass(type, user.getBoundingBox().inflate(6.0D, 48.0D, 6.0D),
                    entity -> !entity.isRemoved() && !owned.contains(entity) && test.test(entity));
            owned.addAll(entities);
            return entities;
        }

        List<Float> hits(Entity target) {
            return hits.stream().filter(hit -> hit.target() == target).map(Hit::amount).toList();
        }

        void damage(Entity target, String what, double... expected) {
            List<Float> taken = hits(target);
            boolean same = taken.size() == expected.length;
            for (int i = 0; same && i < expected.length; i++) {
                same = close(taken.get(i), expected[i]);
            }
            check(same, what + " damage expected " + Arrays.toString(expected) + ", got " + taken);
        }

        void addedDamage(Entity target, String what, int index, double expected) {
            List<Float> taken = hits(target);
            check(taken.size() == 2 && close(taken.get(index), expected),
                    what + " damage expected " + expected + " as hit " + index + " of 2, got " + taken);
        }

        void pushed(Entity target, String what, double expected) {
            List<Float> strengths = pushes.stream().filter(push -> push.target() == target).map(Hit::amount).toList();
            check(strengths.stream().anyMatch(strength -> close(strength, expected)),
                    what + " knockback expected " + expected + ", got " + strengths);
        }

        void blinded(LivingEntity target, int ticks, String what) {
            var effect = target.getEffect(MobEffects.BLINDNESS);
            int duration = effect != null ? effect.getDuration() : 0;
            check(duration == ticks, what + " blinded for " + duration + " ticks, not " + ticks);
        }

        void wave(UltimateAreaEffectEntity wave, String what, double radius, double damage) {
            near(wave.getEffectRadius(), radius * size.reach(), what + " radius");
            near(wave.getBoundingBox().getXsize(), 2.0D * radius * size.reach(), what + " diameter");
            near(wave.getBoundingBox().getYsize(), size.waveWidth(), what + " width");
            near(wave.getEffectDamage(), damage * size.strength(), what + " damage");
        }

        // the middle of a wave, around which its rings run too, is the middle of the block it was sent into
        void around(UltimateAreaEffectEntity wave, BlockPos block, String what) {
            check(wave.position().distanceTo(Vec3.atCenterOf(block)) < 1.0E-6D
                            && wave.getBoundingBox().getCenter().distanceTo(Vec3.atCenterOf(block)) < 1.0E-6D,
                    what + " runs around " + wave.position() + ", not the middle of " + block);
        }

        // the two rings of a wave into the given block, this far from the middle of it
        void rings(BlockPos block, Direction.Axis axis, Direction along, double distance, boolean far, boolean near) {
            Vec3 middle = Vec3.atCenterOf(block).add(Vec3.atLowerCornerOf(along.getNormal()).scale(distance));
            Vec3 aside = Vec3.atLowerCornerOf(
                    Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE).getNormal()).scale(0.55D);
            ring(middle.add(aside), axis, far, along, distance);
            ring(middle.subtract(aside), axis, near, along, distance);
        }

        private void ring(Vec3 at, Direction.Axis axis, boolean expected, Direction along, double distance) {
            boolean drawn = SendoRingOptions.isOnBlockFace(level, axis, at.x, at.y, at.z);
            check(drawn == expected, "The " + axis + " ring is drawn " + drawn + " " + distance + " blocks to the "
                    + along + ", at " + at);
        }

        void clearBlocks() {
            blocks.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
            blocks.clear();
        }

        // one Sendo Overdrive at the block already aimed at, up to the first tick of its first wave
        void wavedAt(Vec3 feet, String where) {
            Mob target = cow(feet);
            perform(UltimateLifeformSpec.ULTIMATE_HAMON_SENDO_OVERDRIVE);
            List<UltimateAreaEffectEntity> waves = areas();
            check(waves.size() == 1, "Sendo Overdrive started " + waves.size() + " areas with a target " + where);
            for (UltimateAreaEffectEntity wave : waves) {
                for (int i = 0; i < 4; i++) {
                    wave.tick();
                }
            }
            damage(target, "Sendo Overdrive, target " + where, 1.125D * size.strength());
        }

        void burst(Size counts, boolean olderSave) {
            String what = olderSave ? "Burst of an older save" : "Burst";
            resize(size);
            Vec3 stand = user.position();
            BlockPos pot = user.blockPosition().above(6);
            put(pot, Blocks.POTTED_CACTUS.defaultBlockState());
            data.addHamonCharge(UltimateLifeformData.MAX_HAMON_CHARGE);
            aim(pot, Direction.DOWN);
            perform(UltimateLifeformSpec.HAMON_PLANT_INFUSION);
            List<UltimateAreaEffectEntity> charges = areas();
            check(charges.size() == 1, "The potted cactus holds " + charges.size() + " charges");
            if (charges.size() != 1) {
                return;
            }
            UltimateAreaEffectEntity charge = charges.getFirst();
            resize(SIZES.getFirst());
            user.setPos(stand.add(0.0D, -20.0D, 0.0D));
            CompoundTag saved = charge.saveWithoutId(new CompoundTag());
            charge.discard();
            if (olderSave) {
                saved.remove("MoveScale");
                saved.remove("ChargeStrength");
            }
            UltimateAreaEffectEntity loaded = create(charge);
            loaded.load(saved);
            Vec3 center = Vec3.atCenterOf(pot);
            double edge = 0.5D + 4.0D * counts.reach();
            Mob middle = cow(center.add(0.0D, edge / 2.0D, 0.0D));
            Mob inside = cow(center.add(0.0D, edge - 0.05D, 0.0D));
            Mob outside = cow(center.add(0.0D, edge + 0.05D, 0.0D));
            for (int i = 0; i < 60; i++) {
                loaded.tick();
            }
            check(level.getBlockState(pot).isAir(), what + ": the charged cactus is still there");
            damage(middle, what + " half way", burstDamage(edge / 2.0D, counts));
            damage(inside, what + " at its edge", burstDamage(edge - 0.05D, counts));
            damage(outside, what + " beyond its reach");
            List.of(middle, inside, outside).forEach(Entity::discard);
            user.setPos(stand);
        }

        private static double burstDamage(double distance, Size counts) {
            double share = distance / counts.reach();
            return 0.2D * (48.0D - share * share) * counts.strength();
        }

        void sandstorm(String what, double radius, double damage, int life) {
            List<PillarmanDivineSandstormEntity> waves = sent(PillarmanDivineSandstormEntity.class);
            check(waves.size() == 1, what + " sent " + waves.size() + " waves");
            for (PillarmanDivineSandstormEntity wave : waves) {
                CompoundTag saved = wave.saveWithoutId(new CompoundTag());
                near(saved.getFloat("Radius"), radius * size.reach(), what + " radius");
                near(wave.getBbWidth(), 1.2D * radius * size.reach(), what + " collision width");
                near(saved.getFloat("Damage"), damage * size.strength(), what + " damage");
                near(wave.ticksLifespan(), life, what + " life");
            }
        }

        void tentacles(List<UltimateProjectileEntity> tentacles, int age, Size now) {
            double lowest = 0.0D;
            double widest = 0.0D;
            for (UltimateProjectileEntity tentacle : tentacles) {
                Vec3 origin = tentacle.getTentacleOrigin(1.0F);
                lowest = Math.max(lowest, user.getEyeY() - origin.y);
                widest = Math.max(widest, Math.abs(origin.x - user.getX()));
                near(tentacle.position().distanceTo(origin), age * 16.0D / 42.0D * now.reach(), "Tentacle length");
                near(tentacle.getBbWidth(), 0.35D * now.reach(), "Tentacle thickness");
            }
            near(lowest, 1.0D * now.body(), "Lowest tentacle under the eyes");
            near(widest, 0.22D * now.body(), "Outermost tentacle beside the body");
        }

        private static boolean close(double actual, double expected) {
            return Math.abs(actual - expected) <= 1.0E-3D;
        }

        void near(double actual, double expected, String what) {
            check(close(actual, expected), what + " expected " + expected + ", got " + actual);
        }

        void check(boolean right, String what) {
            if (!right) {
                wrong.add("size " + size.body() + ": " + what);
            }
        }

        @Override
        public void close() {
            listeners.forEach(NeoForge.EVENT_BUS::unregister);
            user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).heldKeys.clear();
            actions.setAction(null, SyncType.NO_SYNC);
            UltimateLifeformFixtures.sentBy(level, user).forEach(Entity::discard);
            owned.forEach(Entity::discard);
            blocks.forEach(pos -> level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
            power.setPowerType(null);
            user.discard();
        }
    }
}
