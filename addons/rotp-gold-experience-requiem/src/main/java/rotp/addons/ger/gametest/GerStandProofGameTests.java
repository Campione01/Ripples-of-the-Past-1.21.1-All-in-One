package rotp.addons.ger.gametest;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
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
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.state.GerRtzRewindService;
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

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_stand_proof_life_shot_windup")
    public static void lifeShotLeavesAProtectedSourceSwappedInDuringWindup(GameTestHelper helper) {
        testShotSwap(helper, "stand-proof/life-shot-windup", SINGLE, InputMethod.CLICK);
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
                        scene.premise(shot.getPhase() == ActionPhase.WINDUP, "an ordinary shot began its windup");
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

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_stand_proof_rtz_pickup")
    public static void pickedUpProtectedItemStaysWithPlayerThroughReturnToZero(GameTestHelper helper) {
        new Sequence(helper, "stand-proof/rtz-pickup", 60) {
            private Actor owner;
            private ItemEntity protectedDrop;
            private ItemEntity ordinaryDrop;

            @Override
            boolean step() {
                if (owner == null) {
                    bindTestTag(scene);
                    owner = scene.actor();
                    protectedDrop = drop(scene, scene.origin.add(2, 0, 0), protectedItem);
                    ordinaryDrop = drop(scene, scene.origin.add(3, 0, 0), ORDINARY);
                    mark(scene, owner);
                    return false;
                }

                protectedDrop.playerTouch(owner.user());
                ordinaryDrop.playerTouch(owner.user());
                scene.premise(protectedDrop.isRemoved() && ordinaryDrop.isRemoved()
                                && owner.user().getInventory().countItem(protectedItem) == 1
                                && owner.user().getInventory().countItem(ORDINARY) == 1,
                        "the player picked up both marked drops");
                rewind(scene, owner);

                Entity protectedCopy = trackRecreated(scene, protectedDrop.getUUID());
                Entity ordinaryCopy = trackRecreated(scene, ordinaryDrop.getUUID());
                helper.assertTrue(ordinaryCopy instanceof ItemEntity item && item.getItem().is(ORDINARY)
                                && owner.user().getInventory().countItem(ORDINARY) == 0,
                        "ordinary pickup still rewinds to a drop");
                helper.assertTrue(protectedCopy == null && owner.user().getInventory().countItem(protectedItem) == 1,
                        "Return to Zero erased the collected protected item or reconstructed its historical drop");
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "ger_stand_proof_rtz_death")
    public static void revivedHolderDoesNotGetAHistoricalCopyOfItsProtectedDeathDrop(GameTestHelper helper) {
        new Sequence(helper, "stand-proof/rtz-death", 75) {
            private Actor owner;
            private Cow holder;
            private ItemEntity protectedDrop;
            private ItemEntity ordinaryDrop;

            @Override
            boolean step() {
                if (owner == null) {
                    bindTestTag(scene);
                    owner = scene.actor();
                    holder = scene.cow(scene.origin.add(3, 0, 0));
                    holder.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(protectedItem));
                    holder.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(ORDINARY));
                    holder.setDropChance(EquipmentSlot.MAINHAND, 2.0F);
                    holder.setDropChance(EquipmentSlot.OFFHAND, 2.0F);
                    mark(scene, owner);
                    return false;
                }
                if (protectedDrop == null) {
                    holder.hurt(holder.damageSources().genericKill(), Float.MAX_VALUE);
                    scene.premise(!holder.isAlive(), "the marked holder died");
                    protectedDrop = deathDrop(scene, holder.position(), protectedItem);
                    ordinaryDrop = deathDrop(scene, holder.position(), ORDINARY);
                    return false;
                }
                if (scene.level.getEntity(holder.getUUID()) != null) {
                    return false;
                }

                Vec3 currentDropPosition = protectedDrop.position();
                rewind(scene, owner);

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

    private static void chooseLifeform(GerMeleeGameTestScene scene, Actor actor) {
        GoldExperienceLifeformState lifeforms = GoldExperienceLifeformState.get(actor.user());
        lifeforms.learnAllValidLifeforms(scene.level);
        lifeforms.setSelected(lifeforms.selectedOrFirstMetId(scene.level));
        scene.premise(GoldExperienceCreateLifeformAbility.hasSelectedLifeform(actor.user()), "a lifeform is chosen");
    }

    private static void mark(GerMeleeGameTestScene scene, Actor owner) {
        scene.premise(GerRtzRewindService.setMark(scene.level, owner.user(), GerMeleeGameTestScene.MARK_CHUNK_RADIUS)
                        == GerRtzRewindService.Result.SUCCESS,
                "the mark is set");
    }

    private static void rewind(GerMeleeGameTestScene scene, Actor owner) {
        GerRtzRewindService.Result result =
                GerRtzRewindService.rewind(scene.level, owner.user(), owner.stand(), owner.power(), 0);
        scene.premise(result == GerRtzRewindService.Result.SUCCESS,
                "Return to Zero succeeded: " + result + " " + GerRtzRewindService.lastRefusalForTests());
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
