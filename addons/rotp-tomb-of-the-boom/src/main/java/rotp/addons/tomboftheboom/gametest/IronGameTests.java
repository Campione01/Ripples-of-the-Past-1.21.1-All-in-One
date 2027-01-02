package rotp.addons.tomboftheboom.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tomboftheboom.Blood;
import rotp.addons.tomboftheboom.Iron;
import rotp.addons.tomboftheboom.Magnetism;
import rotp.addons.tomboftheboom.TombOfTheBoomAddon;
import rotp.addons.tomboftheboom.TombStandEntity;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.customobjects.entity_projectile.TommyGunBulletEntity;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(TombOfTheBoomAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class IronGameTests {
    private static final String MOD = TombOfTheBoomAddon.MOD_ID;

    private IronGameTests() {}

    private static boolean closeTo(double actual, double expected) {
        return Math.abs(actual - expected) < 1.0E-4;
    }

    private static EntityActionInstance hold(Scene s, String move) {
        var type = (EntityActionType) s.power.getAbility(move);
        var action = type.createActionObj();
        type.initActionFromConfig(action, s.level, s.user, s.stand);
        action.setStartingPhase();
        LivingComponentAction.getComponent(s.stand).setAction(action, s.user, SyncType.NO_SYNC);
        return action;
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = "tomb_shortcut", timeoutTicks = 40)
    public static void offhandMoveHoldsAndReleases(GameTestHelper helper) {
        Scene s = new Scene(helper);
        ItemStack pick = new ItemStack(Items.IRON_PICKAXE);
        s.user.setItemSlot(EquipmentSlot.OFFHAND, pick);
        var action = hold(s, "absorb_iron_from_item");
        helper.runAfterDelay(4, () -> {
            helper.assertTrue(pick.getDamageValue() >= 2 && s.power.getStamina() >= 24.7,
                    "Holding the move did not draw iron from the offhand");
            action.onButtonStopHold();
            int after = pick.getDamageValue();
            helper.runAfterDelay(10, () -> {
                helper.assertTrue(pick.getDamageValue() == after, "The released move kept consuming durability");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = "tomb_left_click", timeoutTicks = 40)
    public static void leftClickDrawsTheAimedCowBeforeTheOffhand(GameTestHelper helper) {
        Scene s = new Scene(helper);
        var bind = s.power.getPowerType().makeDefaultControlSchemeTemplate().defaultGroup.separateBinds.get("absorb_iron");
        helper.assertTrue(bind != null && bind.getFirst() == InputMethod.HOLD && bind.getSecond() == InputKey.LMB,
                "Absorb Iron must stay on the held left click");
        s.user.setYRot(-90);
        s.user.setXRot(30);
        var cow = s.mob(EntityType.COW, 1.5);
        float health = cow.getHealth();
        ItemStack pick = new ItemStack(Items.IRON_PICKAXE);
        s.user.setItemSlot(EquipmentSlot.OFFHAND, pick);
        var action = hold(s, "absorb_iron");
        helper.runAfterDelay(4, () -> {
            helper.assertTrue(pick.getDamageValue() == 0 && cow.getHealth() < health,
                    "The metal in the offhand was drawn while a cow was aimed at");
            cow.discard();
            helper.runAfterDelay(4, () -> {
                helper.assertTrue(pick.getDamageValue() >= 2, "With no being aimed at the same hold must draw the offhand");
                action.onButtonStopHold();
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = "tomb_offhand", timeoutTicks = 40)
    public static void theOffhandWearsToolsDownToTheirLastPoint(GameTestHelper helper) {
        Scene s = new Scene(helper);
        ItemStack ingots = new ItemStack(Items.IRON_INGOT, 3);
        s.user.setItemSlot(EquipmentSlot.OFFHAND, ingots);
        helper.assertTrue(Iron.absorb(s.user, null, null, 0) && ingots.getCount() == 3
                && closeTo(s.power.getStamina(), 22.4), "Offhand ingots must yield iron and stay");
        ItemStack pick = new ItemStack(Items.IRON_PICKAXE);
        s.user.setItemSlot(EquipmentSlot.OFFHAND, pick);
        helper.assertTrue(Iron.absorb(s.user, null, null, 1) && pick.getDamageValue() == 1
                && closeTo(s.power.getStamina(), 24.8), "One durability and 2.4 per tick");
        helper.assertTrue(Iron.absorb(s.user, null, null, 2) && pick.getDamageValue() == 2
                && closeTo(s.power.getStamina(), 27.2), "Absorption skipped a held tick");
        int last = pick.getMaxDamage() - 1;
        pick.setDamageValue(last - 1);
        helper.assertTrue(Iron.absorb(s.user, null, null, 3) && pick.getDamageValue() == last,
                "The offhand tool still had a point to give");
        float stamina = s.power.getStamina();
        helper.assertTrue(!Iron.absorb(s.user, null, null, 4) && s.user.getOffhandItem() == pick
                && pick.getDamageValue() == last && s.power.getStamina() == stamina,
                "The last point of durability was drawn");
        pick.setDamageValue(2);
        s.power.setStamina(s.power.getMaxStamina());
        helper.assertTrue(!Iron.absorb(s.user, null, null, 5) && pick.getDamageValue() == 2,
                "Full stamina must spare the offhand tool");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = "tomb_terrain", timeoutTicks = 40)
    public static void terrainSuppliesIronWithoutMining(GameTestHelper helper) {
        Scene s = new Scene(helper);
        BlockPos block = helper.absolutePos(new BlockPos(10, 4, 12));
        var before = s.level.getBlockState(block);
        helper.assertTrue(before.isAir(), "Expected an empty test block");
        try {
            s.level.setBlockAndUpdate(block, Blocks.STONE.defaultBlockState());
            helper.assertTrue(!Iron.absorb(s.user, null, block, 0) && s.power.getStamina() == 20,
                    "Ordinary stone cannot supply iron");
            s.level.setBlockAndUpdate(block, Blocks.IRON_BLOCK.defaultBlockState());
            helper.assertTrue(Iron.absorb(s.user, null, block, 1) && closeTo(s.power.getStamina(), 22.875)
                    && s.level.getBlockState(block).is(Blocks.IRON_BLOCK), "Iron must be extracted without mining");
            for (var material : List.of(Blocks.SAND, Blocks.RED_SAND, Blocks.GRAVEL, Blocks.SANDSTONE,
                    Blocks.RED_SANDSTONE, Blocks.TERRACOTTA)) {
                s.level.setBlockAndUpdate(block, material.defaultBlockState());
                float start = s.power.getStamina();
                helper.assertTrue(Iron.absorb(s.user, null, block, 2)
                        && closeTo(s.power.getStamina() - start, 1.5 * 1.15)
                        && s.level.getBlockState(block).is(material), "Wrong terrain yield for " + material);
            }
            float stamina = s.power.getStamina();
            s.power.setStamina(s.power.getMaxStamina());
            helper.assertTrue(!Iron.absorb(s.user, null, block, 3), "Full stamina still drew iron from terrain");
            s.power.setStamina(stamina);
            float previous = s.power.getStamina();
            s.user.setPos(s.user.position().add(8, 0, 0));
            helper.assertTrue(!Iron.absorb(s.user, null, block, 20) && s.power.getStamina() == previous,
                    "A remote block cannot supply iron");
        }
        finally {
            s.level.setBlockAndUpdate(block, before);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = "tomb_blood_iron", timeoutTicks = 40)
    public static void bloodDrainCreditsTheUserAndRespectsRefusal(GameTestHelper helper) {
        Scene s = new Scene(helper);
        var cow = s.mob(EntityType.COW, 8);
        float health = cow.getHealth();
        helper.assertTrue(!Iron.absorb(s.user, cow, null, 0) && !Iron.absorb(s.user, s.user, null, 0),
                "Cannot drain self or a distant victim");
        cow.setPos(s.user.position().add(2, 0, 0));
        cow.setInvulnerable(true);
        helper.assertTrue(!Iron.absorb(s.user, cow, null, 10) && s.power.getStamina() == 20,
                "A refused hit must not yield stamina");
        cow.setInvulnerable(false);
        helper.assertTrue(Iron.absorb(s.user, cow, null, 20) && cow.getHealth() == health - 2
                && s.power.getStamina() == 24.5F, "Blood iron must drain two health and return 4.5 stamina");
        helper.assertTrue(cow.invulnerableTime > 10 && !Iron.absorb(s.user, cow, null, 21)
                && cow.getHealth() == health - 2 && s.power.getStamina() == 24.5F,
                "A rejected repeat during the drain's own hurt cooldown must not restore stamina");
        var damage = cow.getLastDamageSource();
        helper.assertTrue(damage != null && damage.is(Iron.ABSORB) && damage.getEntity() == s.user
                && damage.getDirectEntity() == s.stand && damage.is(DamageTypeTags.NO_KNOCKBACK)
                && damage.is(DamageTypeTags.BYPASSES_SHIELD) && damage.is(DamageTypeTags.PANIC_CAUSES),
                "Absorption must keep its damage type, tag behavior, direct Stand and responsible user");
        var resistant = s.mob(EntityType.COW, -2);
        resistant.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 40, 4));
        helper.assertTrue(!Iron.absorb(s.user, resistant, null, 22) && resistant.getHealth() == health
                && s.power.getStamina() == 24.5F, "A fully resisted drain must not restore stamina");
        helper.runAfterDelay(12, () -> {
            float before = s.power.getStamina();
            helper.assertTrue(Iron.absorb(s.user, cow, null, 32) && cow.getHealth() == health - 4
                    && closeTo(s.power.getStamina() - before, 4.5), "The next damaging hit must pay again");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = "tomb_armor_iron", timeoutTicks = 40)
    public static void equipmentAndIronBodiesSupplyBloodlessTargets(GameTestHelper helper) {
        Scene s = new Scene(helper);
        var skeleton = s.mob(EntityType.SKELETON, 2);
        skeleton.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        helper.assertTrue(!Iron.armored(skeleton) && !Iron.absorb(s.user, skeleton, null, 0),
                "Leather and bare bones do not supply iron");
        skeleton.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        skeleton.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        skeleton.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.CHAINMAIL_BOOTS));
        skeleton.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.NETHERITE_LEGGINGS));
        skeleton.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        helper.assertTrue(Iron.armorPieces(skeleton) == 4, "Each metal armor piece must count exactly once");
        float health = skeleton.getHealth();
        helper.assertTrue(Iron.armored(skeleton) && Iron.absorb(s.user, skeleton, null, 10)
                && skeleton.getHealth() < health && s.power.getStamina() == 24.5F, "Metal armor must allow iron drain");
        var golem = s.mob(EntityType.IRON_GOLEM, -2);
        health = golem.getHealth();
        helper.assertTrue(Iron.armored(golem) && Iron.armorPieces(golem) == 0 && Iron.absorb(s.user, golem, null, 20)
                && golem.getHealth() < health && s.power.getStamina() == 29, "Iron bodies must supply iron without armor");
        var hit = golem.getLastDamageSource();
        helper.assertTrue(hit != null && hit.getLocalizedDeathMessage(golem).getContents() instanceof TranslatableContents text
                && text.getKey().equals("death.attack." + MOD + ".absorb"), "Iron bodies need the generic iron drain message");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = "tomb_metals", timeoutTicks = 40)
    public static void projectilesUseTheirRealMaterials(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        helper.assertTrue(Iron.metal(new ItemStack(Items.IRON_NUGGET)) && Iron.metal(new ItemStack(Items.ANVIL))
                && !Iron.metal(new ItemStack(Items.SAND)) && !Iron.metal(new ItemStack(Items.STICK)),
                "Natural sand can supply iron without magnetizing loose sand items");
        helper.assertTrue(Iron.metal(new Arrow(EntityType.ARROW, level))
                && Iron.metal(new ThrownTrident(EntityType.TRIDENT, level))
                && Iron.metal(new TommyGunBulletEntity(ModEntityTypes.TOMMY_GUN_BULLET.get(), level))
                && !Iron.metal(new Snowball(EntityType.SNOWBALL, level)), "Arrows, tridents and bullets only");
        for (String path : List.of("steel_ball", "wrecking_ball", "stone_sphere")) {
            var spinItem = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("rotp_spin", path));
            helper.assertTrue(!Boolean.getBoolean(MOD + ".requireSpin") || spinItem.isPresent(),
                    "Missing Spin item for the material test: " + path);
            spinItem.ifPresent(item -> {
                var carrier = new Arrow(level, 0, 0, 0, new ItemStack(item), null);
                helper.assertTrue(Iron.metal(carrier) == !path.equals("stone_sphere"), "Material check failed for " + path);
            });
        }
        var nailType = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath("rotp_t", "nail"));
        helper.assertTrue(!Boolean.getBoolean(MOD + ".requireTusk") || nailType.isPresent(),
                "Missing Tusk nail for the material test");
        nailType.ifPresent(type -> helper.assertTrue(type.create(level) instanceof Projectile nail && !Iron.metal(nail),
                "Tusk's biological nail must pass through"));
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = "tomb_iron_guard", timeoutTicks = 60)
    public static void guardSlowsIncomingMetalOnlyAndGrindsOnTickTen(GameTestHelper helper) {
        Scene s = new Scene(helper);
        helper.runAfterDelay(3, () -> {
            Vec3 center = s.stand.getBoundingBox().getCenter();
            double range = s.stand.getEffectiveRange() * 0.5;
            helper.assertTrue(range > 2, "Guard requires a manifested Stand with its full range");
            Arrow incoming = s.arrow(center.add(2.5, 0, 0), -2);
            Arrow departing = s.arrow(center.add(2, 0, 0), 2);
            Arrow slow = s.arrow(center.add(2, 0, 0), -0.19);
            Arrow distant = s.arrow(center.add(range + 0.2, 0, 0), -2);
            Arrow own = s.arrow(center.add(2, 0, 0), -2);
            own.setOwner(s.user);
            Snowball snow = new Snowball(EntityType.SNOWBALL, s.level);
            snow.setPos(center.add(2, 0, 0));
            snow.setDeltaMovement(-2, 0, 0);
            s.add(snow);
            float stamina = s.power.getStamina();
            Iron.grind(s.user);
            Iron.grind(s.user);
            helper.assertTrue(Math.abs(incoming.getDeltaMovement().x + 0.31) < 1.0E-6
                    && Math.abs(s.power.getStamina() - stamina - 3) < 1.0E-4, "One slowdown and one recovery per tick");
            helper.assertTrue(departing.getDeltaMovement().x == 2 && distant.getDeltaMovement().x == -2
                    && slow.getDeltaMovement().x == -0.19
                    && own.getDeltaMovement().x == -2 && snow.getDeltaMovement().x == -2,
                    "Outgoing, distant, owned and nonmetal shots must pass through");
            departing.discard();
            slow.discard();
            distant.discard();
            own.discard();
            snow.discard();
            s.stand.setDisassembly(true);
            helper.runAfterDelay(8, () -> {
                helper.assertTrue(incoming.isAlive() && incoming.getY() < center.y
                                && incoming.getY() > center.y - 0.5 && Math.abs(incoming.getDeltaMovement().x) < 0.001,
                        "Nine guard ticks must keep the falling arrow in flight at low speed");
                helper.runAfterDelay(1, () -> {
                    helper.assertTrue(incoming.isRemoved(), "Ten guard ticks must destroy the arrow");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = "tomb_iron_affinity", timeoutTicks = 40)
    public static void terrainAffinityHasAnEightBlockRadius(GameTestHelper helper) {
        Scene s = new Scene(helper);
        s.user.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.IRON_INGOT));
        BlockPos sand = s.user.blockPosition().offset(9, 0, 0);
        var before = s.level.getBlockState(sand);
        try {
            s.level.setBlockAndUpdate(sand, Blocks.TERRACOTTA.defaultBlockState());
            helper.assertTrue(Iron.absorb(s.user, null, null, 0) && closeTo(s.power.getStamina(), 22.4),
                    "A source nine blocks away must not boost absorption");
            s.user.setPos(s.user.position().add(1, 0, 0));
            helper.assertTrue(Iron.absorb(s.user, null, null, 1) && closeTo(s.power.getStamina(), 22.4 + 2.4 * 1.15),
                    "An offhand draw at the eight-block boundary missed the 15% boost");
        }
        finally {
            s.level.setBlockAndUpdate(sand, before);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = "tomb_sand_density", timeoutTicks = 60)
    public static void coatingTracksTerrainChangesAndCapsAllFourSlows(GameTestHelper helper) {
        Scene s = new Scene(helper);
        var target = new FakePlayer(s.level, new GameProfile(UUID.randomUUID(), "TombCoated"));
        target.getAbilities().instabuild = false;
        target.setNoGravity(true);
        target.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(13, 6, 12))));
        s.add(target);
        var attributes = List.of(Attributes.MOVEMENT_SPEED, Attributes.JUMP_STRENGTH, Attributes.ATTACK_SPEED,
                Attributes.BLOCK_BREAK_SPEED);
        double[] before = attributes.stream().mapToDouble(target::getAttributeValue).toArray();
        helper.assertTrue(Magnetism.coat(s.user, target), "Failed to coat a player");
        helper.runAfterDelay(3, () -> {
            for (int i = 0; i < attributes.size(); i++) {
                helper.assertTrue(closeTo(target.getAttributeValue(attributes.get(i)), before[i] * 0.85),
                        "Dry coating must take 15% off each attribute");
            }
            helper.setBlock(new BlockPos(13, 5, 12), Blocks.RED_SANDSTONE);
        });
        helper.runAfterDelay(15, () -> {
            double slow = (0.15 + 5.0 / 512) * 1.2;
            helper.assertTrue(closeTo(target.getAttributeValue(Attributes.MOVEMENT_SPEED), before[0] * (1 - slow)),
                    "A stationary target missed the terrain density or 20% bonus");
            // With both shafts clear and the red sandstone below the target, 1,367 sources are in range.
            // The default slowdown reaches its 60% cap at 1,285 sources within the eight-block sphere.
            for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(7, 1, 7), new BlockPos(18, 11, 17))) {
                if (pos.getX() == 13 && pos.getZ() == 12) continue;
                if (pos.getX() == 10 && pos.getZ() == 10) continue;
                helper.setBlock(pos, Blocks.SANDSTONE);
            }
        });
        helper.runAfterDelay(28, () -> {
            for (int i = 0; i < attributes.size(); i++) {
                helper.assertTrue(closeTo(target.getAttributeValue(attributes.get(i)), before[i] * 0.40),
                        "Dense terrain must cap each slowdown at 60%");
            }
            Magnetism.clean(s.user, target);
            for (int i = 0; i < attributes.size(); i++) {
                helper.assertTrue(closeTo(target.getAttributeValue(attributes.get(i)), before[i]),
                        "Cancelling must restore every attribute");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = "tomb_sand_extract", timeoutTicks = 145)
    public static void arteryExtractionScalesWithBloodAndRefundsEachHit(GameTestHelper helper) {
        Scene s = new Scene(helper);
        var target = s.mob(EntityType.COW, 3);
        target.getAttribute(Attributes.ARMOR).setBaseValue(20);
        float health = target.getHealth();
        Blood.volleyHit(s.user, target);
        helper.assertTrue(Blood.tier(s.user, target) == 1 && Magnetism.coat(s.user, target),
                "Expected a lightly marked, coated victim");
        // Compare identical four-tick windows so native regeneration and coating upkeep cancel out.
        float[] baseline = new float[1];
        helper.runAfterDelay(24, () -> s.power.setStamina(20));
        helper.runAfterDelay(28, () -> {
            helper.assertTrue(target.getHealth() == health, "Blood was drawn before the first interval");
            baseline[0] = s.power.getStamina();
            s.power.setStamina(20);
        });
        helper.runAfterDelay(32, () -> {
            var hit = target.getLastDamageSource();
            helper.assertTrue(target.getHealth() == health - 1 && hit != null && hit.getEntity() == s.user
                    && hit.is(DamageTypeTags.BYPASSES_ARMOR) && hit.is(DamageTypeTags.BYPASSES_SHIELD)
                    && hit.is(DamageTypeTags.NO_KNOCKBACK), "Light extraction must pierce armor and credit the caster");
            helper.assertTrue(hit.getLocalizedDeathMessage(target).getContents() instanceof TranslatableContents text
                    && text.getKey().equals("death.attack." + MOD + ".artery_extraction"),
                    "Artery extraction needs its own blood iron message");
            helper.assertTrue(closeTo(s.power.getStamina() - baseline[0], 3), "One extraction must refund three stamina");
            Blood.volleyHit(s.user, target);
        });
        helper.runAfterDelay(62, () -> {
            helper.assertTrue(target.getHealth() == health - 2.5F, "Second-tier extraction must deal 1.5");
            Blood.volleyHit(s.user, target);
        });
        helper.runAfterDelay(92, () -> {
            helper.assertTrue(target.getHealth() == health - 4.5F, "Third-tier extraction must deal two");
            Magnetism.clean(s.user, target);
        });
        helper.runAfterDelay(123, () -> {
            helper.assertTrue(target.getHealth() == health - 4.5F, "Removing the coating must stop extraction");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, batch = "tomb_sand_bleeding", timeoutTicks = 45)
    public static void extractionNeedsBloodAndABleedingBody(GameTestHelper helper) {
        Scene s = new Scene(helper);
        var bleeding = s.mob(EntityType.COW, 3);
        var dry = s.mob(EntityType.COW, -3);
        var bloodless = s.mob(EntityType.IRON_GOLEM, 7);
        Blood.volleyHit(s.user, bloodless);
        helper.assertTrue(Blood.tier(s.user, bloodless) == 1, "A bloodless body can still carry a mark");
        helper.assertTrue(bleeding.addEffect(new MobEffectInstance(ModStatusEffects.BLEEDING, 100)),
                "Core bleeding did not apply");
        bleeding.setHealth(bleeding.getMaxHealth());
        float initial = bleeding.getHealth();
        float dryHealth = dry.getHealth();
        float golemHealth = bloodless.getHealth();
        helper.assertTrue(Magnetism.coat(s.user, bleeding) && Magnetism.coat(s.user, dry)
                && Magnetism.coat(s.user, bloodless), "Coating was rejected");
        helper.runAfterDelay(32, () -> {
            helper.assertTrue(Blood.tier(s.user, bleeding) == 0 && bleeding.getHealth() == initial - 1,
                    "Core bleeding alone must allow light extraction");
            helper.assertTrue(dry.getHealth() == dryHealth, "Dry coating must never cause damage");
            helper.assertTrue(bloodless.getHealth() == golemHealth, "An iron body lacks blood to extract");
            helper.succeed();
        });
    }

    private static final class Scene implements GameTestListener {
        final GameTestHelper helper;
        final ServerLevel level;
        final FakePlayer user;
        final StandPower power;
        final TombStandEntity stand;
        final List<Entity> actors = new ArrayList<>();

        Scene(GameTestHelper helper) {
            this.helper = helper;
            this.level = helper.getLevel();
            user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "TombIron"));
            user.getAbilities().instabuild = false;
            user.setNoGravity(true);
            user.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(10, 3, 10))));
            helper.assertTrue(level.addFreshEntity(user), "Failed to add the iron test user");
            power = PowerClass.STAND.attachGet(user);
            helper.testInfo.addListener(this);
            var type = TombOfTheBoomAddon.STAND.get();
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
                    && type.summon(user, power) && power.getSummonedStandEntity() instanceof TombStandEntity,
                    "Failed to grant and summon Tomb of the Boom");
            stand = (TombStandEntity) power.getSummonedStandEntity();
            stand.summonLockTicks = 0;
            power.setStamina(20);
            helper.assertTrue(!power.isStaminaInfinite() && power.getStamina() == 20, "Test needs finite stamina");
        }

        Arrow arrow(Vec3 pos, double speed) {
            Arrow arrow = new Arrow(EntityType.ARROW, level);
            arrow.setPos(pos);
            arrow.setDeltaMovement(speed, 0, 0);
            add(arrow);
            return arrow;
        }

        <T extends Mob> T mob(EntityType<T> type, double offset) {
            T mob = type.create(level);
            mob.setNoAi(true);
            mob.setNoGravity(true);
            mob.setPos(user.position().add(offset, 0, 0));
            add(mob);
            return mob;
        }

        void add(Entity actor) {
            actors.add(actor);
            helper.assertTrue(level.addFreshEntity(actor), "Failed to add a test entity");
        }

        void close() {
            for (Entity actor : actors) {
                if (!actor.isRemoved()) actor.discard();
            }
            if (power.isSummoned()) TombOfTheBoomAddon.STAND.get().forceUnsummon(user, power);
            if (!user.isRemoved()) user.discard();
        }

        @Override public void testStructureLoaded(GameTestInfo info) {}
        @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo before, GameTestInfo after, GameTestRunner runner) { close(); }
    }
}
