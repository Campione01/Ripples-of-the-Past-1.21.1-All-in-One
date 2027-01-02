package rotp.addons.whitealbum;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import java.util.UUID;
import java.util.function.BiConsumer;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.BlockHitResult;
import rotp.core.impl.stands.crazydiamond.CrazyDRestoreTerrainAbility;
import rotp.core.impl.stands.crazydiamond.brokenblocks.BrokenBlocksChunkData;
import rotp.core.impl.stands.magiciansred.MRFlameEntity;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.event.EventHooks;
import net.minecraft.world.effect.MobEffectInstance;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.timestop.StoppedTime;
import rotp.core.gametest.GameTestTimeStops;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(WhiteAlbumAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WhiteAlbumIcePlacementGameTests {
    private static final BlockPos FEET = new BlockPos(2, 4, 2);
    private static final BlockPos OCCUPIED = FEET.below().west(2);
    static final BlockPos EMPTY = FEET.below().east(2);

    private WhiteAlbumIcePlacementGameTests() {}

    @GameTest(template = "empty", templateNamespace = WhiteAlbumAddon.MOD_ID, batch = "wa_held_water")
    public static void heldFreezeKeepsOccupiedWaterUnfrozen(GameTestHelper helper) {
        checkWater(helper, WhiteAlbumIce::freezeHeldWater);
    }

    @GameTest(template = "empty", templateNamespace = WhiteAlbumAddon.MOD_ID, batch = "wa_floor_water")
    public static void frostWalkerKeepsOccupiedWaterUnfrozen(GameTestHelper helper) {
        checkWater(helper, WhiteAlbumIce::freezeFloor);
    }

    private static void checkWater(GameTestHelper helper, BiConsumer<FakePlayer, ServerLevel> freeze) {
        withWearer(helper, (player, level) -> {
            helper.setBlock(OCCUPIED, Blocks.WATER);
            helper.setBlock(EMPTY, Blocks.WATER);
            var cow = helper.spawn(EntityType.COW, Vec3.atBottomCenterOf(OCCUPIED));
            try {
                helper.assertTrue(cow.blockPosition().equals(helper.absolutePos(OCCUPIED)),
                        "Fixture: cow is outside the water");
                freeze.accept(player, level);
                helper.assertTrue(helper.getBlockState(EMPTY).is(Blocks.FROSTED_ICE),
                        "Empty source water in range did not freeze");
                helper.assertTrue(helper.getBlockState(OCCUPIED).is(Blocks.WATER),
                        "White Album froze the water occupied by a cow");
            }
            finally {
                cow.discard();
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = WhiteAlbumAddon.MOD_ID, batch = "wa_ice_layer")
    public static void frostWalkerKeepsWearersFeetClear(GameTestHelper helper) {
        withWearer(helper, (player, level) -> {
            helper.setBlock(EMPTY, Blocks.STONE);
            WhiteAlbumIce.freezeFloor(player, level);
            helper.assertTrue(helper.getBlockState(EMPTY.above()).is(WhiteAlbumAddon.ICE_LAYER.get()),
                    "Empty floor in range did not receive an ice layer");
            helper.assertTrue(helper.getBlockState(FEET).isAir(),
                    "Frost Walker placed an ice layer inside its wearer");
        });
    }

    @GameTest(template = "empty", templateNamespace = WhiteAlbumAddon.MOD_ID, batch = "wa_chill")
    public static void chillDousesBurningTargetsBeforePassiveFreeze(GameTestHelper helper) {
        withWearer(helper, (player, level) -> {
            var zombie = helper.spawn(EntityType.ZOMBIE, Vec3.atBottomCenterOf(EMPTY.above()));
            var outside = helper.spawn(EntityType.ZOMBIE, Vec3.atBottomCenterOf(OCCUPIED.above()));
            try {
                outside.setPos(player.position().add(0, WhiteAlbumSpec.AURA_EFFECT_RADIUS + 0.5D, 0));
                zombie.igniteForSeconds(8);
                outside.igniteForSeconds(8);
                helper.assertTrue(zombie.isOnFire() && outside.isOnFire(), "Both zombies must start burning");
                EventHooks.firePlayerTickPost(player);
                helper.assertTrue(!zombie.isOnFire() && outside.isOnFire(),
                        "Chill must extinguish only the zombie inside its radius");
                helper.assertTrue(!zombie.hasEffect(ModStatusEffects.FREEZE),
                        "The passive aura must still skip Freeze on the burning pulse");
                EventHooks.firePlayerTickPost(player);
                helper.assertTrue(zombie.hasEffect(ModStatusEffects.FREEZE),
                        "The next passive pulse must reach the extinguished zombie");
            }
            finally {
                zombie.discard();
                outside.discard();
            }
        });
    }

    // The chill reaches 10 blocks around a wearer of size 1; the wearer's body size scales it.
    @GameTest(template = "empty", templateNamespace = WhiteAlbumAddon.MOD_ID, batch = "wa_chill_size")
    public static void chillReachesByTheWearersBodySize(GameTestHelper helper) {
        withWearer(helper, (player, level) -> {
            for (double size : new double[] {0.5D, 1.0D, 2.0D}) {
                player.getAttribute(Attributes.SCALE).setBaseValue(size);
                boolean near = chills(helper, player, 0.8D);
                boolean far = chills(helper, player, 1.3D);
                helper.assertTrue(near == size >= 1.0D && far == size > 1.0D, "At size " + size
                        + " the chill reached 0.8 of its radius: " + near + ", 1.3 of it: " + far);
            }
        });
    }

    // Owner, 2026-12-31: the cold around the suit rests in stopped time, also of a wearer who moves in it.
    @GameTest(template = "empty", templateNamespace = WhiteAlbumAddon.MOD_ID, batch = "wa_chill_still")
    public static void chillRestsInStoppedTime(GameTestHelper helper) {
        withWearer(helper, (player, level) -> {
            player.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 200));
            var stop = GameTestTimeStops.hold(helper, player.chunkPosition(), 3, 200);
            try {
                helper.assertTrue(StoppedTime.movesIn(player), "Fixture: the wearer does not move in the stop");
                helper.assertFalse(chills(helper, player, 0.8D), "The cold went on in stopped time");
            }
            finally {
                stop.release();
            }
            helper.assertTrue(chills(helper, player, 0.8D), "The cold did not come back as time resumed");
        });
    }

    @GameTest(template = "empty", templateNamespace = WhiteAlbumAddon.MOD_ID, batch = "wa_chill_own")
    public static void chillLeavesTheWearersOwnSideWarm(GameTestHelper helper) {
        withWearer(helper, (player, level) -> {
            var dog = helper.spawn(EntityType.WOLF, Vec3.atBottomCenterOf(EMPTY.above()));
            var stray = helper.spawn(EntityType.WOLF, Vec3.atBottomCenterOf(EMPTY.above()));
            var mate = helper.spawn(EntityType.COW, Vec3.atBottomCenterOf(OCCUPIED.above()));
            var team = level.getScoreboard().addPlayerTeam("wa_chill_side");
            try {
                dog.setTame(true, false);
                dog.setOwnerUUID(player.getUUID());
                CreatureBonds.invalidate(dog);
                level.getScoreboard().addPlayerToTeam(player.getScoreboardName(), team);
                level.getScoreboard().addPlayerToTeam(mate.getScoreboardName(), team);
                EventHooks.firePlayerTickPost(player);
                helper.assertTrue(stray.hasEffect(ModStatusEffects.FREEZE), "The chill missed a wild wolf in reach");
                helper.assertTrue(!dog.hasEffect(ModStatusEffects.FREEZE) && !mate.hasEffect(ModStatusEffects.FREEZE),
                        "The chill froze the wearer's own dog or his team mate");
            }
            finally {
                level.getScoreboard().removePlayerTeam(team);
                dog.discard();
                stray.discard();
                mate.discard();
            }
        });
    }

    private static boolean chills(GameTestHelper helper, FakePlayer player, double share) {
        var zombie = helper.spawn(EntityType.ZOMBIE, Vec3.atBottomCenterOf(EMPTY.above()));
        zombie.setPos(player.position().add(0, share * WhiteAlbumSpec.AURA_EFFECT_RADIUS, 0));
        zombie.igniteForSeconds(8);
        helper.assertTrue(zombie.isOnFire(), "Fixture: the zombie must burn");
        EventHooks.firePlayerTickPost(player);
        boolean doused = !zombie.isOnFire();
        zombie.discard();
        return doused;
    }

    @GameTest(template = "empty", templateNamespace = WhiteAlbumAddon.MOD_ID, batch = "wa_chill_fire")
    public static void chillDousesFireWithoutActivatingFrostWalker(GameTestHelper helper) {
        withWearer(helper, (player, level) -> {
            helper.setBlock(EMPTY, Blocks.STONE);
            helper.setBlock(EMPTY.above(), Blocks.FIRE);
            helper.setBlock(OCCUPIED, Blocks.WATER);
            helper.assertTrue(helper.getBlockState(EMPTY.above()).is(Blocks.FIRE), "Fixture needs a flame");
            player.tickCount = WhiteAlbumSpec.AURA_EFFECT_TICKS;
            net.neoforged.neoforge.event.EventHooks.firePlayerTickPost(player);
            helper.assertTrue(helper.getBlockState(EMPTY.above()).isAir(), "Chill left ordinary fire burning");
            helper.assertTrue(helper.getBlockState(OCCUPIED).is(Blocks.WATER), "Passive chill froze nearby water");
        });
    }

    @GameTest(template = "empty", templateNamespace = WhiteAlbumAddon.MOD_ID, batch = "wa_mr_melt")
    public static void magiciansRedMeltsAndDiamondRestoresTheIceLayer(GameTestHelper helper) {
        withWearer(helper, (player, level) -> {
            helper.setBlock(EMPTY, Blocks.STONE);
            BlockPos pos = helper.absolutePos(EMPTY.above());
            var layer = WhiteAlbumAddon.ICE_LAYER.get().defaultBlockState();
            helper.setBlock(EMPTY.above(), layer);
            helper.assertTrue(level.getBlockState(pos) == layer, "Fixture needs a real White Album layer");
            try {
                new MRFlameEntity(player, level) {
                    void contact(BlockPos cell) {
                        onHitBlock(new BlockHitResult(Vec3.atCenterOf(cell), Direction.UP, cell, false));
                    }
                }.contact(pos);
                helper.assertTrue(level.getBlockState(pos).isAir(), "MR did not melt the thin layer");
                var data = BrokenBlocksChunkData.getExistingData(level, pos);
                var info = data == null ? null : data.getBrokenBlockAt(pos);
                helper.assertTrue(info != null && info.state == layer, "The original layer was not remembered");
                CrazyDRestoreTerrainAbility.restoreBlocks(level, player,
                        Stream.of(new CrazyDRestoreTerrainAbility.BlockToFix<>(info, pos)),
                        1, pos, false, false, false, player, new ArrayList<>());
                helper.assertTrue(level.getBlockState(pos) == layer, "Crazy Diamond did not restore the layer");
            }
            finally {
                CrazyDRestoreTerrainAbility.forgetBrokenBlocks(level, List.of(pos));
            }
        });
    }

    static void withWearer(GameTestHelper helper, BiConsumer<FakePlayer, ServerLevel> test) {
        ServerLevel level = helper.getLevel();
        List<BlockPos> cells = List.of(FEET.below(), FEET, OCCUPIED, OCCUPIED.above(), EMPTY, EMPTY.above());
        for (BlockPos cell : cells) {
            helper.assertTrue(helper.getBlockState(cell).isAir(), "Fixture: expected air at " + cell);
        }
        FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "WAIce"));
        player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(FEET)));
        level.addNewPlayer(player);
        StandPower power = PowerClass.STAND.attachGet(player);
        try {
            helper.setBlock(FEET.below(), Blocks.STONE);
            player.setOnGround(true);
            power.setStand(WhiteAlbumAddon.WHITE_ALBUM.get());
            power.skipProgression();
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(WhiteAlbumAddon.WHITE_ALBUM.get().summon(player, power),
                    "Fixture: White Album did not summon");
            test.accept(player, level);
        }
        finally {
            if (power.isSummoned()) {
                power.getPowerType().forceUnsummon(player, power);
            }
            level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
            for (BlockPos cell : cells) {
                helper.setBlock(cell, Blocks.AIR);
            }
        }
        helper.succeed();
    }
}
