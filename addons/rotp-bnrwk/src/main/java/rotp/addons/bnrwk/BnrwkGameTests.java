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
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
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
import rotp.core.api.power.PowerSkillUnlocks;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder(BnrwkAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BnrwkGameTests {
    private static final short KEY = 1;
    private static final PowerSkillUnlocks.Owner UNLOCKS = PowerSkillUnlocks.register(BnrwkAddon.id("gametest"));

    private static final TagKey<Item> STAND_PROOF = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));
    private static final ResourceLocation TEST_PART = BnrwkAddon.id("stand_proof_test_part");

    private BnrwkGameTests() {}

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
            power.setResolveLevel(4);
            for (Move move : Move.values()) {
                if (move.resolve > 0) {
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
