package rotp.addons.ger.gametest;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.entity.GerBeamEntity;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Client;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.core.api.stand.StandProofItems;
import rotp.core.impl.stands.goldexperience.GoldExperienceCreateLifeformAbility;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;

@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = GoldExperienceRequiemAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class GerStandProofGameTests {
    private static final TagKey<Item> STAND_PROOF =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));
    private static final String SINGLE = GoldExperienceRequiemAddon.GER_LIFE_SHOT_NAME;
    private static final String MULTI = GoldExperienceRequiemAddon.GER_LIFE_SHOT_MULTI_NAME;
    private static final Item ORDINARY = Items.DIRT;
    private static final int TIMEOUT = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100;
    private static Item protectedItem;

    private GerStandProofGameTests() {}

    @SubscribeEvent
    public static void registerFixture(RegisterEvent event) {
        if (GameTestHooks.isGametestServer()) {
            event.register(Registries.ITEM, GoldExperienceRequiemAddon.id("gametest_stand_proof"),
                    () -> protectedItem = new Item(new Item.Properties()));
        }
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_stand_proof_life_shot_press")
    public static void taggedMaterialRejectsLifeShotAndMultiShotAtPress(GameTestHelper helper) {
        new Sequence(helper, "stand-proof/life-shot-press", 60) {
            @Override
            boolean step() {
                bindTestTag(scene);
                Actor actor = scene.actor();
                chooseLifeform(scene, actor);

                actor.user().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ORDINARY, 3));
                scene.premise(actor.power().getAbility(SINGLE).checkSpecificConditions(actor.power()).isPositive()
                                && actor.power().getAbility(MULTI).checkSpecificConditions(actor.power()).isPositive(),
                        "both actions accept ordinary material");
                actor.user().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(protectedItem, 3));
                boolean acceptedSingle = actor.power().getAbility(SINGLE).checkSpecificConditions(actor.power())
                        .isPositive();
                boolean acceptedMulti = actor.power().getAbility(MULTI).checkSpecificConditions(actor.power())
                        .isPositive();
                helper.assertTrue(!acceptedSingle && !acceptedMulti,
                        "Life Shot accepted a protected source at press (single=" + acceptedSingle
                                + ", multi=" + acceptedMulti + ")");
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_stand_proof_life_shot_swap")
    public static void lifeShotLeavesAProtectedSourceSwappedInAfterThePress(GameTestHelper helper) {
        testShotSwap(helper, "stand-proof/life-shot-swap", SINGLE, InputMethod.CLICK);
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_stand_proof_life_shot_release")
    public static void chargedLifeShotRefusesAProtectedSourceSwappedInAtRelease(GameTestHelper helper) {
        testShotSwap(helper, "stand-proof/life-shot-release", MULTI, InputMethod.HOLD);
    }

    private static void testShotSwap(GameTestHelper helper, String id, String name, InputMethod method) {
        new Sequence(helper, id, 80) {
            private Actor actor;
            private EntityActionInstance shot;
            private int verifyAt;
            private int beams;

            @Override
            boolean step() {
                if (actor == null) {
                    bindTestTag(scene);
                    actor = scene.actor();
                    chooseLifeform(scene, actor);
                    actor.user().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ORDINARY, 3));
                    scene.listen(EntityJoinLevelEvent.class, event -> {
                        if (event.getLevel() == scene.level && event.getEntity() instanceof GerBeamEntity beam
                                && actor.user().getUUID().equals(beam.getOwnerUuid())) {
                            scene.owned.add(beam);
                            beams++;
                        }
                    });
                    shot = scene.pressAction(actor, null, name, name, method, GerMeleeGameTestScene.SPECIAL);
                    if (method == InputMethod.CLICK) {
                        scene.premise(shot.getPhase() == ActionPhase.PERFORM && beams == 0,
                                "an ordinary shot has begun and not left yet");
                        swapAndRelease();
                    }
                    return false;
                }
                if (verifyAt == 0) {
                    scene.premise(actor.stand().getCurStandAction() == shot
                                    && shot.getPhase() == ActionPhase.BUTTON_CHARGE,
                            "an ordinary multi shot is charging");
                    if (shot.getPhaseTick() >= shot.getCurPhaseLength()) {
                        swapAndRelease();
                    }
                    return false;
                }
                if (tick < verifyAt) {
                    return false;
                }
                ItemStack offhand = actor.user().getOffhandItem();
                helper.assertTrue(offhand.is(protectedItem) && offhand.getCount() == 3 && beams == 0,
                        "Life Shot consumed or fired a protected source after the swap (offhand="
                                + offhand + ", beams=" + beams + ")");
                return true;
            }

            private void swapAndRelease() {
                actor.user().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(protectedItem, 3));
                AbilityInput.keyRelease(GerMeleeGameTestScene.SPECIAL, actor.user());
                verifyAt = tick + 22;
            }
        }.start();
    }

    /** The user keeps the ordinary one too: their side keeps what it got since. */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_stand_proof_rtz_pickup")
    public static void pickedUpProtectedItemStaysWithPlayerThroughReturnToZero(GameTestHelper helper) {
        new Sequence(helper, "stand-proof/rtz-pickup", 60) {
            private Actor owner;
            private GerRtzUses uses;
            private ItemEntity protectedDrop;
            private ItemEntity ordinaryDrop;
            private boolean pickedUp;

            @Override
            boolean step() {
                if (owner == null) {
                    bindTestTag(scene);
                    owner = scene.listedActor();
                    uses = new GerRtzUses(scene, owner);
                    protectedDrop = drop(scene, scene.origin.add(2, 0, 0), protectedItem);
                    ordinaryDrop = drop(scene, scene.origin.add(3, 0, 0), ORDINARY);
                    return false;
                }
                if (!pickedUp) {
                    if (uses.begun()) {
                        pickedUp = true;
                        protectedDrop.playerTouch(owner.user());
                        ordinaryDrop.playerTouch(owner.user());
                        scene.premise(protectedDrop.isRemoved() && ordinaryDrop.isRemoved()
                                        && owner.user().getInventory().countItem(protectedItem) == 1
                                        && owner.user().getInventory().countItem(ORDINARY) == 1,
                                "the player picked up both drops of then");
                    }
                    return false;
                }
                if (!uses.zeroed()) {
                    return false;
                }
                helper.assertTrue(trackRecreated(scene, protectedDrop.getUUID()) == null
                                && owner.user().getInventory().countItem(protectedItem) == 1,
                        "Return to Zero erased the collected protected item or reconstructed its historical drop");
                helper.assertTrue(trackRecreated(scene, ordinaryDrop.getUUID()) == null
                                && owner.user().getInventory().countItem(ORDINARY) == 1,
                        "Return to Zero erased the ordinary pickup or reconstructed its historical drop");
                GerRtzRecordsAllGameTests.assertLies(scene, Map.of(ORDINARY, 0, protectedItem, 0));
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_stand_proof_rtz_death")
    public static void revivedHolderDoesNotGetAHistoricalCopyOfItsProtectedDeathDrop(GameTestHelper helper) {
        new Sequence(helper, "stand-proof/rtz-death", 100) {
            private Actor owner;
            private GerRtzUses uses;
            private Cow holder;
            private ItemEntity protectedDrop;
            private ItemEntity ordinaryDrop;
            private Vec3 currentDropPosition;

            @Override
            boolean step() {
                if (owner == null) {
                    bindTestTag(scene);
                    owner = scene.actor();
                    uses = new GerRtzUses(scene, owner);
                    holder = scene.cow(scene.origin.add(3, 0, 0));
                    holder.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(protectedItem));
                    holder.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(ORDINARY));
                    holder.setDropChance(EquipmentSlot.MAINHAND, 2.0F);
                    holder.setDropChance(EquipmentSlot.OFFHAND, 2.0F);
                    return false;
                }
                if (protectedDrop == null) {
                    if (uses.begun()) {
                        holder.hurt(holder.damageSources().genericKill(), Float.MAX_VALUE);
                        scene.premise(!holder.isAlive(), "the holder died after the first use");
                        protectedDrop = deathDrop(scene, holder.position(), protectedItem);
                        ordinaryDrop = deathDrop(scene, holder.position(), ORDINARY);
                    }
                    return false;
                }
                if (currentDropPosition == null) {
                    if (scene.level.getEntity(holder.getUUID()) == null) {
                        currentDropPosition = protectedDrop.position();
                    }
                    return false;
                }
                if (!uses.zeroed()) {
                    return false;
                }

                Entity back = trackRecreated(scene, holder.getUUID());
                scene.premise(back instanceof Cow cow && cow.isAlive(), "Return to Zero revived the holder");
                Cow revived = (Cow) back;
                helper.assertTrue(scene.level.getEntity(ordinaryDrop.getUUID()) == null
                                && revived.getOffhandItem().is(ORDINARY),
                        "ordinary death loot still returns to the revived holder");
                helper.assertTrue(scene.level.getEntity(protectedDrop.getUUID()) == protectedDrop
                                && protectedDrop.position().equals(currentDropPosition)
                                && protectedDrop.getItem().is(protectedItem)
                                && protectedDrop.getItem().getCount() == 1
                                && revived.getMainHandItem().isEmpty(),
                        "Return to Zero removed, moved, or duplicated the protected death drop");
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_stand_proof_rtz_hands")
    public static void aShieldThatChangedHandsWithAProtectedItemIsNotLost(GameTestHelper helper) {
        new Sequence(helper, "stand-proof/rtz-hands", 60) {
            private Actor owner;
            private GerRtzUses uses;
            private boolean changed;

            @Override
            boolean step() {
                if (owner == null) {
                    bindTestTag(scene);
                    owner = scene.listedActor();
                    uses = new GerRtzUses(scene, owner);
                    owner.user().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(protectedItem));
                    owner.user().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
                    return false;
                }
                if (!changed) {
                    if (uses.begun()) {
                        changed = true;
                        ItemStack protectedStack = owner.user().getMainHandItem();
                        owner.user().setItemInHand(InteractionHand.MAIN_HAND, owner.user().getOffhandItem());
                        owner.user().setItemInHand(InteractionHand.OFF_HAND, protectedStack);
                    }
                    return false;
                }
                if (!uses.zeroed()) {
                    return false;
                }

                var inventory = owner.user().getInventory();
                helper.assertTrue(owner.user().getMainHandItem().is(Items.SHIELD) && inventory.countItem(Items.SHIELD) == 1
                                && owner.user().getOffhandItem().is(protectedItem) && inventory.countItem(protectedItem) == 1,
                        "Return to Zero left " + inventory.countItem(Items.SHIELD) + " shields and "
                                + inventory.countItem(protectedItem) + " protected items, in the hands "
                                + owner.user().getMainHandItem() + " and " + owner.user().getOffhandItem());
                return true;
            }
        }.start();
    }

    /** Out of a hand Anubis' sword is no item on the ground, but a thing of its own. Whoever has the spirit's keeps it. */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_stand_proof_rtz_sword")
    public static void aSwordThatIsNoItemOnTheGroundIsThereOnceAfterReturnToZero(GameTestHelper helper) {
        new Sequence(helper, "stand-proof/rtz-sword", 60) {
            private static final String SPIRITS = "the spirit's";
            private static final String TAKEN = "taken up";
            private static final String THROWN = "thrown away";
            private GerRtzUses uses;
            private ServerPlayer owner;
            private Client finder;
            private Entity plain;
            private Entity home;
            private boolean takenUp;
            private int zeroedAt;

            @Override
            boolean step() {
                if (uses == null) {
                    Actor actor = scene.listedActor();
                    uses = new GerRtzUses(scene, actor);
                    owner = actor.user();
                    finder = scene.listedClient(scene.origin.add(5, 0, 0));
                    owner.setItemInHand(InteractionHand.MAIN_HAND, antiqueSword(scene, THROWN, false));
                    plain = layDown(scene, antiqueSword(scene, TAKEN, false), scene.origin.add(1, 0, 0));
                    home = layDown(scene, antiqueSword(scene, SPIRITS, true), scene.origin.add(4, 0, 0));
                    return false;
                }
                if (!takenUp) {
                    if (uses.begun()) {
                        takenUp = true;
                        owner.connection.handlePlayerAction(new ServerboundPlayerActionPacket(
                                ServerboundPlayerActionPacket.Action.DROP_ITEM, BlockPos.ZERO, Direction.DOWN));
                        takeUp(owner, plain);
                        takeUp(finder.player(), home);
                        scene.premise(swordsAreInPlace(), "the swords have changed hands: " + whereabouts());
                    }
                    return false;
                }
                if (!uses.zeroed()) {
                    return false;
                }
                if (zeroedAt == 0) {
                    zeroedAt = tick;
                }
                // One that is made again without its sword goes with its own next tick.
                if (tick < zeroedAt + 3) {
                    return false;
                }
                helper.assertTrue(swordsAreInPlace(), "A sword is lost, doubled or out of place: " + whereabouts());
                return true;
            }

            private boolean swordsAreInPlace() {
                return carried(owner).equals(List.of(TAKEN)) && carried(scene.bodyOf(finder)).equals(List.of(SPIRITS))
                        && looseNames(scene).equals(List.of(THROWN));
            }

            private String whereabouts() {
                return "the user has " + carried(owner) + ", the finder " + carried(scene.bodyOf(finder))
                        + ", and there lie " + looseNames(scene);
            }
        }.start();
    }

    /** A sword of the Anubis add-on, as it is saved. Its spirit makes it proof against Stands. */
    static ItemStack antiqueSword(GerMeleeGameTestScene scene, String name, boolean withSpirit) {
        CompoundTag parts = new CompoundTag();
        parts.putString("minecraft:custom_name", '"' + name + '"');
        if (withSpirit) {
            parts.put("rotp_anubis:dwelling", new CompoundTag());
        }
        CompoundTag saved = new CompoundTag();
        saved.putString("id", "rotp_anubis:antique_sword");
        saved.put("components", parts);
        ItemStack sword = ItemStack.parseOptional(scene.level.registryAccess(), saved);
        scene.premise(!sword.isEmpty() && StandProofItems.isProtected(sword) == withSpirit,
                "Anubis is in the test server, and only the spirit's sword is proof against Stands: " + sword);
        return sword;
    }

    private static Entity layDown(GerMeleeGameTestScene scene, ItemStack sword, Vec3 at) {
        List<Entity> before = looseSwords(scene);
        scene.level.addFreshEntity(new ItemEntity(scene.level, at.x, at.y, at.z, sword, 0, 0, 0));
        List<Entity> fallen = new ArrayList<>(looseSwords(scene));
        fallen.removeAll(before);
        scene.premise(fallen.size() == 1, "the sword that fell lies there as a thing of its own");
        scene.onClose(() -> looseSwords(scene).forEach(Entity::discard));
        return fallen.getFirst();
    }

    private static List<Entity> looseSwords(GerMeleeGameTestScene scene) {
        EntityType<?> loose = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse("rotp_anubis:loose_blade"));
        return scene.level.getEntities((Entity) null, new AABB(scene.origin, scene.origin).inflate(24),
                entity -> entity.getType() == loose && entity.isAlive());
    }

    private static List<String> looseNames(GerMeleeGameTestScene scene) {
        return looseSwords(scene).stream().map(sword -> sword.getName().getString()).toList();
    }

    /** By name. */
    private static List<String> carried(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        return IntStream.range(0, inventory.getContainerSize()).mapToObj(inventory::getItem).filter(stack -> !stack.isEmpty())
                .map(stack -> stack.getHoverName().getString()).toList();
    }

    /** What the client of a player sends with the use button. */
    private static void takeUp(ServerPlayer player, Entity lying) {
        player.connection.handleInteract(ServerboundInteractPacket.createInteractionPacket(lying, false, InteractionHand.MAIN_HAND));
    }

    private static void chooseLifeform(GerMeleeGameTestScene scene, Actor actor) {
        GoldExperienceLifeformState lifeforms = GoldExperienceLifeformState.get(actor.user());
        lifeforms.learnAllValidLifeforms(scene.level);
        lifeforms.setSelected(lifeforms.selectedOrFirstMetId(scene.level));
        scene.premise(GoldExperienceCreateLifeformAbility.hasSelectedLifeform(actor.user()), "a lifeform is chosen");
    }

    private static ItemEntity drop(GerMeleeGameTestScene scene, Vec3 at, Item item) {
        ItemEntity entity = new ItemEntity(scene.level, at.x, at.y, at.z, new ItemStack(item));
        entity.setNoPickUpDelay();
        entity.setDeltaMovement(Vec3.ZERO);
        return scene.add(entity, at);
    }

    private static ItemEntity deathDrop(GerMeleeGameTestScene scene, Vec3 at, Item item) {
        List<ItemEntity> drops = scene.level.getEntitiesOfClass(ItemEntity.class, new AABB(at, at).inflate(2),
                entity -> entity.getItem().is(item));
        scene.owned.addAll(drops);
        scene.premise(drops.size() == 1 && drops.getFirst().getItem().getCount() == 1,
                "the holder dropped exactly one " + item);
        ItemEntity drop = drops.getFirst();
        drop.setNeverPickUp();
        drop.setNoGravity(true);
        drop.setDeltaMovement(Vec3.ZERO);
        return drop;
    }

    private static Entity trackRecreated(GerMeleeGameTestScene scene, UUID id) {
        Entity entity = scene.level.getEntity(id);
        if (entity != null) {
            scene.owned.add(entity);
        }
        return entity;
    }

    private static void bindTestTag(GerMeleeGameTestScene scene) {
        scene.premise(protectedItem != null, "the GameTest dummy item is registered");
        Map<TagKey<Item>, List<Holder<Item>>> original = new IdentityHashMap<>();
        BuiltInRegistries.ITEM.getTags()
                .forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
        Map<TagKey<Item>, List<Holder<Item>>> modified = new IdentityHashMap<>(original);
        List<Holder<Item>> members = new ArrayList<>(modified.getOrDefault(STAND_PROOF, List.of()));
        members.add(protectedItem.builtInRegistryHolder());
        modified.put(STAND_PROOF, members);
        scene.onClose(() -> BuiltInRegistries.ITEM.bindTags(original));
        BuiltInRegistries.ITEM.bindTags(modified);
        scene.premise(new ItemStack(protectedItem).is(STAND_PROOF) && !new ItemStack(ORDINARY).is(STAND_PROOF),
                "the registered dummy is protected and the ordinary fixture is untagged");
    }
}
