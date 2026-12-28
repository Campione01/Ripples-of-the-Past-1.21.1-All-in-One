package rotp.addons.twoh;

import java.util.List;
import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundCooldownPacket;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.NeverConsumed;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ProtectedAmmoGameTests {
    private ProtectedAmmoGameTests() {}

    @GameTest(template = "empty", batch = "twohProtectedAmmo")
    public static void b46FailedPreservationUsesTheVanillaAmmoPath(GameTestHelper helper) {
        var shooter = new TwohMockPlayer(helper);
        var bow = new ItemStack(Items.BOW);
        var marked = new ItemStack(Items.ARROW);
        marked.set(NeverConsumed.TYPE.get(), new NeverConsumed(UUID.randomUUID(), shooter.getUUID(), 0.0));
        shooter.setItemInHand(InteractionHand.MAIN_HAND, bow);
        shooter.setItemInHand(InteractionHand.OFF_HAND, marked);
        try {
            bow.getItem().releaseUsing(bow, helper.getLevel(), shooter, bow.getUseDuration(shooter) - 20);
            var arrows = shots(shooter, AbstractArrow.class);
            helper.assertTrue(arrows.size() == 1 && arrows.getFirst().pickup == AbstractArrow.Pickup.ALLOWED
                            && !NeverConsumed.isPresent(arrows.getFirst().getPickupItem())
                            && shooter.getOffhandItem().isEmpty() && !shooter.getCooldowns().isOnCooldown(Items.ARROW),
                    "Vanilla ammo consumption did not run after preservation failed");
        } finally {
            shots(shooter, AbstractArrow.class).forEach(AbstractArrow::discard);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohProtectedAmmo")
    public static void b46ProtectedBowAmmoKeepsStackAndUsesCreativePickup(GameTestHelper helper) {
        var level = helper.getLevel();
        var cooldowns = new ItemCooldownTrace(helper);
        var shooter = cooldowns.player;
        var collector = new TwohMockPlayer(helper);
        var bow = new ItemStack(Items.BOW);
        var ammo = new ItemStack(Items.ARROW);
        var mark = new NeverConsumed(UUID.randomUUID(), shooter.getUUID());
        ammo.set(NeverConsumed.TYPE.get(), mark);
        shooter.setItemInHand(InteractionHand.MAIN_HAND, bow);
        shooter.setItemInHand(InteractionHand.OFF_HAND, ammo);
        try {
            for (int shot = 1; shot <= 2; shot++) {
                bow.getItem().releaseUsing(bow, level, shooter, bow.getUseDuration(shooter) - 20);
                var arrows = shots(shooter, AbstractArrow.class);
                helper.assertTrue(arrows.size() == 1, "Expected one protected arrow on shot " + shot);
                var arrow = arrows.getFirst();
                helper.assertTrue(shooter.getOffhandItem() == ammo && ammo.getCount() == 1
                        && mark.equals(ammo.get(NeverConsumed.TYPE.get())) && !ammo.has(DataComponents.INTANGIBLE_PROJECTILE),
                        "Protected ammo stack was changed or consumed");
                helper.assertTrue(arrow.pickup == AbstractArrow.Pickup.CREATIVE_ONLY
                        && !NeverConsumed.isPresent(arrow.getPickupItem()),
                        "The fired arrow did not use vanilla CREATIVE_ONLY pickup without the grant");
                cooldowns.assertNone(Items.ARROW);

                collector.setGameMode(GameType.SURVIVAL);
                arrow.setNoPhysics(true);
                arrow.playerTouch(collector);
                helper.assertTrue(!arrow.isRemoved() && !collector.getInventory().contains(Items.ARROW.getDefaultInstance()),
                        "Survival player could collect a protected shot");
                collector.setGameMode(GameType.CREATIVE);
                helper.assertTrue(collector.hasInfiniteMaterials(), "Creative pickup control was not in creative mode");
                arrow.playerTouch(collector);
                helper.assertTrue(arrow.isRemoved() && !collector.getInventory().contains(Items.ARROW.getDefaultInstance()),
                        "Creative touch must discard the shot without creating an inventory arrow");
            }

            shooter.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.ARROW));
            bow.getItem().releaseUsing(bow, level, shooter, bow.getUseDuration(shooter) - 20);
            var normal = shots(shooter, AbstractArrow.class);
            helper.assertTrue(normal.size() == 1 && normal.getFirst().pickup == AbstractArrow.Pickup.ALLOWED
                    && shooter.getOffhandItem().isEmpty(),
                    "Ordinary arrow escaped vanilla consumption or normal pickup rules");
            cooldowns.assertNone(Items.ARROW);
        }
        finally {
            shots(shooter, AbstractArrow.class).forEach(AbstractArrow::discard);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohProtectedAmmo")
    public static void b46ExistingAmmoCooldownDoesNotBlockNativeDraw(GameTestHelper helper) {
        var cooldowns = new ItemCooldownTrace(helper);
        var shooter = cooldowns.player;
        var bow = new ItemStack(Items.BOW);
        var ammo = new ItemStack(Items.ARROW);
        ammo.set(NeverConsumed.TYPE.get(), new NeverConsumed(UUID.randomUUID(), shooter.getUUID()));
        shooter.setItemInHand(InteractionHand.MAIN_HAND, bow);
        shooter.setItemInHand(InteractionHand.OFF_HAND, ammo);
        shooter.getCooldowns().addCooldown(Items.ARROW, 40);
        try {
            bow.getItem().releaseUsing(bow, helper.getLevel(), shooter, bow.getUseDuration(shooter) - 20);
            var arrows = shots(shooter, AbstractArrow.class);
            helper.assertTrue(arrows.size() == 1 && arrows.getFirst().pickup == AbstractArrow.Pickup.CREATIVE_ONLY
                            && shooter.getOffhandItem() == ammo && ammo.getCount() == 1 && NeverConsumed.isPresent(ammo),
                    "A pre-existing arrow timer blocked the native draw or consumed protected ammo");
            helper.assertTrue(shooter.getCooldowns().getCooldownPercent(Items.ARROW, 39) > 0
                            && shooter.getCooldowns().getCooldownPercent(Items.ARROW, 40) == 0,
                    "Protected draw changed the existing arrow timer");
            cooldowns.assertPackets(new ClientboundCooldownPacket(Items.ARROW, 40));
        } finally {
            shots(shooter, AbstractArrow.class).forEach(AbstractArrow::discard);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohProtectedAmmo")
    public static void b46ProtectedCrossbowRocketKeepsStackAndSupportsMultishot(GameTestHelper helper) {
        var level = helper.getLevel();
        var cooldowns = new ItemCooldownTrace(helper);
        var shooter = cooldowns.player;
        var crossbow = new ItemStack(Items.CROSSBOW);
        var multishot = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolderOrThrow(Enchantments.MULTISHOT);
        EnchantmentHelper.updateEnchantments(crossbow, enchantments -> enchantments.set(multishot, 1));
        var ammo = new ItemStack(Items.FIREWORK_ROCKET);
        var mark = new NeverConsumed(UUID.randomUUID(), shooter.getUUID());
        ammo.set(NeverConsumed.TYPE.get(), mark);
        shooter.setItemInHand(InteractionHand.MAIN_HAND, crossbow);
        shooter.setItemInHand(InteractionHand.OFF_HAND, ammo);
        try {
            int releaseAt = crossbow.getUseDuration(shooter) - CrossbowItem.getChargeDuration(crossbow, shooter);
            crossbow.getItem().releaseUsing(crossbow, level, shooter, releaseAt + 1);
            helper.assertTrue(!CrossbowItem.isCharged(crossbow), "Protected rockets bypassed the native charge time");
            crossbow.getItem().releaseUsing(crossbow, level, shooter, releaseAt);
            helper.assertTrue(CrossbowItem.isCharged(crossbow) && shooter.getOffhandItem() == ammo && ammo.getCount() == 1
                    && mark.equals(ammo.get(NeverConsumed.TYPE.get())) && !ammo.has(DataComponents.INTANGIBLE_PROJECTILE),
                    "A full charge did not load the protected rocket while retaining its source");
            cooldowns.assertNone(Items.FIREWORK_ROCKET);
            crossbow.getItem().use(level, shooter, InteractionHand.MAIN_HAND);
            var rockets = shots(shooter, FireworkRocketEntity.class);
            helper.assertTrue(rockets.size() == 3
                    && rockets.stream().noneMatch(rocket -> NeverConsumed.isPresent(rocket.getItem()))
                    && !CrossbowItem.isCharged(crossbow), "Multishot did not launch three rockets without the grant");
            crossbow.getItem().releaseUsing(crossbow, level, shooter, releaseAt);
            helper.assertTrue(CrossbowItem.isCharged(crossbow) && shooter.getOffhandItem() == ammo && ammo.getCount() == 1
                            && mark.equals(ammo.get(NeverConsumed.TYPE.get())),
                    "Protected Multishot blocked the next full charge or consumed the rocket");
            var reloaded = crossbow.get(DataComponents.CHARGED_PROJECTILES).getItems();
            helper.assertTrue(reloaded.size() == 3 && reloaded.stream().allMatch(stack ->
                            stack.is(Items.FIREWORK_ROCKET) && !NeverConsumed.isPresent(stack)),
                    "The next charge did not hold three rockets without the grant");
            cooldowns.assertNone(Items.FIREWORK_ROCKET);
        }
        finally {
            shots(shooter, FireworkRocketEntity.class).forEach(FireworkRocketEntity::discard);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohProtectedAmmo")
    public static void b46NeverConsumedIdentitySurvivesSaveAndSync(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        var marked = new ItemStack(Items.ARROW);
        var trait = new NeverConsumed(UUID.randomUUID(), UUID.randomUUID());
        marked.set(NeverConsumed.TYPE.get(), trait);
        var another = marked.copy();
        another.set(NeverConsumed.TYPE.get(), new NeverConsumed(UUID.randomUUID(), trait.author()));
        helper.assertTrue(!ItemStack.isSameItemSameComponents(marked, another), "Separate grants can merge");

        var ops = RegistryOps.create(NbtOps.INSTANCE, registries);
        var tag = ItemStack.CODEC.encodeStart(ops, marked).getOrThrow();
        var saved = ItemStack.CODEC.parse(ops, tag).getOrThrow();
        helper.assertValueEqual(saved.get(NeverConsumed.TYPE.get()), trait, "Saved never-consumed grant");

        var wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries, ConnectionType.NEOFORGE);
        try {
            ItemStack.STREAM_CODEC.encode(wire, marked);
            var synced = ItemStack.STREAM_CODEC.decode(wire);
            helper.assertValueEqual(synced.get(NeverConsumed.TYPE.get()), trait, "Synced never-consumed grant");
        }
        finally {
            wire.release();
        }
        helper.succeed();
    }

    private static <T extends Projectile> List<T> shots(TwohMockPlayer shooter, Class<T> type) {
        return shooter.serverLevel().getEntitiesOfClass(type, shooter.getBoundingBox().inflate(4),
                projectile -> projectile.getOwner() == shooter);
    }
}
