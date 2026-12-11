package rotp.addons.achtungbaby.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.achtungbaby.AchtungBabyAddon;
import rotp.addons.achtungbaby.AchtungBabyService;
import rotp.addons.achtungbaby.entity.InvisibilityRuneEntity;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

/**
 * R773: the rows of the Disabler table Achtung Baby answers (AB1, AB4, AB5, AB6). Each test posts the nullification of a
 * caster in the middle of its chunk and has a batch of its own: the sweep covers whatever stands in the box.
 */
@GameTestHolder(AchtungBabyPerfectInvisibilityGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class AchtungBabyNullificationGameTests {
    private static final String NS = AchtungBabyPerfectInvisibilityGameTests.NAMESPACE;
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");
    // the box is 2 blocks around the centre; this is clear of it and still in the chunk
    private static final double AWAY = 4.5D;

    private AchtungBabyNullificationGameTests() {}

    // R773 AB1: another user's rune in range is discarded; the caster's own and one out of range stay
    @GameTest(template = "empty", templateNamespace = NS, batch = "rotp_ab_stand_nullification_rune", timeoutTicks = 40)
    public static void anotherUsersRuneInRangeIsDiscarded(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        try {
            Zombie caster = scene.caster();
            ServerPlayer other = scene.user("ABRuneOther", GameType.SURVIVAL, scene.centre.add(0.0D, 0.0D, 1.0D));
            InvisibilityRuneEntity inRange = scene.rune(other, scene.centre.add(0.5D, 0.0D, 0.0D));
            InvisibilityRuneEntity casters = scene.rune(caster, scene.centre.add(-0.5D, 0.0D, 0.0D));
            InvisibilityRuneEntity away = scene.rune(other, scene.centre.add(AWAY, 0.0D, 0.0D));

            StandNullificationEvent.post(caster, scene.centre, 2.0D, DISABLER);

            helper.assertTrue(inRange.isRemoved(), "Another user's rune in range was not discarded");
            helper.assertTrue(!casters.isRemoved(), "The caster's own rune was discarded");
            helper.assertTrue(!away.isRemoved(), "A rune out of range was discarded");
        } finally {
            scene.close();
        }
        helper.succeed();
    }

    // R773 AB4: invisible items on the ground and carried by creatures in range turn visible by the toggle's path;
    // those out of range and in a container stay
    @GameTest(template = "empty", templateNamespace = NS, batch = "rotp_ab_stand_nullification_items", timeoutTicks = 40)
    public static void invisibleItemsInRangeTurnVisibleAndContainersStay(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        try {
            Zombie caster = scene.caster();
            ItemEntity onGround = scene.drop(scene.centre.add(0.5D, 0.0D, 0.5D));
            ItemEntity groundAway = scene.drop(scene.centre.add(AWAY, 0.0D, 0.0D));
            Zombie carrier = scene.zombie(scene.centre.add(-1.0D, 0.0D, 0.0D));
            carrier.setItemSlot(EquipmentSlot.MAINHAND, invisible());
            Zombie carrierAway = scene.zombie(scene.centre.add(AWAY, 0.0D, 1.0D));
            carrierAway.setItemSlot(EquipmentSlot.MAINHAND, invisible());
            ServerPlayer holder = scene.user("ABItemsHolder", GameType.SURVIVAL, scene.centre.add(0.0D, 0.0D, 1.0D));
            holder.getInventory().setItem(3, invisible());
            holder.setItemSlot(EquipmentSlot.HEAD, invisible());
            BlockPos chestPos = BlockPos.containing(scene.centre).east();
            scene.level.setBlockAndUpdate(chestPos, Blocks.CHEST.defaultBlockState());
            scene.chest = chestPos;
            ChestBlockEntity chest = (ChestBlockEntity) scene.level.getBlockEntity(chestPos);
            helper.assertTrue(chest != null, "Setup: the chest has no block entity");
            chest.setItem(0, invisible());
            helper.assertTrue(AchtungBabyService.isInvisible(onGround.getItem())
                            && AchtungBabyService.isInvisible(carrier.getMainHandItem())
                            && AchtungBabyService.isInvisible(holder.getInventory().getItem(3)),
                    "Setup: the items are not invisible");

            StandNullificationEvent.post(caster, scene.centre, 2.0D, DISABLER);

            helper.assertTrue(!AchtungBabyService.isInvisible(onGround.getItem()),
                    "An invisible item on the ground in range stayed invisible");
            helper.assertTrue(onGround.getItem().is(Items.DIAMOND) && onGround.getItem().getCount() == 1,
                    "The item on the ground changed other than its tag: " + onGround.getItem());
            helper.assertTrue(!AchtungBabyService.isInvisible(carrier.getMainHandItem()),
                    "An invisible item in a mob's hand in range stayed invisible");
            helper.assertTrue(!AchtungBabyService.isInvisible(holder.getInventory().getItem(3))
                            && !AchtungBabyService.isInvisible(holder.getItemBySlot(EquipmentSlot.HEAD)),
                    "An invisible item in a player's inventory or armor in range stayed invisible");
            helper.assertTrue(AchtungBabyService.isInvisible(groundAway.getItem()),
                    "An invisible item on the ground out of range turned visible");
            helper.assertTrue(AchtungBabyService.isInvisible(carrierAway.getMainHandItem()),
                    "An invisible item carried out of range turned visible");
            helper.assertTrue(AchtungBabyService.isInvisible(chest.getItem(0)),
                    "An invisible item in a container turned visible");
        } finally {
            scene.close();
        }
        helper.succeed();
    }

    // R773 AB5: the blocks remembered as invisible in range are forgotten; one out of range stays
    @GameTest(template = "empty", templateNamespace = NS, batch = "rotp_ab_stand_nullification_blocks", timeoutTicks = 40)
    public static void invisibleBlocksInRangeAreForgottenAndOthersStay(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        BlockPos inRange = BlockPos.containing(scene.centre);
        BlockPos away = BlockPos.containing(scene.centre.add(AWAY, 0.0D, 0.0D));
        try {
            Zombie caster = scene.caster();
            AchtungBabyService.markBlockInvisible(scene.level, inRange);
            AchtungBabyService.markBlockInvisible(scene.level, away);

            StandNullificationEvent.post(caster, scene.centre, 2.0D, DISABLER);

            helper.assertTrue(!scene.level.getData(AchtungBabyAddon.INVISIBLE_BLOCKS).isInvisible(inRange),
                    "An invisible block in range was still remembered");
            helper.assertTrue(scene.level.getData(AchtungBabyAddon.INVISIBLE_BLOCKS).isInvisible(away),
                    "An invisible block out of range was forgotten");
        } finally {
            AchtungBabyService.unmarkBlockInvisible(scene.level, inRange);
            AchtungBabyService.unmarkBlockInvisible(scene.level, away);
            scene.close();
        }
        helper.succeed();
    }

    // R773 AB6: another user's Perfect Invisibility and Ghost mode in range end by their own paths and give the game mode
    // back; a user out of range and the caster keep theirs
    @GameTest(template = "empty", templateNamespace = NS, batch = "rotp_ab_stand_nullification_modes", timeoutTicks = 40)
    public static void anotherUsersPerfectInvisibilityAndGhostModeInRangeEnd(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        try {
            ServerPlayer caster = scene.user("ABModesCaster", GameType.SURVIVAL, scene.centre);
            AchtungBabyService.togglePerfect(caster);
            ServerPlayer ghost = scene.user("ABModesGhost", GameType.CREATIVE, scene.centre.add(0.0D, 0.0D, 1.0D));
            AchtungBabyService.togglePerfect(ghost);
            helper.assertTrue(AchtungBabyService.toggleGhost(ghost) && ghost.isSpectator(),
                    "Setup: Ghost mode did not start");
            ServerPlayer hidden = scene.user("ABModesHidden", GameType.SURVIVAL, scene.centre.add(1.0D, 0.0D, 0.0D));
            AchtungBabyService.togglePerfect(hidden);
            ServerPlayer away = scene.user("ABModesAway", GameType.CREATIVE, scene.centre.add(AWAY, 0.0D, 0.0D));
            AchtungBabyService.togglePerfect(away);
            helper.assertTrue(AchtungBabyService.toggleGhost(away) && away.isSpectator(),
                    "Setup: Ghost mode did not start out of range");

            StandNullificationEvent.post(caster, scene.centre, 2.0D, DISABLER);

            helper.assertTrue(!AchtungBabyAddon.state(ghost).ghostMode() && !ghost.isSpectator()
                            && ghost.gameMode.getGameModeForPlayer() == GameType.CREATIVE,
                    "Another user's Ghost mode in range did not end with his game mode back: "
                            + ghost.gameMode.getGameModeForPlayer());
            helper.assertTrue(!AchtungBabyAddon.state(ghost).perfectInvisible()
                            && !AchtungBabyAddon.state(hidden).perfectInvisible(),
                    "Another user's Perfect Invisibility in range stayed on");
            helper.assertTrue(AchtungBabyAddon.state(caster).perfectInvisible(),
                    "The caster's own Perfect Invisibility ended");
            helper.assertTrue(AchtungBabyAddon.state(away).ghostMode() && away.isSpectator()
                            && AchtungBabyAddon.state(away).perfectInvisible(),
                    "A user's modes out of range ended");
        } finally {
            scene.close();
        }
        helper.succeed();
    }

    private static ItemStack invisible() {
        ItemStack stack = new ItemStack(Items.DIAMOND);
        AchtungBabyService.setInvisible(stack);
        return stack;
    }

    private static final class Scene {
        final GameTestHelper helper;
        final ServerLevel level;
        final Vec3 centre;
        final List<Entity> entities = new ArrayList<>();
        final List<ServerPlayer> players = new ArrayList<>();
        BlockPos chest;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            this.level = helper.getLevel();
            this.centre = AchtungBabyPerfectInvisibilityGameTests.insideOriginChunk(
                    helper, new Vec3(1.5D, 2.0D, 1.5D), AWAY + 0.5D);
        }

        Zombie caster() {
            Zombie caster = EntityType.ZOMBIE.create(level);
            caster.moveTo(centre.x, centre.y, centre.z, 0.0F, 0.0F);
            return caster;
        }

        Zombie zombie(Vec3 at) {
            Zombie zombie = EntityType.ZOMBIE.create(level);
            zombie.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
            zombie.setNoAi(true);
            zombie.setNoGravity(true);
            helper.assertTrue(level.addFreshEntity(zombie), "Setup: the zombie was not added");
            entities.add(zombie);
            return zombie;
        }

        ItemEntity drop(Vec3 at) {
            ItemEntity drop = new ItemEntity(level, at.x, at.y, at.z, invisible());
            drop.setNoGravity(true);
            drop.setDeltaMovement(Vec3.ZERO);
            helper.assertTrue(level.addFreshEntity(drop), "Setup: the item was not added");
            entities.add(drop);
            return drop;
        }

        InvisibilityRuneEntity rune(Entity owner, Vec3 at) {
            InvisibilityRuneEntity rune = new InvisibilityRuneEntity(AchtungBabyAddon.INVISIBILITY_RUNE.get(), level);
            rune.setNoGravity(true);
            rune.setOwner(owner);
            rune.setPos(at);
            helper.assertTrue(level.addFreshEntity(rune), "Setup: the rune was not added");
            entities.add(rune);
            return rune;
        }

        ServerPlayer user(String name, GameType mode, Vec3 at) {
            FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), name));
            player.setPos(at);
            level.addNewPlayer(player);
            helper.assertTrue(level.getEntity(player.getId()) == player, "Setup: could not add the test player");
            player.setGameMode(mode);
            StandPower power = PowerClass.STAND.attachGet(player);
            power.setStand(AchtungBabyAddon.ACHTUNG_BABY.get());
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(AchtungBabyAddon.isUser(player), "Setup: the test player is not an Achtung Baby user");
            players.add(player);
            return player;
        }

        void close() {
            for (Entity entity : entities) {
                entity.discard();
            }
            for (ServerPlayer player : players) {
                AchtungBabyService.endGhost(player);
                level.removePlayerImmediately(player, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
            }
            if (chest != null) {
                level.setBlockAndUpdate(chest, Blocks.AIR.defaultBlockState());
            }
        }
    }
}
