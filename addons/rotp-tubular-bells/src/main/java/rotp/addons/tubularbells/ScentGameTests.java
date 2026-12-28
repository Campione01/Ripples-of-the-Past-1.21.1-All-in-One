package rotp.addons.tubularbells;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.history.ProofItems;
import rotp.core.api.history.WorldCopies;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TubularBellsAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ScentGameTests {
    private ScentGameTests() {}

    @GameTest(template = "balloon_room", templateNamespace = TubularBellsAddon.MOD_ID)
    public static void scentLocksOneTargetThroughCover(GameTestHelper helper) {
        Player user = user(helper);
        var passive = helper.spawnWithNoFreeWill(EntityType.COW, 4, 2, 3);
        var near = helper.spawnWithNoFreeWill(EntityType.HUSK, 6, 2, 3);
        var far = helper.spawnWithNoFreeWill(EntityType.HUSK, 3, 2, 12);
        helper.assertTrue(!Scent.isHostile(user, passive) && track(user) == near,
                "An unmarked balloon must choose the nearest hostile, ignoring the closer cow");
        user.lookAt(Anchor.EYES, far.getEyePosition());
        Entity aimed = Scent.aim(user);
        helper.assertTrue(aimed == far && Scent.tag(user, aimed) && Scent.remaining(user) == 400,
                "The initial ray should register exactly the far husk for 400 ticks");
        helper.setBlock(3, 3, 7, Blocks.STONE);
        far.setInvisible(true);
        helper.runAfterDelay(1, () -> {
            helper.assertTrue(Scent.aim(user) == null, "A fresh scent cannot be obtained through solid stone");
            helper.assertTrue(track(user) == far && Scent.remaining(user) == 399,
                    "Cover or invisibility lost a registered scent to another husk");
            helper.assertTrue(Scent.target(user, user.position(), 4) == null,
                    "An out-of-range mark must not select the nearer hostile");
            helper.assertTrue(!Scent.tag(user, null) && track(user) == far,
                    "Empty hands must not overwrite a valid mark");
            helper.assertTrue(Scent.tag(user, near) && track(user) == near,
                    "A fresh sniff did not change the scent for the next launch");
            helper.succeed();
        });
    }

    @GameTest(template = "balloon_room", templateNamespace = TubularBellsAddon.MOD_ID)
    public static void sniffRangeSeparatesBodiesFromClues(GameTestHelper helper) {
        Player user = user(helper);
        user.setPos(helper.absoluteVec(new Vec3(0.5, 2, 0.5)));
        var body = helper.spawnWithNoFreeWill(EntityType.HUSK, 0, 2, 11);
        user.lookAt(Anchor.EYES, body.getEyePosition());
        helper.assertTrue(Scent.aim(user) == null && !Scent.tag(user, body),
                "Neither the crosshair nor a direct request may sniff a body eleven blocks away");
        body.setPos(user.position().add(0, 0, 10));
        user.lookAt(Anchor.EYES, body.getEyePosition());
        helper.assertTrue(Scent.aim(user) == body && Scent.tag(user, body),
                "A direct sniff must reach ten blocks");
        ItemEntity clue = bread(helper, 14, 14);
        user.lookAt(Anchor.EYES, clue.getBoundingBox().getCenter());
        helper.assertTrue(Scent.aim(user) == clue && Scent.tag(user, clue)
                        && !Scent.tag(user, bread(helper, 15, 15))
                        && Scent.target(user, user.position(), 24) == clue,
                "Only clues keep twenty-block reach, with no overwrite from beyond that limit");
        helper.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = TubularBellsAddon.MOD_ID)
    public static void retagDoesNotRedirectReleasedDog(GameTestHelper helper) {
        var user = helper.spawnWithNoFreeWill(EntityType.VILLAGER, 4, 2, 4);
        PowerClass.STAND.attachGet(user).setStand(TubularBellsAddon.STAND.get());
        var first = helper.spawnWithNoFreeWill(EntityType.VILLAGER, 4, 2, 10);
        var second = helper.spawnWithNoFreeWill(EntityType.VILLAGER, 8, 2, 4);
        helper.assertTrue(Scent.tag(user, first), "The first body was not registered");
        BalloonEntity dog = new BalloonEntity(TubularBellsAddon.BALLOON.get(), helper.getLevel());
        dog.launch(user, BalloonForm.DOG, user.position().add(0, 0.8, 0));
        helper.assertTrue(helper.getLevel().addFreshEntity(dog), "Could not launch a hunter");
        BellState.track(user, dog);
        helper.runAfterDelay(2, () -> {
            CompoundTag saved = dog.saveWithoutId(new CompoundTag());
            helper.assertTrue(Scent.tag(user, second) && Scent.target(user, user.position(), 12) == second
                            && Scent.target(user, dog.position(), 12, dog.scent()) == first,
                    "A fresh sniff overwrote a dog already in flight");
            dog.load(saved);
            helper.assertTrue(Scent.target(user, dog.position(), 12, dog.scent()) == first
                            && Scent.target(user, user.position(), 7, null) != second,
                    "Reloading a dog or resolving an unmarked launch borrowed the later scent");
        });
        helper.runAfterDelay(34, () -> {
            helper.assertTrue(first.getHealth() < first.getMaxHealth() && second.getHealth() == second.getMaxHealth()
                            && dog.isRemoved(),
                    "The live dog must strike only its original victim after a retag and reload");
            helper.succeed();
        });
    }

    @GameTest(template = "balloon_room", templateNamespace = TubularBellsAddon.MOD_ID)
    public static void victimTossDivertsTheOriginalTrail(GameTestHelper helper) {
        Player user = user(helper);
        Player other = user(helper);
        Player victim = user(helper);
        victim.setPos(user.position().add(0, 0, 5));
        victim.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD, 2));
        var next = helper.spawnWithNoFreeWill(EntityType.COW, 6, 2, 3);
        helper.assertTrue(Scent.tag(user, victim), "Could not register a living player");
        Scent first = Scent.capture(user);
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(Scent.tag(user, next) && Scent.tag(other, victim), "Could not prepare a second scent");
            ItemEntity thrown = victim.drop(victim.getMainHandItem().split(1), true);
            helper.assertTrue(thrown != null && thrown.getItem().getCount() == 1
                            && victim.getMainHandItem().getCount() == 1 && track(user) == next
                            && Scent.target(user, user.position(), 12, first) == thrown
                            && Scent.itemMarked(other) && track(other) == thrown
                            && first.until() - helper.getLevel().getGameTime() == 397 && Scent.remaining(other) == 400,
                    "The toss must divert both original hunts without changing a later sniff or either deadline");
            var picker = helper.spawnWithNoFreeWill(EntityType.VILLAGER, 3, 2, 8);
            InventoryCarrier.pickUpItem(picker, picker, thrown);
            helper.assertTrue(thrown.isRemoved() && Scent.target(user, user.position(), 12, first) == picker
                            && track(other) == picker && track(user) == next,
                    "A transferred stack did not lead the original hunters to its new carrier");
            helper.succeed();
        });
    }

    @GameTest(template = "balloon_room", templateNamespace = TubularBellsAddon.MOD_ID)
    public static void releasedHuntFollowsTheActualMobDrop(GameTestHelper helper) {
        Player user = user(helper);
        var victim = helper.spawnWithNoFreeWill(EntityType.HUSK, 3, 2, 8);
        victim.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BREAD, 2));
        helper.assertTrue(Scent.tag(user, victim), "Could not register the mob");
        CompoundTag saved = new CompoundTag();
        Scent.save(saved, Scent.capture(user));
        bread(helper, 3, 5);
        helper.assertTrue(track(user) == victim && !Scent.itemMarked(user),
                "An unrelated item of the same type diverted the hunt");
        ItemEntity drop = victim.spawnAtLocation(victim.getMainHandItem().split(1));
        helper.assertTrue(drop != null && Scent.itemMarked(user) && track(user) == drop
                        && victim.getMainHandItem().getCount() == 1 && Scent.tag(user, victim)
                        && track(user) == victim && Scent.target(user, user.position(), 12, Scent.load(saved)) == drop,
                "Only the actual mob drop should carry the old scent across a reload and a new sniff");
        helper.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = TubularBellsAddon.MOD_ID)
    public static void removedArmorDivertsOnlyItsOwnHunt(GameTestHelper helper) {
        Player user = user(helper);
        var victim = helper.spawnWithNoFreeWill(EntityType.HUSK, 3, 2, 8);
        var other = helper.spawnWithNoFreeWill(EntityType.HUSK, 5, 2, 7);
        var helmet = new ItemStack(Items.IRON_HELMET);
        victim.setItemSlot(EquipmentSlot.HEAD, helmet);
        victim.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        helper.assertTrue(Scent.tag(user, victim), "Could not register the armored victim");
        Scent first = Scent.capture(user);
        helmet.setDamageValue(1);
        victim.detectEquipmentUpdates();
        victim.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
        victim.detectEquipmentUpdates();
        helper.assertTrue(!Scent.itemMarked(user) && track(user) == victim, "Armor wear diverted a hunt");
        victim.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        victim.setItemSlot(EquipmentSlot.OFFHAND, helmet);
        victim.detectEquipmentUpdates();
        helper.assertTrue(Scent.itemMarked(user) && track(user) == null,
                "Removing one piece must spare the wearer without choosing the nearby husk");
        var friend = helper.spawnWithNoFreeWill(EntityType.WOLF, 6, 2, 8);
        friend.setOwnerUUID(user.getUUID());
        friend.setTame(true, false);
        CreatureBonds.invalidate(friend);
        victim.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        friend.setItemSlot(EquipmentSlot.MAINHAND, helmet);
        helper.assertTrue(track(user) == null && Scent.tag(user, victim),
                "A friendly armor carrier must be spared, and a new sniff must remain possible");
        friend.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        other.setItemSlot(EquipmentSlot.HEAD, helmet);
        helper.assertTrue(track(user) == victim && Scent.target(user, user.position(), 12, first) == other
                        && helmet.getDamageValue() == 1,
                "A fresh sniff of the same body stole the first hunt from its actual armor carrier");
        helper.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = TubularBellsAddon.MOD_ID)
    public static void clearingHarmWashesOnlyTheSelectedTrail(GameTestHelper helper) {
        Player caster = user(helper);
        Player other = user(helper);
        var hunter = helper.spawnWithNoFreeWill(EntityType.HUSK, 4, 2, 4);
        var friend = helper.spawnWithNoFreeWill(EntityType.VILLAGER, 4, 2, 8);
        var before = WorldCopies.takeEntity(hunter);
        helper.assertTrue(before != null && Scent.tag(other, caster) && Scent.tag(hunter, friend),
                "Could not scent the user and the friendly creature");
        Scent launched = Scent.capture(hunter);
        WorldCopies.load(hunter, before, ProofItems.STAY);
        var zero = ResourceLocation.fromNamespaceAndPath("geraddon", "return_to_zero");
        StandNullificationEvent.postStandHarm(caster, caster, zero);
        helper.assertTrue(!Scent.marked(other) && Scent.target(hunter, hunter.position(), 12, launched) == friend,
                "Washing the user left their scent or ended another hunt");
        StandNullificationEvent.postStandHarm(caster, friend, zero);
        helper.assertTrue(!Scent.marked(hunter) && !Scent.marked(hunter, launched) && !Scent.canTag(hunter, friend),
                "The restored hunter kept the trail or could immediately pick it up again");
        helper.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = TubularBellsAddon.MOD_ID, timeoutTicks = 90)
    public static void waterWashesOnlyTheSoakedTrail(GameTestHelper helper) {
        Player user = user(helper);
        var hunter = helper.spawnWithNoFreeWill(EntityType.VILLAGER, 4, 2, 4);
        var victim = helper.spawnWithNoFreeWill(EntityType.HUSK, 3, 2, 7);
        var other = helper.spawnWithNoFreeWill(EntityType.HUSK, 9, 2, 7);
        victim.setNoAi(true);
        helper.assertTrue(Scent.tag(user, victim) && Scent.tag(hunter, victim), "Could not register the soaking victim");
        Scent first = Scent.capture(user);
        helper.assertTrue(Scent.tag(user, other), "Could not set an independent dry scent");
        helper.setBlock(2, 2, 7, Blocks.STONE);
        helper.setBlock(4, 2, 7, Blocks.STONE);
        helper.setBlock(3, 2, 6, Blocks.STONE);
        helper.setBlock(3, 2, 8, Blocks.STONE);
        helper.setBlock(3, 2, 7, Blocks.WATER);
        helper.runAfterDelay(4, () -> helper.setBlock(3, 2, 7, Blocks.AIR));
        helper.runAfterDelay(6, () -> helper.setBlock(3, 2, 7, Blocks.WATER));
        helper.runAfterDelay(65, () -> helper.assertTrue(victim.isInWater() && Scent.marked(hunter)
                        && Scent.target(user, user.position(), 12, first) == victim,
                "An interrupted soak must restart the sixty-tick count"));
        helper.runAfterDelay(66, () -> {
            helper.assertTrue(!Scent.marked(hunter) && Scent.remaining(hunter) == 0 && !Scent.canTag(hunter, victim)
                            && !Scent.marked(user, first) && Scent.target(user, user.position(), 12, first) == other
                            && Scent.isHostile(user, victim, null) && Scent.marked(user) && track(user) == other,
                    "Washing must clear the old trail without reacquiring that hostile or erasing an unrelated scent");
            helper.succeed();
        });
    }

    @GameTest(template = "balloon_room", templateNamespace = TubularBellsAddon.MOD_ID)
    public static void droppedScentFollowsPickupAndHandoff(GameTestHelper helper) {
        Player user = user(helper);
        Player other = user(helper);
        var closer = bread(helper, 6, 4);
        var tagged = bread(helper, 3, 10);
        user.lookAt(Anchor.EYES, tagged.getBoundingBox().getCenter());
        Entity aimed = Scent.aim(user);
        helper.assertTrue(aimed == tagged && Scent.tag(user, aimed) && Scent.tag(other, closer),
                "The ray must include dropped stacks and allow independent scents");
        helper.assertTrue(track(user) == tagged && track(other) == closer,
                "Another user's identical, nearer stack stole the scent");
        var picker = helper.spawnWithNoFreeWill(EntityType.VILLAGER, 3, 2, 10);
        InventoryCarrier.pickUpItem(picker, picker, tagged);
        helper.assertTrue(tagged.isRemoved() && track(user) == picker,
                "Picking up the scented item must redirect the balloon to its carrier");
        var recipient = helper.spawnWithNoFreeWill(EntityType.HUSK, 9, 2, 9);
        recipient.setItemSlot(EquipmentSlot.OFFHAND, picker.getInventory().removeItemNoUpdate(0));
        helper.runAfterDelay(1, () -> {
            helper.assertTrue(track(user) == recipient && track(other) == closer,
                    "The scent did not follow the item to a new offhand independently of the other user's mark");
            helper.succeed();
        });
    }

    @GameTest(template = "balloon_room", templateNamespace = TubularBellsAddon.MOD_ID)
    public static void heldScentSurvivesThrowAndProtectsFriends(GameTestHelper helper) {
        Player user = user(helper);
        helper.spawnWithNoFreeWill(EntityType.HUSK, 4, 2, 6);
        user.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.BREAD, 2));
        helper.assertTrue(Scent.tag(user, null) && Scent.itemMarked(user) && track(user) == null,
                "A held scent must suppress unmarked hunting without targeting its caster");
        ItemEntity thrown = user.drop(user.getOffhandItem().split(1), true);
        helper.assertTrue(thrown != null && track(user) == thrown && user.getOffhandItem().getCount() == 1,
                "Throwing a single item from a marked stack must transfer scent without consuming the other item");
        thrown.setDeltaMovement(Vec3.ZERO);
        thrown.setNoGravity(true);
        helper.runAfterDelay(1, () -> {
            FakePlayer picker = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "tbb-picker"));
            picker.setGameMode(GameType.SURVIVAL);
            picker.setPos(thrown.position());
            picker.getInventory().setItem(0, new ItemStack(Items.STONE));
            helper.getLevel().addNewPlayer(picker);
            try {
                thrown.setNoPickUpDelay();
                thrown.playerTouch(picker);
                helper.assertTrue(thrown.isRemoved() && picker.getInventory().getItem(1).is(Items.BREAD)
                                && track(user) == picker,
                        "A player's ordinary inventory must carry the scent after pickup");
                var friend = helper.spawnWithNoFreeWill(EntityType.WOLF, 8, 2, 6);
                friend.setOwnerUUID(user.getUUID());
                friend.setTame(true, false);
                CreatureBonds.invalidate(friend);
                friend.setItemSlot(EquipmentSlot.MAINHAND, picker.getInventory().removeItemNoUpdate(1));
                helper.assertTrue(!Scent.canHarm(user, friend) && !Scent.tag(user, friend)
                                && Scent.itemMarked(user) && track(user) == null,
                        "An allied carrier must not be targeted, nor release the hunt onto an unrelated husk");
            }
            finally {
                helper.getLevel().removePlayerImmediately(picker, Entity.RemovalReason.DISCARDED);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "balloon_room", templateNamespace = TubularBellsAddon.MOD_ID, timeoutTicks = 430)
    public static void scentExpiresAndHuntingResumes(GameTestHelper helper) {
        Player user = user(helper);
        var hostile = helper.spawnWithNoFreeWill(EntityType.HUSK, 6, 2, 3);
        var item = bread(helper, 8, 6);
        helper.assertTrue(Scent.tag(user, item), "A dropped decoy must be markable");
        Scent snapshot = Scent.capture(user);
        helper.runAfterDelay(399, () -> helper.assertTrue(Scent.remaining(user) == 1 && track(user) == item,
                "The scent must last through the last tick of its twenty seconds"));
        helper.runAfterDelay(400, () -> {
            helper.assertTrue(!Scent.marked(user) && !Scent.itemMarked(user) && track(user) == hostile
                            && !Scent.marked(user, snapshot)
                            && Scent.target(user, user.position(), 12, snapshot) == hostile,
                    "The nearest hostile must be eligible again at the expiry tick");
            ScentDecoy.clean(item, helper.getLevel().getGameTime());
            helper.assertTrue(ItemStack.isSameItemSameComponents(item.getItem(), new ItemStack(Items.BREAD)),
                    "The expired decoy must stack with ordinary bread again");
            helper.succeed();
        });
    }

    @GameTest(template = "balloon_room", templateNamespace = TubularBellsAddon.MOD_ID)
    public static void aReloadedStackKeepsItsLaunchedHunt(GameTestHelper h) {
        Player user = user(h);
        ItemEntity clue = bread(h, 4, 9);
        h.assertTrue(Scent.tag(user, clue), "Cannot scent the clue");
        CompoundTag saved = new CompoundTag();
        Scent.save(saved, Scent.capture(user));
        ItemStack stack = clue.getItem();
        clue.setItem(ItemStack.parse(h.getLevel().registryAccess(), stack.save(h.getLevel().registryAccess())).orElseThrow());
        h.assertTrue(Scent.target(user, user.position(), 12, Scent.load(saved)) == clue,
                "Saving and reloading the item lost the active scent");
        h.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = TubularBellsAddon.MOD_ID)
    public static void anotherHoldersSplitCannotDivertABody(GameTestHelper h) {
        Player user = user(h);
        var victim = h.spawnWithNoFreeWill(EntityType.HUSK, 3, 2, 8);
        var other = h.spawnWithNoFreeWill(EntityType.VILLAGER, 5, 2, 6);
        ItemStack stack = new ItemStack(Items.BREAD, 3);
        user.setItemInHand(InteractionHand.MAIN_HAND, stack);
        h.assertTrue(Scent.tag(user, null), "Cannot mark the original item");
        Scent item = Scent.capture(user);
        victim.setItemSlot(EquipmentSlot.MAINHAND, stack.split(2));
        h.assertTrue(Scent.tag(user, victim), "Cannot sniff the holder");
        ItemEntity unrelated = other.spawnAtLocation(stack.split(1));
        h.assertTrue(unrelated != null && Scent.target(user, user.position(), 12, item) == unrelated
                        && !Scent.itemMarked(user) && track(user) == victim,
                "Dropping another holder's split diverted the body hunt");
        ItemEntity actual = victim.spawnAtLocation(victim.getMainHandItem().split(1));
        h.assertTrue(actual != null && Scent.itemMarked(user) && track(user) == unrelated,
                "The actual drop must divert to the nearest eligible split");
        h.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = TubularBellsAddon.MOD_ID)
    public static void aRejectedTossCannotDivertABody(GameTestHelper h) {
        Player user = user(h);
        Player victim = user(h);
        victim.setPos(user.position().add(0, 0, 5));
        victim.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD, 2));
        h.assertTrue(Scent.tag(user, victim), "Cannot scent the thrower");
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.EntityJoinLevelEvent> deny = event -> {
            if (event.getEntity() instanceof ItemEntity drop && drop.getOwner() == victim) event.setCanceled(true);
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(deny);
        try {
            ItemEntity rejected = victim.drop(victim.getMainHandItem().split(1), true);
            h.assertTrue(rejected != null && !rejected.isAddedToLevel() && !Scent.itemMarked(user)
                            && Scent.marked(user), "A rejected drop stole the original trail");
        } finally {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(deny);
        }
        ItemEntity accepted = victim.drop(victim.getMainHandItem().split(1), true);
        h.assertTrue(accepted != null && track(user) == accepted, "A subsequent admitted toss must divert the hunt");
        h.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = TubularBellsAddon.MOD_ID)
    public static void birdsShareTheSearchButPickTheirOwnSplit(GameTestHelper h) {
        Player user = user(h);
        ItemEntity first = bread(h, 3, 10);
        first.getItem().grow(1);
        h.assertTrue(Scent.tag(user, first), "Cannot scent the split");
        ItemEntity second = bread(h, 10, 10);
        second.setItem(first.getItem().split(1));
        Vec3 at = user.position().add(3, 0, 1);
        int[] reads = {0};
        ItemEntity unrelated = new ItemEntity(h.getLevel(), at.x, at.y, at.z, new ItemStack(Items.STONE)) {
            @Override
            public ItemStack getItem() {
                reads[0]++;
                return super.getItem();
            }
        };
        h.assertTrue(h.getLevel().addFreshEntity(unrelated), "Could not add the search witness");
        BalloonEntity left = new BalloonEntity(TubularBellsAddon.BALLOON.get(), h.getLevel());
        BalloonEntity right = new BalloonEntity(TubularBellsAddon.BALLOON.get(), h.getLevel());
        left.launch(user, BalloonForm.SWAN, user.position());
        right.launch(user, BalloonForm.SWAN, user.position().add(7, 0, 0));
        reads[0] = 0;
        left.tick();
        right.tick();
        h.assertTrue(reads[0] == 1 && Math.abs(left.getDeltaMovement().x) < 0.001
                        && Math.abs(right.getDeltaMovement().x) < 0.001 && right.getDeltaMovement().z > 0,
                "Repeated search or wrong split, unrelated stack reads: " + reads[0]);
        h.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = TubularBellsAddon.MOD_ID)
    public static void storedCopiesStackAgainAtExpiry(GameTestHelper h) {
        var chestPos = new net.minecraft.core.BlockPos(4, 2, 5);
        var hopperPos = chestPos.east();
        h.setBlock(chestPos, Blocks.CHEST);
        h.setBlock(hopperPos, Blocks.HOPPER);
        var chest = (net.minecraft.world.Container) h.getLevel().getBlockEntity(h.absolutePos(chestPos));
        var hopper = (net.minecraft.world.Container) h.getLevel().getBlockEntity(h.absolutePos(hopperPos));
        ItemStack bread = new ItemStack(Items.BREAD, 2);
        ScentDecoy.mark(bread, h.getLevel().getGameTime() + 4);
        chest.setItem(0, bread);
        hopper.setItem(0, chest.removeItem(0, 1));
        hopper.setChanged();
        h.assertTrue(ScentDecoy.on(chest.getItem(0)) != null && ScentDecoy.on(hopper.getItem(0)) != null,
                "No scent before expiry");
        h.runAfterDelay(26, () -> {
            ItemStack ordinary = new ItemStack(Items.BREAD);
            h.assertTrue(ItemStack.isSameItemSameComponents(chest.getItem(0), ordinary)
                            && ItemStack.isSameItemSameComponents(hopper.getItem(0), ordinary),
                    "Expired scent prevented chest or hopper stacking");
            h.succeed();
        });
    }

    private static Player user(GameTestHelper helper) {
        Player user = helper.makeMockPlayer(GameType.SURVIVAL);
        user.setPos(helper.absoluteVec(new Vec3(3.5, 2, 3.5)));
        return user;
    }

    private static ItemEntity bread(GameTestHelper helper, int x, int z) {
        Vec3 pos = helper.absoluteVec(new Vec3(x + 0.5, 2.25, z + 0.5));
        ItemEntity item = new ItemEntity(helper.getLevel(), pos.x, pos.y, pos.z, new ItemStack(Items.BREAD));
        item.setDeltaMovement(Vec3.ZERO);
        item.setNoGravity(true);
        item.setNeverPickUp();
        helper.assertTrue(helper.getLevel().addFreshEntity(item), "Failed to spawn the decoy");
        return item;
    }

    private static Entity track(Player user) {
        return Scent.target(user, user.position(), 12);
    }
}
