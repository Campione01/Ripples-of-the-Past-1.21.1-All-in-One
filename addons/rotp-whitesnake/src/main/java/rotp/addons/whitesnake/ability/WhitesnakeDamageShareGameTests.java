package rotp.addons.whitesnake.ability;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import com.google.common.collect.ImmutableList;
import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.whitesnake.WhitesnakeAddon;
import rotp.addons.whitesnake.blockentity.MeltHeartBlockEntity;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandTuning;

/**
 * R772.1 EV-STANDCFG item3: the melt Whitesnake leaves on the ground hurts from the block, with no Stand code running, so
 * it is applied in its owner's name: a damage share of 50 % to mobs halves the 0.5 it deals a creature in it.
 */
@GameTestHolder(WhitesnakeAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WhitesnakeDamageShareGameTests {
    private WhitesnakeDamageShareGameTests() {}

    @GameTest(template = "empty", templateNamespace = "rotp_ws_memory", timeoutTicks = 40)
    public static void theMeltsDamageTakesTheStandsDamageShare(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        StandTuning tuning = WhitesnakeAddon.WHITESNAKE.get().getTuning();
        BlockPos at = helper.absolutePos(new BlockPos(2, 2, 2));
        FakePlayer owner = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "ws-melt-share"));
        owner.setPos(at.getX() + 6.5D, at.getY(), at.getZ() + 0.5D);
        owner.setNoGravity(true);
        level.addNewPlayer(owner);
        Cow cow = EntityType.COW.create(level);
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.moveTo(at.getX() + 0.5D, at.getY(), at.getZ() + 0.5D, 0.0F, 0.0F);
        try {
            StandPower power = PowerClass.STAND.attachGet(owner);
            power.setStand(WhitesnakeAddon.WHITESNAKE.get());
            helper.assertTrue(level.addFreshEntity(cow), "Fixture: the cow was not added");
            level.setBlockAndUpdate(at, WhitesnakeAddon.MELT_HEART_BLOCK.get().defaultBlockState());
            helper.assertTrue(level.getBlockEntity(at) instanceof MeltHeartBlockEntity, "Fixture: no melt on the ground");
            ((MeltHeartBlockEntity) level.getBlockEntity(at)).initialize(owner.getUUID());
            BlockState melt = level.getBlockState(at);
            float whole = meltDamage(level, melt, at, cow);
            helper.assertTrue(Math.abs(whole - 0.5F) < 1.0E-4F,
                    "At the default share the melt deals 0.5; the cow took " + whole);
            JsonObject half = new JsonObject();
            half.addProperty("damageVsMobs", 50);
            tuning.applyConfig(half);
            float halved = meltDamage(level, melt, at, cow);
            helper.assertTrue(Math.abs(halved - 0.25F) < 1.0E-4F,
                    "At 50 % damage to mobs the melt deals 0.25; the cow took " + halved);
        }
        finally {
            tuning.restoreDefaults();
            level.removeBlock(at, false);
            cow.discard();
            level.removePlayerImmediately(owner, Entity.RemovalReason.DISCARDED);
        }
        helper.succeed();
    }

    /*
     * UF4-CG-D07: the melt a creature's Whitesnake leaves spares whom the creature's Stand spares: its owner and a player
     * he may not harm (a fake player harms none) stand in it neither slowed nor blinded, where a cow is slowed, blinded
     * and hurt as by a player's melt. A client knows no bonds: the server lists the players the melt spares, a friend
     * who comes later too, and sends them with the melt; a wild creature's melt lists none.
     */
    @GameTest(template = "empty", templateNamespace = "rotp_ws_memory", timeoutTicks = 40)
    public static void aCreaturesMeltSparesItsOwnerAndHisFriends(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockPos wildAt = at.offset(0, 0, 2);
        FakePlayer owner = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "ws-melt-pet-owner"));
        FakePlayer friend = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "ws-melt-pet-friend"));
        FakePlayer late = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "ws-melt-pet-late"));
        Wolf wolf = EntityType.WOLF.create(level);
        Cow cow = EntityType.COW.create(level);
        Zombie wild = EntityType.ZOMBIE.create(level);
        Horse horse = new Horse(EntityType.HORSE, level);
        Runnable cleanup = () -> {
            level.removeBlock(at, false);
            level.removeBlock(wildAt, false);
            wolf.discard();
            cow.discard();
            wild.discard();
            for (FakePlayer player : List.of(owner, friend, late)) {
                level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
            }
        };
        try {
            for (FakePlayer player : List.of(owner, friend)) {
                player.setPos(at.getX() + 0.5D, at.getY(), at.getZ() + 0.5D);
                player.setNoGravity(true);
                level.addNewPlayer(player);
            }
            for (LivingEntity mob : List.of(wolf, cow)) {
                mob.setNoGravity(true);
                mob.moveTo(at.getX() + (mob == wolf ? 4.5D : 0.5D), at.getY(), at.getZ() + 0.5D, 0.0F, 0.0F);
            }
            wolf.setNoAi(true);
            cow.setNoAi(true);
            wolf.setTame(true, false);
            wolf.setOwnerUUID(owner.getUUID());
            helper.assertTrue(level.addFreshEntity(wolf) && level.addFreshEntity(cow), "Fixture: the wolf or the cow was not added");
            CreatureBonds.invalidate(wolf);
            StandPower wolfPower = PowerClass.STAND.attachGet(wolf);
            wolfPower.setStand(WhitesnakeAddon.WHITESNAKE.get());
            // the melt stays only while its owner holds the skill (MeltHeartBlockEntity#serverTick)
            wolfPower.skipProgression();
            helper.assertTrue(WhitesnakeAddon.holdsWhitesnakeSkill(wolf, "melt_your_heart")
                            && !owner.canHarmPlayer(friend),
                    "Fixture: the wolf has no Whitesnake melt, or its owner may harm the other player");
            level.setBlockAndUpdate(at, WhitesnakeAddon.MELT_HEART_BLOCK.get().defaultBlockState());
            helper.assertTrue(level.getBlockEntity(at) instanceof MeltHeartBlockEntity, "Fixture: no melt on the ground");
            ((MeltHeartBlockEntity) level.getBlockEntity(at)).initialize(wolf.getUUID());
            BlockState melt = level.getBlockState(at);
            List<String> touched = new ArrayList<>();
            for (FakePlayer player : List.of(owner, friend)) {
                melt.entityInside(level, at, player);
                if (player.hasEffect(MobEffects.BLINDNESS) || player.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)) {
                    touched.add(player.getGameProfile().getName());
                }
            }
            helper.assertTrue(touched.isEmpty(), "A creature's melt blinded or slowed its owner or his friend: " + touched);
            float lost = meltDamage(level, melt, at, cow);
            helper.assertTrue(Math.abs(lost - 0.5F) < 1.0E-4F && cow.hasEffect(MobEffects.BLINDNESS)
                    && cow.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                    "A creature's melt spared a cow: it lost " + lost);

            MeltHeartBlockEntity listing = (MeltHeartBlockEntity) level.getBlockEntity(at);
            List<UUID> both = Stream.of(owner.getUUID(), friend.getUUID()).sorted().toList();
            helper.assertTrue(listing.sparedPlayers().equals(both),
                    "The server did not list the owner and his friend alone for the creature's melt: "
                            + listing.sparedPlayers() + ", not " + both);
            MeltHeartBlockEntity client = new MeltHeartBlockEntity(at, melt);
            client.loadWithComponents(listing.getUpdateTag(level.registryAccess()), level.registryAccess());
            helper.assertTrue(client.sparesOnClient(owner) && client.sparesOnClient(friend)
                            && !client.sparesOnClient(cow),
                    "A client's melt does not let through the owner and his friend alone: " + client.sparedPlayers());
            // a mount its rider steers moves on his client: the melt lets it through there as the server does
            horse.equipSaddle(new ItemStack(Items.SADDLE), null);
            helper.assertTrue(horse.isSaddled(), "Fixture: the horse took no saddle");
            boolean riderless = client.sparesOnClient(horse);
            seat(horse, friend);
            helper.assertTrue(horse.getControllingPassenger() == friend,
                    "Fixture: the friend does not steer the saddled horse");
            boolean ridden = client.sparesOnClient(horse);
            seat(horse, null);
            helper.assertTrue(ridden && !riderless, "A client's melt does not let through the horse the owner's friend "
                    + "steers alone: steered " + ridden + ", riderless " + riderless);

            wild.setNoAi(true);
            wild.setNoGravity(true);
            wild.moveTo(wildAt.getX() + 4.5D, wildAt.getY(), wildAt.getZ() + 0.5D, 0.0F, 0.0F);
            helper.assertTrue(level.addFreshEntity(wild), "Fixture: the zombie was not added");
            PowerClass.STAND.attachGet(wild).setStand(WhitesnakeAddon.WHITESNAKE.get());
            level.setBlockAndUpdate(wildAt, WhitesnakeAddon.MELT_HEART_BLOCK.get().defaultBlockState());
            ((MeltHeartBlockEntity) level.getBlockEntity(wildAt)).initialize(wild.getUUID());
            List<UUID> wildList = ((MeltHeartBlockEntity) level.getBlockEntity(wildAt)).sparedPlayers();
            helper.assertTrue(wildList.isEmpty(), "A wild creature's melt listed players it spares: " + wildList);

            late.setPos(at.getX() + 1.5D, at.getY(), at.getZ() + 0.5D);
            late.setNoGravity(true);
            level.addNewPlayer(late);
            helper.runAfterDelay(MeltHeartBlockEntity.SPARED_REFRESH_TICKS + 1, () -> {
                try {
                    helper.assertTrue(level.getBlockEntity(at) instanceof MeltHeartBlockEntity kept
                                    && kept.sparedPlayers().contains(late.getUUID()),
                            "The creature's melt did not list a friend who came after it was made: "
                                    + (level.getBlockEntity(at) instanceof MeltHeartBlockEntity now
                                            ? now.sparedPlayers() : "the melt is gone"));
                }
                finally {
                    cleanup.run();
                }
                helper.succeed();
            });
        }
        catch (RuntimeException failure) {
            cleanup.run();
            throw failure;
        }
    }

    /*
     * A player's melt leaves his own dog and his team mate alone and blinds a wild cow; with an empty hand he breaks one
     * and the patch goes, scattered drops too, while a melt far off and another user's stay.
     */
    @GameTest(template = "empty", templateNamespace = "rotp_ws_memory", timeoutTicks = 40)
    public static void aPlayersMeltSparesHisSideAndGoesByHisHand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockPos gap = at.offset(2, 0, 0);
        BlockPos anothers = at.offset(0, 0, 1);
        BlockPos far = at.offset(0, 4, 0);
        FakePlayer owner = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "ws-melt-hand"));
        FakePlayer mate = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "ws-melt-mate"));
        FakePlayer other = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "ws-melt-other"));
        Wolf dog = EntityType.WOLF.create(level);
        Cow cow = EntityType.COW.create(level);
        var scoreboard = level.getScoreboard();
        var team = scoreboard.addPlayerTeam("ws_melt_side");
        try {
            for (FakePlayer player : List.of(owner, mate, other)) {
                player.setPos(at.getX() + 0.5D, at.getY(), at.getZ() + 0.5D);
                player.setNoGravity(true);
                level.addNewPlayer(player);
            }
            scoreboard.addPlayerToTeam(owner.getScoreboardName(), team);
            scoreboard.addPlayerToTeam(mate.getScoreboardName(), team);
            for (LivingEntity mob : List.of(dog, cow)) {
                mob.setNoGravity(true);
                mob.moveTo(at.getX() + 0.5D, at.getY(), at.getZ() + 0.5D, 0.0F, 0.0F);
            }
            dog.setNoAi(true);
            cow.setNoAi(true);
            dog.setTame(true, false);
            dog.setOwnerUUID(owner.getUUID());
            helper.assertTrue(level.addFreshEntity(dog) && level.addFreshEntity(cow), "Fixture: the dog or the cow was not added");
            CreatureBonds.invalidate(dog);
            for (FakePlayer player : List.of(owner, other)) {
                StandPower power = PowerClass.STAND.attachGet(player);
                power.setStand(WhitesnakeAddon.WHITESNAKE.get());
                power.skipProgression();
            }
            for (BlockPos melt : List.of(at, gap, anothers, far)) {
                level.setBlockAndUpdate(melt, WhitesnakeAddon.MELT_HEART_BLOCK.get().defaultBlockState());
                ((MeltHeartBlockEntity) level.getBlockEntity(melt))
                        .initialize(melt == anothers ? other.getUUID() : owner.getUUID());
            }
            BlockState melt = level.getBlockState(at);
            melt.entityInside(level, at, dog);
            melt.entityInside(level, at, mate);
            helper.assertTrue(!dog.hasEffect(MobEffects.BLINDNESS) && !mate.hasEffect(MobEffects.BLINDNESS),
                    "A player's melt blinded his own dog or his team mate");
            helper.assertTrue(((MeltHeartBlockEntity) level.getBlockEntity(at)).sparedPlayers().contains(mate.getUUID())
                            && !((MeltHeartBlockEntity) level.getBlockEntity(at)).sparedPlayers().contains(other.getUUID()),
                    "The clients were not told that the melt spares the team mate alone");
            meltDamage(level, melt, at, cow);
            helper.assertTrue(cow.hasEffect(MobEffects.BLINDNESS), "A player's melt spared a wild cow");

            owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
            helper.assertTrue(owner.gameMode.destroyBlock(at), "Fixture: the melt did not break");
            helper.assertTrue(level.getBlockState(at).isAir() && meltAt(level, gap),
                    "With something in the hand more than the one melt went");
            level.setBlockAndUpdate(at, melt);
            ((MeltHeartBlockEntity) level.getBlockEntity(at)).initialize(owner.getUUID());
            owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            helper.assertTrue(owner.gameMode.destroyBlock(at), "Fixture: the melt did not break");
            helper.assertTrue(level.getBlockState(at).isAir() && level.getBlockState(gap).isAir(),
                    "The empty hand of its user did not clear the patch");
            helper.assertTrue(meltAt(level, anothers) && meltAt(level, far),
                    "The empty hand took another user's melt or one that is not of the patch");
        }
        finally {
            for (BlockPos melt : List.of(at, gap, anothers, far)) {
                level.removeBlock(melt, false);
            }
            dog.discard();
            cow.discard();
            scoreboard.removePlayerTeam(team);
            for (FakePlayer player : List.of(owner, mate, other)) {
                level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
            }
        }
        helper.succeed();
    }

    private static boolean meltAt(ServerLevel level, BlockPos at) {
        return level.getBlockState(at).is(WhitesnakeAddon.MELT_HEART_BLOCK.get());
    }

    // a fake player mounts nothing (FakePlayer#startRiding), and a new class would change the contract's class surface:
    // the rider is put in the vehicle's passenger list as Entity#addPassenger would put him
    private static void seat(Entity vehicle, Entity rider) {
        try {
            Field passengers = Entity.class.getDeclaredField("passengers");
            passengers.setAccessible(true);
            passengers.set(vehicle, rider != null ? ImmutableList.of(rider) : ImmutableList.of());
        }
        catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Fixture: Entity.passengers is not reachable", error);
        }
    }

    // the cow in the melt for one tick; what it lost
    private static float meltDamage(ServerLevel level, BlockState melt, BlockPos at, Cow cow) {
        cow.setHealth(cow.getMaxHealth());
        cow.invulnerableTime = 0;
        float before = cow.getHealth();
        melt.entityInside(level, at, cow);
        return before - cow.getHealth();
    }
}
