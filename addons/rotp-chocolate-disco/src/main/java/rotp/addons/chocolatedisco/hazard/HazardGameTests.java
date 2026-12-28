package rotp.addons.chocolatedisco.hazard;

import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static net.minecraft.world.InteractionHand.OFF_HAND;
import static rotp.addons.chocolatedisco.ChocolateDiscoAddon.MOD_ID;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class HazardGameTests {
    private static final BlockPos EXIT = new BlockPos(6, 5, 6);

    private HazardGameTests() {}

    @GameTest(templateNamespace = MOD_ID, template = "empty", timeoutTicks = 20)
    public static void nailsStrikeThreeTimesWithPartialArmorPiercing(GameTestHelper test) {
        var user = test.spawnWithNoFreeWill(EntityType.PIG, 2, 2, 2);
        user.setNoGravity(true);
        user.setItemInHand(MAIN_HAND, new ItemStack(Items.IRON_NUGGET, 2));
        user.setItemInHand(OFF_HAND, new ItemStack(Items.SNOWBALL));
        var bare = test.spawnWithNoFreeWill(EntityType.COW, EXIT.below(3));
        var armored = test.spawnWithNoFreeWill(EntityType.COW, EXIT.below(3).east(3));
        armored.getAttribute(Attributes.ARMOR).setBaseValue(10);
        for (var target : List.of(bare, armored)) {
            target.setNoGravity(true);
            target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(30);
            target.setHealth(30);
            Vec3 at = target.position().add(0, 3, 0);
            test.assertTrue(HazardDrop.drop(test.getLevel(), user, at), "Nugget drop failed");
            List<IronNail> nails = nearby(test, IronNail.class, at);
            test.assertTrue(nails.size() == 3, "A nugget must produce exactly three nails");
            for (IronNail nail : nails) {
                checkWarped(test, nail, at);
                test.assertTrue(nail.getOwner() == user && !nail.standDamage()
                        && nail.getDeltaMovement().y < -1.2, "Nail was not a fast physical projectile");
            }
        }
        test.assertTrue(user.getMainHandItem().isEmpty() && user.getOffhandItem().is(Items.SNOWBALL),
                "The two bursts must use exactly two main-hand nuggets");
        test.runAfterDelay(4, () -> {
            test.assertTrue(Math.abs(bare.getHealth() - 19.5F) < 0.01F, "Expected three unarmored 3.5 hits");
            // Ten armor and no toughness absorb 33% of a 3.5 hit. A nail recovers one quarter of that loss.
            float expected = 30 - 3 * 3.5F * (1 - 0.33F * 0.75F);
            test.assertTrue(Math.abs(armored.getHealth() - expected) < 0.01F,
                    "Expected 25% armor piercing, got health " + armored.getHealth());
            var source = bare.getLastDamageSource();
            test.assertTrue(source != null && source.getDirectEntity() instanceof IronNail
                    && source.getEntity() == user, "Nail lost its physical source or shooter");
            test.succeed();
        });
    }

    @GameTest(templateNamespace = MOD_ID, template = "empty", timeoutTicks = 20)
    public static void rejectedBurstLeavesNeitherSpentAmmoNorStrayNails(GameTestHelper test) {
        var user = test.makeMockPlayer(GameType.SURVIVAL);
        Vec3 at = exit(test);
        user.setItemInHand(MAIN_HAND, new ItemStack(Items.STICK));
        test.assertTrue(!HazardDrop.canDrop(user) && !HazardDrop.drop(test.getLevel(), user, at),
                "An unsupported hand must not produce a hazard");
        user.setItemInHand(OFF_HAND, new ItemStack(Items.IRON_NUGGET, 2));
        AtomicInteger joins = new AtomicInteger();
        Consumer<EntityJoinLevelEvent> denySecond = event -> {
            if (event.getEntity() instanceof IronNail nail && nail.getOwner() == user
                    && joins.incrementAndGet() == 2) event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, false, EntityJoinLevelEvent.class, denySecond);
        try {
            test.assertTrue(!HazardDrop.drop(test.getLevel(), user, at) && joins.get() == 2,
                    "A vetoed second nail must cancel the burst");
        } finally {
            NeoForge.EVENT_BUS.unregister(denySecond);
        }
        test.assertTrue(user.getOffhandItem().getCount() == 2 && nearby(test, IronNail.class, at).isEmpty(),
                "Cancelled burst spent a nugget or left a live first nail");
        test.succeed();
    }

    @GameTest(templateNamespace = MOD_ID, template = "empty", timeoutTicks = 20)
    public static void offhandDropsKeepProjectileTypeAndContents(GameTestHelper test) {
        Player user = test.makeMockPlayer(GameType.SURVIVAL);
        user.setItemInHand(MAIN_HAND, new ItemStack(Items.STICK));
        checkThrow(test, user, new ItemStack(Items.ARROW), EntityType.ARROW);
        checkThrow(test, user, new ItemStack(Items.SPECTRAL_ARROW), EntityType.SPECTRAL_ARROW);
        checkThrow(test, user, PotionContents.createItemStack(Items.TIPPED_ARROW, Potions.POISON), EntityType.ARROW);
        checkThrow(test, user, PotionContents.createItemStack(Items.SPLASH_POTION, Potions.HARMING), EntityType.POTION);
        checkThrow(test, user, PotionContents.createItemStack(Items.LINGERING_POTION, Potions.POISON), EntityType.POTION);
        checkThrow(test, user, new ItemStack(Items.FIRE_CHARGE), EntityType.SMALL_FIREBALL);
        checkThrow(test, user, new ItemStack(Items.SNOWBALL), EntityType.SNOWBALL);
        user.getAbilities().instabuild = true;
        checkThrow(test, user, new ItemStack(Items.ARROW), EntityType.ARROW);
        test.succeed();
    }

    private static void checkThrow(GameTestHelper test, Player user, ItemStack ammo, EntityType<?> type) {
        Vec3 at = exit(test);
        user.setItemInHand(OFF_HAND, ammo.copy());
        test.assertTrue(HazardDrop.canDrop(user) && HazardDrop.drop(test.getLevel(), user, at),
                "Rejected offhand " + ammo);
        var shots = nearby(test, Projectile.class, at);
        test.assertTrue(shots.size() == 1, "Expected a single " + type);
        Projectile shot = shots.getFirst();
        try {
            checkWarped(test, shot, at);
            test.assertTrue(shot.getType() == type && shot.getOwner() == user, "Wrong projectile or owner for " + ammo);
            ItemStack carried = shot instanceof AbstractArrow arrow ? arrow.getPickupItem() : ((ItemSupplier) shot).getItem();
            test.assertTrue(ItemStack.isSameItemSameComponents(carried, ammo), "Lost item components for " + ammo);
            test.assertTrue(user.getMainHandItem().is(Items.STICK)
                    && user.getOffhandItem().getCount() == (user.hasInfiniteMaterials() ? 1 : 0),
                    "Consumed wrong hand or charged Creative for " + ammo);
            if (shot instanceof AbstractArrow arrow) {
                test.assertTrue(arrow.pickup == (user.hasInfiniteMaterials()
                        ? AbstractArrow.Pickup.CREATIVE_ONLY : AbstractArrow.Pickup.ALLOWED), "Wrong pickup permission");
            }
        } finally {
            shot.discard();
        }
    }

    @GameTest(templateNamespace = MOD_ID, template = "empty", timeoutTicks = 20)
    public static void primedTntAndAnvilsDropWithoutReplacingTerrain(GameTestHelper test) {
        var level = test.getLevel();
        var user = test.makeMockPlayer(GameType.SURVIVAL);
        Vec3 at = exit(test);
        user.setItemInHand(MAIN_HAND, new ItemStack(Items.TNT, 2));
        test.assertTrue(HazardDrop.drop(level, user, at), "TNT drop failed");
        var charges = nearby(test, PrimedTnt.class, at);
        try {
            test.assertTrue(charges.size() == 1 && user.getMainHandItem().getCount() == 1, "Expected one primed TNT");
            PrimedTnt tnt = charges.getFirst();
            checkWarped(test, tnt, at);
            test.assertTrue(tnt.getOwner() == user && tnt.getFuse() == 80, "Missing owner or fresh fuse");
        } finally {
            charges.forEach(Entity::discard);
        }
        for (var item : List.of(Items.ANVIL, Items.CHIPPED_ANVIL, Items.DAMAGED_ANVIL)) {
            user.setItemInHand(MAIN_HAND, new ItemStack(item));
            test.assertTrue(HazardDrop.drop(level, user, at), "Anvil drop failed");
            var anvils = nearby(test, FallingBlockEntity.class, at);
            try {
                test.assertTrue(anvils.size() == 1 && user.getMainHandItem().isEmpty(), "Expected one falling anvil");
                var anvil = anvils.getFirst();
                checkWarped(test, anvil, at);
                test.assertTrue(anvil.getBlockState().is(((BlockItem) item).getBlock()), "Changed anvil wear");
            } finally {
                anvils.forEach(Entity::discard);
            }
        }
        test.setBlock(EXIT, Blocks.STONE);
        user.setItemInHand(MAIN_HAND, new ItemStack(Items.ANVIL));
        test.assertTrue(!HazardDrop.drop(level, user, at) && user.getMainHandItem().is(Items.ANVIL)
                && test.getBlockState(EXIT).is(Blocks.STONE), "A blocked exit consumed or replaced a block");
        test.succeed();
    }

    @GameTest(templateNamespace = MOD_ID, template = "empty", timeoutTicks = 20)
    public static void liquidDropsExchangeTheRightBucketOnlyOnSuccess(GameTestHelper test) {
        Player user = test.makeMockPlayer(GameType.SURVIVAL);
        var level = test.getLevel();
        Vec3 at = exit(test);
        for (var item : List.of(Items.WATER_BUCKET, Items.LAVA_BUCKET)) {
            user.setItemInHand(OFF_HAND, new ItemStack(item));
            test.setBlock(EXIT, Blocks.STONE);
            test.assertTrue(!HazardDrop.drop(level, user, at) && user.getOffhandItem().is(item)
                    && test.getBlockState(EXIT).is(Blocks.STONE), "A blocked pour changed the bucket or terrain");
            test.setBlock(EXIT, Blocks.AIR);
            try {
                test.assertTrue(HazardDrop.drop(level, user, at) && user.getOffhandItem().is(Items.BUCKET)
                        && test.getBlockState(EXIT).is(item == Items.WATER_BUCKET ? Blocks.WATER : Blocks.LAVA),
                        "Failed to pour " + item + " above the selected cell");
            } finally {
                test.setBlock(EXIT, Blocks.AIR);
            }
        }
        test.succeed();
    }

    private static Vec3 exit(GameTestHelper test) {
        return Vec3.atBottomCenterOf(test.absolutePos(EXIT));
    }

    private static <T extends Entity> List<T> nearby(GameTestHelper test, Class<T> type, Vec3 at) {
        return test.getLevel().getEntitiesOfClass(type, AABB.ofSize(at, 1, 1, 1), e -> !e.isRemoved());
    }

    private static void checkWarped(GameTestHelper test, Entity entity, Vec3 at) {
        Vec3 motion = entity.getDeltaMovement();
        test.assertTrue(entity.position().distanceToSqr(at) < 0.05
                && motion.y < 0 && motion.horizontalDistanceSqr() < 1.0E-8
                && entity.getPersistentData().getBoolean("rotp_chocolatedisco:redirected"),
                "Wrong exit, direction, or recapture guard on " + entity.getType());
    }
}
