package rotp.addons.ger.gametest;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Client;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.state.GerRtzRewindService;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.standpower.StandPower;

/**
 * Another user's Bites the Dust goes off beside a holder of Requiem: as it is set off they get a mark, the blast takes the
 * world to before that mark, and their zero goes forward to it again.
 */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerRtzBitesTheDustGameTests {
    private static final ResourceLocation KILLER_QUEEN = ResourceLocation.parse("rotp_zkq:killer_queen");
    private static final ResourceLocation BITES_THE_DUST = ResourceLocation.parse("rotp_zkq:bites_the_dust");
    private static final int HITS_TO_SET_IT_OFF = 3;
    /** From the third hit to the rewind: the way into the eye, the cracks and the hold, and some air. */
    private static final int BLAST_PATIENCE_TICKS = 160;
    /** The world stands still for a second after the landing. */
    private static final int ZERO_AFTER_LANDING_TICKS = 30;
    private static final int ZERO_PATIENCE_TICKS = 40;
    private static final int TIMEOUT = GerMeleeGameTestScene.WAIT_TEST_TICKS + 1_200;

    private GerRtzBitesTheDustGameTests() {}

    /** Killer Queen is optional: its service is asked by name. */
    private static final class Bomb {
        private static Object ask(String method, List<Class<?>> types, Object... arguments) {
            try {
                return Class.forName("rotp.addons.killerqueen.btd.BitesTheDustService")
                        .getMethod(method, types.toArray(Class[]::new)).invoke(null, arguments);
            }
            catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("Could not ask Bites the Dust for " + method, failure);
            }
        }

        static boolean arm(ServerPlayer owner, LivingEntity host) {
            return (boolean) ask("armBitesTheDust", List.of(ServerPlayer.class, UUID.class, long.class, ResourceLocation.class),
                    owner, host.getUUID(), host.level().getGameTime(), host.level().dimension().location());
        }

        static String phase(ServerPlayer owner) {
            return String.valueOf(ask("phase", List.of(ServerPlayer.class), owner));
        }

        static void end(ServerPlayer owner) {
            ask("removeVictim", List.of(ServerPlayer.class), owner);
            ask("removeTimeMarker", List.of(ServerPlayer.class), owner);
        }
    }

    private abstract static class Blasted extends Sequence {
        private static final int ARMED_AFTER_TICKS = 5;
        private static final int CHANGED_AFTER_TICKS = 10;
        private static final int SET_OFF_AFTER_TICKS = 15;
        Actor holder;
        Actor queen;
        Client trigger;
        private UUID host;
        private int begunAt;
        private int setOffAt;
        int landedAt;
        int blasts;
        private int pressedAt;
        private int zeroedAt;

        Blasted(GameTestHelper helper, String id) {
            super(helper, "rtz/bites-the-dust-" + id, 1_100);
        }

        void prepare() {}

        /** Between the bomb's mark and the moment it is set off. */
        abstract void changeBefore();

        /** Between that moment and the blast. */
        void changeAfter() {}

        abstract void verifyLanding();

        /** At every tick from the one after the zero on. */
        abstract boolean zeroed(int ticks);

        ServerPlayer holderNow() {
            return holder.user();
        }

        void setOff() {
            LivingEntity body = (LivingEntity) scene.level.getEntity(host);
            for (int hit = 0; hit < HITS_TO_SET_IT_OFF; hit++) {
                scene.bodyOf(trigger).attack(body);
            }
            scene.premise("PENDING".equals(Bomb.phase(queen.user())), "the third hit sets it off, it is " + Bomb.phase(queen.user()));
        }

        /** A rewind of the whole world gives every player a new body. */
        private void meetAgain() {
            for (Actor before : List.copyOf(scene.actors)) {
                ServerPlayer now = scene.level.getServer().getPlayerList().getPlayer(before.user().getUUID());
                if (now == null || now == before.user() && StandPower.get(now) == before.power()) {
                    continue;
                }
                StandPower power = StandPower.get(now);
                Actor again = new Actor(now, power, before.type(), power.getSummonedStandEntity(),
                        before.standSounds(), before.chunkBatches(), before.received());
                scene.actors.set(scene.actors.indexOf(before), again);
                holder = holder == before ? again : holder;
                queen = queen == before ? again : queen;
            }
        }

        private void begin() {
            // before the scene takes its players out of the server
            scene.onClose(() -> {
                if (queen != null) {
                    Bomb.end(scene.level.getServer().getPlayerList().getPlayer(queen.user().getUUID()));
                }
            });
            holder = scene.listedActor();
            holder.type().forceUnsummon(holder.user(), holder.power());
            queen = scene.listedStandUser(scene.origin.add(3, 0, -3), JojoRegistries.DEFAULT_STANDS_REG.get(KILLER_QUEEN));
            trigger = scene.listedClient(scene.origin.add(-3, 0, 2));
            // the guard hits back, and only the blast is to take them
            trigger.player().getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
            trigger.player().setHealth(200);
            Cow cow = EntityType.COW.create(scene.level);
            cow.setNoAi(true);
            cow.setPersistenceRequired();
            host = scene.add(cow, scene.origin.add(3, 0, 3)).getUUID();
            scene.listen(RewindAppliedEvent.class, event -> {
                if (event.getSource().equals(BITES_THE_DUST) && event.getLevel() == scene.level) {
                    blasts++;
                    landedAt = tick;
                }
            });
            prepare();
        }

        @Override
        final boolean step() {
            if (holder == null) {
                begin();
                begunAt = tick;
                return false;
            }
            meetAgain();
            if (landedAt == 0) {
                beforeTheBlast(tick - begunAt);
                return false;
            }
            if (tick == landedAt + 1) {
                verifyLanding();
            }
            if (tick - landedAt < 2) {
                return false;
            }
            if (pressedAt == 0) {
                helper.assertTrue(GerRtzRewindService.isRunning(holderNow()), scene.id + ": the mark did not outlive the blast");
                if (tick - landedAt >= ZERO_AFTER_LANDING_TICKS) {
                    GerRtzTimeStatesGameTests.pressReturnToZero(helper, holderNow(), true);
                    pressedAt = tick;
                }
                return false;
            }
            if (zeroedAt == 0) {
                if (GerRtzRewindService.isRunning(holderNow())) {
                    helper.assertTrue(tick - pressedAt < ZERO_PATIENCE_TICKS, scene.id + ": the zero does not come: "
                            + GerRtzRewindService.lastRefusalForTests());
                    return false;
                }
                helper.assertTrue(GerRtzRewindService.hasActivePresentation(holderNow()),
                        scene.id + ": the zero did not happen: " + GerRtzRewindService.lastRefusalForTests());
                zeroedAt = tick;
            }
            return zeroed(tick - zeroedAt);
        }

        private void beforeTheBlast(int since) {
            switch (since) {
                case ARMED_AFTER_TICKS -> scene.premise(Bomb.arm(queen.user(), (LivingEntity) scene.level.getEntity(host)),
                        "Bites the Dust is in its host");
                case CHANGED_AFTER_TICKS -> changeBefore();
                case SET_OFF_AFTER_TICKS -> {
                    scene.premise(!GerRtzRewindService.isRunning(holderNow()), "no mark stands before the bomb is set off");
                    setOff();
                    setOffAt = tick;
                    helper.assertTrue(GerRtzRewindService.isRunning(holderNow()),
                            scene.id + ": the holder got no mark as the bomb was set off");
                }
                case SET_OFF_AFTER_TICKS + 5 -> changeAfter();
                default -> helper.assertTrue(setOffAt == 0 || tick - setOffAt < BLAST_PATIENCE_TICKS,
                        scene.id + ": the blast does not come, the bomb is " + Bomb.phase(queen.user()));
            }
        }
    }

    /** With two chests, a floor to drop on, and somebody who drops. */
    private abstract static class Traded extends Blasted {
        private final BlockPos middle = BlockPos.containing(scene.origin);
        private final BlockPos taken = middle.offset(-3, 0, 4);
        private final BlockPos filled = middle.offset(0, 0, 2);
        private Client dropper;

        Traded(GameTestHelper helper, String id) {
            super(helper, id);
        }

        @Override
        void prepare() {
            dropper = scene.listedClient(scene.origin.add(-5, 0, -2));
            Map<BlockPos, BlockState> before = new HashMap<>();
            for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-7, -1, -8), middle.offset(7, -1, 7))) {
                before.put(pos.immutable(), scene.level.getBlockState(pos));
            }
            before.keySet().forEach(pos -> scene.level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState()));
            for (BlockPos chest : List.of(taken, filled)) {
                before.put(chest, scene.level.getBlockState(chest));
                scene.level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
            }
            scene.onClose(() -> {
                lying().forEach(Entity::discard);
                for (BlockPos chest : List.of(taken, filled)) {
                    if (scene.level.getBlockEntity(chest) instanceof ChestBlockEntity there) {
                        there.clearContent();
                    }
                }
                before.forEach(scene.level::setBlockAndUpdate);
            });
            chest(taken).setItem(0, new ItemStack(Items.DIAMOND, 2));
            chest(taken).setItem(1, new ItemStack(Items.DIAMOND, 3));
            holderNow().getInventory().setItem(0, new ItemStack(Items.EMERALD, 4));
            dropper.player().getInventory().setItem(0, new ItemStack(Items.GOLD_INGOT, 2));
        }

        private ChestBlockEntity chest(BlockPos at) {
            return (ChestBlockEntity) scene.level.getBlockEntity(at);
        }

        private List<ItemEntity> lying() {
            return scene.level.getEntitiesOfClass(ItemEntity.class, new AABB(middle).inflate(16.0D), Entity::isAlive);
        }

        private int onTheGround(Item item) {
            return lying().stream().map(ItemEntity::getItem).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
        }

        /** As a player empties a slot or fills one: they open the chest and click with the key for a quick move held. */
        private void quickMove(ServerPlayer player, BlockPos chest, int slot) {
            player.gameMode.useItemOn(player, scene.level, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(chest), Direction.UP, chest, false));
            player.containerMenu.clicked(slot, 0, ClickType.QUICK_MOVE, player);
            player.closeContainer();
        }

        @Override
        void changeBefore() {
            quickMove(scene.bodyOf(trigger), taken, 1);
            // behind the chest's 27 slots and the 27 of the bag comes the hotbar
            quickMove(holderNow(), filled, 54);
            scene.bodyOf(dropper).drop(true);
            requireAsMarked(true, "before the bomb is set off");
        }

        @Override
        void changeAfter() {
            quickMove(scene.bodyOf(trigger), taken, 0);
        }

        @Override
        void verifyLanding() {
            helper.assertTrue(chest(taken).countItem(Items.DIAMOND) == 5 && chest(filled).isEmpty() && onTheGround(Items.GOLD_INGOT) == 0,
                    scene.id + ": the blast did not take back what was moved: " + holdings());
        }

        /** @param holderToo not after a zero: its user keeps what they have, and nobody but the total says where it is then */
        void requireAsMarked(boolean holderToo, String when) {
            int emeralds = chest(filled).countItem(Items.EMERALD) + holderNow().getInventory().countItem(Items.EMERALD)
                    + onTheGround(Items.EMERALD);
            helper.assertTrue(chest(taken).countItem(Items.DIAMOND) == 2
                            && scene.bodyOf(trigger).getInventory().countItem(Items.DIAMOND) == 3 && onTheGround(Items.DIAMOND) == 0
                            && scene.bodyOf(dropper).getInventory().countItem(Items.GOLD_INGOT) == 0
                            && onTheGround(Items.GOLD_INGOT) == 2
                            && emeralds == 4 && (!holderToo || chest(filled).countItem(Items.EMERALD) == 4),
                    scene.id + ": " + when + " something is lost, doubled or not where it was: " + holdings());
        }

        private String holdings() {
            return "diamonds " + chest(taken).countItem(Items.DIAMOND) + " in the chest, "
                    + scene.bodyOf(trigger).getInventory().countItem(Items.DIAMOND) + " with who took them, "
                    + onTheGround(Items.DIAMOND) + " on the ground; emeralds " + chest(filled).countItem(Items.EMERALD)
                    + " in the chest, " + holderNow().getInventory().countItem(Items.EMERALD) + " with the holder, "
                    + onTheGround(Items.EMERALD) + " on the ground; gold "
                    + scene.bodyOf(dropper).getInventory().countItem(Items.GOLD_INGOT) + " with who dropped it, "
                    + onTheGround(Items.GOLD_INGOT) + " on the ground";
        }
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_btd_items")
    public static void aZeroAfterBitesTheDustLosesAndDoublesNothing(GameTestHelper helper) {
        new Traded(helper, "items") {
            @Override
            boolean zeroed(int ticks) {
                requireAsMarked(false, "after the zero");
                // what lies there and who stands there have ticked by then
                return ticks > 20;
            }
        }.start();
    }

    /** The bomb is again the one it was before somebody set it off: nothing goes off by itself, and it can be set off anew. */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_btd_clean")
    public static void aZeroAfterBitesTheDustLeavesTheBombAsItWasBefore(GameTestHelper helper) {
        new Traded(helper, "clean") {
            private float health;

            @Override
            boolean zeroed(int ticks) {
                ServerPlayer whoSetItOff = scene.bodyOf(trigger);
                if (ticks == 0) {
                    health = whoSetItOff.getHealth();
                }
                helper.assertTrue(blasts == 1 && "LODGED".equals(Bomb.phase(queen.user())),
                        scene.id + ": " + ticks + " ticks after the zero the bomb is " + Bomb.phase(queen.user()) + " after "
                                + blasts + " blasts");
                helper.assertTrue(whoSetItOff.isAlive() && whoSetItOff.getHealth() >= health, scene.id + ": " + ticks
                        + " ticks after the zero whoever had set it off is hurt: " + whoSetItOff.getHealth() + " of " + health);
                if (ticks < BLAST_PATIENCE_TICKS) {
                    return false;
                }
                setOff();
                return true;
            }
        }.start();
    }

    /** The only rewind over levels: it puts the holder back into the Nether, and they zero from there. */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_rtz_btd_levels")
    public static void whoeverTheBlastPutsIntoAnotherLevelZeroesFromThere(GameTestHelper helper) {
        new Blasted(helper, "levels") {
            private final Vec3 away = new Vec3(8.5D, 132.0D, 8.5D);
            private final BlockPos placed = BlockPos.containing(scene.origin).offset(0, 0, 5);
            private final ServerLevel nether = scene.level.getServer().getLevel(Level.NETHER);
            {
                scene.forceElsewhere(nether, away);
            }

            @Override
            void prepare() {
                holderNow().teleportTo(nether, away.x, away.y, away.z, 0, 0);
                BlockState before = scene.level.getBlockState(placed);
                scene.onClose(() -> scene.level.setBlockAndUpdate(placed, before));
            }

            @Override
            void changeBefore() {
                holderNow().teleportTo(scene.level, scene.origin.x, scene.origin.y, scene.origin.z, 0, 0);
                scene.level.setBlockAndUpdate(placed, Blocks.GOLD_BLOCK.defaultBlockState());
            }

            @Override
            void verifyLanding() {
                helper.assertTrue(holderNow().level() == nether && holderNow().position().distanceTo(away) < 0.01D
                                && !scene.level.getBlockState(placed).is(Blocks.GOLD_BLOCK),
                        scene.id + ": the blast did not take the holder back into the Nether: " + holderNow().level().dimension()
                                + " " + holderNow().position());
            }

            @Override
            boolean zeroed(int ticks) {
                helper.assertTrue(holderNow().level() == scene.level && holderNow().position().distanceTo(scene.origin) < 0.01D
                                && scene.level.getBlockState(placed).is(Blocks.GOLD_BLOCK),
                        scene.id + ": the zero from the Nether leaves the holder at " + holderNow().position() + " in "
                                + holderNow().level().dimension() + ", the block is " + scene.level.getBlockState(placed));
                return true;
            }
        }.start();
    }
}
