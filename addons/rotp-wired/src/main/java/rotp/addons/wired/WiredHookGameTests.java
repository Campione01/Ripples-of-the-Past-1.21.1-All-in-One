package rotp.addons.wired;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.MapCodec;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.advancements.critereon.FishingHookPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.neoforge.common.NeoForgeEventHandler;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifierManager;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.Interplay;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.functions.DamageUtil;

@GameTestHolder(WiredAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WiredHookGameTests {
    private static final BlockPos START = new BlockPos(9, 3, 4);

    private WiredHookGameTests() {}

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void twoCablesPierceOnceAndDoubleHorseTorque(GameTestHelper helper) {
        scene(helper, s -> {
            var horse = helper.spawnWithNoFreeWill(EntityType.HORSE, START.south(7));
            float initial = horse.getHealth();
            WiredHook left = s.cast(0, false, horse.getBoundingBox().getCenter());
            steps(left, 5);
            helper.assertTrue(left.hasHookedEntity() && horse.getHealth() == initial - 2.0F,
                    "Left barb must puncture once on impact");
            left.reel(-1);
            horse.setDeltaMovement(Vec3.ZERO);
            double before = left.cableLength();
            steps(left, 1);
            double single = horse.getDeltaMovement().length();
            helper.assertTrue(single > 0.1 && horse.getDeltaMovement().z < 0
                    && close(before - left.cableLength(), 1.1), "A single cable did not haul the horse");
            left.reel(1);
            horse.setDeltaMovement(Vec3.ZERO);
            steps(left, 1);
            helper.assertTrue(close(left.cableLength(), before) && horse.getDeltaMovement().lengthSqr() == 0,
                    "Paying out must restore slack without pulling the horse");
            left.reel(0);
            WiredHook right = s.cast(1, false, horse.getBoundingBox().getCenter());
            steps(right, 5);
            helper.assertTrue(right.hasHookedEntity() && left.hasHookedEntity() && horse.getHealth() == initial - 4.0F,
                    "Independent right barb did not puncture the same horse once");
            horse.setDeltaMovement(Vec3.ZERO);
            left.reel(-1);
            steps(left, 1);
            helper.assertTrue(close(horse.getDeltaMovement().length(), single * 2),
                    "Two cables did not double radial torque");
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void recastInsideCaughtMobDoesNotPierceAgain(GameTestHelper helper) {
        scene(helper, s -> {
            var cow = helper.spawnWithNoFreeWill(EntityType.COW, START.south(5));
            Vec3 aim = cow.getBoundingBox().getCenter();
            WiredHook hook = s.cast(0, false, aim);
            steps(hook, 4);
            float afterHit = cow.getHealth();
            helper.assertTrue(hook.hasHookedEntity() && cow.getBoundingBox().contains(hook.position())
                    && afterHit == cow.getMaxHealth() - 2.0F, "The first cast must pierce and stay inside the cow");

            hook.cast(s.owner, 0, s.mouth(), aim, false);
            helper.assertTrue(tracked(hook) == cow && !hook.latched() && cow.getBoundingBox().contains(hook.position()),
                    "The redirected barb must start inside the same tracked cow");
            steps(hook, 1);
            helper.assertTrue(hook.isAlive() && !hook.latched() && cow.getHealth() == afterHit,
                    "Recasting inside the cow pierced it again without crossing an entry face");
            steps(hook, 1);
            helper.assertTrue(hook.isAlive() && !hook.latched() && cow.getHealth() == afterHit,
                    "The falling barb caught the cow while still inside it");
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void solidBlockStopsCastAndRedirectStartsAtTheHook(GameTestHelper helper) {
        scene(helper, s -> {
            BlockPos wall = START.south(4).above();
            helper.setBlock(wall, Blocks.STONE);
            var cow = helper.spawnWithNoFreeWill(EntityType.COW, START.south(7));
            WiredHook hook = s.cast(0, false, cow.getBoundingBox().getCenter());
            steps(hook, 5);
            helper.assertTrue(hook.latched() && !hook.hasHookedEntity() && cow.getHealth() == cow.getMaxHealth(),
                    "An intervening wall must catch the hook before its target");
            Vec3 start = hook.position();
            Vec3 end = start.add(4, 0, 0);
            ItemEntity drop = helper.spawnItem(Items.FEATHER, Vec3.atCenterOf(wall.east(4)));
            drop.setPos(end);
            drop.setDeltaMovement(Vec3.ZERO);
            hook.cast(s.owner, 0, s.mouth(), end, false);
            helper.assertTrue(!hook.latched() && hook.position().equals(start), "Redirection recalled the existing hook");
            steps(hook, 3);
            helper.assertTrue(hook.hasHookedEntity() && drop.isAlive(), "Redirected barb failed to snag the item intact");
            hook.reel(-1);
            steps(hook, 1);
            helper.assertTrue(drop.getDeltaMovement().dot(s.mouth().subtract(drop.position())) > 0,
                    "The hooked item was not being reeled home");
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void aNearbyAnchorReleasesAtZeroLength(GameTestHelper helper) {
        scene(helper, s -> {
            helper.setBlock(START.south().above(), Blocks.STONE);
            WiredHook hook = s.cast(0, false, s.mouth().add(0, 0, 2));
            steps(hook, 1);
            helper.assertTrue(hook.latched() && hook.cableLength() <= 0.5, "The barb did not catch the nearby face");
            hook.reel(-1);
            steps(hook, 1);
            helper.assertTrue(hook.isRemoved() && !s.data.deployed(0), "A fully wound cable kept its block latch");
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void theStruckFaceMustStillSupportTheBarb(GameTestHelper helper) {
        scene(helper, s -> {
            BlockPos wall = START.south(4).above();
            for (var replacement : List.of(Blocks.WATER, Blocks.STONE_SLAB)) {
                helper.setBlock(wall, Blocks.STONE);
                WiredHook hook = s.cast(0, false, s.mouth().add(0, 0.6, 6));
                steps(hook, 4);
                helper.assertTrue(hook.latched() && !hook.hasHookedEntity(), "The upper half of the wall was not struck");
                helper.setBlock(wall, replacement);
                steps(hook, 1);
                helper.assertTrue(hook.isAlive() && !hook.latched(), "The barb stayed latched to a missing surface");
                s.data.release(0);
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void homingEndsOnImpactOrTargetLoss(GameTestHelper helper) {
        scene(helper, s -> {
            var cow = helper.spawnWithNoFreeWill(EntityType.COW, START.south(9));
            BlockPos wall = START.south(4).above();
            helper.setBlock(wall, Blocks.STONE);
            WiredHook hook = s.cast(0, false, cow.getBoundingBox().getCenter());
            helper.assertTrue(tracked(hook) == cow, "The cast did not track the cow");
            steps(hook, 4);
            helper.assertTrue(hook.latched() && !hook.hasHookedEntity() && tracked(hook) == null,
                    "The anchor retained the entity behind the wall");
            helper.setBlock(wall, Blocks.AIR);
            hook.cast(s.owner, 0, s.mouth(), cow.getBoundingBox().getCenter(), false);
            helper.assertTrue(tracked(hook) == cow, "The redirected cast did not acquire its target");
            cow.discard();
            steps(hook, 1);
            helper.assertTrue(hook.isAlive() && tracked(hook) == null, "A flying barb retained a removed target");
        });
    }

    private static Entity tracked(WiredHook hook) {
        try {
            var field = WiredHook.class.getDeclaredField("tracked");
            field.setAccessible(true);
            return (Entity) field.get(hook);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void anObliqueAimUsesTheDrawnTerrainAndMarkerHeights(GameTestHelper helper) {
        scene(helper, s -> {
            s.owner.setXRot(8);
            Vec3 center = s.owner.getEyePosition().add(s.owner.getLookAngle().scale(5));
            Vec3 exit = s.data.exit();
            Vec3 terrain = WiredView.aim(s.owner, center.subtract(0, WiredPlatterBlock.PROJECTION_LIFT, 0), exit);
            helper.assertTrue(terrain != null && close(terrain.x, exit.x) && close(terrain.z, exit.z),
                    "Aiming at the middle terrain pixel missed the center of the projection");
            // Only items visible above the surface appear on the projection.
            ItemEntity item = new ItemEntity(s.level, exit.x, terrain.y + 1, exit.z, new ItemStack(Items.FLINT));
            helper.assertTrue(s.level.addFreshEntity(item), "The marker item did not spawn");
            Vec3 marker = WiredView.aim(s.owner, center.subtract(0, 0.005F, 0), exit);
            helper.assertTrue(marker != null && marker.distanceToSqr(item.getBoundingBox().getCenter()) < 1.0E-6,
                    "The item marker missed its own stack at an oblique angle");
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void anUnavailableColumnCannotFireALocalShot(GameTestHelper helper) {
        scene(helper, s -> {
            StandPower power = StandPower.get(s.owner);
            power.setStamina(power.getMaxStamina());
            float before = power.getStamina();
            s.owner.setXRot(90);
            Vec3 missing = s.data.exit().add(0, 0, 8192);
            helper.assertFalse(s.level.hasChunkAt(BlockPos.containing(missing)), "The test column was already loaded");
            s.data.portal(s.owner.getEyePosition().subtract(0, 2, 0), missing);
            BufferingState press = BufferingState.clickOnly();
            var cast = power.getAbility("wired_hook");
            cast.onKeyPress(s.level, s.owner, null, InputMethod.CLICK, 0, press);
            helper.assertTrue(!press.isActionSuccess && !s.data.deployed(0) && power.getStamina() == before,
                    "An unavailable remote column fired a local hook or consumed stamina");
            s.owner.setXRot(0);
            cast.onKeyPress(s.level, s.owner, null, InputMethod.CLICK, 0, BufferingState.clickOnly());
            helper.assertTrue(s.data.deployed(0) && !s.data.remote(0), "Missing the dish should still shoot locally");
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void whipSweepsOnceAndFlicksAnIncomingProjectile(GameTestHelper helper) {
        scene(helper, s -> {
            var front = helper.spawnWithNoFreeWill(EntityType.COW, START.south(3));
            var behind = helper.spawnWithNoFreeWill(EntityType.COW, START.north(2));
            var arrow = helper.spawn(EntityType.ARROW, START.east(2).south(2).above());
            arrow.setDeltaMovement(-1, 0, -1);
            WiredHook hook = new WiredHook(WiredAddon.HOOK.get(), s.level);
            hook.slap(s.owner, 1);
            s.bind(hook);
            steps(hook, 8);
            helper.assertTrue(front.getHealth() == front.getMaxHealth() - 5.0F
                    && behind.getHealth() == behind.getMaxHealth() && !hook.isAlive(),
                    "Whip must strike once within the forward arc and retract");
            helper.assertTrue(arrow.getDeltaMovement().z > 0, "Whip did not flick the incoming arrow outwards");
        });
    }

    // The whip is 5 blocks long at size 1; the user's body size scales it.
    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void whipReachesByTheUsersBodySize(GameTestHelper helper) {
        scene(helper, s -> {
            for (double size : new double[] {0.5, 1, 2}) {
                s.owner.getAttribute(Attributes.SCALE).setBaseValue(size);
                var near = helper.spawnWithNoFreeWill(EntityType.COW, START.south(4));
                var far = helper.spawnWithNoFreeWill(EntityType.COW, START.south(7));
                WiredHook hook = new WiredHook(WiredAddon.HOOK.get(), s.level);
                hook.slap(s.owner, 1);
                s.bind(hook);
                steps(hook, 8);
                boolean nearHit = near.getHealth() < near.getMaxHealth();
                boolean farHit = far.getHealth() < far.getMaxHealth();
                near.discard();
                far.discard();
                helper.assertTrue(nearHit == size >= 1 && farHit == size > 1, "At size " + size
                        + " the whip hit a cow 4 blocks away: " + nearHit + ", 7 blocks away: " + farHit);
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void remoteCatchEmergesAtDishWithoutCloning(GameTestHelper helper) {
        scene(helper, s -> {
            var item = helper.spawnItem(Items.AMETHYST_SHARD, Vec3.atCenterOf(START.south(11)));
            item.setNoGravity(true);
            item.setDeltaMovement(Vec3.ZERO);
            WiredHook hook = s.cast(1, true, item.position());
            steps(hook, 4);
            helper.assertTrue(hook.remote() && hook.hasHookedEntity(), "Bait hook never landed on the item");
            hook.reel(-1);
            for (int tick = 0; tick < 8 && hook.isAlive(); tick++) {
                steps(hook, 1);
                if (hook.isAlive()) {
                    item.tick();
                }
            }
            helper.assertTrue(!hook.isAlive() && item.distanceToSqr(s.data.surface()) < 1
                    && s.level.getEntity(item.getUUID()) == item && item.getItem().getCount() == 1,
                    "Only the original caught item should emerge at the dish");
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void sendAwayDragsBeforeEjectingAndRefusesBlockedExit(GameTestHelper helper) {
        scene(helper, s -> {
            var cow = helper.spawnWithNoFreeWill(EntityType.COW, START.south(5));
            cow.setNoGravity(true);
            WiredHook hook = new WiredHook(WiredAddon.HOOK.get(), s.level);
            hook.sendAway(s.owner, 0, cow);
            s.bind(hook);
            steps(hook, 1);
            helper.assertTrue(cow.getDeltaMovement().z < 0 && cow.distanceToSqr(s.data.exit()) > 4,
                    "Send Away skipped the physical drag");
            for (int tick = 0; tick < 12 && hook.isAlive(); tick++) {
                cow.tick();
                steps(hook, 1);
            }
            helper.assertTrue(!hook.isAlive() && cow.distanceToSqr(s.data.exit()) < 1,
                    "Dragged victim failed to emerge at the remote exit");
            BlockPos sealed = START.east(4);
            helper.setBlock(sealed, Blocks.STONE);
            helper.setBlock(sealed.above(), Blocks.STONE);
            Vec3 before = cow.position();
            helper.assertTrue(!WiredHookTransit.transfer(cow, Vec3.atCenterOf(helper.absolutePos(sealed)))
                    && cow.position().equals(before), "An obstructed exit must not bury its captive");
        });
    }

    // R775 review rotp-wired W04: a Send Away victim that a wall held off the platter was pulled and paid for without end.
    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void aSendAwayAWallHoldsBackLetsGo(GameTestHelper helper) {
        scene(helper, s -> {
            for (int x = -2; x <= 2; x++) {
                for (int y = -2; y <= 2; y++) {
                    helper.setBlock(START.south(3).east(x).above(y), Blocks.STONE);
                }
            }
            var cow = helper.spawnWithNoFreeWill(EntityType.COW, START.south(5));
            cow.setNoGravity(true);
            WiredHook hook = new WiredHook(WiredAddon.HOOK.get(), s.level);
            hook.sendAway(s.owner, 0, cow);
            s.bind(hook);
            for (int tick = 0; tick < 100 && hook.isAlive(); tick++) {
                cow.tick();
                steps(hook, 1);
            }
            helper.assertTrue(!hook.isAlive() && cow.distanceToSqr(s.data.exit()) > 4,
                    "A Send Away that a wall held back never let go");
        });
    }

    // R775 review rotp-wired W05: a line left hanging on a big animal kept training the Stand.
    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void onlyAHaulThatGainsGroundTrainsTheStand(GameTestHelper helper) {
        scene(helper, s -> {
            var horse = helper.spawnWithNoFreeWill(EntityType.HORSE, START.south(7));
            horse.setNoGravity(true);
            WiredHook hook = s.cast(0, false, horse.getBoundingBox().getCenter());
            steps(hook, 5);
            helper.assertTrue(hook.hasHookedEntity(), "Fixture: the barb missed the horse");
            StandPower power = StandPower.get(s.owner);
            power.getCurTypeData().setExp(0.999F, power);
            for (int tick = 0; tick < 40; tick++) {
                horse.tick();
                steps(hook, 1);
            }
            helper.assertTrue(power.getCurTypeData().getExp() == 0, "A slack line kept earning Stand XP");
            hook.reel(-1);
            steps(hook, 1);
            horse.tick();
            steps(hook, 1);
            helper.assertTrue(power.getCurTypeData().getExp() == 1, "Hauling the horse in earned no Stand XP");
        });
    }

    // R775 review rotp-wired W07: closing the link left a Send Away line dragging its victim until a later tick, and a
    // new link on the same tick took it over.
    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void aClosedLinkLetsGoOfItsSendAway(GameTestHelper helper) {
        scene(helper, s -> {
            var cow = helper.spawnWithNoFreeWill(EntityType.COW, START.south(5));
            cow.setNoGravity(true);
            WiredHook hook = new WiredHook(WiredAddon.HOOK.get(), s.level);
            hook.sendAway(s.owner, 0, cow);
            s.bind(hook);
            helper.assertTrue(hook.isAlive() && hook.hasHookedEntity(), "Fixture: Send Away did not take the cow");
            s.data.session().clear(s.owner);
            helper.assertTrue(hook.isRemoved() && s.data.hook(0) == null, "Closing the link left the Send Away line on the cow");
        });
    }

    // R775 review rotp-wired W08: a line on a mount hauled its rider along, even a rider the line may not move.
    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void aMountCarriesOnlyRidersTheLineMayMove(GameTestHelper helper) {
        scene(helper, s -> {
            var horse = helper.spawnWithNoFreeWill(EntityType.HORSE, START.south(7));
            horse.setNoGravity(true);
            var rider = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, START.south(7));
            // A rider on the caster's own team without friendly fire is one the line may not harm or move.
            var scoreboard = s.level.getScoreboard();
            PlayerTeam team = scoreboard.addPlayerTeam("wired_" + UUID.randomUUID().toString().substring(0, 8));
            team.setAllowFriendlyFire(false);
            try {
                scoreboard.addPlayerToTeam(s.owner.getScoreboardName(), team);
                scoreboard.addPlayerToTeam(rider.getScoreboardName(), team);
                helper.assertTrue(rider.startRiding(horse, true), "Fixture: the zombie could not mount");
                horse.positionRider(rider);
                WiredHook hook = s.cast(0, false, horse.getBoundingBox().getCenter());
                steps(hook, 5);
                hook.reel(-1);
                horse.setDeltaMovement(Vec3.ZERO);
                steps(hook, 1);
                helper.assertTrue(!hook.isAlive() && horse.getDeltaMovement().lengthSqr() == 0,
                        "The line hauled a mount whose rider it may not move");
            } finally {
                scoreboard.removePlayerTeam(team);
            }
        });
    }

    // R775 review rotp-wired W08: a mount came through an exit with room for itself only, and its rider ended up in the
    // ceiling.
    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void aMountNeedsRoomForItsRiderAtTheExit(GameTestHelper helper) {
        scene(helper, s -> {
            var horse = helper.spawnWithNoFreeWill(EntityType.HORSE, START.south(7));
            var rider = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, START.south(7));
            helper.assertTrue(rider.startRiding(horse, true), "Fixture: the zombie could not mount");
            horse.positionRider(rider);
            BlockPos exit = START.east(4);
            helper.setBlock(exit.above(2), Blocks.STONE);
            Vec3 before = horse.position();
            helper.assertFalse(WiredHookTransit.transfer(horse, Vec3.atBottomCenterOf(helper.absolutePos(exit)))
                    || !horse.position().equals(before), "A mount came through where its rider had no room");
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void waterBiteProducesOneReelableFishingDrop(GameTestHelper helper) {
        scene(helper, s -> {
            BlockPos pool = START.south(4).above();
            helper.setBlock(pool, Blocks.WATER);
            Vec3 point = Vec3.atCenterOf(helper.absolutePos(pool));
            WiredHook hook = s.cast(0, false, point);
            steps(hook, 3);
            // The first nextInt(400) from this vanilla random source is zero.
            hook.tryFishing(s.level, RandomSource.create(465L));
            hook.tryFishing(s.level, RandomSource.create(465L));
            var drops = s.level.getEntitiesOfClass(ItemEntity.class, new AABB(point, point).inflate(1));
            helper.assertTrue(hook.hasHookedEntity() && drops.size() == 1 && !drops.getFirst().getItem().isEmpty(),
                    "A water bite must attach one real fishing-table drop and stop further rolls");
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void fishingTreasureRequiresOpenWaterAtTheBarb(GameTestHelper helper) {
        scene(helper, s -> {
            BlockPos center = START.south(6).above();
            for (BlockPos pos : BlockPos.betweenClosed(center.offset(-2, -1, -2), center.offset(2, 0, 2))) {
                helper.setBlock(pos, Blocks.WATER);
            }
            var rod = s.owner.fishing;
            var treasure = FishingHookPredicate.inOpenWater(true);
            Vec3 point = Vec3.atCenterOf(helper.absolutePos(center));
            Entity open = bite(s, point);
            helper.assertTrue(treasure.matches(open, s.level, point) && open.position().equals(point)
                    && s.owner.fishing == rod, "Open water did not qualify for the vanilla treasure entry");
            helper.setBlock(center.above().east(2), Blocks.STONE);
            Entity blocked = bite(s, point);
            helper.assertTrue(!treasure.matches(blocked, s.level, point) && s.owner.fishing == rod,
                    "The bobber ignored a blocked layer or displaced a fishing rod");
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void aBiteKeepsEveryStackAndHaulsOnlyTheFirst(GameTestHelper helper) {
        scene(helper, s -> {
            BlockPos center = START.south(6).above();
            helper.setBlock(center, Blocks.WATER);
            Vec3 point = Vec3.atCenterOf(helper.absolutePos(center));
            bite(s, point);
            var drops = s.level.getEntitiesOfClass(ItemEntity.class, new AABB(point, point).inflate(0.5));
            WiredHook hook = s.data.hook(0);
            helper.assertTrue(drops.size() == 2 && drops.stream().anyMatch(item -> item.getItem().is(Items.COD))
                    && drops.stream().anyMatch(item -> item.getItem().is(Items.KELP)) && hook.hasHookedEntity(),
                    "Fishing lost a stack from the modified loot table");
            drops.stream().filter(item -> item.getItem().is(Items.COD)).forEach(Entity::discard);
            steps(hook, 1);
            helper.assertTrue(hook.isRemoved(), "The barb did not attach to the first successful spawn");
        });
    }

    // A single synchronous bite exercises the real loot context with deterministic, multi-stack modifier output.
    private static Entity bite(Scene scene, Vec3 point) {
        WiredHook hook = new WiredHook(WiredAddon.HOOK.get(), scene.level);
        hook.setOwner(scene.owner);
        hook.setPos(point);
        scene.bind(hook);
        AtomicReference<Entity> subject = new AtomicReference<>();
        IGlobalLootModifier probe = new IGlobalLootModifier() {
            @Override
            public ObjectArrayList<ItemStack> apply(ObjectArrayList<ItemStack> loot, LootContext context) {
                subject.set(context.getParam(LootContextParams.THIS_ENTITY));
                loot.clear();
                loot.add(new ItemStack(Items.COD));
                loot.add(new ItemStack(Items.KELP));
                return loot;
            }

            @Override public MapCodec<? extends IGlobalLootModifier> codec() { return MapCodec.unit(this); }
        };
        try {
            var field = NeoForgeEventHandler.class.getDeclaredField("INSTANCE");
            field.setAccessible(true);
            Object original = field.get(null);
            try {
                field.set(null, new LootModifierManager() {
                    @Override public Collection<IGlobalLootModifier> getAllLootMods() { return List.of(probe); }
                });
                hook.tryFishing(scene.level, RandomSource.create(465L));
            } finally {
                field.set(null, original);
            }
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
        scene.helper.assertTrue(subject.get() != null, "The fishing loot modifier did not run");
        return subject.get();
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void onlyStrongStandHitsDislodgeLatchedBarbs(GameTestHelper helper) {
        scene(helper, s -> {
            var cow = helper.spawnWithNoFreeWill(EntityType.COW, START.south(5));
            WiredHook hook = s.cast(0, false, cow.getBoundingBox().getCenter());
            var punch = DamageUtil.make(s.level, ModDamageTypes.STAND_ATTACK, cow);
            helper.assertFalse(hook.hurt(punch, 8), "A free hook is not under tension");
            steps(hook, 4);
            helper.assertTrue(hook.latched() && !hook.hurt(cow.damageSources().mobAttack(cow), 10)
                    && !hook.hurt(punch, 5.9F), "Ordinary or weak hits cut the cable");
            helper.assertTrue(hook.hurt(punch, 6.0F) && hook.isRemoved(), "Six points of Stand force failed to sever it");
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void goldenThrowDislodgesAtSix(GameTestHelper helper) {
        scene(helper, s -> {
            var target = helper.spawnWithNoFreeWill(EntityType.COW, START.south(5));
            WiredHook hook = s.cast(0, false, target.getBoundingBox().getCenter());
            steps(hook, 4);
            // Exercise the launch marker consumed by Wired without requiring Spin in the module-only suite.
            var projectile = helper.spawn(EntityType.ARROW, START.east(3));
            var hit = s.level.damageSources().arrow(projectile, target);
            helper.assertFalse(hook.hurt(hit, 8), "An ordinary projectile severed the line");
            projectile.getPersistentData().putBoolean(WiredHook.GOLDEN_THROW, true);
            helper.assertFalse(hook.hurt(hit, 5.9F), "A weak Golden Spin hit severed the line");
            helper.assertTrue(hook.hurt(hit, 6.0F) && hook.isRemoved(), "A qualified golden hit left the line attached");
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void elementalSpinDislodgesAtSix(GameTestHelper helper) {
        scene(helper, s -> {
            var target = helper.spawnWithNoFreeWill(EntityType.COW, START.south(5));
            WiredHook hook = s.cast(0, false, target.getBoundingBox().getCenter());
            steps(hook, 4);
            var arrow = helper.spawn(EntityType.ARROW, START.east(3));
            var hit = s.level.damageSources().arrow(arrow, target);
            Interplay.charge(arrow, Element.SPIN, 1, 20, target.getUUID());
            helper.assertFalse(hook.hurt(hit, 8), "Ordinary Spin severed the line");
            Interplay.charge(arrow, Element.SPIN, 2, 20, target.getUUID());
            helper.assertFalse(hook.hurt(hit, 5.9F), "Golden Spin bypassed the force threshold");
            helper.assertTrue(hook.hurt(hit, 6.0F) && hook.isRemoved(),
                    "An untagged vanilla arrow carrying Golden Spin did not sever the line");
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void baitHookTogglesLeverOnceOnContact(GameTestHelper helper) {
        scene(helper, s -> {
            BlockPos lever = START.south(10);
            helper.setBlock(lever.below(), Blocks.STONE);
            helper.setBlock(lever, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.FLOOR));
            Vec3 point = Vec3.atBottomCenterOf(helper.absolutePos(lever)).add(0, 0.1, 0);
            WiredHook hook = s.cast(1, true, point);
            steps(hook, 5);
            helper.assertTrue(helper.getBlockState(lever).getValue(LeverBlock.POWERED),
                    "Remote wire did not flip the lever exactly once");
        });
    }

    @GameTest(template = "empty", templateNamespace = WiredAddon.MOD_ID, batch = "wired_hooks")
    public static void worldTicksMoveTheBarbAndRecallEndsTheCable(GameTestHelper helper) {
        helper.runAfterDelay(2, () -> {
            var owner = helper.spawnWithNoFreeWill(EntityType.COW, START);
            owner.setNoGravity(true);
            var target = helper.spawnWithNoFreeWill(EntityType.PIG, START.south(5));
            target.setNoGravity(true);
            WiredData data = WiredData.of(owner);
            data.active(true);
            WiredHook hook = new WiredHook(WiredAddon.HOOK.get(), helper.getLevel());
            hook.cast(owner, 0, owner.getEyePosition().subtract(0, 0.14, 0), target.getBoundingBox().getCenter(), false);
            helper.assertTrue(helper.getLevel().addFreshEntity(hook), "World refused the real hook");
            data.bind(0, hook);
            helper.runAfterDelay(6, () -> {
                helper.assertTrue(hook.hasHookedEntity() && target.getHealth() < target.getMaxHealth(),
                        "The server tick loop did not advance and latch the barb");
                data.active(false);
                helper.runAfterDelay(2, () -> {
                    helper.assertTrue(hook.isRemoved() && data.hook(0) == null, "An inactive winch retained a live cable");
                    helper.succeed();
                });
            });
        });
    }

    private static boolean close(double value, double expected) {
        return Math.abs(value - expected) < 1.0E-5;
    }

    // Advance only the actors under test between observations, before a world tick can add AI, gravity or item drift.
    private static void steps(WiredHook hook, int ticks) {
        for (int i = 0; i < ticks && hook.isAlive(); i++) {
            hook.tick();
        }
    }

    private static void scene(GameTestHelper helper, Consumer<Scene> test) {
        helper.runAfterDelay(2, () -> {
            ServerLevel level = helper.getLevel();
            FakePlayer owner = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "WiredWinch"));
            Vec3 feet = Vec3.atBottomCenterOf(helper.absolutePos(START));
            owner.moveTo(feet.x, feet.y, feet.z, 0, 0);
            level.addNewPlayer(owner);
            try {
                owner.setGameMode(GameType.SURVIVAL);
                PowerClass.STAND.attachGet(owner).setStand(WiredAddon.WIRED.get());
                WiredData data = WiredData.of(owner);
                data.active(true);
                data.portal(feet.add(0, 0.7, 1), feet.add(0, 1.6, 7));
                test.accept(new Scene(helper, level, owner, data));
            }
            finally {
                WiredData.of(owner).stop(owner);
                level.removePlayerImmediately(owner, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
            }
            helper.succeed();
        });
    }

    private record Scene(GameTestHelper helper, ServerLevel level, FakePlayer owner, WiredData data) {
        Vec3 mouth() { return owner.getEyePosition().subtract(0, 0.14, 0); }

        WiredHook cast(int slot, boolean remote, Vec3 target) {
            WiredHook hook = new WiredHook(remote ? WiredAddon.POT_HOOK.get() : WiredAddon.HOOK.get(), level);
            hook.cast(owner, slot, remote ? data.exit() : mouth(), target, remote);
            bind(hook);
            return hook;
        }

        void bind(WiredHook hook) {
            helper.assertTrue(level.addFreshEntity(hook), "Could not spawn the registered hook");
            data.bind(hook.slot(), hook);
        }
    }
}
