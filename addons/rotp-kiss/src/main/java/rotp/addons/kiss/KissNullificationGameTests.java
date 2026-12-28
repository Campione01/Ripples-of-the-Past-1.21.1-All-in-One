package rotp.addons.kiss;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import rotp.addons.kiss.entity.KissBombEntity;
import rotp.addons.kiss.entity.KissStickerEntity;
import rotp.addons.kiss.service.KissService;
import rotp.addons.kiss.service.KissTokenService;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** R773: Gold Experience Requiem's Disabler against another user's Kiss stickers, their tokens (KS1) and bombs (KS2). */
@GameTestHolder(KissAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KissNullificationGameTests {
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");

    private KissNullificationGameTests() {}

    // KS1: another user's stickers in range end with the tokens they granted; one out of range and the caster's stay
    @GameTest(template = "empty", templateNamespace = KissAddon.MOD_ID, batch = "kiss_stand_nullification_stickers",
            timeoutTicks = 40)
    public static void aDisablerEndsAnotherUsersStickersAndTheirTokensInRange(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        User other = user(helper, "kiss-nullify-other");
        User caster = user(helper, "kiss-nullify-caster");
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        BlockPos nearBlock = helper.absolutePos(new BlockPos(2, 1, 2));
        BlockPos awayBlock = helper.absolutePos(new BlockPos(8, 1, 2));
        BlockPos casterBlock = helper.absolutePos(new BlockPos(0, 1, 2));
        helper.setBlock(new BlockPos(2, 1, 2), Blocks.STONE);
        helper.setBlock(new BlockPos(8, 1, 2), Blocks.STONE);
        helper.setBlock(new BlockPos(0, 1, 2), Blocks.STONE);
        Zombie target = EntityType.ZOMBIE.create(level);
        KissStickerEntity near = new KissStickerEntity(KissAddon.STICKER_ENTITY.get(), level);
        KissStickerEntity onMob = new KissStickerEntity(KissAddon.STICKER_ENTITY.get(), level);
        KissStickerEntity away = new KissStickerEntity(KissAddon.STICKER_ENTITY.get(), level);
        KissStickerEntity casters = new KissStickerEntity(KissAddon.STICKER_ENTITY.get(), level);
        try {
            target.moveTo(centre.x, centre.y, centre.z - 1.0D, 0.0F, 0.0F);
            target.setNoAi(true);
            target.setNoGravity(true);
            level.addFreshEntity(target);
            near.attachBlock(other.player, other.stand, nearBlock, Direction.UP);
            onMob.attachLiving(other.player, other.stand, target, target.getEyePosition());
            away.attachBlock(other.player, other.stand, awayBlock, Direction.UP);
            casters.attachBlock(caster.player, caster.stand, casterBlock, Direction.UP);
            for (KissStickerEntity sticker : new KissStickerEntity[] { near, onMob, away, casters }) {
                helper.assertTrue(level.addFreshEntity(sticker), "Fixture: a sticker was not added");
            }
            helper.assertTrue(KissTokenService.carriesToken(other.player, token -> nearBlock.equals(token.blockPos()))
                            && KissTokenService.carriesToken(other.player, token -> target.getUUID().equals(token.entityUuid()))
                            && KissTokenService.carriesToken(other.player, token -> awayBlock.equals(token.blockPos()))
                            && KissTokenService.carriesToken(caster.player, token -> casterBlock.equals(token.blockPos())),
                    "Fixture: the stickers did not grant their tokens");

            StandNullificationEvent.post(caster.player, centre, 2.0D, DISABLER);

            helper.assertTrue(near.isRemoved() && onMob.isRemoved(),
                    "Another user's stickers in range end: block " + near.isRemoved() + ", on a creature "
                            + onMob.isRemoved());
            helper.assertTrue(!KissTokenService.carriesToken(other.player, token -> nearBlock.equals(token.blockPos()))
                            && !KissTokenService.carriesToken(other.player,
                                    token -> target.getUUID().equals(token.entityUuid())),
                    "The tokens those stickers granted are taken back");
            helper.assertTrue(!away.isRemoved()
                            && KissTokenService.carriesToken(other.player, token -> awayBlock.equals(token.blockPos())),
                    "A sticker out of range stays, with its token");
            helper.assertTrue(!casters.isRemoved()
                            && KissTokenService.carriesToken(caster.player, token -> casterBlock.equals(token.blockPos())),
                    "The caster's own sticker stays, with its token");
        }
        finally {
            near.discard();
            onMob.discard();
            away.discard();
            casters.discard();
            target.discard();
            other.close();
            caster.close();
        }
        helper.succeed();
    }

    // KS2: another user's bomb in range is discarded; one out of range and the caster's own stay
    @GameTest(template = "empty", templateNamespace = KissAddon.MOD_ID, batch = "kiss_stand_nullification_bombs",
            timeoutTicks = 40)
    public static void aDisablerDiscardsAnotherUsersBombsInRange(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        User other = user(helper, "kiss-nullify-bomb-other");
        User caster = user(helper, "kiss-nullify-bomb-caster");
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        BlockPos block = helper.absolutePos(new BlockPos(2, 1, 6));
        helper.setBlock(new BlockPos(2, 1, 6), Blocks.STONE);
        KissBombEntity near = new KissBombEntity(KissAddon.BOMB_ENTITY.get(), level);
        KissBombEntity away = new KissBombEntity(KissAddon.BOMB_ENTITY.get(), level);
        KissBombEntity casters = new KissBombEntity(KissAddon.BOMB_ENTITY.get(), level);
        try {
            helper.assertTrue(launch(near, other, centre, block) && launch(away, other, centre.add(8.0D, 0.0D, 0.0D), block)
                            && launch(casters, caster, centre, block),
                    "Fixture: a bomb did not launch");
            level.addFreshEntity(near);
            level.addFreshEntity(away);
            level.addFreshEntity(casters);

            StandNullificationEvent.post(caster.player, centre, 2.0D, DISABLER);

            helper.assertTrue(near.isRemoved(), "Another user's bomb in range is discarded");
            helper.assertTrue(!away.isRemoved(), "A bomb out of range stays");
            helper.assertTrue(!casters.isRemoved(), "The caster's own bomb stays");
        }
        finally {
            near.discard();
            away.discard();
            casters.discard();
            other.close();
            caster.close();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = KissAddon.MOD_ID, batch = "kiss_sticker_flight",
            timeoutTicks = 40)
    public static void aStickerFliesPastTheTouchingMobToTheAimedTarget(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        User owner = user(helper, "kiss-flight");
        KissStickerEntity sticker = new KissStickerEntity(KissAddon.STICKER_ENTITY.get(), level);
        Zombie touching = EntityType.ZOMBIE.create(level);
        Zombie target = EntityType.ZOMBIE.create(level);
        try {
            owner.player.setYRot(0.0F);
            owner.player.setXRot(0.0F);
            Vec3 feet = owner.player.position();
            touching.setPos(feet.add(0.0D, 0.0D, 0.6D));
            target.setPos(feet.add(0.0D, 0.0D, 1.9D));
            helper.assertTrue(level.addFreshEntity(touching) && level.addFreshEntity(target),
                    "Fixture: both mobs must spawn");
            sticker.launch(owner.player, owner.stand);
            helper.assertTrue(level.addFreshEntity(sticker), "Fixture: the sticker was not added");
            Vec3 start = sticker.position();
            helper.assertTrue(touching.getBoundingBox().contains(start)
                            && target.getBoundingBox().clip(start, start.add(sticker.getDeltaMovement())).isPresent(),
                    "Fixture: the sticker must start inside the touching mob and cross the aimed target");

            sticker.tick();

            helper.assertTrue(sticker.mode() == KissStickerEntity.Mode.LIVING && sticker.attachedEntity() == target,
                    "The sticker must attach to the aimed target. Attached to touching mob: "
                            + (sticker.attachedEntity() == touching));
            helper.assertTrue(KissTokenService.carriesToken(owner.player, t -> target.getUUID().equals(t.entityUuid()))
                            && !KissTokenService.carriesToken(owner.player, t -> touching.getUUID().equals(t.entityUuid())),
                    "Only the aimed target should grant a sticker token");
        }
        finally {
            sticker.discard();
            touching.discard();
            target.discard();
            owner.close();
        }
        helper.succeed();
    }

    // A sticker goes on within 8 blocks at size 1; the user's body size scales it.
    @GameTest(template = "empty", templateNamespace = KissAddon.MOD_ID, batch = "kiss_sticker_size", timeoutTicks = 40)
    public static void aStickerReachesByTheUsersBodySize(GameTestHelper helper) {
        User owner = user(helper, "kiss-size");
        try {
            for (double size : new double[] {0.5D, 1.0D, 2.0D}) {
                owner.player.getAttribute(Attributes.SCALE).setBaseValue(size);
                boolean near = stickerGoesOn(helper, owner, 6.5D);
                boolean far = stickerGoesOn(helper, owner, 11.0D);
                helper.assertTrue(near == (size >= 1.0D) && far == (size > 1.0D), "At size " + size
                        + " the sticker went on a zombie 6.5 blocks up: " + near + ", 11 blocks up: " + far);
            }
        }
        finally {
            owner.close();
        }
        helper.succeed();
    }

    private static boolean stickerGoesOn(GameTestHelper helper, User owner, double up) {
        ServerLevel level = helper.getLevel();
        Zombie target = EntityType.ZOMBIE.create(level);
        target.setNoAi(true);
        target.setNoGravity(true);
        target.setPos(owner.player.position().add(0.0D, up, 0.0D));
        helper.assertTrue(level.addFreshEntity(target), "Fixture: the zombie was not added");
        KissService.attachFromAim(owner.player, owner.stand, new ActionTarget(target));
        var stickers = level.getEntitiesOfClass(KissStickerEntity.class, target.getBoundingBox().inflate(2.0D),
                sticker -> sticker.attachedEntity() == target);
        stickers.forEach(KissStickerEntity::discard);
        target.discard();
        return !stickers.isEmpty();
    }

    private static boolean launch(KissBombEntity bomb, User user, Vec3 at, BlockPos block) {
        user.player.setPos(at.x, at.y - 1.0D, at.z);
        return bomb.launch(user.player, user.stand,
                new KissTokenService.Token(ItemStack.EMPTY, null, block, Direction.UP));
    }

    private static User user(GameTestHelper helper, String name) {
        GameProfile profile = new GameProfile(UUID.randomUUID(), name);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(), profile,
                cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        helper.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        BlockPos origin = helper.absolutePos(new BlockPos(1, 2, 1));
        player.setPos(origin.getX() + 0.5D, origin.getY(), origin.getZ() + 0.5D);
        player.setNoGravity(true);
        player.setGameMode(GameType.SURVIVAL);
        StandPower power = PowerClass.STAND.attachGet(player);
        power.setStand(KissAddon.KISS.get());
        helper.assertTrue(KissAddon.KISS.get().summon(player, power), "Fixture: Kiss's summon failed");
        return new User(player, power, power.getSummonedStandEntity());
    }

    private record User(ServerPlayer player, StandPower power, StandEntity stand) {
        void close() {
            if (power.hasPower() && power.isSummoned()) {
                power.getPowerType().forceUnsummon(player, power);
            }
            player.connection.disconnect(Component.literal("Kiss nullification GameTest complete"));
        }
    }
}
