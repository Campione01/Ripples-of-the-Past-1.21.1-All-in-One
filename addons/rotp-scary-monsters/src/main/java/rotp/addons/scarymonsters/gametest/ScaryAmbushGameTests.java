package rotp.addons.scarymonsters.gametest;

import com.mojang.logging.LogUtils;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.Painting;
import net.minecraft.world.entity.decoration.PaintingVariants;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.vehicle.MinecartChest;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.object.ObjectSources;
import rotp.core.api.creature.CreatureDisguise;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderParam;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;

@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryAmbushGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int TIMEOUT = 120 + GameTestChunkTickets.WAIT_TICKS;

    private ScaryAmbushGameTests() {}

    @GameTest(template = "empty", batch = "scary_n2", timeoutTicks = TIMEOUT)
    public static void theSourceWorksAndItsCurrentContentsComeBack(GameTestHelper helper) {
        run(helper, "Chest", f -> {
            BlockPos pos = site(f);
            var dino = chest(f, pos);
            pose(f, dino, "on_order");
            f.helper.assertTrue(dino.isInvisible() && chestAt(f, pos).getItem(0).getCount() == 2,
                    "The real chest and its contents were not restored while the dinosaur was hidden");
            var chest = chestAt(f, pos);
            chest.setItem(0, new ItemStack(Items.GOLD_INGOT, 5));
            use(f, f.owner, pos);
            f.helper.assertTrue(f.owner.containerMenu != f.owner.inventoryMenu, "Owner could not open the posed chest");
            f.owner.closeContainer();
            f.helper.assertTrue(ScaryMonstersService.revealDinosaurs(f.owner) == 1
                            && !CreatureDisguise.isHeld(dino) && f.level.getBlockState(pos).isAir(),
                    "The reveal slot did not take the live source back");
            var emerge = dino.getEmergeSource();
            f.helper.assertTrue(dino.getEmergeTick() == f.level.getGameTime()
                            && emerge.getLong("BlockPos") == pos.asLong()
                            && net.minecraft.world.level.block.Block.stateById(emerge.getInt("BlockState")).is(Blocks.CHEST),
                    "The emerge sync did not describe the taken source");
            f.helper.assertTrue(ScaryMonstersService.cureDinosaur(dino), "Could not restore the captured chest");
            f.helper.assertTrue(BlockPos.betweenClosedStream(pos.offset(-2, -2, -2), pos.offset(2, 2, 2))
                    .map(f.level::getBlockEntity).filter(ChestBlockEntity.class::isInstance)
                    .map(ChestBlockEntity.class::cast).anyMatch(block -> block.getItem(0).is(Items.GOLD_INGOT)
                            && block.getItem(0).getCount() == 5), "The pose lost the current chest contents");
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_n2", timeoutTicks = TIMEOUT)
    public static void onUseWaitsForAnUnfriendlyUser(GameTestHelper helper) {
        run(helper, "Use", f -> {
            BlockPos pos = site(f);
            var dino = chest(f, pos);
            pose(f, dino, "on_use");
            var foe = f.player("N2User", Vec3.atBottomCenterOf(pos.south()));
            use(f, f.owner, pos);
            f.owner.closeContainer();
            f.helper.runAfterDelay(12, () -> {
                f.helper.assertTrue(CreatureDisguise.isHeld(dino), "A friend sprang on_use or an approach counted as use");
                withPvp(f, () -> use(f, foe, pos));
                f.helper.succeedWhen(() -> f.helper.assertTrue(!CreatureDisguise.isHeld(dino),
                        "A non-friend opening the chest did not spring on_use"));
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_n2", timeoutTicks = TIMEOUT)
    public static void theCrosshairCanUseAndBreakAPosedChest(GameTestHelper helper) {
        run(helper, "ChestInput", f -> {
            BlockPos usePos = site(f);
            BlockPos breakPos = usePos.south(4);
            var user = f.player("N2ChestUser", chestApproach(usePos));
            var breaker = f.player("N2ChestBreaker", chestApproach(breakPos));
            breaker.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_AXE));
            var useDino = chest(f, usePos, "chest_proto");
            pose(f, useDino, "on_use");

            // The fixture players' spawn protection expires after 60 ticks.
            f.helper.runAfterDelay(65, () -> {
                withPvp(f, () -> {
                    BlockHitResult useHit = pickPosedChest(f, user, usePos, useDino);
                    float userHealth = user.getHealth();
                    f.helper.assertTrue(user.gameMode.useItemOn(user, f.level, user.getMainHandItem(),
                            InteractionHand.MAIN_HAND, useHit).consumesAction(), "Using the aimed chest did not succeed");
                    assertChestAmbush(f, usePos, useDino, user, userHealth);
                    user.closeContainer();

                    var breakDino = chest(f, breakPos, "chest_proto");
                    pose(f, breakDino, "on_order");
                    BlockHitResult breakHit = pickPosedChest(f, breaker, breakPos, breakDino);
                    float breakerHealth = breaker.getHealth();
                    withDrops(f, () -> {
                        f.helper.assertTrue(!breaker.gameMode.destroyBlock(breakHit.getBlockPos()),
                                "The aimed chest went through normal breaking");
                        assertChestAmbush(f, breakPos, breakDino, breaker, breakerHealth);
                        noDrops(f, breakPos);
                    });
                });
                LOGGER.info("SCARY_D3_POSED_CHEST_INPUT_PASSED");
                f.helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_n2", timeoutTicks = TIMEOUT)
    public static void onApproachWaitsForAnUnfriendlyVisitor(GameTestHelper helper) {
        run(helper, "Near", f -> {
            BlockPos pos = site(f);
            var dino = chest(f, pos);
            pose(f, dino, "on_approach");
            f.owner.setPos(Vec3.atBottomCenterOf(pos.south()));
            var foe = f.mob(EntityType.ZOMBIE, Vec3.atBottomCenterOf(pos.south(4)));
            f.helper.runAfterDelay(12, () -> {
                f.helper.assertTrue(CreatureDisguise.isHeld(dino), "A friend or an out-of-range foe sprang on_approach");
                foe.setPos(Vec3.atBottomCenterOf(pos.south()));
                f.helper.succeedWhen(() -> f.helper.assertTrue(!CreatureDisguise.isHeld(dino),
                        "A foe in reach did not spring on_approach"));
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_n2", timeoutTicks = TIMEOUT)
    public static void onOrderWaitsForTheRevealSlot(GameTestHelper helper) {
        run(helper, "Order", f -> {
            BlockPos pos = site(f);
            var dino = chest(f, pos);
            pose(f, dino, "on_order");
            var foe = f.player("N2Wait", Vec3.atBottomCenterOf(pos.south()));
            withPvp(f, () -> use(f, foe, pos));
            foe.closeContainer();
            f.helper.runAfterDelay(12, () -> {
                f.helper.assertTrue(CreatureDisguise.isHeld(dino), "on_order was sprung by use or approach");
                f.helper.assertTrue(ScaryMonstersService.revealDinosaurs(f.owner) == 1 && !CreatureDisguise.isHeld(dino),
                        "on_order did not come out on reveal");
                f.helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_n2", timeoutTicks = TIMEOUT)
    public static void theBedWakesAndStrikesItsSleeper(GameTestHelper helper) {
        run(helper, "Sleep", f -> {
            BlockPos foot = site(f);
            ScaryPoseGameTests.placeBed(f, foot);
            var dino = block(f, foot, "maiasaura");
            dino.setNoAi(true);
            pose(f, dino, "on_use");
            BlockPos head = foot.east();
            var sleeper = f.mob(EntityType.VILLAGER, Vec3.atBottomCenterOf(head));
            var health = sleeper.getHealth();
            double attack = 2.0D;
            dino.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE).setBaseValue(attack);
            sleeper.startSleeping(head);
            f.helper.assertTrue(sleeper.isSleeping(), "Fixture villager did not fall asleep");
            f.helper.startSequence().thenWaitUntil(() -> f.helper.assertTrue(!CreatureDisguise.isHeld(dino),
                    "The bed did not spring")).thenExecute(() -> {
                f.helper.assertTrue(!sleeper.isSleeping(), "The bed did not wake its sleeper");
                f.helper.assertTrue(Math.abs(sleeper.getHealth() - (health - 4 * attack)) < 0.01D,
                        "The sleeper did not take four times the attack: " + sleeper.getHealth());
                f.helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_n2", timeoutTicks = TIMEOUT)
    public static void anEnemyBreakingTheSourceTakesTheStrikeWithoutDrops(GameTestHelper helper) {
        run(helper, "Break", f -> {
            BlockPos pos = site(f);
            var dino = chest(f, pos);
            pose(f, dino, "on_order");
            var foe = f.player("N2Break", Vec3.atBottomCenterOf(pos.south()));
            float health = foe.getHealth();
            double attack = dino.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
            f.helper.runAfterDelay(65, () -> {
                withPvp(f, () -> withDrops(f, () -> {
                    f.helper.assertTrue(!foe.gameMode.destroyBlock(pos), "The bound chest went through normal breaking");
                    f.helper.assertTrue(!CreatureDisguise.isHeld(dino) && f.level.getBlockState(pos).isAir(),
                            "Breaking did not spring and recapture the chest");
                    f.helper.assertTrue(Math.abs(foe.getHealth() - (health - 2 * attack)) < 0.01D,
                            "The non-sleeper did not take twice the attack: " + foe.getHealth());
                    noDrops(f, pos);
                }));
                f.helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_n2", timeoutTicks = TIMEOUT)
    public static void breakingByTheOwnerRevealsWithoutStriking(GameTestHelper helper) {
        run(helper, "OwnBreak", f -> {
            BlockPos pos = site(f);
            var dino = chest(f, pos);
            pose(f, dino, "on_order");
            float health = f.owner.getHealth();
            f.owner.gameMode.destroyBlock(pos);
            f.helper.assertTrue(!CreatureDisguise.isHeld(dino) && f.level.getBlockState(pos).isAir()
                    && health == f.owner.getHealth(), "Breaking by the owner did not reveal safely");
            noDrops(f, pos);
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_n2", timeoutTicks = TIMEOUT)
    public static void anExplosionSpringsTheSourceWithoutSpillingIt(GameTestHelper helper) {
        run(helper, "Blast", f -> {
            BlockPos pos = site(f);
            var dino = chest(f, pos);
            pose(f, dino, "on_order");
            withDrops(f, () -> {
                f.level.explode(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 3F,
                        Level.ExplosionInteraction.BLOCK);
                f.helper.assertTrue(!CreatureDisguise.isHeld(dino) && f.level.getBlockState(pos).isAir(),
                        "Blast did not spring the chest");
                f.helper.assertTrue(dino.getObjectSource().getCompound("Data").contains("BlockEntity"),
                        "Blast destroyed the source instead of capturing it");
                noDrops(f, pos);
            });
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_n2", timeoutTicks = TIMEOUT)
    public static void aPistonCannotMoveTheSource(GameTestHelper helper) {
        run(helper, "Push", f -> {
            BlockPos pos = site(f);
            f.level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            var dino = block(f, pos, "blast_raptor");
            pose(f, dino, "on_order");
            BlockPos piston = pos.west();
            f.level.setBlockAndUpdate(piston, Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.EAST));
            f.level.setBlockAndUpdate(piston.west(), Blocks.REDSTONE_BLOCK.defaultBlockState());
            f.helper.runAfterDelay(7, () -> {
                f.helper.assertTrue(CreatureDisguise.isHeld(dino) && f.level.getBlockState(pos).is(Blocks.STONE)
                        && !f.level.getBlockState(pos.east()).is(Blocks.STONE), "The piston moved or sprang its source");
                f.helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_n2", timeoutTicks = TIMEOUT)
    public static void directBlockDestructionCannotSpillTheSource(GameTestHelper helper) {
        run(helper, "Destroy", f -> {
            BlockPos pos = site(f);
            var dino = chest(f, pos);
            pose(f, dino, "on_order");
            withDrops(f, () -> {
                f.level.destroyBlock(pos, true);
                f.helper.assertTrue(!CreatureDisguise.isHeld(dino) && f.level.getBlockState(pos).isAir()
                        && dino.getObjectSource().getCompound("Data").contains("BlockEntity"),
                        "Direct destruction lost the source instead of taking it back");
                noDrops(f, pos);
            });
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_n2", timeoutTicks = TIMEOUT)
    public static void aChestMinecartSpringsWithoutDroppingItsItemOrContents(GameTestHelper helper) {
        run(helper, "Cart", f -> {
            BlockPos pos = site(f);
            var cart = EntityType.CHEST_MINECART.create(f.level);
            cart.setPos(Vec3.atBottomCenterOf(pos));
            cart.setItem(0, new ItemStack(Items.DIAMOND, 3));
            CompoundTag snapshot = new CompoundTag();
            cart.save(snapshot);
            ScaryDinosaurEntity dino = dinosaur(f, pos, "cart_cera");
            dino.setObjectSource(ObjectSources.ENTITY, new CompoundTag());
            dino.setSourceEntityNbt(snapshot);
            pose(f, dino, "on_order");
            var source = (MinecartChest) f.level.getEntity(cart.getUUID());
            f.helper.assertTrue(source != null && source.getItem(0).getCount() == 3, "Live cart was not restored");
            source.setItem(0, new ItemStack(Items.DIAMOND, 7));
            var foe = f.player("N2CartFoe", Vec3.atBottomCenterOf(pos.south()));
            withDrops(f, () -> source.hurt(f.level.damageSources().playerAttack(foe), 1000.0F));
            f.helper.assertTrue(source.isRemoved() && !CreatureDisguise.isHeld(dino), "Destroying the cart did not spring it");
            var savedCart = (MinecartChest) EntityType.loadEntityRecursive(dino.getSourceEntityNbt(), f.level, entity -> entity);
            f.helper.assertTrue(savedCart != null && savedCart.getItem(0).getCount() == 7, "Lost live cart contents");
            noDrops(f, pos);
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_n2", timeoutTicks = TIMEOUT)
    public static void aSavedPairResumesAndADeletedDinosaurLeavesAnOrdinaryChest(GameTestHelper helper) {
        run(helper, "Load", f -> {
            BlockPos pos = site(f);
            var dino = chest(f, pos);
            pose(f, dino, "on_order");
            CompoundTag stored = new CompoundTag();
            dino.save(stored);
            dino.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            var restored = (ScaryDinosaurEntity) EntityType.loadEntityRecursive(stored, f.level, entity -> entity);
            f.helper.assertTrue(restored != null && f.level.addFreshEntity(restored), "Could not load the saved dinosaur");
            f.helper.runAfterDelay(4, () -> {
                f.helper.assertTrue(CreatureDisguise.isHeld(restored) && chestAt(f, pos).getItem(0).getCount() == 2,
                        "The saved pair failed to reconnect");
                f.helper.assertTrue(ScaryMonstersService.revealDinosaurs(f.owner) == 1
                        && f.level.getBlockState(pos).isAir(), "A reloaded pose could not take its source back");
                restored.setPos(Vec3.atBottomCenterOf(pos));
                pose(f, restored, "on_order");
                restored.discard();
                f.helper.assertTrue(f.owner.gameMode.destroyBlock(pos) && f.level.getBlockState(pos).isAir(),
                        "An orphaned source did not become an ordinary chest");
                f.helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_n2", timeoutTicks = TIMEOUT)
    public static void theOwnersDeathLeavesTheLiveSourceInPlace(GameTestHelper helper) {
        run(helper, "Death", f -> {
            BlockPos pos = site(f);
            var dino = chest(f, pos);
            pose(f, dino, "on_order");
            var chest = chestAt(f, pos);
            chest.setItem(0, new ItemStack(Items.GOLD_INGOT, 9));
            ScaryMonstersService.restoreOwnedCreaturesOnDeath(f.owner);
            f.helper.assertTrue(dino.isRemoved() && f.level.getBlockEntity(pos) == chest
                    && chest.getItem(0).getCount() == 9, "Owner death replaced or lost the live source");
            noDrops(f, pos);
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_n2", timeoutTicks = TIMEOUT)
    // A18 (owner's Variation rule): the slot reads no crouch, sprint or Variation key; the other triggers are the panel's
    public static void theDisguiseSlotPosesOnUseWhateverKeyIsHeld(GameTestHelper helper) {
        run(helper, "Slot", f -> {
            BlockPos pos = site(f);
            var dino = chest(f, pos);
            var cooldown = ScaryMonstersConfig.POSE_COOLDOWN_SECONDS;
            var previous = cooldown.get();
            cooldown.set(0.0D);
            try {
                String[] held = {"nothing", "crouch", "sprint", "Variation"};
                for (int index = 0; index < held.length; index++) {
                    f.owner.setShiftKeyDown(index == 1);
                    f.owner.setSprinting(index == 2);
                    StandManualInput.setServerVariationKey(f.owner, index == 3);
                    ScaryMakeDinosaurGameTests.aim(f, dino.getBoundingBox().getCenter());
                    ScaryMonstersService.disguiseDinosaur(f.owner);
                    f.helper.assertTrue(CreatureDisguise.isHeld(dino) && CreatureOrders.active(dino).stream()
                                    .anyMatch(order -> "on_use".equals(order.param().mode())),
                            "With " + held[index] + " held the Disguise slot did not pose on use");
                    ScaryMonstersService.revealDinosaurs(f.owner);
                    dino.setPos(Vec3.atBottomCenterOf(pos));
                }
            } finally {
                cooldown.set(previous);
                f.owner.setShiftKeyDown(false);
                f.owner.setSprinting(false);
                StandManualInput.clearServerVariationKey(f.owner);
            }
            f.helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_n2", timeoutTicks = TIMEOUT)
    public static void usingAnArmorStandSpringsAfterItsEquipmentChanges(GameTestHelper helper) {
        run(helper, "Stand", f -> {
            BlockPos pos = site(f);
            var stand = EntityType.ARMOR_STAND.create(f.level);
            stand.setPos(Vec3.atBottomCenterOf(pos));
            stand.setNoGravity(true);
            var snapshot = new CompoundTag();
            stand.save(snapshot);
            var dino = dinosaur(f, pos, "cart_cera");
            dino.setObjectSource(ObjectSources.ENTITY, new CompoundTag());
            dino.setSourceEntityNbt(snapshot);
            pose(f, dino, "on_use");
            var source = f.level.getEntity(stand.getUUID());
            f.helper.assertTrue(source != null, "The posed armor stand did not appear");
            var foe = f.player("N2StandFoe", Vec3.atBottomCenterOf(pos.south()));
            foe.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.LEATHER_HELMET));
            withPvp(f, () -> foe.connection.handleInteract(ServerboundInteractPacket.createInteractionPacket(source,
                    false, InteractionHand.MAIN_HAND, new Vec3(0, 1.5D, 0))));
            f.helper.assertTrue(foe.getMainHandItem().isEmpty(), "The real armor stand interaction did not go through");
            f.helper.assertTrue(source.isRemoved() && !CreatureDisguise.isHeld(dino),
                    "A successful interact-at did not spring the armor stand pose");
            var saved = (net.minecraft.world.entity.decoration.ArmorStand) EntityType.loadEntityRecursive(
                    dino.getSourceEntityNbt(), f.level, original -> original);
            f.helper.assertTrue(saved != null && saved.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD)
                    .is(Items.LEATHER_HELMET), "The pose did not take back the equipped helmet");
            f.helper.succeed();
        });
    }

    /** N3: the emerge look names the block a painting hangs by and its facing, so the client's copy hangs where it did. */
    @GameTest(template = "empty", batch = "scary_n2", timeoutTicks = TIMEOUT)
    public static void aPaintingComesOutWithTheBlockAndFacingItHangsBy(GameTestHelper helper) {
        run(helper, "Painting", f -> {
            BlockPos pos = site(f);
            var match = f.level.registryAccess().registryOrThrow(Registries.PAINTING_VARIANT)
                    .getHolderOrThrow(PaintingVariants.MATCH);
            var painting = new Painting(f.level, pos, Direction.SOUTH, match);
            var snapshot = new CompoundTag();
            painting.save(snapshot);
            var dino = dinosaur(f, pos, "cart_cera");
            dino.setObjectSource(ObjectSources.ENTITY, new CompoundTag());
            dino.setSourceEntityNbt(snapshot);
            pose(f, dino, "on_order");
            var live = f.level.getEntity(painting.getUUID()) instanceof Painting posed ? posed : null;
            f.helper.assertTrue(live != null, "The posed painting did not appear");
            BlockPos hung = live.getPos();
            Vec3 centre = live.position();
            Direction facing = live.getDirection();
            f.helper.assertTrue(Mth.floor(centre.x) != hung.getX() && Mth.floor(centre.y) != hung.getY(),
                    "fixture: the two-by-two painting's centre " + centre + " lies in its own block " + hung);
            f.helper.assertTrue(ScaryMonstersService.revealDinosaurs(f.owner) == 1 && live.isRemoved(),
                    "The reveal slot did not take the posed painting back");
            var look = dino.getEmergeSource();
            var entity = look.getCompound("Entity");
            f.helper.assertTrue("minecraft:painting".equals(look.getString("EntityType"))
                            && entity.contains("TileX") && entity.contains("TileY") && entity.contains("TileZ")
                            && entity.contains("facing")
                            && new BlockPos(entity.getInt("TileX"), entity.getInt("TileY"), entity.getInt("TileZ")).equals(hung)
                            && entity.getByte("facing") == facing.get2DDataValue(),
                    "The emerge look leaves out the painting's block or facing: " + entity);
            var copy = EntityType.PAINTING.create(f.level);
            copy.load(entity);
            f.helper.assertTrue(copy.getPos().equals(hung) && copy.getDirection() == facing
                            && copy.position().distanceTo(centre) < 1.0E-6D,
                    "A copy from the emerge look does not hang where the painting did: " + copy.position() + " against "
                            + centre);
            f.helper.succeed();
        });
    }

    private static void run(GameTestHelper helper, String name, java.util.function.Consumer<Fixture> body) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> body.accept(new Fixture(h, "N2" + name)));
    }

    private static BlockPos site(Fixture f) {
        return BlockPos.containing(f.at(4.0D, 0.0D, 0.0D));
    }

    private static ScaryDinosaurEntity chest(Fixture f, BlockPos pos) {
        return chest(f, pos, "table_ankylo");
    }

    private static ScaryDinosaurEntity chest(Fixture f, BlockPos pos, String kind) {
        f.level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
        chestAt(f, pos).setItem(0, new ItemStack(Items.IRON_INGOT, 2));
        return block(f, pos, kind);
    }

    private static Vec3 chestApproach(BlockPos pos) {
        // Looking down from here crosses the chest_proto body above the chest lid.
        return Vec3.atBottomCenterOf(pos.south().above());
    }

    private static BlockHitResult pickPosedChest(Fixture f, ServerPlayer player, BlockPos pos, ScaryDinosaurEntity dino) {
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(pos));
        Vec3 eyes = player.getEyePosition(1.0F);
        double blockReach = player.blockInteractionRange();
        double entityReach = player.entityInteractionRange();
        BlockHitResult outline = (BlockHitResult) player.pick(Math.max(blockReach, entityReach), 1.0F, false);
        f.helper.assertTrue(outline.getType() == HitResult.Type.BLOCK && outline.getBlockPos().equals(pos)
                && f.level.getBlockState(pos).is(Blocks.CHEST), "The block ray did not hit the posed chest at " + pos);

        // Mirror GameRenderer.pick at the current tick, with the entity ray stopping at the block hit.
        double blockDistanceSqr = eyes.distanceToSqr(outline.getLocation());
        Vec3 ray = player.getViewVector(1.0F).scale(Math.sqrt(blockDistanceSqr));
        Vec3 end = eyes.add(ray);
        AABB search = player.getBoundingBox().expandTowards(ray).inflate(1.0D);
        EntityHitResult body = ProjectileUtil.getEntityHitResult(player, eyes, end, search,
                entity -> entity == dino, blockDistanceSqr);
        f.helper.assertTrue(body != null && body.getLocation().closerThan(eyes, entityReach),
                "The posed body would not occlude the chest if pickable");
        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(player, eyes, end, search,
                entity -> !entity.isSpectator() && entity.isPickable(), blockDistanceSqr);
        boolean entityWins = entityHit != null && eyes.distanceToSqr(entityHit.getLocation()) < blockDistanceSqr;
        f.helper.assertTrue(!entityWins,
                "The crosshair picked an entity before the chest: " + (entityWins ? entityHit.getEntity() : ""));
        f.helper.assertTrue(outline.getLocation().closerThan(eyes, blockReach), "The chest was out of block reach");
        return outline;
    }

    private static void assertChestAmbush(Fixture f, BlockPos pos, ScaryDinosaurEntity dino, ServerPlayer player,
            float previousHealth) {
        f.helper.assertTrue(!CreatureDisguise.isHeld(dino) && f.level.getBlockState(pos).isAir()
                && dino.getObjectSource().getCompound("Data").contains("BlockEntity"),
                "The ambush did not reveal and recapture the chest at " + pos);
        double attack = dino.getAttributeValue(Attributes.ATTACK_DAMAGE);
        f.helper.assertTrue(Math.abs(player.getHealth() - (previousHealth - 2 * attack)) < 0.01D,
                "The chest ambush did not deal twice the attack damage: " + player.getHealth());
    }

    private static ChestBlockEntity chestAt(Fixture f, BlockPos pos) {
        f.helper.assertTrue(f.level.getBlockEntity(pos) instanceof ChestBlockEntity, "No real chest at the pose");
        return (ChestBlockEntity) f.level.getBlockEntity(pos);
    }

    private static ScaryDinosaurEntity block(Fixture f, BlockPos pos, String kind) {
        var state = f.level.getBlockState(pos);
        var source = ObjectSources.captureBlock(f.level, pos, state);
        ObjectSources.removeBlock(f.level, pos, state);
        var dino = dinosaur(f, pos, kind);
        dino.setObjectSource(ObjectSources.BLOCK, source);
        return dino;
    }

    private static ScaryDinosaurEntity dinosaur(Fixture f, BlockPos pos, String kind) {
        var dino = ScaryMonstersAddon.DINOSAUR.get().create(f.level);
        dino.initialize(ScaryDinosaurType.MEDIUM, DinosaurKinds.get(false, DinosaurKinds.id(kind)), 1, 1);
        dino.setPos(Vec3.atBottomCenterOf(pos));
        dino.setOwnerUuid(f.owner.getUUID());
        dino.setNoGravity(true);
        f.helper.assertTrue(f.level.addFreshEntity(dino), "Could not spawn the test dinosaur");
        return dino;
    }

    private static void pose(Fixture f, ScaryDinosaurEntity dino, String mode) {
        var type = CreatureOrders.type(ScaryMonstersAddon.id("pose_as_source"));
        f.helper.assertTrue(type != null, "Pose as source is missing for " + mode);
        var cooldown = ScaryMonstersConfig.POSE_COOLDOWN_SECONDS;
        var previous = cooldown.get();
        cooldown.set(0.0D);
        try {
            var answer = CreatureOrders.issue(f.owner, dino, type, OrderParam.mode(mode));
            f.helper.assertTrue(CreatureDisguise.isHeld(dino), "Pose did not hold the source in " + mode + ": " + answer.message());
        } finally {
            cooldown.set(previous);
        }
    }

    private static void use(Fixture f, net.minecraft.server.level.ServerPlayer player, BlockPos pos) {
        player.gameMode.useItemOn(player, f.level, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }

    private static void withPvp(Fixture f, Runnable action) {
        var server = f.level.getServer();
        boolean old = server.isPvpAllowed();
        server.setPvpAllowed(true);
        try {
            action.run();
        } finally {
            server.setPvpAllowed(old);
        }
    }

    private static void withDrops(Fixture f, Runnable action) {
        var rule = f.level.getGameRules().getRule(GameRules.RULE_DOBLOCKDROPS);
        boolean old = rule.get();
        rule.set(true, f.level.getServer());
        try {
            action.run();
        } finally {
            rule.set(old, f.level.getServer());
        }
    }

    private static void noDrops(Fixture f, BlockPos pos) {
        f.helper.assertTrue(f.level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(4)).stream()
                .noneMatch(entity -> entity.getItem().is(Items.CHEST) || entity.getItem().is(Items.IRON_INGOT)
                        || entity.getItem().is(Items.CHEST_MINECART) || entity.getItem().is(Items.DIAMOND)),
                "The live source or its contents dropped");
    }
}
