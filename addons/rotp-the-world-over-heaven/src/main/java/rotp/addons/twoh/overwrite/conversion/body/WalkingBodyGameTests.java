package rotp.addons.twoh.overwrite.conversion.body;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohOnlinePlayer;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.core.init.ModDamageTypes;
import rotp.core.network.s2c.TrAfkMenacingParticlePacket;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.UsableInHand;
import rotp.core.subsystems.movement_input_sync.PlayerMovementInputData;
import rotp.core.util.functions.DamageUtil;

import static rotp.addons.twoh.overwrite.conversion.body.WalkingBodyScene.MIDDLE;

/** A being that walks about as a block: what it is to those around it, what ends it, and how it is itself again. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WalkingBodyGameTests {
    private static final String BATCH = "twohWalkingBody";
    private static final double NEAR = 0.01;

    private WalkingBodyGameTests() {}

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 60)
    public static void whatItIsActsOnWhoeverTouchesIt(GameTestHelper helper) {
        var scene = new WalkingBodyScene(helper);
        LivingEntity fire = scene.walking(scene.being(EntityType.COW, new Vec3(0.5, 2, 0.5)), Blocks.FIRE);
        LivingEntity burnt = scene.being(EntityType.PIG, new Vec3(1.2, 2, 0.5));
        LivingEntity water = scene.walking(scene.being(EntityType.COW, new Vec3(4.5, 2, 0.5)), Blocks.WATER);
        LivingEntity burning = scene.being(EntityType.PIG, new Vec3(3.8, 2, 0.5));
        LivingEntity cactus = scene.walking(scene.being(EntityType.COW, new Vec3(0.5, 2, 4)), Blocks.CACTUS);
        LivingEntity pricked = scene.being(EntityType.PIG, new Vec3(1.2, 2, 4));
        LivingEntity magma = scene.walking(scene.being(EntityType.COW, new Vec3(4, 2, 4)), Blocks.MAGMA_BLOCK);
        LivingEntity scorched = scene.being(EntityType.PIG, new Vec3(4, 3, 4));
        burning.igniteForSeconds(10);
        helper.runAfterDelay(8, () -> {
            helper.assertTrue(burnt.isOnFire() && isHurt(burnt), "The walking fire did not burn the pig in it: " + state(helper, burnt)
                    + " in " + state(helper, fire));
            helper.assertTrue(!burning.isOnFire(), "The walking water did not put the pig out");
            helper.assertTrue(isHurt(pricked), "The walking cactus did not prick the pig beside it");
            helper.assertTrue(isHurt(scorched) && !scorched.isOnFire(), "The walking magma did not scorch the pig on it");
            for (LivingEntity being : List.of(fire, water, cactus, magma)) {
                helper.assertTrue(!isHurt(being) && !being.isOnFire(), WalkingForms.of(being).block() + " was hurt itself");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 80)
    public static void aSolidOneHoldsOthersUpAndCarriesThemAsFarAsTheyHaveRoom(GameTestHelper helper) {
        var scene = new WalkingBodyScene(helper);
        LivingEntity dirt = scene.wear(scene.being(EntityType.COW, new Vec3(1, 2, 2.5)), Blocks.DIRT);
        LivingEntity rider = scene.being(EntityType.PIG, new Vec3(1, 3.3, 2.5));
        LivingEntity walker = scene.being(EntityType.PIG, new Vec3(1, 2, 0.5));
        LivingEntity standing = scene.walking(scene.being(EntityType.COW, new Vec3(3.5, 2, 0.5)), Blocks.DIRT);
        // As high as the one who rides, and the block passes under it.
        helper.setBlock(4, 3, 2, Blocks.STONE);
        helper.startSequence()
                .thenExecuteAfter(12, () -> helper.assertTrue(rider.onGround() && Math.abs(rider.getY() - dirt.getY() - 1) < NEAR,
                        "The pig does not stand on the block but at " + helper.relativeVec(rider.position())))
                .thenExecuteFor(19, () -> {
                    dirt.move(MoverType.SELF, new Vec3(0.1, 0, 0));
                    walker.move(MoverType.SELF, new Vec3(0.2, 0, 0));
                })
                .thenExecute(() -> {
                    helper.assertTrue(dirt.getX() > helper.absoluteVec(MIDDLE).x && Math.abs(rider.getX() - dirt.getX()) < 0.05 && rider.onGround()
                                    && Math.abs(rider.getY() - dirt.getY() - 1) < NEAR,
                            "Not carried along: " + rider.position().subtract(dirt.position()));
                    helper.assertTrue(Math.abs(walker.getBoundingBox().maxX - standing.getBoundingBox().minX) < NEAR
                                    && Math.abs(standing.getX() - helper.absoluteVec(new Vec3(3.5, 2, 0.5)).x) < NEAR,
                            "Ran through the block or pushed it: " + walker.getBoundingBox() + " at " + standing.getBoundingBox());
                })
                .thenExecuteFor(9, () -> dirt.move(MoverType.SELF, new Vec3(0.1, 0, 0)))
                .thenExecuteAfter(2, () -> helper.assertTrue(rider.getBoundingBox().maxX < helper.absoluteVec(new Vec3(4, 0, 0)).x + NEAR
                                && dirt.getX() > rider.getX() + 0.1 && Math.abs(rider.getY() - dirt.getY() - 1) < NEAR,
                        "Carried into the wall: " + helper.relativeVec(rider.position()) + " on " + helper.relativeVec(dirt.position())))
                .thenSucceed();
    }

    /** His client is half a second behind, so he says that he stands where the block has been. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void aPlayerWithDelayStandsOnItAndIsNeitherThrownBackNorOut(GameTestHelper helper) {
        var scene = new WalkingBodyScene(helper);
        LivingEntity dirt = scene.wear(scene.being(EntityType.COW, new Vec3(0.6, 2, 2.5)), Blocks.DIRT);
        var online = new TwohOnlinePlayer(helper, new BlockPos(0, 3, 2));
        ServerPlayer player = online.player();
        for (int id = 1; id <= 3; id++) player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(id));
        helper.setBlock(0, 2, 2, Blocks.AIR);
        List<Vec3> trail = new ArrayList<>();
        int[] back = {0};
        player.setPos(dirt.position().add(0, 1, 0));
        player.connection.resetPosition();
        helper.startSequence()
                .thenExecuteFor(110, () -> {
                    // To and fro, a little slower than a player walks.
                    trail.add(dirt.position().add(0, 1, 0));
                    dirt.move(MoverType.SELF, new Vec3(trail.size() / 18 % 2 == 0 ? 0.2 : -0.2, 0, 0));
                    Vec3 seen = trail.get(Math.max(0, trail.size() - 10));
                    player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(seen.x, seen.y, seen.z, true));
                    if (player.position().distanceTo(seen) > NEAR) back[0]++;
                    player.connection.tick();
                    helper.assertTrue(player.onGround() && player.fallDistance == 0 && player.position().distanceTo(seen) < NEAR,
                            "He stands at " + helper.relativeVec(player.position()) + " and not at " + helper.relativeVec(seen));
                })
                .thenExecute(() -> helper.assertTrue(back[0] == 0 && !player.hasDisconnected() && online.player() == player,
                        "Thrown back " + back[0] + " times, or out"))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void itIsMinedLikeItsBlock(GameTestHelper helper) {
        var scene = new WalkingBodyScene(helper);
        LivingEntity stone = scene.walking(scene.being(EntityType.COW, MIDDLE), Blocks.STONE);
        var online = new TwohOnlinePlayer(helper, new BlockPos(2, 2, 0));
        ServerPlayer miner = online.player();
        helper.onEachTick(online::tick);
        Consumer<Boolean> press = digging -> NetworkRegistry.handleModdedPayload(miner.connection,
                new ServerboundCustomPayloadPacket(new BodyDigPayload(stone.getId(), digging)));
        helper.startSequence()
                .thenExecuteAfter(5, () -> {
                    miner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
                    press.accept(true);
                })
                .thenExecuteAfter(3, () -> {
                    helper.assertTrue(BodyMining.cracks(stone) > 0, "No cracks while it is mined");
                    press.accept(false);
                    helper.assertTrue(BodyMining.cracks(stone) < 0, "The cracks stay when he lets go");
                    press.accept(true);
                })
                .thenExecuteAfter(ticksToMine(miner, stone) - 2, () -> helper.assertTrue(stone.isAlive(), "Mined too fast"))
                .thenExecuteAfter(3, () -> {
                    helper.assertTrue(stone.isDeadOrDying() && stone.getKillCredit() == miner, "Not mined by the miner");
                    helper.assertTrue(scene.dropped(Items.COBBLESTONE) == 1 && miner.getMainHandItem().getDamageValue() == 1,
                            "Stone gave " + scene.dropped(Items.COBBLESTONE) + " cobblestone, and the tool wore "
                                    + miner.getMainHandItem().getDamageValue());
                })
                .thenSucceed();
    }

    private static int ticksToMine(ServerPlayer miner, LivingEntity body) {
        var block = Blocks.STONE.defaultBlockState();
        // With the pickaxe he holds by then, standing on the ground: what the game reckons for this block in the world.
        float each = new ItemStack(Items.IRON_PICKAXE).getDestroySpeed(block) / block.getDestroySpeed(miner.level(), body.blockPosition()) / 30;
        return (int) Math.ceil(1 / each);
    }

    /** In a batch of its own: the blast would reach the tests beside it. */
    @GameTest(template = "empty", batch = BATCH + "Blast", timeoutTicks = 40)
    public static void onlyWhatBreaksTheBlockEndsIt(GameTestHelper helper) {
        var scene = new WalkingBodyScene(helper);
        LivingEntity dirt = scene.wear(scene.being(EntityType.COW, MIDDLE.add(0, 0, -1)), Blocks.DIRT);
        LivingEntity obsidian = scene.wear(scene.being(EntityType.COW, MIDDLE.add(0, 0, 1)), Blocks.OBSIDIAN);
        ServerPlayer igniter = new TwohOnlinePlayer(helper, new BlockPos(2, 2, -3)).player();
        igniter.setInvulnerable(true);
        var damage = helper.getLevel().damageSources();
        for (LivingEntity block : List.of(dirt, obsidian)) {
            helper.assertTrue(!block.hurt(damage.playerAttack(igniter), 100) && !block.hurt(damage.lava(), 100)
                    && !block.hurt(damage.fall(), 100) && !isHurt(block), "An ordinary hit hurt a block");
        }
        Vec3 at = helper.absoluteVec(MIDDLE.add(1.2, 0, 0));
        var tnt = scene.own(new PrimedTnt(helper.getLevel(), at.x, at.y, at.z, igniter));
        tnt.setDeltaMovement(Vec3.ZERO);
        tnt.setFuse(1);
        Vec3 obsidianAt = obsidian.position();
        helper.getLevel().addFreshEntity(tnt);
        helper.runAfterDelay(4, () -> {
            helper.assertTrue(tnt.isRemoved() && dirt.isDeadOrDying() && dirt.getKillCredit() == igniter && scene.dropped(Items.DIRT) == 1,
                    "The blast did not break the dirt by its igniter, or left " + scene.dropped(Items.DIRT) + " of it");
            helper.assertTrue(obsidian.isAlive() && !isHurt(obsidian) && obsidian.position().distanceTo(obsidianAt) < NEAR,
                    "The blast hurt or threw the obsidian");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aStandBreaksWhatItIsStrongEnoughFor(GameTestHelper helper) {
        var scene = new WalkingBodyScene(helper);
        LivingEntity stone = scene.wear(scene.being(EntityType.COW, MIDDLE.add(0, 0, -1)), Blocks.STONE);
        LivingEntity bedrock = scene.wear(scene.being(EntityType.COW, MIDDLE.add(0, 0, 1)), Blocks.BEDROCK);
        StandEntity stand = scene.stand(MIDDLE.add(1.5, 0, 0));
        var blow = new DamageSource(DamageUtil.type(helper.getLevel(), ModDamageTypes.STAND_ATTACK), stand);
        helper.assertTrue(stand.hurtWithStandAttack(stone, blow, 1) && stone.isDeadOrDying() && scene.dropped(Items.COBBLESTONE) == 1,
                "A Stand that breaks stone did not break it");
        helper.assertTrue(!stand.hurtWithStandAttack(bedrock, blow, 100) && bedrock.isAlive() && !isHurt(bedrock), "A Stand broke bedrock");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 60)
    public static void aPistonPushesCrushesOrIsStoppedAsByItsBlock(GameTestHelper helper) {
        var scene = new WalkingBodyScene(helper);
        LivingEntity dirt = scene.wear(scene.being(EntityType.COW, new Vec3(2.5, 2, 0.5)), Blocks.DIRT);
        LivingEntity pumpkin = scene.wear(scene.being(EntityType.COW, new Vec3(2.5, 2, 2.5)), Blocks.PUMPKIN);
        LivingEntity obsidian = scene.wear(scene.being(EntityType.COW, new Vec3(2.5, 2, 4.5)), Blocks.OBSIDIAN);
        for (int z = 0; z <= 4; z += 2) {
            helper.setBlock(1, 2, z, Blocks.PISTON.defaultBlockState().setValue(DirectionalBlock.FACING, Direction.EAST));
            helper.setBlock(0, 2, z, Blocks.REDSTONE_BLOCK);
        }
        helper.runAfterDelay(8, () -> {
            helper.assertBlockProperty(new BlockPos(1, 2, 0), PistonBaseBlock.EXTENDED, true);
            helper.assertTrue(dirt.isAlive() && dirt.getBoundingBox().minX > helper.absoluteVec(new Vec3(3, 0, 0)).x - NEAR,
                    "The piston did not push the dirt: " + helper.relativeVec(dirt.position()));
            helper.assertBlockProperty(new BlockPos(1, 2, 2), PistonBaseBlock.EXTENDED, true);
            helper.assertTrue(pumpkin.isDeadOrDying() && scene.dropped(Items.PUMPKIN) == 1, "The piston did not crush the pumpkin");
            helper.assertBlockProperty(new BlockPos(1, 2, 4), PistonBaseBlock.EXTENDED, false);
            helper.assertTrue(obsidian.isAlive(), "The piston crushed the obsidian");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 40)
    public static void waterWashesItAwayOrMakesAnotherBlockOfIt(GameTestHelper helper) {
        var scene = new WalkingBodyScene(helper);
        LivingEntity fire = scene.wear(scene.being(EntityType.COW, new Vec3(0.5, 2, 0.5)), Blocks.FIRE);
        LivingEntity lava = scene.being(EntityType.COW, new Vec3(3.5, 2, 3.5));
        UUID record = scene.change(lava, Blocks.LAVA, 0);
        helper.assertTrue(!BodyShape.isSolid(WalkingForms.of(lava).block()), "Lava holds others up");
        // For two ticks, so that it does not flow to the tests beside.
        helper.setBlock(0, 2, 0, Blocks.WATER);
        helper.setBlock(3, 2, 4, Blocks.WATER);
        helper.runAfterDelay(2, () -> {
            helper.setBlock(0, 2, 0, Blocks.AIR);
            helper.setBlock(3, 2, 4, Blocks.AIR);
            helper.assertTrue(fire.isDeadOrDying(), "The water did not put the walking fire out: " + state(helper, fire));
            helper.assertTrue(lava.isAlive() && WalkingForms.of(lava).block().is(Blocks.OBSIDIAN) && Walkers.bodyOf(lava).holdsOthersUp(),
                    "Lava beside water is " + WalkingForms.of(lava));
            var view = ConversionService.record(helper.getLevel().getServer(), record).orElseThrow();
            helper.assertValueEqual(view.result(), ConversionResult.block(Blocks.OBSIDIAN.defaultBlockState()), "What its record says it is");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void whatLiesInAWalkingChestComesOutWithItsEnd(GameTestHelper helper) {
        var scene = new WalkingBodyScene(helper);
        LivingEntity chest = scene.being(EntityType.COW, MIDDLE);
        UUID record = scene.change(chest, Blocks.CHEST, 0);
        ServerPlayer opener = new TwohOnlinePlayer(helper, new BlockPos(2, 2, 0)).player();
        LivingEntity dirt = scene.walking(scene.being(EntityType.COW, new Vec3(0.5, 2, 4)), Blocks.DIRT);
        helper.assertTrue(UsableInHand.takesRightClick(opener, new EntityHitResult(chest))
                && !UsableInHand.takesRightClick(opener, new EntityHitResult(dirt)),
                "In the arms' mode the arms strike the walking chest, or the click at walking dirt is kept from them");
        helper.assertTrue(opener.interactOn(chest, InteractionHand.MAIN_HAND).consumesAction()
                && opener.containerMenu instanceof ChestMenu menu && menu.getRowCount() == 3 && BodyChest.isOpen(chest), "The chest did not open");
        ((ChestMenu) opener.containerMenu).getContainer().setItem(5, new ItemStack(Items.DIAMOND, 3));
        opener.closeContainer();
        helper.assertTrue(!BodyChest.isOpen(chest) && scene.dropped(Items.DIAMOND) == 0, "The lid stays up, or the chest did not hold it");
        helper.assertTrue(scene.undo(record).success() && scene.dropped(Items.DIAMOND) == 3 && chest.isAlive(),
                "Out of the chest came " + scene.dropped(Items.DIAMOND) + " diamonds");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void aPlayerIsAsLargeAsHisBlockUntilHeIsHimselfAgain(GameTestHelper helper) {
        var scene = new WalkingBodyScene(helper);
        var online = new TwohOnlinePlayer(helper, new BlockPos(2, 2, 2));
        // One block wide, and he stands at its side.
        helper.setBlock(1, 2, 2, Blocks.STONE);
        helper.setBlock(3, 2, 2, Blocks.STONE);
        online.player().setPos(helper.absoluteVec(new Vec3(2.31, 2, 2.5)));
        UUID record = scene.change(online.player(), Blocks.DIRT, 0);
        Consumer<ServerPlayer> isBlock = player -> helper.assertTrue(player.getBbWidth() > 0.9 && player.getBbHeight() == 1
                        && WalkingForms.of(player).block().is(Blocks.DIRT) && helper.getLevel().noBlockCollision(player, player.getBoundingBox()),
                "He is no block, or in the wall: " + player.getBoundingBox());
        isBlock.accept(online.player());
        online.logout();
        ServerPlayer back = online.login();
        online.tick();
        isBlock.accept(back);
        helper.assertTrue(scene.undo(record).success() && WalkingForms.of(back) == null && Walkers.bodyOf(back) == null
                && back.getBbWidth() < 0.7 && back.getBbHeight() > 1.7, "Not himself again: " + back.getBoundingBox());
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void anIdlePlayerGivesNoSignsWhileHeIsABlock(GameTestHelper helper) {
        var scene = new WalkingBodyScene(helper);
        ServerPlayer player = new TwohOnlinePlayer(helper, new BlockPos(2, 2, 2)).player();
        for (int tick = 0; tick <= TrAfkMenacingParticlePacket.NO_INPUT_TICKS; tick++) PlayerMovementInputData.tickTimers(player);
        BooleanSupplier givesSign = () -> {
            player.tickCount = TrAfkMenacingParticlePacket.INTERVAL_TICKS;
            return TrAfkMenacingParticlePacket.tick(player, TrAfkMenacingParticlePacket.IDLE_MS + 1) != null;
        };
        helper.assertTrue(givesSign.getAsBoolean(), "The core gives no sign of an idle player");
        UUID record = scene.change(player, Blocks.STONE, 0);
        helper.assertTrue(!givesSign.getAsBoolean(), "Signs of an idle player come out of a stone");
        helper.assertTrue(scene.undo(record).success() && givesSign.getAsBoolean(), "Himself again, he gives none");
        helper.succeed();
    }

    /** Mined he dies as a block and comes back as one; with its time the form is over wherever he is. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void aDeathDoesNotEndTheFormAndItsTimeDoes(GameTestHelper helper) {
        var scene = new WalkingBodyScene(helper);
        var online = new TwohOnlinePlayer(helper, new BlockPos(2, 2, 2));
        helper.onEachTick(online::tick);
        UUID record = scene.change(online.player(), Blocks.DIRT, 3);
        ServerPlayer player = online.player();
        ServerPlayer breaker = new TwohOnlinePlayer(helper, new BlockPos(0, 2, 0)).player();
        BodyCell.act(Walkers.bodyOf(player), player.blockPosition(), breaker,
                () -> helper.getLevel().destroyBlock(player.blockPosition(), true));
        helper.assertTrue(player.isDeadOrDying() && scene.dropped(Items.DIRT) == 1, "Its break did not end the block");
        ServerPlayer again = online.respawn();
        helper.startSequence()
                .thenExecuteAfter(25, () -> helper.assertTrue(WalkingForms.of(again) != null && Walkers.bodyOf(again) != null
                                && ConversionService.record(helper.getLevel().getServer(), record).filter(view -> view.active()).isPresent(),
                        "He came back without the form that nobody took from him"))
                .thenExecuteAfter(40, () -> helper.assertTrue(WalkingForms.of(again) == null && again.isAlive()
                                && ConversionService.record(helper.getLevel().getServer(), record).isEmpty(), "Its time did not end the form"))
                .thenSucceed();
    }

    private static boolean isHurt(LivingEntity being) {
        return being.getHealth() < being.getMaxHealth();
    }

    private static String state(GameTestHelper helper, LivingEntity being) {
        return being.getHealth() + " of " + being.getMaxHealth() + (being.isOnFire() ? " on fire" : "") + " after " + being.tickCount
                + " ticks at " + helper.relativeVec(being.position()) + " as " + WalkingForms.of(being) + " in " + being.getInBlockState();
    }
}
