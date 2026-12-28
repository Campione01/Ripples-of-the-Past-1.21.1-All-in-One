package rotp.addons.softandwet.gametest;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.entity.CombatBubbleEntity;
import rotp.addons.softandwet.entity.GoBeyondEntity;
import rotp.addons.softandwet.shooting.Shooting;
import rotp.addons.softandwet.shooting.ShootingDamage;
import rotp.core.JojoModConfig;
import rotp.core.api.damage.DefencePiercing;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.customobjects.entity_projectile.ThrownBlockEntity;
import rotp.core.gametest.GameTestTimeStops;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

@EventBusSubscriber(modid = SoftAndWetAddon.MOD_ID)
@GameTestHolder(SoftAndWetAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ShootingGameTests {
    private static final String NS = SoftAndWetAddon.MOD_ID;
    private static final TagKey<Item> STAND_PROOF =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));
    private static final ResourceLocation PROOF_TEST_ITEM = SoftAndWetAddon.id("stand_proof_test_item");
    private static final short SKILL_KEY = 1;
    private static final short ATTACK_KEY = 2;
    private static final short HEAVY_KEY = 3;

    private ShootingGameTests() {}

    @GameTest(template = "empty", templateNamespace = NS)
    public static void goBeyondTracksDragonHead(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        var dragon = scene.dragonOffAxis();
        dragon.head.setPos(scene.user.getEyePosition().add(0, -0.5, 7));
        helper.assertTrue(Shooting.goBeyondTarget(scene.user) == dragon, "Go Beyond missed the exposed head");
        GoBeyondEntity shot = scene.launchGoBeyond();
        dragon.head.setPos(dragon.head.position().add(-2, 0, 0));
        float before = dragon.getHealth();
        fly(shot);
        expect(helper, before - dragon.getHealth(), 24, "Go Beyond damage to the moving head");
        helper.assertTrue(shot.isRemoved() && dragon.getDeltaMovement().y > 0,
                "Go Beyond did not end on contact and lift the dragon");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS)
    public static void explosiveBubbleHitsDragonTail(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        scene.enableShooting();
        var dragon = scene.dragonOffAxis();
        Vec3 origin = scene.user.getEyePosition().add(0, 0, 3);
        dragon.getSubEntities()[3].setPos(origin.add(0, -0.5, 1.5));
        helper.assertTrue(Shooting.fire(scene.user, origin), "Could not fire at the tail");
        CombatBubbleEntity bubble = scene.onlyBubble(SoftAndWetAddon.EXPLOSIVE_BUBBLE.get());
        float before = dragon.getHealth();
        bubble.tick();
        helper.assertTrue(bubble.isRemoved(), "Bubble passed through the tail");
        expect(helper, before - dragon.getHealth(), 2, "native tail damage from a four-point bubble");
        expect(helper, Shooting.state(scene.user).spin(), 0.11, "spin for one tail hit");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS)
    public static void chargedBombUsesStandingZombiePosition(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        scene.enableShooting();
        Zombie target = scene.zombie(scene.home.add(0, 12, 5));
        Vec3 feet = target.position();
        // Pin 13 bomb radius one, at zero distance. Vanilla weights the blast by the exposed fraction.
        double exposure = net.minecraft.world.level.Explosion.getSeenPercent(feet, target);
        double blastDamage = 7.0 * (exposure * exposure + exposure) + 1.0;
        float before = target.getHealth();
        CombatBubbleEntity bomb = scene.bomb(feet.add(0, 1.25, -1.25));
        List<Vec3> centers = new ArrayList<>();
        List<Float> damage = new ArrayList<>();
        Consumer<ExplosionEvent.Start> recordBlast = event -> {
            if (event.getExplosion().getDirectSourceEntity() == bomb) {
                centers.add(event.getExplosion().center());
            }
        };
        Consumer<LivingIncomingDamageEvent> recordDamage = event -> {
            if (event.getEntity() == target && event.getSource().getDirectEntity() == bomb
                    && event.getSource().is(ShootingDamage.CHARGED_BOMB)) {
                damage.add(event.getOriginalAmount());
            }
        };
        NeoForge.EVENT_BUS.addListener(recordBlast);
        NeoForge.EVENT_BUS.addListener(recordDamage);
        try {
            bomb.tick();
        } finally {
            NeoForge.EVENT_BUS.unregister(recordBlast);
            NeoForge.EVENT_BUS.unregister(recordDamage);
        }
        helper.assertTrue(bomb.isRemoved() && centers.equals(List.of(feet)),
                "Chest-height bomb exploded at " + centers + " instead of " + feet + ", damage " + damage);
        helper.assertTrue(target.getHealth() < before && damage.size() == 2,
                "Expected both direct and blast damage on the zombie, got " + damage);
        expect(helper, damage.getFirst(), 14 * JojoModConfig.getCommonConfigInstance(false).standDamageMultiplier.get(),
                "charged bomb direct damage");
        expect(helper, damage.getLast(), blastDamage, "radius-one blast damage at the zombie's position");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS)
    public static void combatBubbleLeavesOverlappingZombie(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        scene.enableShooting();
        Zombie overlapping = scene.zombie(scene.home.add(0, 0, 3));
        Zombie next = scene.zombie(scene.home.add(0, 0, 5));
        float before = overlapping.getHealth();
        float nextBefore = next.getHealth();
        Vec3 muzzle = overlapping.getBoundingBox().getCenter();
        helper.assertTrue(Shooting.fire(scene.user, muzzle), "Could not fire from inside the zombie");
        CombatBubbleEntity bubble = scene.onlyBubble(SoftAndWetAddon.EXPLOSIVE_BUBBLE.get());
        bubble.tick();
        helper.assertTrue(!bubble.isRemoved() && bubble.getZ() > overlapping.getBoundingBox().maxZ
                && overlapping.getHealth() == before, "The zombie surrounding the muzzle intercepted the bubble");
        bubble.tick();
        helper.assertTrue(bubble.isRemoved() && next.getHealth() < nextBefore && overlapping.getHealth() == before,
                "The bubble did not hit the next zombie after leaving the overlapping one");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS)
    public static void goBeyondLockSkipsOverlappingZombie(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Zombie overlapping = scene.zombie(scene.home);
        scene.zombie(scene.home.add(0.45, 0, 2));
        Zombie unpickable = new Zombie(scene.level) {
            @Override public boolean isPickable() { return false; }
        };
        unpickable.setPos(scene.home.add(0, 0, 4));
        scene.add(unpickable);
        Zombie target = scene.zombie(scene.home.add(0, 0, 7));
        helper.assertTrue(overlapping.getBoundingBox().contains(scene.user.getEyePosition()),
                "The shooter's eyes must be inside the first zombie");
        helper.assertTrue(Shooting.goBeyondTarget(scene.user) == target,
                "Go Beyond must skip the overlapping, off-axis and unpickable zombies");
        float before = overlapping.getHealth();
        float targetBefore = target.getHealth();
        fly(scene.launchGoBeyond());
        helper.assertTrue(overlapping.getHealth() == before && target.getHealth() < targetBefore,
                "Go Beyond did not follow the lock to the first eligible zombie ahead");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, timeoutTicks = 100)
    public static void t15ClickHoldItemAndRetract(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        scene.user.setXRot(-90);
        scene.press(SKILL_KEY, "shooting_mode", "shooting_mode", InputMethod.CLICK);
        AbilityInput.keyRelease(SKILL_KEY, scene.user);
        helper.startSequence()
                .thenExecuteAfter(8, () -> {
                    helper.assertTrue(Shooting.isOn(scene.user), "Shooting mode did not turn on");
                    scene.press(ATTACK_KEY, "punch", "explosive_bubble", InputMethod.CLICK);
                    AbilityInput.keyRelease(ATTACK_KEY, scene.user);
                })
                .thenExecuteAfter(8, () -> {
                    helper.assertTrue(scene.explosiveShots().size() == 1, "A click did not fire exactly one bubble");
                    scene.press(ATTACK_KEY, "barrage", "rapid_fire", InputMethod.HOLD);
                })
                .thenExecuteAfter(20, () -> {
                    AbilityInput.keyRelease(ATTACK_KEY, scene.user);
                    helper.assertTrue(scene.explosiveShots().size() == 6, "A 20-tick hold did not add five bubbles");
                })
                .thenExecuteAfter(5, () -> {
                    scene.user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK, 3));
                    scene.press(HEAVY_KEY, "heavy_punch", "item_bubble", InputMethod.CLICK);
                    AbilityInput.keyRelease(HEAVY_KEY, scene.user);
                })
                .thenExecuteAfter(10, () -> {
                    CombatBubbleEntity bubble = scene.onlyBubble(SoftAndWetAddon.ITEM_BUBBLE.get());
                    helper.assertTrue(bubble.getCarriedItem().is(Items.STICK) && bubble.getCarriedItem().getCount() == 1
                            && scene.user.getMainHandItem().getCount() == 2, "Item bubble did not consume one held item");
                    expect(helper, bubble.getDeltaMovement().length(), 0.25, "item bubble flight speed");
                })
                .thenExecuteAfter(12, () -> scene.power.getPowerType().unsummon(scene.user, scene.power))
                .thenWaitUntil(() -> helper.assertTrue(!scene.power.isSummoned() && !Shooting.isOn(scene.user),
                        "Shooting mode stayed on after retracting the Stand"))
                .thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = NS)
    public static void shotsStartBeforeTheUserWithTheStandAside(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        scene.enableShooting();
        StandEntity stand = scene.power.getSummonedStandEntity();
        List<Vec3> starts = new ArrayList<>();
        List<Vec3> standsAt = new ArrayList<>();
        Consumer<EntityJoinLevelEvent> recordStart = event -> {
            if (event.getEntity() instanceof CombatBubbleEntity bubble && scene.user.getUUID().equals(bubble.ownerId())) {
                starts.add(bubble.position().subtract(scene.user.position()));
                standsAt.add(stand.position().subtract(scene.user.position()));
            }
        };
        scene.listen(recordStart);
        scene.press(ATTACK_KEY, "punch", "explosive_bubble", InputMethod.CLICK);
        AbilityInput.keyRelease(ATTACK_KEY, scene.user);
        helper.runAfterDelay(6, () -> {
            helper.assertTrue(starts.size() == 1, "A click did not fire exactly one bubble");
            // Looking to z+, the right hand is x-.
            expect(helper, standsAt.getFirst().distanceTo(new Vec3(-1.12, 0.2, 0.79)), 0, "Stand's distance from its place");
            expect(helper, starts.getFirst().distanceTo(new Vec3(0, 0.2 + stand.getEyeHeight(), 0.95)), 0,
                    "bubble's distance from its start");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = NS, timeoutTicks = 100)
    public static void standRestsFrontRightInShootingMode(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        scene.user.setXRot(-90);
        // Looking to z+, the right hand is x-.
        Vec3 frontRight = new Vec3(-1.12, 0.2, 0.79);
        Vec3 behind = new Vec3(-0.75, 0.2, -0.75);
        helper.startSequence()
                .thenExecuteAfter(2, () -> scene.expectStandAtRest(behind, "before shooting mode"))
                .thenExecute(() -> {
                    scene.press(SKILL_KEY, "shooting_mode", "shooting_mode", InputMethod.CLICK);
                    AbilityInput.keyRelease(SKILL_KEY, scene.user);
                })
                .thenExecuteAfter(3, () -> scene.expectStandInAMove(frontRight, "while shooting mode turns on"))
                .thenExecuteAfter(9, () -> {
                    scene.expectStandAtRest(frontRight, "in shooting mode without a shot");
                    scene.press(ATTACK_KEY, "punch", "explosive_bubble", InputMethod.CLICK);
                    AbilityInput.keyRelease(ATTACK_KEY, scene.user);
                })
                .thenExecuteAfter(8, () -> {
                    helper.assertTrue(scene.explosiveShots().size() == 1, "A click did not fire exactly one bubble");
                    scene.expectStandAtRest(frontRight, "after a shot");
                    scene.press(SKILL_KEY, "shooting_mode", "shooting_mode", InputMethod.CLICK);
                    AbilityInput.keyRelease(SKILL_KEY, scene.user);
                })
                .thenExecuteAfter(3, () -> scene.expectStandInAMove(frontRight, "while shooting mode turns off"))
                .thenExecuteAfter(9, () -> {
                    scene.expectStandAtRest(behind, "with shooting mode off again");
                    scene.enableShooting();
                })
                .thenExecuteAfter(3, () -> {
                    scene.expectStandAtRest(frontRight, "in shooting mode without a move of its own");
                    Shooting.close(scene.user);
                })
                .thenExecuteAfter(3, () -> scene.expectStandAtRest(behind, "after shooting mode ended by itself"))
                .thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = NS)
    public static void t15ChargedBombEntityAndBlockImpacts(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        scene.enableShooting();
        Pig target = scene.pig(scene.home.add(3, 0, 1));
        Vec3 approach = target.position().add(0, 0.5, -1);
        CombatBubbleEntity onEntity = scene.bomb(approach);
        BlockPos block = BlockPos.containing(approach.add(0, 0, -3));
        scene.level.setBlockAndUpdate(block, Blocks.GLASS.defaultBlockState());
        CombatBubbleEntity onBlock = scene.bomb(Vec3.atCenterOf(block).add(0, 0, -1));
        List<Explosion> blasts = new ArrayList<>();
        List<Float> damage = new ArrayList<>();
        Consumer<ExplosionEvent.Start> recordBlast = event -> {
            var blast = event.getExplosion();
            Entity source = blast.getDirectSourceEntity();
            if (source == onEntity || source == onBlock) {
                blasts.add(new Explosion(blast.radius(), blast.interactsWithBlocks(), blast.center()));
            }
        };
        Consumer<LivingIncomingDamageEvent> recordDamage = event -> {
            if (event.getEntity() == target && event.getSource().getDirectEntity() == onEntity
                    && event.getSource().is(ShootingDamage.CHARGED_BOMB)) {
                damage.add(event.getOriginalAmount());
            }
        };
        NeoForge.EVENT_BUS.addListener(recordBlast);
        NeoForge.EVENT_BUS.addListener(recordDamage);
        try {
            onEntity.tick();
            onBlock.tick();
            helper.assertTrue(onEntity.isRemoved() && onBlock.isRemoved() && blasts.size() == 2,
                    "Charged bombs did not explode on entity and block impacts");
            double multiplier = JojoModConfig.getCommonConfigInstance(false).standDamageMultiplier.get();
            helper.assertTrue(!damage.isEmpty(), "Charged bomb did not deal direct damage");
            expect(helper, damage.getFirst(), 14 * multiplier, "charged bomb direct damage");
            expect(helper, blasts.get(0).radius(), 1, "entity impact radius");
            expect(helper, blasts.get(1).radius(), 2, "block impact radius");
            helper.assertTrue(blasts.get(0).center().equals(onEntity.position())
                    && blasts.get(1).center().equals(onBlock.position()), "Explosions were displaced from the impacts");
            helper.assertTrue(blasts.stream().noneMatch(Explosion::breaksBlocks)
                    && scene.level.getBlockState(block).is(Blocks.GLASS), "A charged bomb could break blocks");
        } finally {
            NeoForge.EVENT_BUS.unregister(recordBlast);
            NeoForge.EVENT_BUS.unregister(recordDamage);
            scene.level.removeBlock(block, false);
        }
        helper.succeed();
    }

    private record Explosion(float radius, boolean breaksBlocks, Vec3 center) {}

    @GameTest(template = "empty", templateNamespace = NS)
    public static void t16SpinGainsDecaysAndItsShotsTireToo(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        scene.enableShooting();
        Pig target = scene.pig(scene.home.add(3, 0, 3));
        Vec3 approach = target.position().add(0, 0.5, -0.8);
        helper.assertTrue(Shooting.fire(scene.user, approach), "Could not fire the first spin-building shot");
        expect(helper, Shooting.state(scene.user).spin(), 0.07, "spin after firing");
        scene.onlyBubble(SoftAndWetAddon.EXPLOSIVE_BUBBLE.get()).tick();
        expect(helper, Shooting.state(scene.user).spin(), 0.11, "spin after a projectile hit");
        scene.advanceShooting(1);
        expect(helper, Shooting.state(scene.user).spin(), 0.1095, "spin after one quiet tick");
        scene.advanceShooting(3);
        for (int shot = 2; shot <= 10; shot++) {
            helper.assertTrue(Shooting.fire(scene.user, approach), "Spin-building shot " + shot + " failed");
            scene.onlyBubble(SoftAndWetAddon.EXPLOSIVE_BUBBLE.get()).tick();
            if (shot < 10) {
                scene.advanceShooting(4);
            }
        }
        helper.assertTrue(Shooting.state(scene.user).spinTicks() == 200, "Full spin did not start its 200-tick window");
        scene.advanceShooting(4);
        float strain = scene.strain();
        helper.assertTrue(Shooting.fire(scene.user, approach), "Could not fire during explosive spin");
        expect(helper, scene.onlyBubble(SoftAndWetAddon.EXPLOSIVE_BUBBLE.get()).getDeltaMovement().length(),
                1.2, "explosive spin projectile speed");
        expect(helper, scene.strain() - strain, 1250.0 / 30000, "strain of a shot during explosive spin");
        scene.advanceShooting(195);
        helper.assertTrue(Shooting.state(scene.user).spinTicks() == 1, "Explosive spin expired early");
        scene.advanceShooting(1);
        helper.assertTrue(Shooting.state(scene.user).spinTicks() == 0 && Shooting.state(scene.user).spin() == 0,
                "Explosive spin did not expire after 200 ticks");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "sw_beyond_calamity")
    public static void onlyGoBeyondCarriesBothCalamityTags(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        var id = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "interplay/beyond_calamity");
        var damageTag = TagKey.create(Registries.DAMAGE_TYPE, id);
        var entityTag = TagKey.create(Registries.ENTITY_TYPE, id);

        Pig nearby = scene.pig(scene.home.add(3, 0, 3));
        scene.enableShooting();
        helper.assertTrue(Shooting.fire(scene.user, nearby.position().add(0, 0.5, -0.8)), "Could not fire a bubble");
        CombatBubbleEntity ordinary = scene.onlyBubble(SoftAndWetAddon.EXPLOSIVE_BUBBLE.get());
        ordinary.tick();
        var plain = nearby.getLastDamageSource();
        helper.assertTrue(plain != null && plain.getDirectEntity() == ordinary && plain.getEntity() == scene.user
                        && !plain.is(damageTag) && !ordinary.getType().is(entityTag),
                "An ordinary bubble missed or bypassed calamity");

        Player target = scene.player(scene.home.add(0, 0, 7));
        GoBeyondEntity beyond = scene.launchGoBeyond();
        fly(beyond);
        var hit = target.getLastDamageSource();
        helper.assertTrue(hit != null && hit.getDirectEntity() == beyond && hit.getEntity() == scene.user
                        && hit.is(damageTag) && beyond.getType().is(entityTag),
                "A real Go Beyond hit lost its damage tag, entity tag or owner");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS)
    public static void t17GoBeyondCrossesWallsAndDefences(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Player target = scene.player(scene.home.add(0, 0, 7));
        target.setYRot(180);
        target.setYHeadRot(180);
        target.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
        target.startUsingItem(InteractionHand.OFF_HAND);
        for (int i = 0; i < 6; i++) {
            target.tick();
        }
        helper.assertTrue(target.isBlocking(), "Fixture did not raise the vanilla shield");
        StandPower targetPower = scene.summon(target);
        StandEntity guard = targetPower.getSummonedStandEntity();
        EntityActionType guardType = (EntityActionType) targetPower.getAbility("guard");
        var action = guardType.createActionObj();
        guardType.initActionFromConfig(action, scene.level, target, guard);
        action.phasesLength.put(ActionPhase.BUTTON_CHARGE, 0F);
        action.phasesLength.put(ActionPhase.WINDUP, 0F);
        action.phasesLength.put(ActionPhase.PERFORM, 80F);
        action.setStartingPhase();
        LivingComponentAction.getComponent(guard).setAction(action, target, SyncType.NO_SYNC);
        guard.moveTo(target.getX() + 1, target.getY(), target.getZ() - 0.5, 180, 0);
        guard.setYHeadRot(180);
        helper.assertTrue(guard.isStandBlocking() && guard.isFollowingUser(), "Fixture did not raise the Stand guard");
        BlockPos wall = BlockPos.containing(scene.user.getEyePosition().add(0, 0, 3));
        scene.level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        try {
            GoBeyondEntity projectile = scene.launchGoBeyond();
            var source = ShootingDamage.source(ShootingDamage.GO_BEYOND, projectile, scene.user);
            helper.assertTrue(source.is(DamageTypeTags.BYPASSES_SHIELD) && DefencePiercing.piercesGuard(source)
                    && !source.is(DamageTypeTags.BYPASSES_ARMOR), "Go Beyond has incorrect defence tags");
            float before = target.getHealth();
            fly(projectile);
            expect(helper, before - target.getHealth(), 24, "Go Beyond damage through the wall and guards");
            var bleeding = target.getEffect(ModStatusEffects.BLEEDING);
            helper.assertTrue(bleeding != null && bleeding.getAmplifier() == 1 && bleeding.getDuration() == 400,
                    "Go Beyond did not deal Bleeding II for 400 ticks");
            helper.assertTrue(projectile.isRemoved() && scene.level.getBlockState(wall).is(Blocks.STONE),
                    "Go Beyond did not pass intact through the wall");

            target.stopUsingItem();
            target.invulnerableTime = 0;
            target.setHealth(target.getMaxHealth());
            target.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
            target.detectEquipmentUpdates();
            helper.assertTrue(target.getArmorValue() > 0, "Fixture did not apply the chestplate's armor attribute");
            float armoredHealth = target.getHealth();
            fly(scene.launchGoBeyond());
            float armoredDamage = armoredHealth - target.getHealth();
            helper.assertTrue(armoredDamage > 0 && armoredDamage < 24,
                    "Go Beyond did " + armoredDamage + " damage against " + target.getArmorValue() + " armor");
        } finally {
            scene.level.removeBlock(wall, false);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "rotp_sw_t17_time_stop", timeoutTicks = 35)
    public static void t17GoBeyondNeedsSpinFreezesAndNullifies(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Player target = scene.player(scene.home.add(0, 0, 8));
        scene.enableShooting();
        helper.assertTrue(Shooting.goBeyondTarget(scene.user) == target, "Fixture target was outside the aim");
        helper.assertTrue(!Shooting.canGoBeyond(scene.user) && !Shooting.goBeyond(scene.user)
                && Shooting.goBeyondEntities(scene.user).isEmpty(), "Go Beyond launched without explosive spin");
        GoBeyondEntity projectile = scene.launchGoBeyond();
        helper.assertTrue(Shooting.state(scene.user).spinTicks() == 0 && Shooting.state(scene.user).spin() == 0,
                "Go Beyond did not consume explosive spin");
        Vec3 before = projectile.position();
        int age = projectile.tickCount;
        float health = target.getHealth();
        var held = GameTestTimeStops.hold(helper, projectile.chunkPosition(), 1, 20);
        helper.startSequence()
                .thenExecuteAfter(5, () -> {
                    helper.assertTrue(held.isActive() && before.equals(projectile.position())
                            && projectile.tickCount == age, "Go Beyond advanced in stopped time");
                    held.release();
                })
                .thenExecuteAfter(4, () -> {
                    helper.assertTrue(!before.equals(projectile.position()) && projectile.tickCount > age,
                            "Go Beyond did not resume when time restarted");
                    Pig caster = scene.pig(scene.home.add(3, 0, 1));
                    StandNullificationEvent.post(caster, projectile.position(), 2, SoftAndWetAddon.id("test_nullifier"));
                    helper.assertTrue(projectile.isRemoved() && target.getHealth() == health,
                            "Nullification did not safely remove Go Beyond");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", templateNamespace = NS)
    public static void t18WaterShieldConsumesWaterAndCapturesProjectiles(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        scene.user.setItemInHand(InteractionHand.MAIN_HAND, PotionContents.createItemStack(Items.POTION, Potions.WATER));
        scene.user.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.WATER_BUCKET));
        scene.user.setRemainingFireTicks(40);
        StandEntity stand = scene.power.getSummonedStandEntity();
        stand.setRemainingFireTicks(40);
        stand.setPos(scene.home.add(2, 0, 0));
        helper.assertTrue(Shooting.waterShield(scene.user) == 40 && scene.user.getMainHandItem().is(Items.GLASS_BOTTLE)
                && scene.user.getOffhandItem().is(Items.WATER_BUCKET), "Water shield did not use the main-hand bottle first");
        helper.assertTrue(!scene.user.isOnFire() && !stand.isOnFire(), "Water shield did not put out the fires");
        helper.assertTrue(Shooting.waterShield(scene.user) == 400 && scene.user.getOffhandItem().is(Items.BUCKET),
                "Water shield did not leave the empty bucket in the offhand");

        Arrow first = scene.arrow();
        CombatBubbleEntity oldest = scene.capture(first);
        scene.capture(new ThrownTrident(scene.level, 0, 0, 0, new ItemStack(Items.TRIDENT)));
        scene.capture(new Snowball(scene.level, 0, 0, 0));
        ThrownPotion potion = new ThrownPotion(scene.level, 0, 0, 0);
        potion.setItem(PotionContents.createItemStack(Items.SPLASH_POTION, Potions.WATER));
        scene.capture(potion);
        scene.capture(scene.arrow());
        scene.capture(scene.arrow());
        CombatBubbleEntity last = scene.capture(scene.arrow());
        helper.assertTrue(oldest.isRemoved() && Shooting.bubbles(scene.user).size() == 6,
                "The seventh capture did not replace the oldest bubble");

        last.pop(scene.user);
        var arrows = scene.level.getEntitiesOfClass(Arrow.class, new AABB(scene.home, scene.home).inflate(4),
                arrow -> arrow.getOwner() == scene.user);
        scene.entities.addAll(arrows);
        helper.assertTrue(last.isRemoved() && arrows.size() == 1, "Popping the captured arrow did not fire it back");
        Arrow returned = arrows.getFirst();
        helper.assertTrue(returned.pickup == AbstractArrow.Pickup.DISALLOWED,
                "A non-pickable arrow became a pickable arrow after rethrow");
        expect(helper, returned.getDeltaMovement().length(), 1.5, "returned arrow speed");

        Pig thrower = scene.pig(scene.home.add(3, 0, -2));
        ThrownBlockEntity standShot = new ThrownBlockEntity(scene.level, thrower, new ItemStack(Items.COBBLESTONE));
        float before = scene.user.getHealth();
        scene.incoming(standShot);
        helper.assertTrue(scene.user.getHealth() < before && Shooting.bubbles(scene.user).size() == 5,
                "Water shield intercepted a core Stand projectile");
        helper.succeed();
    }

    @SubscribeEvent
    public static void registerStandProofFixture(RegisterEvent event) {
        if (Boolean.getBoolean("neoforge.gameTestServer")) {
            event.register(Registries.ITEM, items -> items.register(PROOF_TEST_ITEM, new Item(new Item.Properties())));
        }
    }

    @GameTest(template = "empty", templateNamespace = NS)
    public static void standProofHeldItemCannotBecomeShootingBubble(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        scene.enableShooting();
        Item fixture = proofTestItem(helper);
        Runnable restoreTags = bindStandProof(fixture);
        try {
            scene.user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK, 3));
            helper.assertTrue(Shooting.canItemBubble(scene.user)
                    && Shooting.itemBubble(scene.user, scene.user.getEyePosition())
                    && scene.user.getMainHandItem().getCount() == 2, "Ordinary item shot did not consume one stick");
            scene.onlyBubble(SoftAndWetAddon.ITEM_BUBBLE.get()).discard();
            float strain = scene.strain();

            ItemStack proof = namedProofStack(fixture, 3);
            helper.assertTrue(proof.is(STAND_PROOF), "Held item fixture is missing stand_proof");
            scene.user.setItemInHand(InteractionHand.MAIN_HAND, proof.copy());
            boolean eligible = Shooting.canItemBubble(scene.user);
            boolean fired = Shooting.itemBubble(scene.user, scene.user.getEyePosition());
            helper.assertTrue(!eligible && !fired && ItemStack.matches(proof, scene.user.getMainHandItem())
                    && Shooting.bubbles(scene.user).isEmpty() && scene.strain() == strain,
                    "Shooting accepted a stand_proof held item");
        } finally {
            restoreTags.run();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS)
    public static void standProofCarriedItemCannotLaunchOnPop(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Item fixture = proofTestItem(helper);
        Runnable restoreTags = bindStandProof(fixture);
        try {
            CombatBubbleEntity ordinary = preloadedBubble(scene, new ItemStack(Items.STICK));
            ordinary.pop(scene.user);
            helper.assertTrue(ordinary.isReleasedShot() && ordinary.getDeltaMovement().lengthSqr() > 0,
                    "Ordinary preloaded item did not launch");

            ItemStack proof = namedProofStack(fixture, 1);
            CombatBubbleEntity protectedBubble = preloadedBubble(scene, proof);
            helper.assertTrue(protectedBubble.getCarriedItem().is(STAND_PROOF), "Carried item fixture is missing stand_proof");
            protectedBubble.pop(scene.user);
            helper.assertTrue(protectedBubble.isPopCandidate() && !protectedBubble.isReleasedShot()
                    && protectedBubble.getDeltaMovement().equals(Vec3.ZERO)
                    && ItemStack.matches(proof, protectedBubble.getCarriedItem()),
                    "Popping a bubble launched its stand_proof carried item");

            protectedBubble.recall(scene.user);
            protectedBubble.tick();
            helper.assertTrue(protectedBubble.isRemoved() && scene.user.getInventory().countItem(fixture) == 1,
                    "Recall did not return the protected stack");
        } finally {
            restoreTags.run();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS)
    public static void standProofCarriedBlockCannotBecomeThrownBlock(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        Runnable restoreTags = bindStandProof(Items.COBBLESTONE);
        try {
            CombatBubbleEntity ordinary = preloadedBubble(scene, new ItemStack(Items.DIRT));
            ordinary.pop(scene.user);
            AABB range = new AABB(scene.home, scene.home).inflate(4);
            var ordinaryThrows = scene.level.getEntitiesOfClass(ThrownBlockEntity.class, range,
                    entity -> entity.getOwner() == scene.user);
            scene.entities.addAll(ordinaryThrows);
            helper.assertTrue(ordinary.isRemoved() && ordinaryThrows.size() == 1,
                    "Ordinary preloaded block did not become a thrown block");

            ItemStack proof = new ItemStack(Items.COBBLESTONE);
            CombatBubbleEntity protectedBubble = preloadedBubble(scene, proof);
            helper.assertTrue(proof.is(STAND_PROOF), "Block item fixture is missing stand_proof");
            protectedBubble.pop(scene.user);
            var throwsAfterPop = scene.level.getEntitiesOfClass(ThrownBlockEntity.class, range,
                    entity -> entity.getOwner() == scene.user);
            scene.entities.addAll(throwsAfterPop);
            helper.assertTrue(protectedBubble.isPopCandidate() && ItemStack.matches(proof, protectedBubble.getCarriedItem())
                    && throwsAfterPop.size() == 1 && throwsAfterPop.getFirst() == ordinaryThrows.getFirst(),
                    "Popping a bubble converted its stand_proof item to a thrown block");
        } finally {
            restoreTags.run();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS)
    public static void standProofWaterSourcesCannotBeConsumed(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ItemStack bottle = PotionContents.createItemStack(Items.POTION, Potions.WATER);
        ItemStack bucket = new ItemStack(Items.WATER_BUCKET);
        scene.user.setItemInHand(InteractionHand.MAIN_HAND, bottle.copy());
        scene.user.getInventory().setItem(1, bucket.copy());
        Runnable restoreTags = bindStandProof(Items.POTION, Items.WATER_BUCKET);
        try {
            helper.assertTrue(bottle.is(STAND_PROOF) && bucket.is(STAND_PROOF),
                    "Water source fixtures are missing stand_proof");
            int advertised = Shooting.waterShieldCooldown(scene.user);
            int actual = Shooting.waterShield(scene.user);
            helper.assertTrue(advertised == 0 && actual == 0
                    && ItemStack.matches(bottle, scene.user.getMainHandItem())
                    && ItemStack.matches(bucket, scene.user.getInventory().getItem(1)),
                    "Water shield accepted a stand_proof water source");
        } finally {
            restoreTags.run();
        }

        helper.assertTrue(Shooting.waterShieldCooldown(scene.user) == 40 && Shooting.waterShield(scene.user) == 40
                && scene.user.getMainHandItem().is(Items.GLASS_BOTTLE)
                && ItemStack.matches(bucket, scene.user.getInventory().getItem(1)),
                "Ordinary water bottle did not take priority over the hotbar bucket");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS)
    public static void standProofWaterContainersCannotBeCreated(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ItemStack bottle = PotionContents.createItemStack(Items.POTION, Potions.WATER).copyWithCount(2);
        ItemStack bucket = new ItemStack(Items.WATER_BUCKET);
        scene.user.setItemInHand(InteractionHand.MAIN_HAND, bottle.copy());
        scene.user.getInventory().setItem(1, bucket.copy());
        Runnable restoreTags = bindStandProof(Items.GLASS_BOTTLE, Items.BUCKET);
        try {
            helper.assertTrue(new ItemStack(Items.GLASS_BOTTLE).is(STAND_PROOF)
                    && new ItemStack(Items.BUCKET).is(STAND_PROOF)
                    && !bottle.is(STAND_PROOF) && !bucket.is(STAND_PROOF),
                    "Water replacement fixtures must tag the outputs only");
            int advertised = Shooting.waterShieldCooldown(scene.user);
            int actual = Shooting.waterShield(scene.user);
            helper.assertTrue(advertised == 0 && actual == 0
                    && ItemStack.matches(bottle, scene.user.getMainHandItem())
                    && ItemStack.matches(bucket, scene.user.getInventory().getItem(1))
                    && scene.user.getInventory().countItem(Items.GLASS_BOTTLE) == 0,
                    "Water shield accepted a source that creates a stand_proof container");
        } finally {
            restoreTags.run();
        }

        restoreTags = bindStandProof(Items.GLASS_BOTTLE);
        try {
            helper.assertTrue(Shooting.waterShieldCooldown(scene.user) == 400 && Shooting.waterShield(scene.user) == 400
                    && ItemStack.matches(bottle, scene.user.getMainHandItem())
                    && scene.user.getInventory().getItem(1).is(Items.BUCKET),
                    "Water shield did not skip the blocked bottle and use the ordinary hotbar bucket");
        } finally {
            restoreTags.run();
        }
        helper.succeed();
    }

    private static CombatBubbleEntity preloadedBubble(Scene scene, ItemStack stack) {
        CombatBubbleEntity bubble = new CombatBubbleEntity(SoftAndWetAddon.ITEM_BUBBLE.get(), scene.level);
        bubble.initialize(scene.user, scene.user.getEyePosition());
        bubble.contain(stack);
        scene.add(bubble);
        return bubble;
    }

    private static Item proofTestItem(GameTestHelper helper) {
        Item fixture = BuiltInRegistries.ITEM.get(PROOF_TEST_ITEM);
        helper.assertTrue(fixture != Items.AIR, "Stand proof test item was not registered");
        return fixture;
    }

    private static ItemStack namedProofStack(Item fixture, int count) {
        ItemStack stack = new ItemStack(fixture, count);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Protected fixture"));
        return stack;
    }

    private static Runnable bindStandProof(Item... items) {
        Map<TagKey<Item>, List<Holder<Item>>> original = new IdentityHashMap<>();
        BuiltInRegistries.ITEM.getTags().forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
        original.putIfAbsent(STAND_PROOF, List.of());
        Map<TagKey<Item>, List<Holder<Item>>> testTags = new IdentityHashMap<>(original);
        List<Holder<Item>> testItems = new ArrayList<>(original.get(STAND_PROOF));
        for (Item item : items) {
            Holder<Item> holder = item.builtInRegistryHolder();
            if (!testItems.contains(holder)) {
                testItems.add(holder);
            }
        }
        testTags.put(STAND_PROOF, testItems);
        BuiltInRegistries.ITEM.bindTags(testTags);
        return () -> BuiltInRegistries.ITEM.bindTags(original);
    }

    private static void fly(GoBeyondEntity projectile) {
        while (!projectile.isRemoved() && projectile.tickCount < 30) {
            projectile.tickCount++;
            projectile.tick();
        }
    }

    private static void expect(GameTestHelper helper, double actual, double expected, String what) {
        helper.assertTrue(Math.abs(actual - expected) < 0.0001, what + " was " + actual + ", expected " + expected);
    }

    private static final class Scene implements GameTestListener {
        final GameTestHelper helper;
        final ServerLevel level;
        final Vec3 home;
        final List<Entity> entities = new ArrayList<>();
        final List<Player> users = new ArrayList<>();
        final List<Consumer<?>> listeners = new ArrayList<>();
        final Player user;
        final StandPower power;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            home = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
            helper.testInfo.addListener(this);
            user = player(home);
            power = summon(user);
        }

        Player player(Vec3 at) {
            Player player = new Player(level, BlockPos.ZERO, 0, new GameProfile(UUID.randomUUID(), "sw_test")) {
                @Override public boolean isSpectator() { return false; }
                @Override public boolean isCreative() { return false; }
            };
            player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
            player.setHealth(100);
            player.setNoGravity(true);
            player.moveTo(at.x, at.y, at.z, 0, 0);
            add(player);
            users.add(player);
            return player;
        }

        StandPower summon(Player player) {
            StandPower standPower = PowerClass.STAND.attachGet(player);
            standPower.setStand(SoftAndWetAddon.SOFT_AND_WET.get());
            standPower.setResolveLevel(4);
            standPower.setStamina(standPower.getMaxStamina());
            helper.assertTrue(standPower.getPowerType().summon(player, standPower), "Fixture did not summon Soft & Wet");
            standPower.getSummonedStandEntity().summonLockTicks = 0;
            return standPower;
        }

        void add(Entity entity) {
            helper.assertTrue(level.addFreshEntity(entity), "Could not add test entity " + entity);
            entities.add(entity);
        }

        /** For a listener that has to outlast the tick. It goes with the scene, however the test ends. */
        void listen(Consumer<EntityJoinLevelEvent> listener) {
            NeoForge.EVENT_BUS.addListener(listener);
            listeners.add(listener);
        }

        net.minecraft.world.entity.boss.enderdragon.EnderDragon dragonOffAxis() {
            var dragon = EntityType.ENDER_DRAGON.create(level);
            dragon.setPos(home.add(10, 0, 5));
            add(dragon);
            for (var part : dragon.getSubEntities()) {
                part.setPos(dragon.position());
            }
            return dragon;
        }

        Zombie zombie(Vec3 at) {
            Zombie zombie = EntityType.ZOMBIE.create(level);
            zombie.setPos(at);
            zombie.setNoGravity(true);
            add(zombie);
            return zombie;
        }

        Pig pig(Vec3 at) {
            Pig pig = EntityType.PIG.create(level);
            pig.setPos(at);
            pig.setNoGravity(true);
            pig.setPersistenceRequired();
            pig.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
            pig.setHealth(100);
            add(pig);
            return pig;
        }

        void press(short key, String baseName, String expectedName, InputMethod method) {
            Ability base = power.getAbility(baseName);
            var selected = power.updateAvailableMoves().getContextVariationContainer(base);
            helper.assertTrue(selected != null && selected.ability.name().equals(expectedName)
                    && AbilityInput.withConditionCheck(selected, user, method), "Could not select " + expectedName);
            BufferingState state = BufferingState.clickOnly();
            AbilityInput.keyPress(key, selected.ability, user, null, method, 0, state, base.getAbilityId());
            helper.assertTrue(state.isActionSuccess, "Could not start " + expectedName);
        }

        void enableShooting() {
            helper.assertTrue(Shooting.toggle(user), "Could not turn on shooting mode");
        }

        void expectStandAtRest(Vec3 place, String when) {
            helper.assertTrue(power.getSummonedStandEntity().getCurStandAction() == null,
                    "The Stand was not at rest " + when);
            expectStandAt(place, when);
        }

        void expectStandInAMove(Vec3 place, String when) {
            helper.assertTrue(power.getSummonedStandEntity().getCurStandAction() != null,
                    "The Stand had no move " + when);
            expectStandAt(place, when);
        }

        private void expectStandAt(Vec3 place, String when) {
            Vec3 at = power.getSummonedStandEntity().position().subtract(user.position());
            expect(helper, at.distanceTo(place), 0, "Stand's distance from its place " + when + " (it is at " + at + ")");
        }

        float strain() {
            return Shooting.state(user).strain();
        }

        void advanceShooting(int ticks) {
            for (int i = 0; i < ticks; i++) {
                user.tickCount++;
                Shooting.tick(user);
            }
        }

        List<CombatBubbleEntity> explosiveShots() {
            return Shooting.bubbles(user).stream().filter(CombatBubbleEntity::isExplosive).toList();
        }

        CombatBubbleEntity onlyBubble(EntityType<?> type) {
            var matches = Shooting.bubbles(user).stream().filter(bubble -> bubble.getType() == type).toList();
            helper.assertTrue(matches.size() == 1, "Expected one " + type + " bubble but saw " + matches.size());
            return matches.getFirst();
        }

        CombatBubbleEntity bomb(Vec3 launch) {
            helper.assertTrue(Shooting.chargedBomb(user, launch), "Could not launch charged bomb");
            var bomb = Shooting.bubbles(user).stream()
                    .filter(bubble -> bubble.getType() == SoftAndWetAddon.CHARGED_BOMB_BUBBLE.get())
                    .filter(bubble -> bubble.position().equals(launch)).findFirst().orElseThrow();
            bomb.setDeltaMovement(0, 0, 1.25);
            return bomb;
        }

        GoBeyondEntity launchGoBeyond() {
            if (!Shooting.isOn(user)) {
                enableShooting();
            }
            for (int hits = 0; hits < 25; hits++) {
                Shooting.hit(user);
            }
            helper.assertTrue(Shooting.canGoBeyond(user) && Shooting.goBeyond(user), "Could not launch Go Beyond");
            return Shooting.goBeyondEntities(user).getFirst();
        }

        Arrow arrow() {
            Arrow arrow = new Arrow(level, 0, 0, 0, new ItemStack(Items.ARROW), null);
            arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
            return arrow;
        }

        CombatBubbleEntity capture(Projectile projectile) {
            var before = Shooting.bubbles(user);
            incoming(projectile);
            helper.assertTrue(projectile.isRemoved(), "Shield did not capture " + projectile.getType());
            return Shooting.bubbles(user).stream().filter(bubble -> !before.contains(bubble)).findFirst().orElseThrow();
        }

        void incoming(Projectile projectile) {
            projectile.setPos(user.getEyePosition().add(0, -0.3, -1));
            projectile.shoot(0, 0, 1, 1.25F, 0);
            projectile.setNoGravity(true);
            add(projectile);
            projectile.tick();
        }

        private void close() {
            listeners.forEach(NeoForge.EVENT_BUS::unregister);
            for (Player player : users) {
                var standPower = StandPower.get(player);
                if (standPower != null && standPower.isSummoned()) {
                    standPower.getPowerType().forceUnsummon(player, standPower);
                }
                Shooting.bubbles(level, player.getUUID()).forEach(Entity::discard);
                Shooting.goBeyondEntities(level, player.getUUID()).forEach(Entity::discard);
            }
            entities.forEach(Entity::discard);
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { close(); }
    }
}
