package rotp.addons.bnrwk;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.bnrwk.BnrwkAbility.Move;
import rotp.addons.bnrwk.entity.BnrwkStandEntity;
import rotp.addons.bnrwk.entity.ClockBombEntity;
import rotp.addons.bnrwk.network.UseKeyTracker;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerSkillUnlocks;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.ElementTags;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityUsageGroup;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.util.objects_mc.ContainerSlotInput;

@GameTestHolder(BnrwkAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BnrwkGameTests {
    private static final short KEY = 1;
    static final PowerSkillUnlocks.Owner UNLOCKS = PowerSkillUnlocks.register(BnrwkAddon.id("gametest"));

    private static final TagKey<Item> STAND_PROOF = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));
    private static final ResourceLocation TEST_PART = BnrwkAddon.id("stand_proof_test_part");

    private BnrwkGameTests() {}

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, timeoutTicks = 40)
    public static void bothClockPinSourcesAreExplosions(GameTestHelper helper) {
        Scene scene = new Scene(helper, 18);
        var playerHit = BombUtil.playerDamageSource(scene.level, scene.user);
        var standHit = BombUtil.createDamageSource(scene.level, scene.user);
        scene.check(playerHit.is(BombUtil.BOMB_DAMAGE) && playerHit.getDirectEntity() == scene.user,
                "The player pin hit lost its custom damage type or direct source");
        scene.check(standHit.is(BombUtil.STAND_BOMB_DAMAGE) && standHit.getDirectEntity() == scene.stand,
                "The manifested pin hit must use its Stand damage type, not the vanilla fallback");
        for (var hit : List.of(playerHit, standHit)) {
            scene.check(hit.getEntity() == scene.user && hit.is(DamageTypeTags.IS_EXPLOSION)
                            && hit.is(ElementTags.damage(Element.EXPLOSION)) && hit.is(DamageTypeTags.PANIC_CAUSES),
                    "Clock pin damage lacks blast, panic or owner attribution: " + hit);
        }
        helper.succeed();
    }

    @EventBusSubscriber(modid = BnrwkAddon.MOD_ID)
    public static final class StandProofFixtureRegistration {
        @SubscribeEvent
        public static void registerFixture(RegisterEvent event) {
            if (Boolean.getBoolean("neoforge.gameTestServer")) {
                event.register(Registries.ITEM, items -> items.register(TEST_PART, new Item(new Item.Properties().stacksTo(1))));
            }
        }
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, timeoutTicks = 40)
    public static void plantBombPinsTheTouchedCow(GameTestHelper helper) {
        Scene scene = new Scene(helper, 30);
        scene.check(scene.power.getAbility(Move.PLANT_BOMB.id) != null && scene.power.getAbility(BnrwkAddon.PUNCH) != null
                && scene.power.getAbility(BnrwkAddon.BLOCK) != null, "Registered moveset lacks the donor's abilities");
        for (int i = 0; i < BombUtil.MAX_PLANTED_BOMBS; i++) {
            scene.pin(scene.origin.add(-4, 1, i), 1, 1, 100);
        }
        scene.refuse(Move.PLANT_BOMB, "Plant Bomb at the pin cap");
        scene.pins().forEach(Entity::discard);
        Cow cow = scene.cow(0, 0, 2);
        // the donor touches from the Stand's eye along the user's look: aim that ray at the cow
        scene.user.lookAt(EntityAnchorArgument.Anchor.EYES, cow.getBoundingBox().getCenter()
                .add(scene.user.getEyePosition().subtract(scene.stand.getEyePosition())));
        float stamina = scene.power.getStamina();
        scene.press(Move.PLANT_BOMB);
        helper.runAfterDelay(2, () -> {
            List<ClockBombEntity> pins = scene.pins();
            BombUtil.Touch touch = BombUtil.touch(scene.level, scene.user, scene.stand.getEyePosition(1.0F),
                    scene.user.getViewVector(1.0F), BnrwkAbility.PLANT_REACH);
            scene.check(pins.size() == 1 && pins.get(0).isAttachedTo(cow) && pins.get(0).isOwnedBy(scene.user),
                    "Plant Bomb did not attach one owned pin to the touched cow: " + pins.size() + ", stand at "
                            + scene.stand.position().subtract(scene.origin) + ", stamina " + (stamina - scene.power.getStamina())
                            + ", touch now " + (touch == null ? "none" : touch.entity() + " " + touch.pos().subtract(scene.origin)));
            float f = ClockBombEntity.sizeFactor(cow);
            scene.near(BnrwkAbility.PLANT_DAMAGE * f, pins.get(0).getDamage(), "Size-scaled pin damage");
            scene.near(BnrwkAbility.PLANT_RADIUS * f, pins.get(0).getRadius(), "Size-scaled pin radius");
            scene.check(pins.get(0).getFuseTotal() == BnrwkAbility.FUSE_TICKS, "Pin fuse");
            scene.check(scene.power.getAbilityCooldown(Move.PLANT_BOMB.id) > 25, "Plant Bomb cooldown 30");
            scene.near(stamina - 100, scene.power.getStamina(), "Plant Bomb stamina");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, timeoutTicks = 40)
    public static void bombThrowLaunchesSixOwnedPins(GameTestHelper helper) {
        Scene scene = new Scene(helper, 42);
        float stamina = scene.power.getStamina();
        scene.press(Move.BOMB_THROW);
        helper.runAfterDelay(1, () -> {
            List<ClockBombEntity> pins = scene.pins();
            scene.check(pins.size() == BnrwkAbility.THROW_PELLETS, "Bomb Throw pin count: " + pins.size());
            for (ClockBombEntity pin : pins) {
                scene.check(pin.isOwnedBy(scene.user) && pin.getState() == ClockBombEntity.STATE_FLYING
                        && !pin.isSmall() && pin.getDamage() == BnrwkAbility.THROW_DAMAGE, "Thrown pin state");
                double speed = pin.getDeltaMovement().length();
                scene.check(speed > 1.2 && speed < 1.7, "Thrown pin speed " + speed);
            }
            scene.check(scene.power.getAbilityCooldown(Move.BOMB_THROW.id) > 90, "Bomb Throw cooldown 100");
            scene.near(stamina - 200, scene.power.getStamina(), "Bomb Throw stamina");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, timeoutTicks = 40)
    public static void smokeBombMakesCloudAndFourteenSmallPins(GameTestHelper helper) {
        Scene scene = new Scene(helper, 54);
        scene.press(Move.SMOKE_BOMB);
        helper.runAfterDelay(2, () -> {
            List<ClockBombEntity> pins = scene.pins();
            scene.check(pins.size() == 14, "Smoke Bomb pin count: " + pins.size());
            for (ClockBombEntity pin : pins) {
                int fuse = pin.getFuseTotal();
                scene.check(pin.isSmall() && pin.getState() == ClockBombEntity.STATE_STUCK && fuse >= 35 && fuse <= 94
                        && pin.getDamage() == BnrwkAbility.SMOKE_PIN_DAMAGE, "Small pin state, fuse " + fuse);
            }
            List<AreaEffectCloud> clouds = scene.clouds();
            scene.check(clouds.size() == 1 && clouds.get(0).getOwner() == scene.user
                    && clouds.get(0).getDuration() == 110, "Smoke cloud");
            scene.check(scene.power.getAbilityCooldown(Move.SMOKE_BOMB.id) > 230, "Smoke Bomb cooldown 240");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, timeoutTicks = 40)
    public static void itemBombThrowsOneArmedItem(GameTestHelper helper) {
        Scene scene = new Scene(helper, 66);
        scene.refuse(Move.ITEM_BOMB, "Empty-handed Item Bomb");
        scene.user.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIRT, 3));
        scene.user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
        scene.refuse(Move.ITEM_BOMB, "Item Bomb with a sword in hand");
        scene.check(scene.user.getMainHandItem().is(Items.DIAMOND_SWORD) && scene.user.getOffhandItem().getCount() == 3
                && scene.pins().isEmpty(), "Item Bomb took a sword, or the dirt beside it");
        scene.user.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        float stamina = scene.power.getStamina();
        scene.press(Move.ITEM_BOMB);
        helper.runAfterDelay(2, () -> {
            scene.check(scene.user.getMainHandItem().isEmpty() && scene.user.getOffhandItem().getCount() == 2,
                    "Item Bomb must take exactly one offhand item when the main hand is empty");
            List<ItemEntity> items = scene.level.getEntitiesOfClass(ItemEntity.class, scene.area());
            scene.check(items.size() == 1 && items.get(0).getItem().is(Items.DIRT) && items.get(0).getItem().getCount() == 1,
                    "Item Bomb drop");
            List<ClockBombEntity> pins = scene.pins();
            scene.check(pins.size() == 1 && pins.get(0).isAttachedTo(items.get(0))
                    && pins.get(0).getDamage() == BnrwkAbility.ITEM_DAMAGE, "Item Bomb pin on the drop");
            scene.check(scene.power.getAbilityCooldown(Move.ITEM_BOMB.id) > 55, "Item Bomb cooldown 60");
            scene.near(stamina - Move.ITEM_BOMB.stamina, scene.power.getStamina(), "Item Bomb stamina");
            items.forEach(Entity::discard);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, timeoutTicks = 60)
    public static void inventoryBombArmsOnlyTheSelectedOwnItem(GameTestHelper helper) {
        Scene scene = new Scene(helper, 162);
        Player user = scene.user;
        Inventory inventory = user.getInventory();
        Ability ability = scene.power.getAbility(InventoryItemBombAbility.ID);
        scene.check(ability != null && ability.addToControlSchemeEditing()
                && ability.getAbilityUsageCategory() == AbilityUsageGroup.INVENTORY
                && AbilityInput.withConditionCheck(ability, user), "Item Bomb did not unlock the inventory input");
        Player other = scene.player("OtherInventory", 0, 0, 5);
        other.getInventory().setItem(0, new ItemStack(Items.DIAMOND));
        inventory.setItem(0, new ItemStack(Items.DIRT));
        ItemStack source = new ItemStack(Items.STICK, 4);
        source.set(DataComponents.CUSTOM_NAME, Component.literal("Selected stack"));
        inventory.setItem(21, source.copy());
        float before = scene.power.getStamina();

        user.containerMenu = ChestMenu.threeRows(7, inventory, other.getInventory());
        try {
            scene.check(!pressInventory(scene, ability, 0) && !ArmedItems.isArmed(other.getMainHandItem()),
                    "A container slot belonging to another player was armed");
        }
        finally {
            user.containerMenu = user.inventoryMenu;
        }
        scene.check(!pressInventory(scene, ability, -1) && !pressInventory(scene, ability, 22)
                && !ArmedItems.isArmed(user.getMainHandItem()), "A missing or empty selection armed the hand");
        scene.check(scene.power.getAbilityCooldown(ability.name()) == 0, "A refused slot started cooldown");
        scene.near(before, scene.power.getStamina(), "A refused slot took stamina");

        scene.check(pressInventory(scene, ability, 21), "The selected inventory slot was refused");
        ItemStack armed = inventory.getItem(21);
        ListTag pins = ArmedItems.getPins(armed);
        scene.check(armed.getCount() == 1 && armed.is(Items.STICK) && pins != null && pins.size() == 1
                && ItemStack.matches(inventory.getItem(1), source.copyWithCount(3))
                && ItemStack.matches(user.getMainHandItem(), new ItemStack(Items.DIRT))
                && scene.pins().isEmpty(), "The pin or the remainder landed in the wrong slot");
        CompoundTag pin = pins.getCompound(0);
        long due = scene.level.getGameTime() + BnrwkAbility.FUSE_TICKS;
        scene.check(pin.hasUUID("Owner") && pin.getUUID("Owner").equals(user.getUUID())
                && pin.getLong("Detonate") == due && pin.getFloat("Damage") == BnrwkAbility.ITEM_DAMAGE
                && pin.getFloat("Radius") == BnrwkAbility.ITEM_RADIUS, "The stored Item Bomb lost its owner or fuse");
        scene.check(scene.power.getAbilityCooldown(ability.name()) == Move.ITEM_BOMB.cooldown, "Inventory cooldown");
        scene.near(before - Move.ITEM_BOMB.stamina, scene.power.getStamina(), "Inventory stamina");
        Cow witness = scene.cow(1, 0, 0);
        float health = witness.getHealth();
        BnrwkEvents.tickStack(user, armed, false, due - 1);
        scene.check(!armed.isEmpty() && witness.getHealth() == health, "Inventory pin exploded early");
        BnrwkEvents.tickStack(user, armed, false, due);
        scene.check(armed.isEmpty() && witness.getHealth() < health && inventory.countItem(Items.STICK) == 3,
                "The inventory fuse did not detonate exactly the armed item");

        scene.power.setAbilityCooldown(ability.name(), 0);
        for (int i = 0; i < inventory.items.size(); i++) {
            inventory.setItem(i, new ItemStack(Items.DIRT, 64));
        }
        inventory.setItem(21, source.copy());
        inventory.setItem(9, source.copyWithCount(63));
        float full = scene.power.getStamina();
        scene.check(!pressInventory(scene, ability, 21) && ItemStack.matches(inventory.getItem(21), source)
                && inventory.getItem(9).getCount() == 63 && scene.power.getAbilityCooldown(ability.name()) == 0,
                "A full inventory caused a partial merge, drop or cooldown");
        scene.near(full, scene.power.getStamina(), "Full inventory stamina");
        inventory.setItem(10, source.copyWithCount(62));
        scene.check(pressInventory(scene, ability, 21) && ArmedItems.isArmed(inventory.getItem(21))
                && ItemStack.matches(inventory.getItem(9), source.copyWithCount(64))
                && ItemStack.matches(inventory.getItem(10), source.copyWithCount(64)),
                "Compatible stacks did not take the complete unarmed remainder");
        StandNullificationEvent.postContact(other, List.of(user), BnrwkAddon.id("gametest_inventory_dispel"));
        scene.check(ItemStack.matches(inventory.getItem(21), source.copyWithCount(1)),
                "Dispel did not remove the selected pin and preserve the original item");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, timeoutTicks = 40)
    public static void entityBombArmsOnlyTheExposedOffhandAtItemCost(GameTestHelper helper) {
        Scene scene = new Scene(helper, 174);
        Player target = facingPlayer(scene);
        ItemStack main = new ItemStack(Items.STICK);
        target.setItemInHand(InteractionHand.MAIN_HAND, main.copy());
        target.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.EMERALD));
        // Facing north, the right-handed player's offhand is west of the torso.
        scene.user.lookAt(EntityAnchorArgument.Anchor.EYES, target.position().add(-0.33, 0.84, -0.24));
        float before = scene.power.getStamina();
        long start = scene.level.getGameTime();
        scene.press(Move.ENTITY_BOMB);
        helper.runAfterDelay(2, () -> {
            CompoundTag pin = itemPin(scene, target.getOffhandItem(), Items.EMERALD);
            scene.check(ItemStack.matches(main, target.getMainHandItem()) && scene.pins().isEmpty(),
                    "The offhand hit also pinned the main hand or body");
            long planted = pin.getLong("Detonate") - BnrwkAbility.FUSE_TICKS;
            scene.check(planted >= start && planted <= scene.level.getGameTime(), "Wrong Item Bomb fuse");
            scene.near(before - Move.ITEM_BOMB.stamina, scene.power.getStamina(), "Held Item Bomb stamina");
            int cooldown = scene.power.getAbilityCooldownTotal(InventoryItemBombAbility.ID);
            scene.check(cooldown == 60 && scene.power.getAbilityCooldown(InventoryItemBombAbility.ID) > 55
                    && scene.power.getAbilityCooldown(Move.ITEM_BOMB.id) == 0
                    && scene.power.getAbilityCooldown(Move.ENTITY_BOMB.id) == 0
                    && scene.power.getAbilityCooldown(Move.PLANT_BOMB.id) == 0,
                    "Only the inventory Item Bomb should start a 60-tick cooldown, got " + cooldown);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID)
    public static void aTorsoHitWithBothHandsFullStillPinsTheBody(GameTestHelper helper) {
        Scene scene = new Scene(helper, 186);
        Player target = facingPlayer(scene);
        ItemStack main = new ItemStack(Items.STICK);
        ItemStack off = new ItemStack(Items.EMERALD);
        target.setItemInHand(InteractionHand.MAIN_HAND, main.copy());
        target.setItemInHand(InteractionHand.OFF_HAND, off.copy());
        scene.user.lookAt(EntityAnchorArgument.Anchor.EYES, target.getBoundingBox().getCenter());
        scene.check(BnrwkAbility.perform(Move.ENTITY_BOMB, scene.level, scene.stand, scene.user),
                "A torso hit was refused with both hands full");
        List<ClockBombEntity> pins = scene.pins();
        scene.check(pins.size() == 1 && pins.getFirst().isAttachedTo(target)
                && ItemStack.matches(main, target.getMainHandItem()) && ItemStack.matches(off, target.getOffhandItem()),
                "A torso hit must leave both hands unchanged and pin the body once");
        scene.near(BnrwkAbility.ENTITY_DAMAGE, pins.getFirst().getDamage(), "Body pin damage");
        scene.near(BnrwkAbility.ENTITY_RADIUS, pins.getFirst().getRadius(), "Body pin radius");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, timeoutTicks = 40)
    public static void plantBombPinFollowsHandSwapDropPickupAndChestStorage(GameTestHelper helper) {
        Scene scene = new Scene(helper, 198);
        Player holder = facingPlayer(scene);
        holder.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND));
        holder.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.STICK));
        Vec3 eye = scene.user.getEyePosition();
        scene.stand.setPos(eye.x, eye.y - scene.stand.getEyeHeight(), eye.z);
        scene.user.lookAt(EntityAnchorArgument.Anchor.EYES, holder.position().add(0.33, 0.84, -0.24));
        scene.check(BnrwkAbility.perform(Move.PLANT_BOMB, scene.level, scene.stand, scene.user),
                "The aligned Plant Bomb ray missed the main hand");
        CompoundTag record = itemPin(scene, holder.getMainHandItem(), Items.DIAMOND);
        long due = scene.level.getGameTime() + BnrwkAbility.FUSE_TICKS;
        scene.check(record.getLong("Detonate") == due && scene.pins().isEmpty(), "Wrong initial held pin or fuse");
        ItemStack armed = holder.getMainHandItem().copy();
        holder.inventoryMenu.clicked(InventoryMenu.SHIELD_SLOT, holder.getInventory().selected, ClickType.SWAP, holder);
        scene.check(ItemStack.matches(armed, holder.getOffhandItem())
                && ItemStack.matches(new ItemStack(Items.STICK), holder.getMainHandItem()),
                "The pin did not follow the diamond to the other hand");

        Player picker = scene.player("PinPicker", 0, 0, 5);
        ItemEntity drop = carrierDrop(scene, picker.position(), holder.getInventory().removeItemNoUpdate(Inventory.SLOT_OFFHAND));
        helper.runAfterDelay(2, () -> {
            List<ClockBombEntity> pins = scene.pins();
            scene.check(holder.getOffhandItem().isEmpty() && pins.size() == 1 && pins.getFirst().isAttachedTo(drop)
                    && ItemStack.matches(new ItemStack(Items.DIAMOND), drop.getItem()),
                    "The dropped diamond did not transfer its single pin into the world");
            ClockBombEntity live = pins.getFirst();
            scene.check(Math.abs(scene.level.getGameTime() + live.getFuseLeft() - due) <= 1,
                    "Dropping the diamond reset its fuse");
            CompoundTag expected = live.writeStored();
            drop.setNoPickUpDelay();
            drop.playerTouch(picker);
            CompoundTag picked = itemPin(scene, picker.getMainHandItem(), Items.DIAMOND);
            scene.check(drop.isRemoved() && scene.pins().isEmpty() && expected.equals(picked)
                    && record.getLong("Uid") == picked.getLong("Uid"),
                    "Pickup lost or duplicated the live pin");

            BlockPos pos = picker.blockPosition();
            ChestBlockEntity chest = new ChestBlockEntity(pos, Blocks.CHEST.defaultBlockState());
            chest.setItem(7, picker.getInventory().removeItemNoUpdate(picker.getInventory().selected));
            ChestBlockEntity restored = new ChestBlockEntity(pos, Blocks.CHEST.defaultBlockState());
            restored.loadWithComponents(chest.saveWithFullMetadata(scene.level.registryAccess()), scene.level.registryAccess());
            scene.check(picker.getMainHandItem().isEmpty() && picked.equals(itemPin(scene, restored.getItem(7), Items.DIAMOND)),
                    "Chest storage lost the picked-up pin");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID)
    public static void entityBombArmsTheSwordHeldByAZombie(GameTestHelper helper) {
        Scene scene = new Scene(helper, 210);
        Zombie zombie = EntityType.ZOMBIE.create(scene.level);
        scene.check(zombie != null, "Could not create the sword carrier");
        zombie.setNoAi(true);
        zombie.setNoGravity(true);
        zombie.setLeftHanded(false);
        zombie.moveTo(scene.origin.add(0, 0, 2.5), 180, 0);
        zombie.yBodyRot = 180;
        zombie.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        scene.check(scene.level.addFreshEntity(zombie), "Could not add the sword carrier");
        scene.extras.add(zombie);
        // A zombie carries its sword ahead of its chest, above a player's resting grip.
        scene.user.lookAt(EntityAnchorArgument.Anchor.EYES, zombie.position().add(0.33, 1.31, -0.62));
        scene.check(BnrwkAbility.perform(Move.ENTITY_BOMB, scene.level, scene.stand, scene.user),
                "The ray missed the zombie's sword");
        itemPin(scene, zombie.getMainHandItem(), Items.IRON_SWORD);
        scene.check(scene.pins().isEmpty() && zombie.getOffhandItem().isEmpty(), "The sword hit also pinned the zombie");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID)
    public static void anEmptyHandHitPinsTheBodyInsteadOfTheOtherItem(GameTestHelper helper) {
        Scene scene = new Scene(helper, 222);
        Player target = facingPlayer(scene);
        ItemStack off = new ItemStack(Items.EMERALD);
        target.setItemInHand(InteractionHand.OFF_HAND, off.copy());
        scene.user.lookAt(EntityAnchorArgument.Anchor.EYES, target.position().add(0.33, 0.84, -0.24));
        scene.check(BnrwkAbility.perform(Move.ENTITY_BOMB, scene.level, scene.stand, scene.user),
                "An empty hand hit was refused");
        List<ClockBombEntity> pins = scene.pins();
        scene.check(pins.size() == 1 && pins.getFirst().isAttachedTo(target) && target.getMainHandItem().isEmpty()
                && ItemStack.matches(off, target.getOffhandItem()), "An empty hand hit must pin only the body");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, timeoutTicks = 20)
    public static void plantBombLeavesTheStackOfAPlayerWhoIsProof(GameTestHelper helper) {
        Scene scene = new Scene(helper, 294);
        Player target = facingPlayer(scene);
        plantOnTheStackOfWhoeverIsProof(scene, target, target.position().add(0.33, 0.84, -0.24));
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, timeoutTicks = 20)
    public static void plantBombLeavesTheStackOfACreatureThatIsProof(GameTestHelper helper) {
        Scene scene = new Scene(helper, 306);
        Zombie zombie = EntityType.ZOMBIE.create(scene.level);
        zombie.setNoAi(true);
        zombie.setNoGravity(true);
        zombie.setLeftHanded(false);
        zombie.moveTo(scene.origin.add(0, 0, 2.5), 180, 0);
        zombie.yBodyRot = 180;
        scene.check(scene.level.addFreshEntity(zombie), "Could not add the carrier");
        scene.extras.add(zombie);
        plantOnTheStackOfWhoeverIsProof(scene, zombie, zombie.position().add(0.33, 1.31, -0.62));
    }

    private static void plantOnTheStackOfWhoeverIsProof(Scene scene, LivingEntity holder, Vec3 grip) {
        ItemStack stack = new ItemStack(Items.DIAMOND, 64);
        holder.setItemInHand(InteractionHand.MAIN_HAND, stack.copy());
        Vec3 eye = scene.user.getEyePosition();
        scene.stand.setPos(eye.x, eye.y - scene.stand.getEyeHeight(), eye.z);
        scene.user.lookAt(EntityAnchorArgument.Anchor.EYES, grip);
        List<PowerEffectImmunity.Kind> answered = new ArrayList<>();
        ResourceLocation refuser = BnrwkAddon.id("gametest_proof_" + holder.getId());
        var registration = PowerEffectImmunity.register(refuser, 0, new PowerEffectImmunity.Provider() {
            @Override public PowerEffectImmunity.Mode mode() { return PowerEffectImmunity.Mode.VOID; }
            @Override public boolean protects(Entity entity) { return entity == holder; }
            @Override public PowerEffectImmunity.Verdict test(PowerEffectImmunity.Query query) {
                return PowerEffectImmunity.Verdict.VOID;
            }
            @Override public PowerEffectImmunity.Verdict commit(PowerEffectImmunity.Query query) {
                answered.add(query.kind());
                return PowerEffectImmunity.Verdict.VOID;
            }
        });
        PowerEffectImmunity.protect(refuser, holder);
        float before = scene.power.getStamina();
        scene.press(Move.PLANT_BOMB);
        scene.helper.runAfterDelay(4, () -> {
            registration.close();
            int carried = holder instanceof Player player ? player.getInventory().countItem(Items.DIAMOND)
                    : holder.getMainHandItem().getCount() + holder.getOffhandItem().getCount();
            scene.check(carried == 64 && ItemStack.matches(stack, holder.getMainHandItem()),
                    "Whoever is proof had 64 diamonds and has " + carried + ", in the hand " + holder.getMainHandItem());
            scene.check(answered.equals(List.of(PowerEffectImmunity.Kind.INVENTORY)), "Asked more or less than once: " + answered);
            scene.check(scene.pins().isEmpty(), "The refused bomb went onto the body");
            scene.check(scene.power.getStamina() >= before && scene.power.getAbilityCooldown(InventoryItemBombAbility.ID) == 0
                    && scene.power.getAbilityCooldown(Move.PLANT_BOMB.id) == 0,
                    "A bomb that was not planted cost " + (before - scene.power.getStamina()) + " stamina or a cooldown");
            scene.helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, batch = "bnrwk_stand_proof", timeoutTicks = 40)
    public static void unavailableHeldItemsFallBackToTheBodyExceptOnCooldown(GameTestHelper helper) {
        Scene scene = new Scene(helper, 234, 0);
        Player target = facingPlayer(scene);
        ItemStack item = new ItemStack(Items.STICK);
        target.setItemInHand(InteractionHand.MAIN_HAND, item.copy());
        Vec3 eye = scene.user.getEyePosition();
        scene.stand.setPos(eye.x, eye.y - scene.stand.getEyeHeight(), eye.z);
        scene.user.lookAt(EntityAnchorArgument.Anchor.EYES, target.position().add(0.33, 0.84, -0.24));
        Ability inventoryBomb = scene.power.getAbility(InventoryItemBombAbility.ID);
        scene.check(inventoryBomb != null && !inventoryBomb.isAbilityUnlocked(scene.power),
                "Expected a locked Item Bomb at Resolve 0");
        scene.check(BnrwkAbility.perform(Move.PLANT_BOMB, scene.level, scene.stand, scene.user)
                && scene.pins().size() == 1 && scene.pins().getFirst().isAttachedTo(target)
                && ItemStack.matches(item, target.getMainHandItem()), "A locked grip intercepted Plant Bomb");
        scene.pins().forEach(Entity::discard);

        scene.power.setResolveLevel(4);
        UNLOCKS.forceUnlock(scene.power, Move.ITEM_BOMB.id);
        UNLOCKS.forceUnlock(scene.power, Move.ENTITY_BOMB.id);
        scene.check(inventoryBomb.isAbilityUnlocked(scene.power), "Item Bomb did not unlock");
        scene.power.setAbilityCooldown(InventoryItemBombAbility.ID, 60);
        scene.check(!BnrwkAbility.perform(Move.PLANT_BOMB, scene.level, scene.stand, scene.user)
                && scene.pins().isEmpty() && ItemStack.matches(item, target.getMainHandItem()),
                "An item on cooldown was armed or fell back to a body pin");
        scene.power.setAbilityCooldown(InventoryItemBombAbility.ID, 0);
        ItemStack part = protectedFixture(helper);
        Runnable restoreTags = bindFixtureTag(part.getItem());
        try {
            target.setItemInHand(InteractionHand.MAIN_HAND, part.copy());
            scene.check(BnrwkAbility.perform(Move.PLANT_BOMB, scene.level, scene.stand, scene.user)
                    && scene.pins().size() == 1 && scene.pins().getFirst().isAttachedTo(target)
                    && ItemStack.matches(part, target.getMainHandItem()), "A protected grip did not pin only its carrier");
        }
        finally {
            restoreTags.run();
        }
        scene.pins().forEach(Entity::discard);

        Inventory inventory = target.getInventory();
        for (int i = 0; i < inventory.items.size(); i++) inventory.setItem(i, new ItemStack(Items.DIRT, 64));
        ItemStack stack = new ItemStack(Items.STICK, 4);
        target.setItemInHand(InteractionHand.MAIN_HAND, stack.copy());
        scene.power.setStamina(scene.power.getMaxStamina());
        float before = scene.power.getStamina();
        scene.press(Move.ENTITY_BOMB);
        helper.runAfterDelay(2, () -> {
            List<ClockBombEntity> pins = scene.pins();
            scene.check(pins.size() == 1 && pins.getFirst().isAttachedTo(target)
                    && ItemStack.matches(stack, target.getMainHandItem()), "An unsplittable stack blocked the body pin");
            scene.near(BnrwkAbility.ENTITY_DAMAGE, pins.getFirst().getDamage(), "Fallback pin damage");
            scene.near(before - Move.ENTITY_BOMB.stamina, scene.power.getStamina(), "Fallback stamina");
            scene.check(scene.power.getAbilityCooldown(Move.ENTITY_BOMB.id) > 55
                    && scene.power.getAbilityCooldown(InventoryItemBombAbility.ID) == 0, "Fallback charged the wrong action");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID)
    public static void plantBombKeepsTheCrosshairContactOnTheBody(GameTestHelper helper) {
        Scene scene = new Scene(helper, 246);
        Player target = facingPlayer(scene);
        Vec3 eye = scene.user.getEyePosition();
        scene.stand.setPos(eye.x + 0.75, eye.y - scene.stand.getEyeHeight(), eye.z);
        scene.user.lookAt(EntityAnchorArgument.Anchor.EYES, target.position().add(-0.12, 1.54, -0.30));
        Vec3 end = eye.add(scene.user.getViewVector(1).scale(BnrwkAbility.PLANT_REACH));
        Vec3 contact = target.getBoundingBox().clip(eye, end).orElseThrow();
        scene.check(BnrwkAbility.perform(Move.PLANT_BOMB, scene.level, scene.stand, scene.user),
                "The offset Stand missed the visible contact");
        List<ClockBombEntity> pins = scene.pins();
        scene.check(pins.size() == 1 && pins.getFirst().isAttachedTo(target)
                && pins.getFirst().getFacing() == Direction.NORTH, "Expected one pin on the front of the target");
        scene.near(0, pins.getFirst().getCenter().distanceTo(contact), "Pin drift from the crosshair");
        helper.succeed();
    }

    // Entity Bomb touches at 3.5 blocks and its pin bursts 2.2 blocks wide at size 1; the user's body size scales both.
    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, timeoutTicks = 20)
    public static void entityBombFollowsTheUsersBodySize(GameTestHelper helper) {
        Scene scene = new Scene(helper, 234);
        double[] sizes = {0.5D, 1.0D, 2.0D};
        double[] areas = {Math.pow(0.5D, 0.75D), 1.0D, Math.pow(2.0D, 0.75D)};
        for (int i = 0; i < sizes.length; i++) {
            scene.user.getAttribute(Attributes.SCALE).setBaseValue(sizes[i]);
            for (double distance : new double[] {1.2D, 3.3D, 5.6D}) {
                Cow cow = scene.cow(0, 0, distance);
                scene.user.lookAt(EntityAnchorArgument.Anchor.EYES, cow.getBoundingBox().getCenter());
                boolean touched = BnrwkAbility.perform(Move.ENTITY_BOMB, scene.level, scene.stand, scene.user);
                List<ClockBombEntity> pins = scene.pins();
                scene.check(touched == (distance < 2.0D || (distance < 5.0D ? sizes[i] >= 1.0D : sizes[i] > 1.0D))
                        && pins.size() == (touched ? 1 : 0),
                        "Entity Bomb at size " + sizes[i] + " touched a cow " + distance + " blocks off: " + touched);
                if (touched) {
                    scene.near(BnrwkAbility.ENTITY_RADIUS * ClockBombEntity.sizeFactor(cow) * areas[i],
                            pins.getFirst().getRadius(), "Pin radius at size " + sizes[i]);
                }
                pins.forEach(Entity::discard);
                cow.discard();
            }
        }
        helper.succeed();
    }

    private static Player facingPlayer(Scene scene) {
        Player target = scene.player("TouchTarget", 0, 0, 2.5);
        target.setMainArm(HumanoidArm.RIGHT);
        target.setYRot(180);
        target.setYHeadRot(180);
        target.yBodyRot = 180;
        return target;
    }

    private static CompoundTag itemPin(Scene scene, ItemStack stack, Item item) {
        ListTag pins = ArmedItems.getPins(stack);
        scene.check(stack.is(item) && stack.getCount() == 1 && pins != null && pins.size() == 1,
                "Expected one armed " + item + " with a single pin");
        CompoundTag pin = pins.getCompound(0);
        scene.check(pin.hasUUID("Owner") && pin.getUUID("Owner").equals(scene.user.getUUID())
                && pin.getFloat("Damage") == BnrwkAbility.ITEM_DAMAGE && pin.getFloat("Radius") == BnrwkAbility.ITEM_RADIUS,
                "The touched item lost its owner or Item Bomb stats");
        return pin;
    }

    private static boolean pressInventory(Scene scene, Ability ability, int slot) {
        FriendlyByteBuf input = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var menu = scene.user.containerMenu;
            InventoryItemBombAbility.writeSelection(input, new ContainerSlotInput(menu.containerId, slot), menu.getStateId());
            BufferingState state = BufferingState.clickOnly();
            AbilityInput.keyPress(KEY, ability, scene.user, input, InputMethod.CLICK, 0, state, ability.getAbilityId());
            return state.isActionSuccess;
        }
        finally {
            input.release();
        }
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, timeoutTicks = 60)
    public static void blastSparesOwnerAndHeldPinPauses(GameTestHelper helper) {
        Scene scene = new Scene(helper, 78);
        Cow cow = scene.cow(0, 0, 3);
        float cowHealth = cow.getHealth();
        float userHealth = scene.user.getHealth();
        ClockBombEntity bomb = scene.pin(cow.getBoundingBox().getCenter().add(0.5, 0, 0), 18.0F, 3.2F, 3);
        Player holder = scene.player("Holder", 0, 0, -8);
        ClockBombEntity held = scene.pin(scene.origin.add(0, 0, -6), 1.0F, 1.0F, 40);

        CompoundTag saved = new CompoundTag();
        held.saveWithoutId(saved);
        ClockBombEntity copy = new ClockBombEntity(scene.level);
        copy.load(saved);
        scene.check(copy.getFuseTotal() == held.getFuseTotal() && copy.getState() == held.getState()
                && copy.getFacing() == held.getFacing() && copy.getDamage() == held.getDamage()
                && copy.isOwnedBy(scene.user), "Pin save round trip");

        held.interact(holder, InteractionHand.MAIN_HAND);
        UseKeyTracker.set(holder.getUUID(), true);
        int fuseAtHold = held.getFuseLeft();
        helper.runAfterDelay(6, () -> {
            scene.check(bomb.isRemoved(), "The pin did not go off at the end of its fuse");
            scene.check(cow.getHealth() < cowHealth, "The blast did not hurt the cow");
            scene.near(userHealth, scene.user.getHealth(), "The blast must spare its owner");
        });
        helper.runAfterDelay(15, () -> {
            scene.check(held.isHeld() && Math.abs(held.getFuseLeft() - fuseAtHold) <= 1,
                    "A held pin's fuse moved: " + fuseAtHold + " -> " + held.getFuseLeft());
            UseKeyTracker.set(holder.getUUID(), false);
        });
        helper.runAfterDelay(25, () -> {
            scene.check(!held.isHeld() && held.getFuseLeft() < fuseAtHold - 2 && !held.isRemoved(),
                    "A released pin did not resume its fuse: " + held.getFuseLeft());
            held.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, timeoutTicks = 80)
    public static void pickedUpPinsRideTheStackAndDropRearms(GameTestHelper helper) {
        Scene scene = new Scene(helper, 90);
        Player carrier = scene.player("Carrier", 0, 0, 6);
        ItemEntity item = new ItemEntity(scene.level, carrier.getX(), carrier.getY(), carrier.getZ(), new ItemStack(Items.STICK));
        item.setNoPickUpDelay();
        item.setNoGravity(true);
        scene.check(scene.level.addFreshEntity(item), "Could not add the item");
        ClockBombEntity pin = new ClockBombEntity(scene.level);
        pin.setOwner(scene.user);
        pin.configure(1.0F, 1.0F, 30, false);
        pin.attachTo(item, item.position().add(0, item.getBbHeight() * 0.5, 0), Direction.UP, false);
        scene.check(scene.level.addFreshEntity(pin), "Could not add the pin");
        item.playerTouch(carrier);
        ItemStack carried = ItemStack.EMPTY;
        for (int i = 0; i < carrier.getInventory().getContainerSize(); i++) {
            if (carrier.getInventory().getItem(i).is(Items.STICK)) {
                carried = carrier.getInventory().getItem(i);
            }
        }
        ListTag records = ArmedItems.getPins(carried);
        scene.check(pin.isRemoved() && records != null && records.size() == 1,
                "Pickup did not move the pin into the stack");
        helper.runAfterDelay(36, () -> {
            scene.check(carrier.getInventory().countItem(Items.STICK) == 0, "The armed stack did not go off at its fuse");
            ItemStack armed = new ItemStack(Items.STICK);
            ListTag list = new ListTag();
            CompoundTag record = new CompoundTag();
            record.putLong("Detonate", scene.level.getGameTime() + 50);
            record.putFloat("Damage", 1.0F);
            record.putFloat("Radius", 1.0F);
            list.add(record);
            ArmedItems.setPins(armed, list);
            ItemEntity dropped = new ItemEntity(scene.level, scene.origin.x, scene.origin.y, scene.origin.z - 4, armed);
            dropped.setNoGravity(true);
            scene.check(scene.level.addFreshEntity(dropped), "Could not add the dropped stack");
            helper.runAfterDelay(2, () -> {
                List<ClockBombEntity> rearmed = scene.level.getEntitiesOfClass(ClockBombEntity.class,
                        dropped.getBoundingBox().inflate(1.5), p -> p.isAttachedTo(dropped));
                scene.check(rearmed.size() == 1 && !ArmedItems.isArmed(dropped.getItem())
                        && rearmed.get(0).getFuseLeft() > 40, "A dropped armed stack did not rearm once");
                rearmed.forEach(Entity::discard);
                dropped.discard();
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, timeoutTicks = 20)
    public static void onlyTheDuePinOfAnItemGoesOff(GameTestHelper helper) {
        Scene scene = new Scene(helper, 258);
        Player carrier = scene.player("ManyPins", 0, 0, 6);
        long now = scene.level.getGameTime();
        ListTag pins = new ListTag();
        pins.add(storedPin(scene, 1, now, null));
        pins.add(storedPin(scene, 2, now + 60, null));
        pins.add(storedPin(scene, 3, now + 5, new PinPause(UUID.randomUUID(), now + 100, 30)));
        ItemStack stack = new ItemStack(Items.STICK);
        ArmedItems.setPins(stack, pins);
        BnrwkEvents.tickStack(carrier, stack, false, now);
        List<ClockBombEntity> left = scene.pins();
        ClockBombEntity later = left.stream().filter(pin -> pin.pinUid() == 2).findFirst().orElse(null);
        ClockBombEntity paused = left.stream().filter(pin -> pin.pinUid() == 3).findFirst().orElse(null);
        scene.check(stack.isEmpty() && left.size() == 2 && later != null && later.pause() == null
                && later.getFuseLeft() == 60 && paused != null && paused.pause() != null && paused.getFuseLeft() == 30,
                "The due pin set off the item's other pins: " + left.size() + " left");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, timeoutTicks = 20)
    public static void aPauseThatRanOutInStorageDoesNotRestartTheFuse(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        long now = level.getGameTime();
        CompoundTag ranOut = new CompoundTag();
        ranOut.putLong("Detonate", now - 500);
        ranOut.putFloat("Damage", 1.0F);
        ranOut.putFloat("Radius", 1.0F);
        CompoundTag running = ranOut.copy();
        new PinPause(UUID.randomUUID(), now - 10, 30).save(ranOut);
        new PinPause(UUID.randomUUID(), now + 50, 30).save(running);
        ClockBombEntity late = new ClockBombEntity(level);
        late.readStored(ranOut, now);
        ClockBombEntity early = new ClockBombEntity(level);
        early.readStored(running, now);
        helper.assertTrue(late.pause() == null && late.getFuseLeft() == 20 && !late.isHeld(),
                "A pause that ran out in storage gave its pin the whole fuse again: " + late.getFuseLeft());
        helper.assertTrue(early.pause() != null && early.getFuseLeft() == 30 && early.isHeld(),
                "A pause still running lost its fuse: " + early.getFuseLeft());
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, timeoutTicks = 20)
    public static void aFullInventoryCannotStripThePinFromAPickedUpItem(GameTestHelper helper) {
        Scene scene = new Scene(helper, 270);
        Player carrier = scene.player("FullCarrier", 0, 0, 6);
        Inventory inventory = carrier.getInventory();
        for (int i = 0; i < inventory.items.size(); i++) {
            inventory.setItem(i, new ItemStack(Items.DIRT, 64));
        }
        inventory.setItem(0, new ItemStack(Items.STICK));
        ItemEntity item = new ItemEntity(scene.level, carrier.getX(), carrier.getY(), carrier.getZ(), new ItemStack(Items.STICK));
        item.setNoPickUpDelay();
        item.setNoGravity(true);
        scene.check(scene.level.addFreshEntity(item), "Could not add the item");
        ClockBombEntity pin = new ClockBombEntity(scene.level);
        pin.setOwner(scene.user);
        pin.configure(1.0F, 1.0F, 200, false);
        pin.attachTo(item, item.position().add(0, item.getBbHeight() * 0.5, 0), Direction.UP, false);
        scene.check(scene.level.addFreshEntity(pin), "Could not add the pin");
        item.playerTouch(carrier);
        scene.check(item.isAlive() && pin.isAlive() && pin.isAttachedTo(item) && inventory.getItem(0).getCount() == 1,
                "A full inventory took the item into a plain stack and left its pin behind");
        helper.succeed();
    }

    // An armed block use that placed nothing has no claim on the next placement and leaves no record behind.
    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, batch = "bnrwk_pending_place", timeoutTicks = 20)
    public static void anArmedUseThatPlacedNothingPinsNoOtherBlock(GameTestHelper helper) {
        Scene scene = new Scene(helper, 282);
        Player placer = new FakePlayer(scene.level, new GameProfile(UUID.randomUUID(), "MissedPlacer"));
        Player idle = new FakePlayer(scene.level, new GameProfile(UUID.randomUUID(), "IdlePlacer"));
        for (Player player : List.of(placer, idle)) {
            player.moveTo(scene.origin.x, scene.origin.y, scene.origin.z + 3, 0, 0);
            scene.check(scene.level.addFreshEntity(player), "Could not add " + player.getGameProfile().getName());
            scene.extras.add(player);
        }
        ItemStack armed = new ItemStack(Items.DIRT);
        ArmedItems.setPins(armed, pinRecords(storedPin(scene, 7, scene.level.getGameTime() + 200, null)));
        placer.setItemInHand(InteractionHand.MAIN_HAND, armed);
        placer.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.COBBLESTONE));
        idle.setItemInHand(InteractionHand.MAIN_HAND, armed.copy());
        BlockPos missed = BlockPos.containing(scene.origin.add(0, 0, 4));
        BlockPos placed = missed.east(2);
        var before = scene.level.getBlockState(placed);
        try {
            NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(placer, InteractionHand.MAIN_HAND,
                    missed.below(), new BlockHitResult(Vec3.atCenterOf(missed.below()), Direction.UP, missed.below(), false)));
            NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(idle, InteractionHand.MAIN_HAND,
                    missed.below(), new BlockHitResult(Vec3.atCenterOf(missed.below()), Direction.UP, missed.below(), false)));
            BlockSnapshot snapshot = BlockSnapshot.create(scene.level.dimension(), scene.level, placed);
            NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(placer, InteractionHand.OFF_HAND,
                    placed.below(), new BlockHitResult(Vec3.atCenterOf(placed.below()), Direction.UP, placed.below(), false)));
            scene.level.setBlockAndUpdate(placed, Blocks.COBBLESTONE.defaultBlockState());
            scene.check(!EventHooks.onBlockPlace(placer, snapshot, Direction.UP), "Placement fixture was cancelled");
            BnrwkEvents.onServerTick(new ServerTickEvent.Post(() -> true, scene.level.getServer()));
            List<ClockBombEntity> moved = scene.level.getEntitiesOfClass(ClockBombEntity.class, new AABB(placed).inflate(1.5));
            scene.extras.addAll(moved);
            scene.check(moved.isEmpty() && ArmedItems.isArmed(placer.getMainHandItem()),
                    "The other hand's block took the pins of an armed use that placed nothing");
        }
        finally {
            scene.level.setBlockAndUpdate(placed, before);
        }
        helper.runAfterDelay(3, () -> {
            scene.check(!BnrwkEvents.pendingPlacement(idle.getUUID()), "An armed use that placed nothing kept its record");
            helper.succeed();
        });
    }

    // Plant and Smoke Bomb trace from the Stand's eye: what that ray crosses is found wherever the user stands.
    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, batch = "bnrwk_r775_minor", timeoutTicks = 20)
    public static void aRayFromAwayFromTheUserFindsWhatItCrosses(GameTestHelper helper) {
        Scene scene = new Scene(helper, 18);
        Cow cow = scene.cow(4, 0, 2.5);
        Vec3 start = scene.origin.add(4, 1, 0);
        BombUtil.Touch touch = BombUtil.touch(scene.level, scene.user, start, new Vec3(0, 0, 1), BnrwkAbility.PLANT_REACH);
        scene.check(touch != null && touch.entity() == cow,
                "A ray 4 blocks beside the user passed through a cow and found " + (touch == null ? "nothing" : touch.entity()));
        helper.succeed();
    }

    // The blast bypasses the cooldown of a hit before it; when the blast itself is refused, that cooldown stays.
    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, batch = "bnrwk_r775_minor", timeoutTicks = 20)
    public static void aRefusedBlastLeavesTheCooldownOfTheHitBefore(GameTestHelper helper) {
        Scene scene = new Scene(helper, 30);
        Cow refusing = scene.cow(-1.5, 0, 4);
        Cow open = scene.cow(1.5, 0, 4);
        refusing.setInvulnerable(true);
        refusing.invulnerableTime = 15;
        open.invulnerableTime = 15;
        float health = open.getHealth();
        BombUtil.detonate(scene.level, scene.origin.add(0, 0.7, 4), 3.0F, 2.0F, scene.user, null, true);
        scene.check(refusing.invulnerableTime == 15,
                "A blast the cow refused took away the cooldown of the hit before it: " + refusing.invulnerableTime);
        scene.check(open.getHealth() < health, "The blast no longer passes the cooldown of an earlier hit");
        helper.succeed();
    }

    // A thrown pin tests for a hit along the step it then takes, drag and gravity included: 3 blocks a tick, its feet
    // 0.02 above the cow's hit margin, it sinks into the margin right over the cow.
    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, batch = "bnrwk_r775_minor", timeoutTicks = 20)
    public static void aThrownPinHitsWhatItsOwnStepCrosses(GameTestHelper helper) {
        Scene scene = new Scene(helper, 42);
        Cow cow = scene.cow(0, 0, 4);
        double top = cow.getBoundingBox().inflate(0.3).maxY;
        ClockBombEntity pin = new ClockBombEntity(scene.level);
        pin.setOwner(scene.user);
        pin.configure(1.0F, 1.0F, 200, false);
        pin.moveTo(cow.getX() - 1.485, top + 0.02, cow.getZ());
        pin.launch(new Vec3(3.0, 0, 0));
        scene.check(scene.level.addFreshEntity(pin), "Could not add the pin");
        pin.tick();
        scene.check(pin.isAttachedTo(cow), "A pin whose step crossed the cow flew past it, now at "
                + pin.position().subtract(cow.position()) + ", state " + pin.getState());
        helper.succeed();
    }

    private static CompoundTag storedPin(Scene scene, long uid, long detonate, PinPause pause) {
        CompoundTag pin = new CompoundTag();
        pin.putLong("Detonate", detonate);
        pin.putFloat("Damage", 1.0F);
        pin.putFloat("Radius", 1.0F);
        pin.putUUID("Owner", scene.user.getUUID());
        pin.putLong("Uid", uid);
        if (pause != null) pause.save(pin);
        return pin;
    }

    // King Crimson's Epitaph room summons again, for the copy of a user (EntitySimulations), the Stand its body has had out
    // since long ago, and calls the copy Stand's onAddedToLevel outside its sandbox: its summon sound would play in the real
    // level. A Stand that is no copy still sounds.
    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, batch = "bnrwk_simulated_copy", timeoutTicks = 20)
    public static void aSimulatedCopyOfTheStandPlaysNoSummonSound(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 2.0, 1.5));
        List<Vec3> heard = new ArrayList<>();
        Consumer<PlayLevelSoundEvent.AtPosition> listener = event -> {
            if (event.getLevel() == level && event.getSound() != null && event.getSound().value() == BnrwkAddon.SUMMON.get()
                    && event.getPosition().distanceToSqr(at) < 1.0) heard.add(event.getPosition());
        };
        ResourceLocation rule = BnrwkAddon.id("gametest_simulated_stand");
        BnrwkStandEntity copy = BnrwkAddon.STAND_ENTITY.get().create(level);
        BnrwkStandEntity plain = BnrwkAddon.STAND_ENTITY.get().create(level);
        copy.moveTo(at.x, at.y, at.z, 0, 0);
        plain.moveTo(at.x, at.y, at.z, 0, 0);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, PlayLevelSoundEvent.AtPosition.class, listener);
        try {
            EntitySimulations.register(rule, entity -> entity == copy);
            try {
                copy.onAddedToLevel();
            }
            finally {
                EntitySimulations.unregister(rule);
            }
            helper.assertTrue(heard.isEmpty(), "A copy of the Stand played its summon sound in the real level");
            plain.onAddedToLevel();
            helper.assertTrue(heard.size() == 1, "Control: a Stand that is no copy played its summon sound " + heard.size() + " times");
        }
        finally {
            NeoForge.EVENT_BUS.unregister(listener);
            EntitySimulations.unregister(rule);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, batch = "bnrwk_stand_proof")
    public static void itemBombCannotDuplicateOrArmAProtectedCarrier(GameTestHelper helper) {
        Scene scene = new Scene(helper, 102);
        ItemStack part = protectedFixture(helper);
        Runnable restoreTags = bindFixtureTag(part.getItem());
        try {
            ItemStack dirt = new ItemStack(Items.DIRT, 3);
            scene.check(part.is(STAND_PROOF) && !dirt.is(STAND_PROOF), "Item Bomb fixture tag membership");
            scene.user.getAbilities().instabuild = true;
            scene.user.setItemInHand(InteractionHand.MAIN_HAND, dirt);
            BnrwkAbility.perform(Move.ITEM_BOMB, scene.level, scene.stand, scene.user);
            List<ItemEntity> drops = scene.level.getEntitiesOfClass(ItemEntity.class, scene.area());
            List<ClockBombEntity> pins = scene.pins();
            scene.check(dirt.getCount() == 3 && drops.size() == 1 && drops.get(0).getItem().is(Items.DIRT)
                    && drops.get(0).getItem().getCount() == 1 && pins.size() == 1 && pins.get(0).isAttachedTo(drops.get(0)),
                    "Ordinary creative Item Bomb should retain its source and send one armed carrier");
            drops.forEach(Entity::discard);
            pins.forEach(Entity::discard);

            scene.user.setItemInHand(InteractionHand.MAIN_HAND, part);
            ItemStack expected = part.copy();
            BnrwkAbility.perform(Move.ITEM_BOMB, scene.level, scene.stand, scene.user);
            scene.check(ItemStack.matches(expected, scene.user.getMainHandItem()) && scene.pins().isEmpty()
                    && scene.level.getEntitiesOfClass(ItemEntity.class, scene.area(), item -> item.getItem().is(part.getItem())).isEmpty(),
                    "Creative Item Bomb duplicated or armed a stand-proof carrier");

            scene.user.getAbilities().instabuild = false;
            BnrwkAbility.perform(Move.ITEM_BOMB, scene.level, scene.stand, scene.user);
            scene.check(ItemStack.matches(expected, scene.user.getMainHandItem()) && scene.pins().isEmpty()
                    && scene.level.getEntitiesOfClass(ItemEntity.class, scene.area(), item -> item.getItem().is(part.getItem())).isEmpty(),
                    "Survival Item Bomb transferred or armed a stand-proof carrier");
        }
        finally {
            restoreTags.run();
        }
        scene.user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIRT));
        float stamina = scene.power.getStamina();
        scene.press(Move.ITEM_BOMB);
        scene.user.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        helper.runAfterDelay(2, () -> {
            scene.check(scene.pins().isEmpty(), "Item Bomb armed a vanished item");
            scene.near(stamina, scene.power.getStamina(), "Item Bomb that lost its held item still took stamina");
            scene.check(scene.power.getAbilityCooldown(Move.ITEM_BOMB.id) == 0,
                    "Item Bomb that lost its held item still took cooldown");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, batch = "bnrwk_stand_proof")
    public static void targetedBombsCannotAttachToAProtectedDrop(GameTestHelper helper) {
        Scene scene = new Scene(helper, 114);
        scene.refuse(Move.ENTITY_BOMB, "Entity Bomb aimed at air");
        ItemStack part = protectedFixture(helper);
        Runnable restoreTags = bindFixtureTag(part.getItem());
        try {
            ItemStack normal = new ItemStack(Items.STICK);
            scene.check(part.is(STAND_PROOF) && !normal.is(STAND_PROOF), "Targeted bomb fixture tag membership");
            scene.stand.setPos(scene.user.getX(), scene.user.getY(), scene.user.getZ());
            ItemEntity ordinary = aimedDrop(scene, normal);
            for (Move move : List.of(Move.PLANT_BOMB, Move.ENTITY_BOMB)) {
                BnrwkAbility.perform(move, scene.level, scene.stand, scene.user);
                List<ClockBombEntity> pins = scene.pins();
                scene.check(pins.size() == 1 && pins.get(0).isAttachedTo(ordinary),
                        move + " should attach a pin to an ordinary drop");
                pins.forEach(Entity::discard);
            }
            ordinary.discard();

            ItemStack expected = part.copy();
            ItemEntity protectedDrop = aimedDrop(scene, part);
            BnrwkAbility.perform(Move.PLANT_BOMB, scene.level, scene.stand, scene.user);
            boolean plantRefused = scene.pins().isEmpty();
            scene.pins().forEach(Entity::discard);
            BnrwkAbility.perform(Move.ENTITY_BOMB, scene.level, scene.stand, scene.user);
            scene.check(plantRefused && scene.pins().isEmpty() && protectedDrop.isAlive()
                    && ItemStack.matches(expected, protectedDrop.getItem()),
                    "Targeted bomb armed a stand-proof drop (Plant Bomb refused: " + plantRefused
                            + ", Entity Bomb refused: " + scene.pins().isEmpty() + ")");
            protectedDrop.discard();
        }
        finally {
            restoreTags.run();
        }
        Cow cow = scene.cow(0, 0, 2);
        scene.user.lookAt(EntityAnchorArgument.Anchor.EYES, scene.user.getEyePosition().add(0, 0, -1));
        LivingComponentAction.getComponent(scene.user).entityAim.setTarget(new ActionTarget(cow), false);
        float stamina = scene.power.getStamina();
        scene.press(Move.ENTITY_BOMB);
        // The press aim can arrive before the new look rotation.
        scene.user.lookAt(EntityAnchorArgument.Anchor.EYES, cow.getBoundingBox().getCenter());
        helper.runAfterDelay(2, () -> {
            List<ClockBombEntity> pins = scene.pins();
            scene.check(pins.size() == 1 && pins.get(0).isAttachedTo(cow), "Entity Bomb lost a valid pressed target");
            scene.check(scene.power.getAbilityCooldown(Move.ENTITY_BOMB.id) > 55, "Entity Bomb cooldown 60");
            scene.near(stamina - Move.ENTITY_BOMB.stamina, scene.power.getStamina(), "Entity Bomb stamina");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, batch = "bnrwk_stand_proof")
    public static void existingArmedProtectedStackSurvivesItsDueFuse(GameTestHelper helper) {
        Scene scene = new Scene(helper, 126);
        ItemStack part = protectedFixture(helper);
        Runnable restoreTags = bindFixtureTag(part.getItem());
        try {
            ItemStack ordinary = new ItemStack(Items.STICK);
            scene.check(part.is(STAND_PROOF) && !ordinary.is(STAND_PROOF), "Armed-stack fixture tag membership");
            CompoundTag pin = new CompoundTag();
            pin.putLong("Detonate", scene.level.getGameTime());
            pin.putFloat("Damage", 1.0F);
            pin.putFloat("Radius", 0.5F);
            pin.putUUID("Owner", scene.user.getUUID());
            ListTag pins = new ListTag();
            pins.add(pin);
            ArmedItems.setPins(part, pins.copy());
            ArmedItems.setPins(ordinary, pins.copy());
            ItemStack expected = part.copy();
            scene.user.setItemInHand(InteractionHand.MAIN_HAND, part);
            scene.user.setItemInHand(InteractionHand.OFF_HAND, ordinary);

            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(scene.user));

            scene.check(scene.user.getOffhandItem().isEmpty(), "An ordinary armed stack should be consumed when its fuse is due");
            scene.check(ItemStack.matches(expected, scene.user.getMainHandItem()),
                    "Player tick consumed or modified an existing armed stand-proof stack");
        }
        finally {
            restoreTags.run();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, batch = "bnrwk_stand_proof")
    public static void rangeDispelDisarmsCarriersAndPinsWithoutBlasts(GameTestHelper helper) {
        Scene scene = new Scene(helper, 138);
        Vec3 centre = scene.origin.add(0, 0.5, 5);
        Player caster = scene.player("DispelRange", 0, 0, 5);
        Player carrier = scene.player("RangeCarrier", 1, 0, 6);
        Cow movedIn = scene.cow(-1, 0, 1);
        ClockBombEntity onMovedIn = attachedPin(scene, movedIn);
        movedIn.setPos(movedIn.getX(), movedIn.getY(), scene.origin.z + 5);
        Cow movedOut = scene.cow(-1, 0, 6);
        ClockBombEntity onMovedOut = attachedPin(scene, movedOut);
        movedOut.setPos(movedOut.getX(), movedOut.getY(), scene.origin.z + 1);

        ClockBombEntity planted = scene.pin(centre, 18, 3, 1);
        ClockBombEntity flying = scene.pin(centre.add(0, 1, 0), 18, 3, 100);
        flying.launch(new Vec3(0, 0, 1));
        ClockBombEntity own = scene.pin(centre.add(1, 0, 0), 18, 3, 100);
        own.setOwner(caster);
        ClockBombEntity ownerless = scene.pin(centre.add(0, 0, 1), 18, 3, 100);
        ownerless.setOwner(null);
        scene.extras.addAll(List.of(own, ownerless));

        CompoundTag due = planted.writeStored();
        due.putLong("Detonate", scene.level.getGameTime());
        ItemStack clean = new ItemStack(Items.STICK, 3);
        CompoundTag custom = new CompoundTag();
        custom.putString("Fixture", "Keep this data");
        clean.set(DataComponents.CUSTOM_DATA, CustomData.of(custom));
        ItemStack mixed = clean.copy();
        ArmedItems.setPins(mixed, pinRecords(due, own.writeStored(), ownerless.writeStored()));
        carrier.setItemInHand(InteractionHand.MAIN_HAND, mixed);
        ItemStack expected = clean.copy();
        ArmedItems.setPins(expected, pinRecords(own.writeStored(), ownerless.writeStored()));

        ItemStack droppedStack = clean.copy();
        ArmedItems.setPins(droppedStack, pinRecords(due));
        ItemEntity drop = carrierDrop(scene, centre.add(1, 0, -1), droppedStack);
        ClockBombEntity onDrop = attachedPin(scene, drop);
        ItemStack part = protectedFixture(helper);
        ArmedItems.setPins(part, pinRecords(due));
        ItemStack protectedBefore = part.copy();
        carrier.setItemInHand(InteractionHand.OFF_HAND, part);
        ItemEntity protectedDrop = carrierDrop(scene, centre.add(-1, 0, -1), part.copy());
        ClockBombEntity onProtectedDrop = attachedPin(scene, protectedDrop);

        AreaEffectCloud smoke = new AreaEffectCloud(scene.level, centre.x, centre.y, centre.z);
        smoke.setOwner(scene.user);
        smoke.setDuration(110);
        scene.check(scene.level.addFreshEntity(smoke), "Could not spawn the finished smoke cloud");

        Player placer = new FakePlayer(scene.level, new GameProfile(UUID.randomUUID(), "RangePlacer"));
        placer.getAbilities().instabuild = true;
        placer.moveTo(centre.x - 1.5, scene.origin.y, centre.z + 1, 0, 0);
        scene.check(scene.level.addFreshEntity(placer) && scene.level.getPlayerByUUID(placer.getUUID()) == placer,
                "Could not add the creative carrier");
        scene.extras.add(placer);
        ItemStack placingStack = new ItemStack(Items.DIRT);
        ArmedItems.setPins(placingStack, pinRecords(due, own.writeStored()));
        placer.setItemInHand(InteractionHand.MAIN_HAND, placingStack);
        BlockPos placed = BlockPos.containing(centre.add(0, -1, -1));
        var before = scene.level.getBlockState(placed);
        float health = movedIn.getHealth();
        List<Vec3> blasts = new ArrayList<>();
        Consumer<PlayLevelSoundEvent.AtPosition> listener = event -> {
            if (event.getLevel() == scene.level && event.getSound() != null
                    && event.getSound().value() == BnrwkAddon.BOMB_EXPLODE.get()) {
                blasts.add(event.getPosition());
            }
        };
        Runnable restoreTags = bindFixtureTag(part.getItem());
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, PlayLevelSoundEvent.AtPosition.class, listener);
        try {
            BlockSnapshot snapshot = BlockSnapshot.create(scene.level.dimension(), scene.level, placed);
            BlockPos support = placed.below();
            var hit = new BlockHitResult(Vec3.atCenterOf(support), Direction.UP, support, false);
            NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(placer, InteractionHand.MAIN_HAND, support, hit));
            scene.level.setBlockAndUpdate(placed, Blocks.DIRT.defaultBlockState());
            scene.check(!EventHooks.onBlockPlace(placer, snapshot, Direction.UP), "Placement fixture was cancelled");
            StandNullificationEvent.post(caster, centre, 2.5, BnrwkAddon.id("gametest_disabler"));
            BnrwkEvents.onServerTick(new ServerTickEvent.Post(() -> true, scene.level.getServer()));
            BnrwkEvents.tickStack(carrier, mixed, false, scene.level.getGameTime());
            scene.check(onMovedIn.isRemoved() && onMovedOut.isAlive(), "Range did not follow the current carrier position");
            scene.check(planted.isRemoved() && flying.isRemoved() && onDrop.isRemoved(), "Range left an active foreign pin armed");
            scene.check(own.isAlive() && ownerless.isAlive(), "Range discarded a caster-owned or ownerless pin");
            scene.check(ItemStack.matches(expected, carrier.getMainHandItem()), "Range changed surviving pin or carrier data");
            scene.check(drop.isAlive() && ItemStack.matches(clean, drop.getItem()), "Range consumed or left a dropped carrier armed");
            scene.check(ItemStack.matches(protectedBefore, carrier.getOffhandItem()) && protectedDrop.isAlive()
                    && ItemStack.matches(protectedBefore, protectedDrop.getItem()) && onProtectedDrop.isAlive(),
                    "Range modified a stand-proof carrier or its pin");
            Vec3 pinPosition = Vec3.atCenterOf(placed).add(0, 0.54, 0);
            List<ClockBombEntity> transferred = scene.level.getEntitiesOfClass(ClockBombEntity.class,
                    new AABB(pinPosition, pinPosition).inflate(0.2), pin -> pin.getCenter().distanceToSqr(pinPosition) < 0.001);
            scene.extras.addAll(transferred);
            scene.check(transferred.size() == 1 && transferred.getFirst().isOwnedBy(caster)
                    && ItemStack.matches(new ItemStack(Items.DIRT), placer.getMainHandItem()),
                    "Range restored a disarmed placement pin or broke the creative transfer");
            scene.check(blasts.isEmpty() && movedIn.getHealth() == health, "Disarming a pin caused a blast");
            scene.check(smoke.isAlive() && scene.level.getBlockState(placed).is(Blocks.DIRT), "Range disturbed a finished world result");
        }
        finally {
            NeoForge.EVENT_BUS.unregister(listener);
            restoreTags.run();
            scene.level.setBlockAndUpdate(placed, before);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID)
    public static void contactDispelDisarmsOnlyExactCarriers(GameTestHelper helper) {
        Scene scene = new Scene(helper, 150);
        Player holder = scene.player("ContactDispel", 0, 0, -5);
        Player target = scene.player("ContactTarget", 0, 0, 5);
        Player gap = scene.player("ContactGap", 0, 0, 1);
        Player overlap = scene.player("ContactOverlap", 0, 0, 5.2);
        scene.check(target.getBoundingBox().intersects(overlap.getBoundingBox()), "Contact overlap fixture missed the target");
        ClockBombEntity targetPin = attachedPin(scene, target);
        ClockBombEntity holderPin = attachedPin(scene, holder);
        ClockBombEntity gapPin = attachedPin(scene, gap);
        ClockBombEntity overlapPin = attachedPin(scene, overlap);
        ClockBombEntity loosePin = scene.pin(target.getBoundingBox().getCenter(), 18, 3, 100);
        ClockBombEntity ownPin = attachedPin(scene, target);
        ownPin.setOwner(holder);
        scene.extras.add(ownPin);

        ItemStack clean = new ItemStack(Items.STICK);
        ItemStack armed = clean.copy();
        ArmedItems.setPins(armed, pinRecords(targetPin.writeStored()));
        target.setItemInHand(InteractionHand.MAIN_HAND, armed.copy());
        gap.setItemInHand(InteractionHand.MAIN_HAND, armed.copy());
        overlap.setItemInHand(InteractionHand.MAIN_HAND, armed.copy());
        ItemStack ownStack = clean.copy();
        ArmedItems.setPins(ownStack, pinRecords(ownPin.writeStored()));
        target.setItemInHand(InteractionHand.OFF_HAND, ownStack.copy());

        StandNullificationEvent.postContact(holder, List.of(target), BnrwkAddon.id("gametest_contact"));

        scene.check(targetPin.isRemoved() && holderPin.isRemoved() && ItemStack.matches(clean, target.getMainHandItem()),
                "Contact left a foreign pin armed on a listed body");
        scene.check(gapPin.isAlive() && ItemStack.matches(armed, gap.getMainHandItem()),
                "Contact disarmed the bystander in the gap");
        scene.check(overlapPin.isAlive() && ItemStack.matches(armed, overlap.getMainHandItem()),
                "Contact disarmed an unlisted overlapping bystander");
        scene.check(ownPin.isAlive() && ItemStack.matches(ownStack, target.getOffhandItem()) && loosePin.isAlive(),
                "Contact disarmed the holder's pin or a loose pin touching the target");
        helper.succeed();
    }

    private static ClockBombEntity attachedPin(Scene scene, Entity carrier) {
        Vec3 position = carrier.getBoundingBox().getCenter();
        ClockBombEntity pin = scene.pin(position, 18, 3, 100);
        pin.attachTo(carrier, position, Direction.UP, false);
        return pin;
    }

    private static ItemEntity carrierDrop(Scene scene, Vec3 position, ItemStack stack) {
        ItemEntity drop = new ItemEntity(scene.level, position.x, position.y, position.z, stack);
        drop.setNoGravity(true);
        drop.setPickUpDelay(100);
        scene.check(scene.level.addFreshEntity(drop), "Could not spawn the carried stack");
        scene.extras.add(drop);
        return drop;
    }

    private static ListTag pinRecords(CompoundTag... records) {
        ListTag pins = new ListTag();
        for (CompoundTag record : records) {
            pins.add(record.copy());
        }
        return pins;
    }

    private static ItemEntity aimedDrop(Scene scene, ItemStack stack) {
        ItemEntity drop = new ItemEntity(scene.level, scene.user.getX(), scene.user.getEyeY() - 0.1,
                scene.user.getZ() + 2, stack);
        drop.setNoGravity(true);
        drop.setPickUpDelay(100);
        scene.check(scene.level.addFreshEntity(drop), "Could not spawn bomb target");
        scene.user.lookAt(EntityAnchorArgument.Anchor.EYES, drop.getBoundingBox().getCenter());
        return drop;
    }

    private static ItemStack protectedFixture(GameTestHelper helper) {
        Item item = BuiltInRegistries.ITEM.get(TEST_PART);
        helper.assertTrue(item != Items.AIR, "GameTest stand-proof item was not registered");
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Protected carrier"));
        return stack;
    }

    private static Runnable bindFixtureTag(Item item) {
        Map<TagKey<Item>, List<Holder<Item>>> original = new IdentityHashMap<>();
        BuiltInRegistries.ITEM.getTags().forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
        original.putIfAbsent(STAND_PROOF, List.of());
        Map<TagKey<Item>, List<Holder<Item>>> modified = new IdentityHashMap<>(original);
        List<Holder<Item>> protectedItems = new ArrayList<>(original.getOrDefault(STAND_PROOF, List.of()));
        protectedItems.add(item.builtInRegistryHolder());
        modified.put(STAND_PROOF, protectedItems);
        BuiltInRegistries.ITEM.bindTags(modified);
        return () -> BuiltInRegistries.ITEM.bindTags(original);
    }

    private static final class Scene implements GameTestListener {
        final GameTestHelper helper;
        final ServerLevel level;
        final Vec3 origin;
        final Player user;
        final StandPower power;
        final BnrwkStandEntity stand;
        final List<Entity> extras = new ArrayList<>();
        boolean closed;

        Scene(GameTestHelper helper, int height) {
            this(helper, height, 4);
        }

        Scene(GameTestHelper helper, int height, int resolve) {
            this.helper = helper;
            level = helper.getLevel();
            BlockPos base = helper.absolutePos(BlockPos.ZERO);
            ChunkPos chunk = new ChunkPos(base);
            origin = new Vec3(chunk.getMiddleBlockX() + 0.5, base.getY() + height, chunk.getMiddleBlockZ() + 0.5);
            helper.testInfo.addListener(this);
            user = player("BnrwkTest", 0, 0, 0);
            power = PowerClass.STAND.attachGet(user);
            var type = BnrwkAddon.STAND.get();
            check(StandPowerTransitions.insert(power, new StandInstance(type)).applied(), "Could not grant registered Stand");
            power.setResolveLevel(resolve);
            for (Move move : Move.values()) {
                if (move.resolve > 0 && move.resolve <= resolve) {
                    UNLOCKS.forceUnlock(power, move.id);
                }
            }
            check(type.summon(user, power), "Could not summon registered BNRWK");
            check(power.getSummonedStandEntity() instanceof BnrwkStandEntity, "Wrong summoned body");
            stand = (BnrwkStandEntity) power.getSummonedStandEntity();
            stand.summonLockTicks = 0;
            stand.gradualSummonWeaknessTicks = 0;
            power.setStamina(power.getMaxStamina());
        }

        Player player(String name, double x, double y, double z) {
            Player player = new Player(level, BlockPos.ZERO, 0, new GameProfile(UUID.randomUUID(), name)) {
                @Override public boolean isCreative() { return false; }
                @Override public boolean isSpectator() { return false; }
            };
            player.setNoGravity(true);
            player.moveTo(origin.x + x, origin.y + y, origin.z + z, 0, 0);
            check(level.addFreshEntity(player), "Could not add player " + name);
            extras.add(player);
            return player;
        }

        Cow cow(double x, double y, double z) {
            Cow cow = EntityType.COW.create(level);
            check(cow != null, "Could not create target");
            cow.setNoAi(true);
            cow.setNoGravity(true);
            cow.moveTo(origin.x + x, origin.y + y, origin.z + z, 0, 0);
            check(level.addFreshEntity(cow), "Could not add target");
            extras.add(cow);
            return cow;
        }

        ClockBombEntity pin(Vec3 at, float damage, float radius, int fuse) {
            ClockBombEntity pin = new ClockBombEntity(level);
            pin.setOwner(user);
            pin.configure(damage, radius, fuse, false);
            pin.stickAt(at, Direction.UP);
            check(level.addFreshEntity(pin), "Could not add pin");
            return pin;
        }

        AABB area() {
            // the tests share one chunk column, 12 blocks apart
            return new AABB(origin, origin).inflate(20, 4, 20);
        }

        List<ClockBombEntity> pins() {
            return ownedEntities(ClockBombEntity.class, pin -> pin.isOwnedBy(user));
        }

        List<AreaEffectCloud> clouds() {
            return ownedEntities(AreaEffectCloud.class, cloud -> cloud.getOwner() == user);
        }

        private <T extends Entity> List<T> ownedEntities(Class<T> type, Predicate<T> owned) {
            List<T> found = new ArrayList<>();
            for (Entity entity : level.getAllEntities()) {
                if (entity.isAlive() && type.isInstance(entity)) {
                    T candidate = type.cast(entity);
                    if (owned.test(candidate)) {
                        found.add(candidate);
                    }
                }
            }
            return found;
        }

        void press(Move move) {
            var selected = resolve(move);
            check(selected != null && AbilityInput.withConditionCheck(selected, user, InputMethod.CLICK),
                    "Registered input was refused: " + move.id);
            BufferingState state = BufferingState.clickOnly();
            AbilityInput.keyPress(KEY, selected.ability, user, null, InputMethod.CLICK, 0, state,
                    power.getAbility(move.id).getAbilityId());
            EntityActionInstance action = stand.getCurStandAction();
            check(state.isActionSuccess && action != null && action.ability == selected.ability,
                    "Registered input did not install its real action: " + move.id);
        }

        void refuse(Move move, String detail) {
            var selected = resolve(move);
            check(selected != null, "Missing registered input: " + move.id);
            float stamina = power.getStamina();
            if (AbilityInput.withConditionCheck(selected, user, InputMethod.CLICK)) {
                AbilityInput.keyPress(KEY, selected.ability, user, null, InputMethod.CLICK, 0, BufferingState.clickOnly(),
                        power.getAbility(move.id).getAbilityId());
                check(false, detail + " reached the action slot with cooldown " + power.getAbilityCooldown(move.id));
            }
            check(stand.getCurStandAction() == null && power.getAbilityCooldown(move.id) == 0,
                    detail + " still started an action or a cooldown");
            near(stamina, power.getStamina(), detail + " still took stamina");
        }

        private AbilityConditionCheck resolve(Move move) {
            try {
                Field cached = Power.class.getDeclaredField("cachedMovesThisTick");
                cached.setAccessible(true);
                cached.setBoolean(power, false);
            }
            catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Power.cachedMovesThisTick is not reachable", e);
            }
            return power.updateAvailableMoves().getContextVariationContainer(power.getAbility(move.id));
        }

        void near(double expected, double actual, String detail) {
            check(Math.abs(expected - actual) <= 0.01, detail + ": expected " + expected + ", got " + actual);
        }

        void check(boolean ok, String detail) {
            helper.assertTrue(ok, detail);
        }

        private void close() {
            if (closed) return;
            closed = true;
            AbilityInput.keyRelease(KEY, user);
            if (power != null && power.isSummoned()) {
                BnrwkAddon.STAND.get().forceUnsummon(user, power);
            }
            pins().forEach(Entity::discard);
            clouds().forEach(Entity::discard);
            level.getEntitiesOfClass(ItemEntity.class, area()).forEach(Entity::discard);
            for (Entity e : extras) {
                UseKeyTracker.set(e.getUUID(), false);
                e.discard();
            }
        }

        @Override public void testStructureLoaded(GameTestInfo info) {}
        @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo info, GameTestInfo rerun, GameTestRunner runner) { close(); }
    }
}
