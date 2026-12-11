package rotp.addons.gratefuldead.gametest;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.gratefuldead.GratefulDeadAddon;
import rotp.addons.gratefuldead.state.BlockAgingData;
import rotp.addons.gratefuldead.state.ItemAgingState;
import rotp.addons.gratefuldead.state.LivingAgingState;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

/**
 * The Grateful Dead's rows of Gold Experience Requiem's Disabler table (R773): GD1 the aura, GD2 the aging of
 * creatures, GD3 aged blocks and items. Each test posts the nullification with radius 2.0 around its own cell and has
 * a batch of its own: the core's sweep clears status effects and discards projectiles of everything in the box.
 */
@GameTestHolder(GratefulDeadAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GratefulDeadNullificationGameTests {
    private static final String BATCH = "rotp_grateful_dead_stand_nullification";
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");

    private GratefulDeadNullificationGameTests() {}

    // R773 GD1: another user's aging aura in range ends as AgingAuraEffect.removeAll ends it; one out of range and the
    // caster's own stay.
    @GameTest(template = "empty", templateNamespace = GratefulDeadAddon.MOD_ID, batch = BATCH + "_aura",
            timeoutTicks = 40)
    public static void anotherUsersAgingAuraEndsByTheEffectsStop(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        ServerPlayer caster = user(helper, "gd-null-caster", centre);
        ServerPlayer other = user(helper, "gd-null-other", centre.add(1.0D, 0.0D, 0.0D));
        ServerPlayer far = user(helper, "gd-null-far", centre.add(4.0D, 0.0D, 0.0D));
        try {
            for (ServerPlayer user : List.of(caster, other, far)) {
                StandPower power = StandPower.get(user);
                power.userStandEffects.addEffect(GratefulDeadAddon.AGING_AURA_EFFECT.get().create(level).withStand(power));
                helper.assertTrue(hasAura(user), "Setup: " + user.getGameProfile().getName() + " has no aura");
            }
            StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);
            helper.assertTrue(!hasAura(other), "Another user's aura in range was not ended by the nullification");
            helper.assertTrue(hasAura(far), "An aura of a user 4 blocks away (out of the box) was ended");
            helper.assertTrue(hasAura(caster), "The caster's own aura was ended");
        }
        finally {
            for (ServerPlayer user : List.of(caster, other, far)) {
                discard(user);
            }
        }
        helper.succeed();
    }

    // R773 GD2: aging of creatures in range ends at once, restoring the NoAi it set; out of range and the caster's own stay.
    @GameTest(template = "empty", templateNamespace = GratefulDeadAddon.MOD_ID, batch = BATCH + "_living",
            timeoutTicks = 40)
    public static void anotherUsersAgingOfACreatureEndsAtOnce(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        Zombie caster = EntityType.ZOMBIE.create(level);
        caster.moveTo(centre.x, centre.y, centre.z, 0.0F, 0.0F);
        Cow aged = cow(level, centre);
        Cow far = cow(level, centre.add(4.0D, 0.0D, 0.0D));
        Cow casters = cow(level, centre.add(1.0D, 0.0D, 0.0D));
        try {
            UUID someoneElse = UUID.randomUUID();
            LivingAgingState agedState = LivingAgingState.get(aged);
            agedState.age(aged, someoneElse, 0L, 1.0F, false);
            agedState.tickServer(level, aged);
            helper.assertTrue(aged.isNoAi() && agedState.active(), "Setup: the collapsed cow keeps its AI");
            LivingAgingState farState = LivingAgingState.get(far);
            farState.age(far, someoneElse, 0L, 0.5F, false);
            LivingAgingState castersState = LivingAgingState.get(casters);
            castersState.age(casters, caster.getUUID(), 0L, 0.5F, false);

            StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);

            helper.assertTrue(!agedState.active() && agedState.owner().isEmpty(),
                    "Another user's aging of a creature in range kept " + agedState.progress());
            helper.assertTrue(!aged.isNoAi(), "The NoAi the aging set was not given back");
            helper.assertTrue(farState.progress() == 0.5F, "A creature 4 blocks away (out of the box) lost its aging");
            helper.assertTrue(castersState.progress() == 0.5F, "The caster's own aging of a creature was cleared");
        }
        finally {
            aged.discard();
            far.discard();
            casters.discard();
        }
        helper.succeed();
    }

    // R773 GD3: aged blocks and aged items (on the ground, in a mob's hands, in a player's inventory) of other users end
    // in range; out of range and the caster's own stay.
    @GameTest(template = "empty", templateNamespace = GratefulDeadAddon.MOD_ID, batch = BATCH + "_things",
            timeoutTicks = 40)
    public static void anotherUsersAgedBlocksAndItemsLoseTheirAging(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        Zombie caster = EntityType.ZOMBIE.create(level);
        caster.moveTo(centre.x, centre.y, centre.z, 0.0F, 0.0F);
        UUID someoneElse = UUID.randomUUID();
        BlockPos inside = helper.absolutePos(new BlockPos(1, 2, 1));
        BlockPos casters = helper.absolutePos(new BlockPos(2, 2, 1));
        BlockPos outside = helper.absolutePos(new BlockPos(6, 2, 1));
        BlockAgingData blocks = BlockAgingData.get(level);
        ItemEntity ground = item(level, centre, someoneElse);
        ItemEntity groundFar = item(level, centre.add(4.0D, 0.0D, 0.0D), someoneElse);
        ItemEntity groundCasters = item(level, centre.add(1.0D, 0.0D, 0.0D), caster.getUUID());
        Zombie holder = EntityType.ZOMBIE.create(level);
        holder.setNoAi(true);
        holder.setNoGravity(true);
        holder.moveTo(centre.x, centre.y, centre.z - 1.0D, 0.0F, 0.0F);
        ServerPlayer player = user(helper, "gd-null-carrier", centre.add(0.0D, 0.0D, 1.0D));
        try {
            helper.assertTrue(level.addFreshEntity(holder), "Setup: the holder was not added");
            holder.setItemSlot(EquipmentSlot.MAINHAND, aged(someoneElse));
            player.getInventory().setItem(0, aged(someoneElse));
            for (BlockPos position : List.of(inside, casters, outside)) {
                level.setBlockAndUpdate(position, Blocks.GRASS_BLOCK.defaultBlockState());
            }
            helper.assertTrue(blocks.age(level, inside, someoneElse, 0L, 0.5F)
                            && blocks.age(level, casters, caster.getUUID(), 0L, 0.5F)
                            && blocks.age(level, outside, someoneElse, 0L, 0.5F),
                    "Setup: a grass block took no aging");

            StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);

            helper.assertTrue(blocks.entry(inside) == null, "Another user's aged block in range kept its record");
            helper.assertTrue(blocks.entry(casters) != null, "The caster's own aged block lost its record");
            helper.assertTrue(blocks.entry(outside) != null, "An aged block 5 blocks away (out of the box) lost its record");
            helper.assertTrue(!ground.getItem().has(GratefulDeadAddon.ITEM_AGING),
                    "Another user's aged item on the ground in range kept its aging");
            helper.assertTrue(groundFar.getItem().has(GratefulDeadAddon.ITEM_AGING),
                    "An aged item 4 blocks away (out of the box) lost its aging");
            helper.assertTrue(groundCasters.getItem().has(GratefulDeadAddon.ITEM_AGING),
                    "The caster's own aged item lost its aging");
            helper.assertTrue(!holder.getItemBySlot(EquipmentSlot.MAINHAND).has(GratefulDeadAddon.ITEM_AGING),
                    "An aged item in a creature's hand kept its aging");
            helper.assertTrue(!player.getInventory().getItem(0).has(GratefulDeadAddon.ITEM_AGING),
                    "An aged item in a player's inventory kept its aging");
            helper.assertTrue(!player.getInventory().getItem(0).isEmpty()
                            && player.getInventory().getItem(0).is(Items.APPLE),
                    "The item itself was taken, not only its aging");
        }
        finally {
            for (BlockPos position : List.of(inside, casters, outside)) {
                blocks.remove(level, position);
                level.setBlockAndUpdate(position, Blocks.AIR.defaultBlockState());
            }
            for (Entity entity : List.of(ground, groundFar, groundCasters, holder)) {
                entity.discard();
            }
            discard(player);
        }
        helper.succeed();
    }

    private static boolean hasAura(ServerPlayer user) {
        return StandPower.get(user).userStandEffects.getEffectOfType(GratefulDeadAddon.AGING_AURA_EFFECT.get()).isPresent();
    }

    private static Cow cow(ServerLevel level, Vec3 at) {
        Cow cow = EntityType.COW.create(level);
        cow.setNoGravity(true);
        cow.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        if (!level.addFreshEntity(cow)) {
            throw new IllegalStateException("Setup: the cow was not added");
        }
        return cow;
    }

    private static ItemStack aged(UUID owner) {
        ItemStack apple = new ItemStack(Items.APPLE);
        apple.set(GratefulDeadAddon.ITEM_AGING, new ItemAgingState(0.5F, Optional.of(owner), 0L, false));
        return apple;
    }

    private static ItemEntity item(ServerLevel level, Vec3 at, UUID owner) {
        ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, aged(owner));
        item.setNoGravity(true);
        item.setDeltaMovement(Vec3.ZERO);
        if (!level.addFreshEntity(item)) {
            throw new IllegalStateException("Setup: the item was not added");
        }
        return item;
    }

    // As GameTestHelper.makeMockServerPlayerInLevel, with the NeoForge channel set up: a player on the server's list
    private static ServerPlayer user(GameTestHelper helper, String name, Vec3 at) {
        GameProfile profile = new GameProfile(UUID.randomUUID(), name);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(), profile,
                cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        helper.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        PowerClass.STAND.attachGet(player).setStand(GratefulDeadAddon.THE_GRATEFUL_DEAD.get());
        player.moveTo(at.x, at.y, at.z);
        return player;
    }

    private static void discard(ServerPlayer player) {
        player.getServer().getPlayerList().remove(player);
    }
}
