package rotp.addons.scarymonsters.gametest;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.MinecartChest;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.ScaryMonstersService.Made;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.entity.FlyingScaryDinosaur;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.kind.DinosaurKind.Body;
import rotp.addons.scarymonsters.kind.DinosaurKind.KindList;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.network.ChooseDinosaurPayload;
import rotp.addons.scarymonsters.object.ObjectRules;
import rotp.addons.scarymonsters.object.SourceClasses;
import rotp.addons.scarymonsters.skill.MakeTarget;
import rotp.addons.scarymonsters.state.DinosaurChoices;
import rotp.addons.scarymonsters.object.ObjectSources;

/**
 * Owner 2026-11-25: Make Dinosaur, apart from the virus, turns what its user touches - a neutral or friendly creature,
 * a non-living entity, a block with a block entity, or the block-entity item in his off hand - into the kind he chose
 * for its size class; objects keep all their data and come back whole; rare ones are refused; a killed object
 * dinosaur drops what its object drops when mined, contents included.
 */
@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryMakeDinosaurGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int OWN_TICKS = 200;

    private ScaryMakeDinosaurGameTests() {}

    @GameTest(template = "empty", batch = "scary_macaw_seat_tag")
    public static void macawSeatsAreOptionalDinosaurifiableSources(GameTestHelper helper) {
        var stool = ResourceLocation.fromNamespaceAndPath("mcwfurnitures", "oak_stool_chair");
        var modern = ResourceLocation.fromNamespaceAndPath("mcwfurnitures", "oak_modern_chair");
        var mocks = Map.of(stool, Blocks.OAK_STAIRS, modern, Blocks.OAK_SLAB);
        var absent = new TagLoader<>(id -> mocks.containsKey(id)
                ? Optional.empty() : BuiltInRegistries.BLOCK.getOptional(id), "tags/block");
        var present = new TagLoader<>(id -> Optional.ofNullable(mocks.get(id))
                .or(() -> BuiltInRegistries.BLOCK.getOptional(id)), "tags/block");
        var resources = helper.getLevel().getServer().getResourceManager();
        var loaded = absent.load(resources);
        var allowed = ObjectRules.MORE_BLOCKS.location();
        var pots = BlockTags.FLOWER_POTS.location();
        var definitions = Map.of(allowed, loaded.get(allowed), pots, loaded.get(pots));
        var withoutMacaw = absent.build(definitions).get(allowed);
        helper.assertTrue(withoutMacaw != null && withoutMacaw.contains(Blocks.LANTERN)
                        && !withoutMacaw.containsAll(mocks.values()),
                "Missing Macaw seats invalidated the existing object tag");
        var withMacaw = present.build(definitions).get(allowed);
        helper.assertTrue(withMacaw != null && withMacaw.containsAll(mocks.values())
                        && !withMacaw.contains(Blocks.OAK_PLANKS)
                        && SourceClasses.seatName(stool) && SourceClasses.seatName(modern),
                "The two Macaw seats did not get optional eligibility and seat classification");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "scary_p2_make_creature", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aCreatureUnderItsGateBecomesTheChosenKindHostileOrNot(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "P2MakeCow");
            try {
                // four medium creatures: under Resolve 4's caps (the caps are ScaryCostGameTests')
                rotp.core.powersystem.standpower.StandPower.get(f.owner).setResolveLevel(4);
                h.assertTrue(ChooseDinosaurPayload.apply(f.owner, new ChooseDinosaurPayload(KindList.LIVING,
                                ScaryDinosaurType.MEDIUM, Body.GROUND, DinosaurKinds.id("pteranodon"))),
                        "fixture: the choice was refused");
                Cow cow = f.mob(EntityType.COW, f.at(2.5D, 0.0D, 0.0D));
                aim(f, cow.getBoundingBox().getCenter());
                // design 0.6.4: a medium creature only under two thirds of its health
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) != Made.CREATURE && cow.isAlive(),
                        "A creature above its gate was taken");
                cow.setHealth(1.0F);
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.CREATURE && cow.isRemoved(),
                        "Make Dinosaur did not take the cow");
                ScaryDinosaurEntity made = f.dinosaurFrom(cow);
                // A flyer for a walking cow: no random pick for a cow is ever one, so only the choice makes it.
                h.assertTrue(made.getKind().id().equals(DinosaurKinds.id("pteranodon")) && made instanceof FlyingScaryDinosaur,
                        "The cow did not become the chosen kind: " + made.getKind().id());
                h.assertTrue(made.getMaterialColor() == -1, "A creature's dinosaur took a material colour");
                // The choice for walking creatures leaves flyers alone: a medium bee keeps its own family (coordinator,
                // 2026-11-25: the default follows the owner's instinct rule), until a kind is chosen for flyers too.
                h.assertTrue(ChooseDinosaurPayload.apply(f.owner, new ChooseDinosaurPayload(KindList.LIVING,
                                ScaryDinosaurType.MEDIUM, Body.GROUND, DinosaurKinds.id("triceratops"))),
                        "fixture: the walking choice was refused");
                Bee bee = f.mob(EntityType.BEE, f.at(0.0D, 1.0D, -2.5D));
                bee.setHealth(1.0F);
                aim(f, bee.getBoundingBox().getCenter());
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.CREATURE && bee.isRemoved(),
                        "fixture: Make Dinosaur did not take the bee");
                ScaryDinosaurEntity flyer = f.dinosaurFrom(bee);
                h.assertTrue(flyer.getKind().body() == Body.FLYING,
                        "A walking creatures' choice turned a flyer into " + flyer.getKind().id());
                h.assertTrue(ChooseDinosaurPayload.apply(f.owner, new ChooseDinosaurPayload(KindList.LIVING,
                                ScaryDinosaurType.MEDIUM, Body.FLYING, DinosaurKinds.id("triceratops"))),
                        "A walking kind could not be chosen for flyers");
                Bee second = f.mob(EntityType.BEE, f.at(2.0D, 1.0D, -2.5D));
                second.setHealth(1.0F);
                aim(f, second.getBoundingBox().getCenter());
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.CREATURE
                                && f.dinosaurFrom(second).getKind().id().equals(DinosaurKinds.id("triceratops")),
                        "A bee did not become the kind chosen for flyers");
                Husk husk = f.mob(EntityType.HUSK, f.at(0.0D, 0.0D, 2.5D));
                aim(f, husk.getBoundingBox().getCenter());
                // the gates replace the neutral-only rule: a hostile creature too, once it is weak enough
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) != Made.CREATURE && husk.isAlive(),
                        "A hostile creature above its gate was taken");
                husk.setHealth(1.0F);
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.CREATURE && husk.isRemoved(),
                        "A hostile creature under its gate was not taken");
                var player = f.player("P2MakeP", f.at(-2.5D, 0.0D, 0.0D));
                aim(f, player.getBoundingBox().getCenter());
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.PLAYER && !player.isSpectator(),
                        "Make Dinosaur took a player, which is the virus's");
            }
            finally {
                f.close();
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_p2_make_choice", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aChoiceMustFitItsListAndSizeClass(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "P2Choice");
            try {
                var choices = f.owner.getData(ScaryMonstersAddon.CHOICES);
                h.assertTrue(!ChooseDinosaurPayload.apply(f.owner, new ChooseDinosaurPayload(KindList.LIVING,
                                ScaryDinosaurType.SMALL, Body.GROUND, DinosaurKinds.id("tyrannosaurus")))
                                && choices.get(KindList.LIVING, ScaryDinosaurType.SMALL, Body.GROUND) == null,
                        "A large kind was taken for small creatures");
                h.assertTrue(!ChooseDinosaurPayload.apply(f.owner, new ChooseDinosaurPayload(KindList.LIVING,
                                ScaryDinosaurType.SMALL, Body.GROUND, DinosaurKinds.id("lamp_saur"))),
                        "An object kind was taken for creatures");
                h.assertTrue(ChooseDinosaurPayload.apply(f.owner, new ChooseDinosaurPayload(KindList.OBJECT,
                                ScaryDinosaurType.SMALL, Body.GROUND, DinosaurKinds.id("lamp_saur")))
                                && DinosaurKinds.id("lamp_saur").equals(
                                        choices.get(KindList.OBJECT, ScaryDinosaurType.SMALL, Body.GROUND)),
                        "A fitting object choice was refused");
                // Any family may be chosen for a family's sources: a walking kind for small flyers; the others unset.
                h.assertTrue(ChooseDinosaurPayload.apply(f.owner, new ChooseDinosaurPayload(KindList.LIVING,
                                ScaryDinosaurType.SMALL, Body.FLYING, DinosaurKinds.id("compsognathus")))
                                && DinosaurKinds.id("compsognathus").equals(
                                        choices.get(KindList.LIVING, ScaryDinosaurType.SMALL, Body.FLYING))
                                && choices.get(KindList.LIVING, ScaryDinosaurType.SMALL, Body.GROUND) == null,
                        "A kind of another family could not be chosen, or it was kept for another family");
                // Kept through a save; a save of the first part-2 build (one choice per size) is the walking choice.
                DinosaurChoices copy = new DinosaurChoices();
                copy.deserializeNBT(f.level.registryAccess(), choices.serializeNBT(f.level.registryAccess()));
                h.assertTrue(DinosaurKinds.id("compsognathus").equals(
                                copy.get(KindList.LIVING, ScaryDinosaurType.SMALL, Body.FLYING)),
                        "A choice was lost in a save");
                CompoundTag sizes = new CompoundTag();
                sizes.putString("medium", "scary_monsters:triceratops");
                CompoundTag older = new CompoundTag();
                older.put("living", sizes);
                DinosaurChoices loaded = new DinosaurChoices();
                loaded.deserializeNBT(f.level.registryAccess(), older);
                h.assertTrue(DinosaurKinds.id("triceratops").equals(
                                loaded.get(KindList.LIVING, ScaryDinosaurType.MEDIUM, Body.GROUND))
                                && loaded.get(KindList.LIVING, ScaryDinosaurType.MEDIUM, Body.FLYING) == null,
                        "An older save's choice was not kept for walking sources");
                h.assertTrue(ChooseDinosaurPayload.apply(f.owner, new ChooseDinosaurPayload(KindList.OBJECT,
                                ScaryDinosaurType.SMALL, Body.GROUND, null))
                                && choices.get(KindList.OBJECT, ScaryDinosaurType.SMALL, Body.GROUND) == null,
                        "Random could not be chosen again");
                // the attack-born kinds are no one's choice (design 0.6.13)
                h.assertTrue(!ChooseDinosaurPayload.apply(f.owner, new ChooseDinosaurPayload(KindList.ATTACK,
                                ScaryDinosaurType.SMALL, Body.GROUND, DinosaurKinds.id("dart_raptor")))
                                && !ChooseDinosaurPayload.apply(f.owner, new ChooseDinosaurPayload(KindList.LIVING,
                                ScaryDinosaurType.SMALL, Body.GROUND, DinosaurKinds.id("dart_raptor")))
                                && choices.get(KindList.ATTACK, ScaryDinosaurType.SMALL, Body.GROUND) == null,
                        "An attack-born kind was chosen");
            }
            finally {
                f.close();
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_p2_make_chest", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aChestBlockBecomesADinosaurAndComesBackWithItsContents(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "P2Chest");
            BlockPos pos = BlockPos.containing(f.at(3.0D, 0.0D, 0.0D));
            BlockState before = f.level.getBlockState(pos);
            try {
                f.level.setBlock(pos, Blocks.CHEST.defaultBlockState(), 3);
                ChestBlockEntity chest = (ChestBlockEntity) f.level.getBlockEntity(pos);
                chest.setItem(0, new ItemStack(Items.DIAMOND, 5));
                chest.setItem(7, Items.NAME_TAG.getDefaultInstance().copy());
                chest.getItem(7).set(DataComponents.CUSTOM_NAME, Component.literal("Kept"));
                aim(f, Vec3.atCenterOf(pos));
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.OBJECT, "The chest was not taken");
                h.assertTrue(f.level.getBlockState(pos).isAir() && f.level.getEntitiesOfClass(ItemEntity.class,
                                new AABB(pos).inflate(3.0D)).isEmpty(),
                        "The chest was left behind, or spilled its contents");
                ScaryDinosaurEntity made = onlyDinosaur(f);
                h.assertTrue(made.getKind().list() == KindList.OBJECT && made.hasObjectSource(),
                        "The chest did not become an object kind");
                // Its carved model takes the chest's material: the wood's map colour, kept through a save.
                int wood = Blocks.CHEST.defaultMapColor().col;
                CompoundTag saved = new CompoundTag();
                h.assertTrue(made.saveAsPassenger(saved), "fixture: the chest dinosaur could not be saved");
                h.assertTrue(made.getMaterialColor() == wood && EntityType.create(saved, f.level)
                                .map(copy -> ((ScaryDinosaurEntity) copy).getMaterialColor() == wood).orElse(false),
                        "The chest dinosaur does not carry the chest's material: " + made.getMaterialColor());
                h.assertTrue(ScaryMonstersService.cureDinosaur(made) && made.isRemoved(),
                        "The chest dinosaur did not turn back");
                BlockPos back = null;
                for (BlockPos near : BlockPos.betweenClosed(pos.offset(-3, -3, -3), pos.offset(3, 3, 3))) {
                    if (f.level.getBlockEntity(near) instanceof ChestBlockEntity) back = near.immutable();
                }
                h.assertTrue(back != null, "No chest came back");
                ChestBlockEntity restored = (ChestBlockEntity) f.level.getBlockEntity(back);
                h.assertTrue(restored.getItem(0).is(Items.DIAMOND) && restored.getItem(0).getCount() == 5
                                && "Kept".equals(restored.getItem(7).getHoverName().getString()),
                        "The chest came back without its contents: " + restored.getItem(0) + ", " + restored.getItem(7));
                f.level.setBlock(back, Blocks.AIR.defaultBlockState(), 3);
                LOGGER.info("R773_SCARY_P2_CHEST_PASS back={}", back);
            }
            finally {
                f.level.setBlock(pos, before, 3);
                f.close();
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_p2_make_faulty",
            timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void whatCannotBeSavedComesBackOnceOrStaysAsItIs(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "P2Faulty");
            BlockPos pos = BlockPos.containing(f.at(3.0D, 0.0D, 0.0D));
            BlockState before = f.level.getBlockState(pos);
            FaultyCow faultyCow = new FaultyCow(f.level);
            Cow ridden = null;
            try {
                BlockState state = Blocks.CHEST.defaultBlockState();
                f.level.setBlock(pos, state, 3);
                FaultyChest faultyChest = new FaultyChest(pos, state);
                faultyChest.setItem(0, new ItemStack(Items.DIAMOND));
                f.level.setBlockEntity(faultyChest);
                aim(f, Vec3.atCenterOf(pos));
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.OBJECT
                                && f.level.getBlockState(pos).isAir(), "A chest that cannot be saved was not taken");
                h.assertTrue(ScaryMonstersService.cureDinosaur(onlyDinosaur(f)), "Its dinosaur did not turn back");
                List<ItemEntity> lying = f.level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(4.0D));
                h.assertTrue(f.level.getBlockEntity(pos) instanceof ChestBlockEntity chest
                                && chest.countItem(Items.DIAMOND) == 1 && lying.isEmpty(),
                        "What was in the chest is not in it once: " + f.level.getBlockEntity(pos) + ", " + lying);

                // whoever rode it stays in the world, so it comes back alone
                ridden = f.mob(EntityType.COW, f.at(0.0D, 0.0D, 3.0D));
                Chicken rider = f.mob(EntityType.CHICKEN, f.at(0.0D, 0.0D, 3.0D));
                h.assertTrue(rider.startRiding(ridden, true), "fixture: the chicken does not ride");
                ScaryMonstersService.convert(f.owner.getUUID(), ridden);
                h.assertTrue(ridden.isRemoved() && rider.isAlive() && !rider.isPassenger(),
                        "The ridden cow did not become a dinosaur, or took its rider with it");
                AABB around = rider.getBoundingBox().inflate(4.0D);
                h.assertTrue(ScaryMonstersService.cureDinosaur(f.dinosaurFrom(ridden))
                                && f.level.getEntity(ridden.getUUID()) instanceof Cow
                                && f.level.getEntitiesOfClass(Chicken.class, around).size() == 1,
                        "The ridden cow did not come back, or its rider is there twice");

                faultyCow.moveTo(f.at(0.0D, 0.0D, -3.0D));
                faultyCow.setNoAi(true);
                h.assertTrue(f.level.addFreshEntity(faultyCow), "fixture: no cow that cannot be saved");
                ScaryMonstersService.convert(f.owner.getUUID(), faultyCow);
                h.assertTrue(faultyCow.isAlive() && f.dinosaurs().isEmpty(),
                        "A cow that would never come back became a dinosaur");
            }
            finally {
                faultyCow.discard();
                if (ridden != null && f.level.getEntity(ridden.getUUID()) instanceof Cow back) back.discard();
                f.level.removeBlockEntity(pos);
                f.level.setBlock(pos, before, 3);
                f.close();
            }
            h.succeed();
        });
    }

    /** Stands for another mod's chest with a fault of its own. */
    private static final class FaultyChest extends ChestBlockEntity {
        FaultyChest(BlockPos pos, BlockState state) {
            super(pos, state);
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            throw new IllegalStateException("this chest cannot be written");
        }
    }

    /** Stands for another mod's creature with a fault of its own. */
    private static final class FaultyCow extends Cow {
        FaultyCow(net.minecraft.world.level.Level level) {
            super(EntityType.COW, level);
        }

        @Override
        public void addAdditionalSaveData(CompoundTag tag) {
            throw new IllegalStateException("this cow cannot be written");
        }
    }

    @GameTest(template = "empty", batch = "scary_p2_make_part", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void makeDinosaurRejectsMultipartContactsBeforeSaving(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (Fixture f = new Fixture(h, "P2MakePart")) {
                MultipartBoat boat = new MultipartBoat(f);
                try {
                    boat.moveTo(f.at(3.0D, 0.0D, 3.0D));
                    BoatPart part = boat.parts[0];
                    part.moveTo(f.at(3.0D, 0.0D, 0.0D));
                    h.assertTrue(f.level.addFreshEntity(boat) && f.level.getPartEntities().contains(part),
                            "fixture: the boat part was not registered");
                    aim(f, part.getBoundingBox().getCenter());
                    Made aimed = ScaryMonstersService.makeDinosaur(f.owner);
                    // A caller with an already constructed target must not bypass the eligibility check.
                    Made direct = ScaryMonstersService.make(f.owner, new MakeTarget.Thing(part), Set.of());
                    h.assertTrue(aimed == Made.REFUSED && direct == Made.NOTHING
                                    && ObjectRules.entity(part) == ObjectRules.Refusal.TECHNICAL
                                    && part.ejections == 0 && part.saves == 0
                                    && !part.isRemoved() && !boat.isRemoved() && f.dinosaurs().isEmpty(),
                            "Make Dinosaur on a part: aimed=" + aimed + ", direct=" + direct
                                    + ", ejections=" + part.ejections + ", saves=" + part.saves);
                }
                finally {
                    boat.discard();
                }
            }
            h.succeed();
        });
    }

    private static final class MultipartBoat extends Boat {
        private final BoatPart[] parts = { new BoatPart(this) };

        MultipartBoat(Fixture f) {
            super(EntityType.BOAT, f.level);
        }

        @Override public boolean isMultipartEntity() { return true; }
        @Override public BoatPart[] getParts() { return parts; }
    }

    private static final class BoatPart extends PartEntity<Boat> {
        private int ejections;
        private int saves;

        BoatPart(Boat boat) {
            super(boat);
        }

        @Override public boolean isPickable() { return true; }
        @Override public void ejectPassengers() { ejections++; super.ejectPassengers(); }
        @Override public boolean saveAsPassenger(CompoundTag tag) { saves++; return false; }
        @Override protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {}
        @Override protected void readAdditionalSaveData(CompoundTag tag) {}
        @Override protected void addAdditionalSaveData(CompoundTag tag) {}
    }

    @GameTest(template = "empty", batch = "scary_p2_make_minecart", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aChestMinecartComesBackWhole(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "P2Cart");
            try {
                MinecartChest cart = EntityType.CHEST_MINECART.create(f.level);
                h.assertTrue(cart != null, "fixture: no minecart");
                cart.moveTo(f.at(3.0D, 0.0D, 0.0D));
                cart.setNoGravity(true);
                cart.setItem(3, new ItemStack(Items.EMERALD, 9));
                cart.setCustomName(Component.literal("Cargo"));
                h.assertTrue(f.level.addFreshEntity(cart), "fixture: the minecart was not added");
                aim(f, cart.getBoundingBox().getCenter());
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.OBJECT && cart.isRemoved(),
                        "The minecart was not taken");
                ScaryDinosaurEntity made = onlyDinosaur(f);
                h.assertTrue(made.getMaterialColor() == MapColor.METAL.col,
                        "The minecart dinosaur is not of the cart's iron: " + made.getMaterialColor());
                h.assertTrue(ScaryMonstersService.cureDinosaur(made) && made.isRemoved(),
                        "The minecart dinosaur did not turn back");
                MinecartChest back = (MinecartChest) f.level.getEntity(cart.getUUID());
                h.assertTrue(back != null && back.getItem(3).is(Items.EMERALD) && back.getItem(3).getCount() == 9
                                && "Cargo".equals(back.getCustomName().getString()),
                        "The minecart came back without its data: " + back);
                back.discard();
                // Objects keep their family too: with a walking kind chosen, a boat still becomes a swimmer.
                h.assertTrue(ChooseDinosaurPayload.apply(f.owner, new ChooseDinosaurPayload(KindList.OBJECT,
                                ScaryDinosaurType.MEDIUM, Body.GROUND, DinosaurKinds.id("table_ankylo"))),
                        "fixture: the walking object choice was refused");
                Boat boat = EntityType.BOAT.create(f.level);
                h.assertTrue(boat != null, "fixture: no boat");
                boat.moveTo(f.at(3.0D, 0.0D, 0.0D));
                boat.setNoGravity(true);
                h.assertTrue(f.level.addFreshEntity(boat), "fixture: the boat was not added");
                aim(f, boat.getBoundingBox().getCenter());
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.OBJECT && boat.isRemoved(),
                        "The boat was not taken");
                ScaryDinosaurEntity swimmer = onlyDinosaur(f);
                h.assertTrue(swimmer.getKind().body() == Body.AQUATIC,
                        "A walking objects' choice turned a boat into " + swimmer.getKind().id());
                swimmer.discard();
            }
            finally {
                f.close();
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_p2_make_rare", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void rareAndProtectedObjectsAreRefused(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "P2Rare");
            BlockPos pos = BlockPos.containing(f.at(3.0D, 0.0D, 0.0D));
            BlockState before = f.level.getBlockState(pos);
            try {
                for (BlockState rare : List.of(Blocks.BEACON.defaultBlockState(),
                        Blocks.ENCHANTING_TABLE.defaultBlockState(), Blocks.SPAWNER.defaultBlockState())) {
                    f.level.setBlock(pos, rare, 3);
                    aim(f, Vec3.atCenterOf(pos));
                    h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.REFUSED
                                    && f.level.getBlockState(pos).is(rare.getBlock()),
                            "A rare block was taken: " + rare);
                }
                // The hardness rule alone: a moving piston is unbreakable, in no tag, of no rarity or blast resistance.
                h.assertTrue(ObjectRules.block(f.level, pos, Blocks.MOVING_PISTON.defaultBlockState(), null)
                                == ObjectRules.Refusal.UNBREAKABLE, "An unbreakable block did not report its own refusal");
                f.level.setBlock(pos, Blocks.STONE.defaultBlockState(), 3);
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.NOTHING
                                && f.level.getBlockState(pos).is(Blocks.STONE),
                        "A plain block without a block entity was taken");
                f.level.setBlock(pos, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.TYPE, ChestType.LEFT), 3);
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.REFUSED
                                && f.level.getBlockState(pos).is(Blocks.CHEST),
                        "One half of a double chest was taken");
                f.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                f.level.setBlock(pos, Blocks.BARREL.defaultBlockState(), 3);
                java.util.function.Consumer<BlockEvent.BreakEvent> claim = event -> {
                    if (event.getPos().equals(pos)) event.setCanceled(true);
                };
                NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, BlockEvent.BreakEvent.class, claim);
                try {
                    h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.REFUSED
                                    && f.level.getBlockState(pos).is(Blocks.BARREL),
                            "A block the user may not break was taken");
                }
                finally {
                    NeoForge.EVENT_BUS.unregister(claim);
                }
                List<? extends String> configured = ScaryMonstersConfig.NEVER_DINOSAURIFY.get();
                ScaryMonstersConfig.NEVER_DINOSAURIFY.set(List.of("minecraft:barrel"));
                try {
                    h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.REFUSED
                                    && f.level.getBlockState(pos).is(Blocks.BARREL),
                            "A block the server's neverDinosaurify list names was taken");
                }
                finally {
                    ScaryMonstersConfig.NEVER_DINOSAURIFY.set(configured);
                }
                f.level.setBlock(pos, before, 3);
                EndCrystal crystal = EntityType.END_CRYSTAL.create(f.level);
                crystal.moveTo(f.at(3.0D, 0.0D, 0.0D));
                h.assertTrue(f.level.addFreshEntity(crystal), "fixture: no end crystal");
                aim(f, crystal.getBoundingBox().getCenter());
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.REFUSED && crystal.isAlive(),
                        "An end crystal was taken");
                crystal.discard();
                // An object refused for its pick item's rarity alone: a plain frame holding an epic apple.
                ItemFrame frame = new ItemFrame(f.level, pos, Direction.UP);
                frame.setItem(new ItemStack(Items.ENCHANTED_GOLDEN_APPLE), false);
                h.assertTrue(f.level.addFreshEntity(frame), "fixture: no item frame");
                aim(f, frame.getBoundingBox().getCenter());
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.REFUSED && frame.isAlive(),
                        "A frame holding an epic item was taken");
                frame.discard();
                f.owner.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.BEACON));
                aim(f, f.at(0.0D, 30.0D, 0.0D));
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.REFUSED
                                && f.owner.getOffhandItem().is(Items.BEACON), "A rare carried item was taken");
                // Rarity alone, on an item nothing else marks: an epic chest.
                ItemStack epic = new ItemStack(Items.CHEST);
                epic.set(DataComponents.RARITY, Rarity.EPIC);
                f.owner.setItemInHand(InteractionHand.OFF_HAND, epic);
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.REFUSED
                                && f.owner.getOffhandItem().is(Items.CHEST), "An epic carried chest was taken");
            }
            finally {
                f.level.setBlock(pos, before, 3);
                f.owner.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                f.close();
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_p2_make_item", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aCarriedBlockItemBecomesADinosaurAndComesBackToItsOwner(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "P2Item");
            try {
                ItemStack chests = new ItemStack(Items.CHEST, 3);
                chests.set(DataComponents.CUSTOM_NAME, Component.literal("Trunk"));
                f.owner.setItemInHand(InteractionHand.OFF_HAND, chests);
                aim(f, f.at(0.0D, 30.0D, 0.0D));
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.OBJECT
                                && f.owner.getOffhandItem().getCount() == 2, "One carried chest did not become a dinosaur");
                ScaryDinosaurEntity made = onlyDinosaur(f);
                h.assertTrue(made.getMaterialColor() == Blocks.CHEST.defaultMapColor().col,
                        "The carried chest's dinosaur is not of the chest's wood: " + made.getMaterialColor());
                f.owner.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                h.assertTrue(ScaryMonstersService.cureDinosaur(made) && made.isRemoved(),
                        "The item dinosaur did not turn back");
                ItemStack back = f.owner.getInventory().items.stream().filter(stack -> stack.is(Items.CHEST))
                        .findFirst().orElse(ItemStack.EMPTY);
                h.assertTrue(back.getCount() == 1 && "Trunk".equals(back.getHoverName().getString()),
                        "The carried chest did not come back to its owner as it was: " + back);
            }
            finally {
                f.owner.getInventory().clearContent();
                f.close();
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_p2_make_drops", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aKilledObjectDinosaurDropsWhatItsObjectDropsWhenMined(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "P2Drops");
            BlockPos pos = BlockPos.containing(f.at(3.0D, 0.0D, 0.0D));
            BlockPos behind = BlockPos.containing(f.at(4.0D, 0.0D, 0.0D));
            BlockState before = f.level.getBlockState(pos);
            BlockState beforeBehind = f.level.getBlockState(behind);
            try {
                // four medium objects: under Resolve 4's caps (a killed dinosaur counts until it is gone)
                rotp.core.powersystem.standpower.StandPower.get(f.owner).setResolveLevel(4);
                // A chest spills its contents; a shulker box keeps them in its own item: no duplicates either way.
                f.level.setBlock(pos, Blocks.CHEST.defaultBlockState(), 3);
                ((ChestBlockEntity) f.level.getBlockEntity(pos)).setItem(0, new ItemStack(Items.GOLD_INGOT, 4));
                aim(f, Vec3.atCenterOf(pos));
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.OBJECT, "fixture: no chest dinosaur");
                ScaryDinosaurEntity chestDinosaur = onlyDinosaur(f);
                Vec3 where = chestDinosaur.position();
                chestDinosaur.kill();
                List<ItemEntity> dropped = f.level.getEntitiesOfClass(ItemEntity.class, new AABB(where, where).inflate(4.0D));
                h.assertTrue(count(dropped, Items.CHEST) == 1 && count(dropped, Items.GOLD_INGOT) == 4,
                        "A killed chest dinosaur did not drop the chest and its contents: " + dropped);
                dropped.forEach(ItemEntity::discard);
                // The shulker box stands right behind the dying chest dinosaur, so the ray has to pass it: a dying
                // creature in the way must not take the skill.
                h.assertTrue(chestDinosaur.isDeadOrDying() && !chestDinosaur.isRemoved(),
                        "fixture: the chest dinosaur is no longer dying in the way");
                f.level.setBlock(behind, Blocks.SHULKER_BOX.defaultBlockState(), 3);
                ((ShulkerBoxBlockEntity) f.level.getBlockEntity(behind)).setItem(0, new ItemStack(Items.GOLD_INGOT, 4));
                aim(f, Vec3.atCenterOf(behind));
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.OBJECT, "fixture: no shulker dinosaur");
                ScaryDinosaurEntity shulkerDinosaur = onlyDinosaur(f);
                where = shulkerDinosaur.position();
                shulkerDinosaur.kill();
                dropped = f.level.getEntitiesOfClass(ItemEntity.class, new AABB(where, where).inflate(4.0D));
                h.assertTrue(count(dropped, Items.SHULKER_BOX) == 1 && count(dropped, Items.GOLD_INGOT) == 0,
                        "A killed shulker dinosaur spilled or lost what its box keeps: " + dropped);
                dropped.forEach(ItemEntity::discard);
                // a lectern is no container, and lets go of its book by its own rule
                BlockState lectern = Blocks.LECTERN.defaultBlockState();
                f.level.setBlock(pos, lectern, 3);
                h.assertTrue(LecternBlock.tryPlaceBook(null, f.level, pos, lectern, new ItemStack(Items.WRITABLE_BOOK)),
                        "fixture: the lectern took no book");
                aim(f, Vec3.atCenterOf(pos));
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.OBJECT, "fixture: no lectern dinosaur");
                ScaryDinosaurEntity lecternDinosaur = onlyDinosaur(f);
                where = lecternDinosaur.position();
                lecternDinosaur.kill();
                dropped = f.level.getEntitiesOfClass(ItemEntity.class, new AABB(where, where).inflate(4.0D));
                h.assertTrue(count(dropped, Items.LECTERN) == 1 && count(dropped, Items.WRITABLE_BOOK) == 1
                                && f.level.getBlockState(pos).isAir(),
                        "A killed lectern dinosaur did not drop the lectern and its book once: " + dropped);
                dropped.forEach(ItemEntity::discard);
                f.level.setBlock(pos, Blocks.BEEHIVE.defaultBlockState(), 3);
                ((BeehiveBlockEntity) f.level.getBlockEntity(pos)).storeBee(BeehiveBlockEntity.Occupant.create(0));
                aim(f, Vec3.atCenterOf(pos));
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.OBJECT, "fixture: no hive dinosaur");
                ScaryDinosaurEntity hiveDinosaur = onlyDinosaur(f);
                where = hiveDinosaur.position();
                hiveDinosaur.kill();
                dropped = f.level.getEntitiesOfClass(ItemEntity.class, new AABB(where, where).inflate(4.0D));
                List<Bee> bees = f.level.getEntitiesOfClass(Bee.class, new AABB(where, where).inflate(4.0D));
                bees.forEach(Bee::discard);
                h.assertTrue(count(dropped, Items.BEEHIVE) == 1 && bees.size() == 1,
                        "A killed hive dinosaur left " + dropped + " and these bees: " + bees);
                dropped.forEach(ItemEntity::discard);
            }
            finally {
                f.level.setBlock(pos, before, 3);
                f.level.setBlock(behind, beforeBehind, 3);
                f.close();
            }
            h.succeed();
        });
    }

    private static int count(List<ItemEntity> items, net.minecraft.world.item.Item item) {
        return items.stream().filter(entity -> entity.getItem().is(item)).mapToInt(entity -> entity.getItem().getCount())
                .sum();
    }

    static void aim(Fixture f, Vec3 target) {
        f.owner.lookAt(EntityAnchorArgument.Anchor.EYES, target);
    }

    static ScaryDinosaurEntity onlyDinosaur(Fixture f) {
        List<ScaryDinosaurEntity> made = f.dinosaurs().stream().filter(ScaryDinosaurEntity::isAlive).toList();
        f.helper.assertTrue(made.size() == 1, "Expected one dinosaur, found " + made.size());
        return made.getFirst();
    }
}
