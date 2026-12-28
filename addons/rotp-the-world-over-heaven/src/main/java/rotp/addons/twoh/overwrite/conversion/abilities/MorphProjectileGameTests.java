package rotp.addons.twoh.overwrite.conversion.abilities;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import com.google.gson.JsonObject;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.DragonFireball;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.entity.projectile.LlamaSpit;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraft.world.entity.projectile.windcharge.WindCharge;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder("rotp_twoh")
@PrefixGameTestTemplate(false)
public final class MorphProjectileGameTests {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 EAST = new Vec3(1, 0, 0);

    private MorphProjectileGameTests() {}

    @GameTest(template = "empty")
    public static void morphBlazeVolleyRetainsNativeOwnerAndCadence(GameTestHelper helper) {
        ServerPlayer player = morphAimed(helper, EntityType.BLAZE, UP);
        long castTick = helper.getLevel().getGameTime();
        List<Long> shotTicks = new ArrayList<>();
        List<SmallFireball> fireballs = new ArrayList<>();
        List<Vec3> trajectories = new ArrayList<>();
        Vec3 eye = player.getEyePosition();
        Consumer<EntityJoinLevelEvent> onJoin = event -> {
            if (event.getLevel() == helper.getLevel() && event.getEntity() instanceof SmallFireball shot
                    && shot.position().distanceToSqr(eye) < 9.0) {
                shotTicks.add(helper.getLevel().getGameTime() - castTick);
                fireballs.add(shot);
                trajectories.add(shot.getDeltaMovement());
            }
        };
        NeoForge.EVENT_BUS.addListener(onJoin);
        try {
            helper.assertTrue(MorphAbilityService.cast(player, 0), "Blaze could not cast its fireball burst");
            helper.runAfterDelay(14, () -> {
                try {
                    helper.assertValueEqual(shotTicks, List.of(0L, 6L, 12L), "Blaze fireball spawn ticks");
                    for (SmallFireball fireball : fireballs) {
                        assertOwner(helper, fireball, player, "Blaze fireball");
                    }
                    helper.assertTrue(trajectories.stream().distinct().count() > 1,
                            "Blaze fireballs did not receive independent spread");
                } finally {
                    NeoForge.EVENT_BUS.unregister(onJoin);
                    fireballs.forEach(Projectile::discard);
                }
                helper.succeed();
            });
        } catch (RuntimeException failure) {
            NeoForge.EVENT_BUS.unregister(onJoin);
            fireballs.forEach(Projectile::discard);
            throw failure;
        }
    }

    @GameTest(template = "empty")
    public static void morphGhastUsesNativeLargeFireball(GameTestHelper helper) {
        ServerPlayer player = morphAimed(helper, EntityType.GHAST, UP);
        helper.assertTrue(MorphAbilityService.cast(player, 0), "Ghast could not cast its large fireball");
        LargeFireball fireball = onlyProjectile(helper, player, LargeFireball.class);
        try {
            assertOwner(helper, fireball, player, "Ghast fireball");
            helper.assertValueEqual(fireball.saveWithoutId(new CompoundTag()).getByte("ExplosionPower"), (byte) 1,
                    "Ghast fireball explosion power");
            double muzzleOffset = fireball.getY() - player.getEyeY();
            helper.assertTrue(muzzleOffset >= 1.0 && muzzleOffset <= 2.0,
                    "Ghast fireball did not spawn ahead of its owner");
        } finally {
            fireball.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void morphGhastCannotSpawnFireballBeyondWall(GameTestHelper helper) {
        ServerPlayer player = morphAimed(helper, EntityType.GHAST, EAST);
        player.setPos(Math.floor(player.getX()) + 0.9, player.getY(), player.getZ());
        BlockPos wall = BlockPos.containing(player.getEyePosition()).east();
        var previous = helper.getLevel().getBlockState(wall);
        helper.getLevel().setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        try {
            helper.assertFalse(MorphAbilityService.cast(player, 0), "Ghast fired through an intervening wall");
            helper.assertTrue(projectiles(helper, player, LargeFireball.class).isEmpty(),
                    "A large fireball appeared beyond the wall");
        } finally {
            helper.getLevel().setBlockAndUpdate(wall, previous);
            projectiles(helper, player, LargeFireball.class).forEach(Projectile::discard);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void morphWitherUsesDangerousSkullBelowFivePercent(GameTestHelper helper) {
        assertWitherSkull(helper, 4640L, true);
    }

    @GameTest(template = "empty")
    public static void morphWitherUsesRegularSkullAboveFivePercent(GameTestHelper helper) {
        assertWitherSkull(helper, 4608L, false);
    }

    @GameTest(template = "empty")
    public static void morphSnowGolemShootsOwnedNativeSnowball(GameTestHelper helper) {
        assertLaunched(helper, EntityType.SNOW_GOLEM, Snowball.class, 1.6, "Snow golem snowball");
    }

    @GameTest(template = "empty")
    public static void morphLlamaShootsOwnedNativeSpit(GameTestHelper helper) {
        assertLaunched(helper, EntityType.LLAMA, LlamaSpit.class, 1.5, "Llama spit");
    }

    @GameTest(template = "empty")
    public static void morphTraderLlamaShootsOwnedNativeSpit(GameTestHelper helper) {
        assertLaunched(helper, EntityType.TRADER_LLAMA, LlamaSpit.class, 1.5, "Trader llama spit");
    }

    @GameTest(template = "empty")
    public static void morphBreezeShootsOwnedPlayerWindCharge(GameTestHelper helper) {
        assertLaunched(helper, EntityType.BREEZE, WindCharge.class, 1.5, "Breeze wind charge");
    }

    @GameTest(template = "empty")
    public static void morphWitchThrowsSlownessAtDistantTarget(GameTestHelper helper) {
        assertWitchPotion(helper, 9.0, null, Potions.SLOWNESS);
    }

    @GameTest(template = "empty")
    public static void morphWitchThrowsPoisonAtHealthyTarget(GameTestHelper helper) {
        assertWitchPotion(helper, 9.0, new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100), Potions.POISON);
    }

    @GameTest(template = "empty")
    public static void morphWitchCanThrowWeaknessAtCloseTarget(GameTestHelper helper) {
        assertWitchPotion(helper, 2.5, new MobEffectInstance(MobEffects.POISON, 100), Potions.WEAKNESS);
    }

    @GameTest(template = "empty")
    public static void morphWitchThrowsHarmingWithNoTarget(GameTestHelper helper) {
        ServerPlayer player = morphAimed(helper, EntityType.WITCH, UP);
        player.setHealth(player.getMaxHealth() * 0.5F);
        assertPotion(helper, player, Potions.HARMING);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void morphWitchHealsSelfBelowHalfHealth(GameTestHelper helper) {
        ServerPlayer player = morphAimed(helper, EntityType.WITCH, UP);
        float health = player.getMaxHealth() * 0.5F - 1;
        player.setHealth(health);
        helper.assertTrue(MorphAbilityService.cast(player, 0), "Witch could not cast its self healing");
        helper.assertValueEqual(player.getHealth(), health + 4.0F, "Witch instant health");
        helper.assertTrue(projectiles(helper, player, ThrownPotion.class).isEmpty(),
                "Witch launched a projectile during its self heal");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "m4ProjectileSkeleton")
    public static void morphSkeletonArrowHasPlayerDamageAndCannotBePickedUp(GameTestHelper helper) {
        assertArrow(helper, EntityType.SKELETON, null, 0);
    }

    @GameTest(template = "empty", batch = "m4ProjectileStray")
    public static void morphStrayArrowAppliesNativeSlowness(GameTestHelper helper) {
        assertArrow(helper, EntityType.STRAY, MobEffects.MOVEMENT_SLOWDOWN, 600);
    }

    @GameTest(template = "empty", batch = "m4ProjectileBogged")
    public static void morphBoggedArrowAppliesNativePoison(GameTestHelper helper) {
        assertArrow(helper, EntityType.BOGGED, MobEffects.POISON, 100);
    }

    @GameTest(template = "empty", batch = "m4ProjectileShulker")
    public static void morphShulkerNeedsVisibleEligibleCrosshairTarget(GameTestHelper helper) {
        ServerPlayer player = morphAimed(helper, EntityType.SHULKER, UP);
        player.setPos(player.position().add(0, 8, 0));
        helper.assertFalse(MorphAbilityService.cast(player, 0), "Shulker bullet accepted no target");
        assertShulkerReady(helper, player);

        Cow target = targetAt(helper, player.position().add(18, 0, 0));
        try {
            MorphAbilityFixtures.aim(player, target.getBoundingBox().getCenter());
            helper.assertFalse(MorphAbilityService.cast(player, 0), "Shulker bullet targeted beyond sixteen blocks");
            assertShulkerReady(helper, player);

            target.setPos(player.position().add(4, 0, 0));
            Vec3 crosshair = target.getBoundingBox().getCenter();
            MorphAbilityFixtures.aim(player, crosshair);
            target.setInvulnerable(true);
            helper.assertFalse(MorphAbilityService.cast(player, 0), "Shulker bullet accepted an invulnerable target");
            target.setInvulnerable(false);
            assertShulkerReady(helper, player);

            BlockPos wall = BlockPos.containing(player.getEyePosition().lerp(crosshair, 0.5));
            var previous = helper.getLevel().getBlockState(wall);
            helper.getLevel().setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            try {
                helper.assertFalse(MorphAbilityService.cast(player, 0), "Shulker bullet targeted through a wall");
                assertShulkerReady(helper, player);
            } finally {
                helper.getLevel().setBlockAndUpdate(wall, previous);
            }

            helper.assertTrue(MorphAbilityService.cast(player, 0), "Shulker refused the visible crosshair target");
            ShulkerBullet bullet = onlyProjectile(helper, player, ShulkerBullet.class);
            assertOwner(helper, bullet, player, "Shulker bullet");
            var saved = bullet.saveWithoutId(new CompoundTag());
            helper.assertTrue(saved.hasUUID("Target") && saved.getUUID("Target").equals(target.getUUID()),
                    "Shulker bullet lost its native homing target");
            helper.assertTrue(MorphAbilityService.snapshot(player).primary().remainingTicks() > 0,
                    "The successful Shulker cast did not start a cooldown");
        } finally {
            target.discard();
            projectiles(helper, player, ShulkerBullet.class).forEach(Projectile::discard);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "m4ProjectileShulkerPart")
    public static void morphShulkerBulletReleasesDiscardedDragonPart(GameTestHelper helper) {
        var player = MorphAbilityFixtures.morph(helper, EntityType.SHULKER, new BlockPos(1, 12, 1));
        var level = helper.getLevel();
        var dragon = EntityType.ENDER_DRAGON.create(level);
        helper.assertTrue(dragon != null, "Could not create the dragon");
        dragon.removeFreeWill();
        dragon.setPos(player.position().add(0, 8, 0));
        var wire = new FriendlyByteBuf(Unpooled.buffer());
        try {
            helper.assertTrue(level.addFreshEntity(dragon), "Could not spawn the dragon");
            for (var part : dragon.getSubEntities()) part.setPos(dragon.position());
            dragon.head.setPos(player.getEyePosition().add(6, -0.5, 0));
            MorphAbilityFixtures.aim(player, dragon.head.getBoundingBox().getCenter());
            var codec = ActionTarget.STREAM_CODEC_UNRESOLVED_ENTITY_ID;
            codec.encode(wire, new ActionTarget(dragon.head));
            LivingComponentAction.getComponent(player).entityAim.setTargetFromClient(codec.decode(wire), level);

            helper.assertTrue(MorphAbilityService.cast(player, 0), "Shulker ignored the exposed dragon head");
            ShulkerBullet bullet = onlyProjectile(helper, player, ShulkerBullet.class);
            assertOwner(helper, bullet, player, "Shulker bullet");
            bullet.tick();
            var saved = bullet.saveWithoutId(new CompoundTag());
            helper.assertTrue(!bullet.isRemoved() && saved.hasUUID("Target")
                            && saved.getUUID("Target").equals(dragon.head.getUUID()),
                    "Shulker bullet did not track the live dragon head");

            dragon.discard();
            bullet.tick();
            helper.assertTrue(bullet.isRemoved(), "Shulker bullet kept steering toward a discarded dragon part");
        } finally {
            wire.release();
            dragon.discard();
            projectiles(helper, player, ShulkerBullet.class).forEach(Projectile::discard);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "m4ProjectileOptInDragon")
    public static void morphOptInDragonFireballUsesNativePlayerOwner(GameTestHelper helper) {
        ServerPlayer player = morphAimed(helper, EntityType.BLAZE, UP);
        var parameters = new JsonObject();
        parameters.addProperty("projectile", "minecraft:dragon_fireball");
        var spec = new MorphAbilitySpec(MorphAbilitySpec.Type.SHOOT_PROJECTILE, 0, 20, parameters);
        var context = new MorphAbilityContext(player, MorphAbilityService.activeForm(player), spec, false);
        try (var scope = context.openScope()) {
            helper.assertTrue(MorphProjectiles.cast(context, spec), "Optional dragon fireball cast failed");
            DragonFireball fireball = onlyProjectile(helper, player, DragonFireball.class);
            try {
                assertOwner(helper, fireball, player, "Dragon fireball");
            } finally {
                fireball.discard();
            }
        }
        helper.succeed();
    }

    private static void assertArrow(GameTestHelper helper, EntityType<?> form, Holder<MobEffect> status, int ticks) {
        ServerPlayer player = morphAimed(helper, form, UP);
        helper.assertTrue(MorphAbilityService.cast(player, 0), "Morph arrow cast failed for " + form);
        Arrow arrow = onlyProjectile(helper, player, Arrow.class);
        try {
            assertOwner(helper, arrow, player, "Morph arrow");
            helper.assertValueEqual(arrow.pickup, AbstractArrow.Pickup.DISALLOWED, "Morph arrow pickup policy");
            helper.assertTrue(arrow.getPickupItem().is(status == null ? Items.ARROW : Items.TIPPED_ARROW),
                    "Morph arrow used the wrong native ammunition");
            Vec3 velocity = arrow.getDeltaMovement();
            helper.assertTrue(Math.abs(velocity.length() - 1.6) < 0.0001 && velocity.normalize().dot(UP) > 0.999,
                    "Morph arrow did not launch along the aim at its configured speed");

            Cow target = targetAt(helper, player.position().add(0, 8, 0));
            try {
                arrow.hitTargetOrDeflectSelf(new EntityHitResult(target));
                var damage = target.getLastDamageSource();
                helper.assertTrue(damage != null && damage.getEntity() == player && damage.getDirectEntity() == arrow,
                        "Morph arrow impact lost the player damage source");
                if (status == null) {
                    helper.assertTrue(target.getActiveEffects().isEmpty(), "Skeleton arrow applied an unexpected effect");
                } else {
                    MobEffectInstance applied = target.getEffect(status);
                    helper.assertTrue(applied != null && applied.getAmplifier() == 0, "Morph arrow effect was missing or amplified");
                    helper.assertValueEqual(applied.getDuration(), ticks, "Morph arrow effect duration");
                }
            } finally {
                target.discard();
            }
        } finally {
            arrow.discard();
        }
        helper.succeed();
    }

    private static Cow targetAt(GameTestHelper helper, Vec3 position) {
        Cow target = EntityType.COW.create(helper.getLevel());
        helper.assertTrue(target != null, "Could not create the projectile target");
        target.setPos(position);
        target.removeFreeWill();
        target.setNoGravity(true);
        helper.assertTrue(helper.getLevel().addFreshEntity(target), "Could not spawn the projectile target");
        return target;
    }

    private static void assertShulkerReady(GameTestHelper helper, ServerPlayer player) {
        var slot = MorphAbilityService.snapshot(player).primary();
        helper.assertTrue(slot != null && slot.remainingTicks() == 0, "A refused Shulker cast started a cooldown");
        helper.assertTrue(projectiles(helper, player, ShulkerBullet.class).isEmpty(),
                "A refused Shulker cast spawned a bullet");
    }

    private static void assertWitherSkull(GameTestHelper helper, long seed, boolean dangerous) {
        ServerPlayer player = morphAimed(helper, EntityType.WITHER, UP);
        player.getRandom().setSeed(seed);
        helper.assertTrue(MorphAbilityService.cast(player, 0), "Wither could not cast its skull");
        WitherSkull skull = onlyProjectile(helper, player, WitherSkull.class);
        try {
            assertOwner(helper, skull, player, "Wither skull");
            helper.assertValueEqual(skull.isDangerous(), dangerous, "Wither skull blue state");
        } finally {
            skull.discard();
        }
        helper.succeed();
    }

    private static <T extends Projectile> void assertLaunched(GameTestHelper helper, EntityType<?> form,
            Class<T> type, double speed, String name) {
        ServerPlayer player = morphAimed(helper, form, UP);
        helper.assertTrue(MorphAbilityService.cast(player, 0), name + " cast failed");
        T projectile = onlyProjectile(helper, player, type);
        try {
            assertOwner(helper, projectile, player, name);
            Vec3 velocity = projectile.getDeltaMovement();
            helper.assertTrue(Math.abs(velocity.length() - speed) < 0.0001 && velocity.normalize().dot(UP) > 0.999,
                    name + " did not launch along the aim at its configured speed");
        } finally {
            projectile.discard();
        }
        helper.succeed();
    }

    private static void assertWitchPotion(GameTestHelper helper, double distance, MobEffectInstance existingEffect,
            Holder<Potion> potion) {
        ServerPlayer player = morphAimed(helper, EntityType.WITCH, EAST);
        player.setPos(player.getX(), player.getY() + 8.0, player.getZ());
        var target = EntityType.COW.create(helper.getLevel());
        helper.assertTrue(target != null, "Could not create the Witch's target");
        target.setPos(player.getX() + distance, player.getY(), player.getZ());
        target.removeFreeWill();
        target.setNoGravity(true);
        if (existingEffect != null) {
            target.addEffect(existingEffect);
        }
        helper.assertTrue(helper.getLevel().addFreshEntity(target), "Could not spawn the Witch's target");
        try {
            MorphAbilityFixtures.aim(player, target.getBoundingBox().getCenter());
            player.getRandom().setSeed(4096L);
            assertPotion(helper, player, potion);
        } finally {
            target.discard();
        }
        helper.succeed();
    }

    private static void assertPotion(GameTestHelper helper, ServerPlayer player, Holder<Potion> potion) {
        helper.assertTrue(MorphAbilityService.cast(player, 0), "Witch could not cast its splash potion");
        ThrownPotion projectile = onlyProjectile(helper, player, ThrownPotion.class);
        try {
            assertOwner(helper, projectile, player, "Witch splash potion");
            PotionContents contents = projectile.getItem().get(DataComponents.POTION_CONTENTS);
            helper.assertTrue(projectile.getItem().is(Items.SPLASH_POTION) && contents != null && contents.is(potion),
                    "Witch splash potion did not contain " + potion.getRegisteredName());
        } finally {
            projectile.discard();
        }
    }

    private static ServerPlayer morphAimed(GameTestHelper helper, EntityType<?> form, Vec3 direction) {
        ServerPlayer player = MorphAbilityFixtures.morph(helper, form);
        MorphAbilityFixtures.aim(player, player.getEyePosition().add(direction));
        return player;
    }

    private static void assertOwner(GameTestHelper helper, Projectile projectile, ServerPlayer player, String name) {
        helper.assertTrue(projectile.getOwner() == player && projectile.ownedBy(player),
                name + " lost the transformed player's native owner");
    }

    private static <T extends Projectile> T onlyProjectile(GameTestHelper helper, ServerPlayer player, Class<T> type) {
        List<T> projectiles = projectiles(helper, player, type);
        helper.assertValueEqual(projectiles.size(), 1, type.getSimpleName() + " count");
        return projectiles.getFirst();
    }

    private static <T extends Projectile> List<T> projectiles(GameTestHelper helper, ServerPlayer player, Class<T> type) {
        Vec3 eye = player.getEyePosition();
        return helper.getLevel().getEntitiesOfClass(type, new AABB(eye, eye).inflate(2.5));
    }
}
