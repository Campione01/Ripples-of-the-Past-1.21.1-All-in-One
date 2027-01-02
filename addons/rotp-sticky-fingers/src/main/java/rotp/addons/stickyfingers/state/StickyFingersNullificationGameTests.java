package rotp.addons.stickyfingers.state;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.stickyfingers.StickyFingersAddon;
import rotp.addons.stickyfingers.StickyFingersGameEvents;
import rotp.addons.stickyfingers.StickyFingersPhase1Spec;
import rotp.addons.stickyfingers.ability.StickyFingersHideInMobAbility;
import rotp.addons.stickyfingers.entity.DetachedBodyPartEntity;
import rotp.addons.stickyfingers.storage.ZipperStorageData;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.impl.stands.crazydiamond.AngeloRockEntity;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModEntityTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.uniqueness.StandUniqueness;

@GameTestHolder(StickyFingersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StickyFingersNullificationGameTests {
    private static final String BATCH = "rotp_stfn_stand_nullification";
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");
    static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final Vec3 CENTRE = new Vec3(1.5D, 2.0D, 1.5D);
    private static final double RADIUS = 2.0D;
    // The users stand out of the box: a state is judged by the thing it affects, not by whoever made it.
    private static final Vec3 CASTER_AT = new Vec3(1.5D, 2.0D, 0.5D);
    private static final Vec3 OTHER_AT = new Vec3(3.5D, 2.0D, 4.5D);
    private static final Vec3 FAR_AT = new Vec3(6.5D, 2.0D, 4.5D);
    // What the core calls the possession of a player sealed in an Angelo rock.
    private static final String ANGELO_ROCK_POSSESSION = "angelo_rock";

    private StickyFingersNullificationGameTests() {}

    // R773 SF1: another user's zippers in range close and the original blocks come back, a creature inside an open one is
    // put outside first; one out of range and the caster's own stay.
    @GameTest(template = "empty", batch = BATCH + "_zippers", timeoutTicks = 40)
    public static void anotherUsersZippersCloseAndLetACreatureOut(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<Entity> spawned = new ArrayList<>();
        List<FakePlayer> users = new ArrayList<>();
        try {
            ground(helper);
            FakePlayer caster = stickyUser(helper, "NullifyCaster", CASTER_AT, users);
            FakePlayer other = stickyUser(helper, "NullifyOther", OTHER_AT, users);
            FakePlayer far = stickyUser(helper, "NullifyFar", FAR_AT, users);
            BlockPos near = helper.absolutePos(new BlockPos(2, 2, 2));
            BlockPos own = helper.absolutePos(new BlockPos(0, 2, 2));
            BlockPos away = helper.absolutePos(new BlockPos(5, 2, 2));
            for (BlockPos pos : List.of(near, own, away)) {
                put(helper, pos, Blocks.STONE.defaultBlockState());
            }
            ZipperLeaseData leases = ZipperLeaseData.get(level);
            helper.assertTrue(press(level, other, near, false) == ZipperLeaseData.UseResult.CREATED
                            && press(level, caster, own, false) == ZipperLeaseData.UseResult.CREATED
                            && press(level, far, away, false) == ZipperLeaseData.UseResult.CREATED,
                    "Fixture: could not place the three zippers");
            helper.assertTrue(press(level, other, near, true) == ZipperLeaseData.UseResult.OPENED
                            && ZipperInGround.isOpenZipper(level.getBlockState(near)),
                    "Fixture: could not open the other user's zipper");
            Mob inside = creature(helper, EntityType.ZOMBIE, Vec3.atBottomCenterOf(near), spawned);
            helper.assertTrue(inside.getBoundingBox().intersects(new AABB(near)),
                    "Fixture: the creature is not inside the open zipper");

            StandNullificationEvent.post(caster, helper.absoluteVec(CENTRE), RADIUS, DISABLER);

            helper.assertTrue(leases.getAt(near) == null && level.getBlockState(near).is(Blocks.STONE),
                    "Another user's zipper in range did not close and give its block back: "
                            + level.getBlockState(near));
            helper.assertTrue(inside.isAlive() && !inside.getBoundingBox().intersects(new AABB(near))
                            && level.noCollision(inside),
                    "The creature that stood in the open zipper was left in the restored block");
            helper.assertTrue(leases.getAt(own) != null
                            && level.getBlockState(own).is(StickyFingersAddon.STICKY_FINGERS_ZIPPER.get()),
                    "The caster's own zipper closed");
            helper.assertTrue(leases.getAt(away) != null
                            && level.getBlockState(away).is(StickyFingersAddon.STICKY_FINGERS_ZIPPER.get()),
                    "A zipper out of range closed");
            helper.succeed();
        }
        finally {
            spawned.forEach(Entity::discard);
            users.forEach(StickyFingersNullificationGameTests::closeUser);
        }
    }

    // R773 SF2: another user's wound in range opens and the Zipper effect leaves a creature that is no player; a wound out
    // of range and the caster's own wound stay.
    @GameTest(template = "empty", batch = BATCH + "_wounds", timeoutTicks = 40)
    public static void anotherUsersWoundsOpenAndTheirEffectsLeave(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<Entity> spawned = new ArrayList<>();
        List<FakePlayer> users = new ArrayList<>();
        try {
            FakePlayer caster = stickyUser(helper, "NullifyCaster", CASTER_AT, users);
            FakePlayer other = stickyUser(helper, "NullifyOther", OTHER_AT, users);
            FakePlayer far = stickyUser(helper, "NullifyFar", FAR_AT, users);
            Mob wounded = creature(helper, EntityType.PIG, helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D)), spawned);
            Mob castersWound = creature(helper, EntityType.PIG, helper.absoluteVec(new Vec3(2.5D, 2.0D, 0.5D)), spawned);
            Mob farWound = creature(helper, EntityType.PIG, helper.absoluteVec(new Vec3(5.5D, 2.0D, 1.5D)), spawned);
            Mob zipped = creature(helper, EntityType.PIG, helper.absoluteVec(new Vec3(0.5D, 2.0D, 2.5D)), spawned);
            Mob farZipped = creature(helper, EntityType.PIG, helper.absoluteVec(new Vec3(5.5D, 2.0D, 3.5D)), spawned);
            ZipperCombatData combat = ZipperCombatData.get(level);
            combat.applyWounds(level, other, wounded);
            combat.applyWounds(level, caster, castersWound);
            combat.applyWounds(level, far, farWound);
            for (Mob mob : List.of(zipped, farZipped)) {
                mob.addEffect(new MobEffectInstance(StickyFingersAddon.ZIPPER_EFFECT,
                        StickyFingersPhase1Spec.ZIPPER_EFFECT_DURATION_TICKS));
            }
            helper.assertTrue(combat.hasWoundOf(other.getUUID(), wounded.getUUID())
                            && wounded.hasEffect(StickyFingersAddon.ZIP_WOUNDS_EFFECT)
                            && zipped.hasEffect(StickyFingersAddon.ZIPPER_EFFECT),
                    "Fixture: the wounds and the Zipper effect did not start");

            StandNullificationEvent.post(caster, helper.absoluteVec(CENTRE), RADIUS, DISABLER);

            helper.assertTrue(!combat.hasWoundOf(other.getUUID(), wounded.getUUID())
                            && !wounded.hasEffect(StickyFingersAddon.ZIP_WOUNDS_EFFECT),
                    "Another user's wound in range did not open");
            helper.assertTrue(!zipped.hasEffect(StickyFingersAddon.ZIPPER_EFFECT),
                    "The Zipper effect stayed on a creature in range");
            helper.assertTrue(combat.hasWoundOf(caster.getUUID(), castersWound.getUUID())
                            && castersWound.hasEffect(StickyFingersAddon.ZIP_WOUNDS_EFFECT),
                    "The caster's own wound opened");
            helper.assertTrue(combat.hasWoundOf(far.getUUID(), farWound.getUUID())
                            && farWound.hasEffect(StickyFingersAddon.ZIP_WOUNDS_EFFECT)
                            && farZipped.hasEffect(StickyFingersAddon.ZIPPER_EFFECT),
                    "A wound or a Zipper effect out of range ended");
            helper.succeed();
        }
        finally {
            spawned.forEach(Entity::discard);
            users.forEach(StickyFingersNullificationGameTests::closeUser);
        }
    }

    // R773 SF3: the part another user took off a creature in range goes back on and its entity is gone; one out of range
    // and the caster's own stay off.
    @GameTest(template = "empty", batch = BATCH + "_parts", timeoutTicks = 40)
    public static void anotherUsersPartsGoBackOnTheirCreatures(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<Entity> spawned = new ArrayList<>();
        List<FakePlayer> users = new ArrayList<>();
        try {
            FakePlayer caster = stickyUser(helper, "NullifyCaster", CASTER_AT, users);
            FakePlayer other = stickyUser(helper, "NullifyOther", OTHER_AT, users);
            FakePlayer far = stickyUser(helper, "NullifyFar", FAR_AT, users);
            Mob target = creature(helper, EntityType.ZOMBIE, helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D)), spawned);
            Mob castersTarget = creature(helper, EntityType.ZOMBIE, helper.absoluteVec(new Vec3(2.5D, 2.0D, 0.5D)),
                    spawned);
            Mob farTarget = creature(helper, EntityType.ZOMBIE, helper.absoluteVec(new Vec3(5.5D, 2.0D, 1.5D)), spawned);
            ZipperCombatData combat = ZipperCombatData.get(level);
            DetachedBodyPartEntity arm = takeOff(helper, other, target, DetachedPartType.LEFT_ARM, spawned);
            DetachedBodyPartEntity castersArm = takeOff(helper, caster, castersTarget, DetachedPartType.RIGHT_ARM,
                    spawned);
            DetachedBodyPartEntity farArm = takeOff(helper, far, farTarget, DetachedPartType.LEFT_ARM, spawned);
            helper.assertTrue(combat.partsFor(target.getUUID()).contains(DetachedPartType.LEFT_ARM),
                    "Fixture: the arm did not come off");

            StandNullificationEvent.post(caster, helper.absoluteVec(CENTRE), RADIUS, DISABLER);

            helper.assertTrue(combat.partsFor(target.getUUID()).isEmpty() && combat.presentationMask(target.getUUID()) == 0
                            && !combat.isPartActive(arm.getUUID()) && arm.isRemoved(),
                    "Another user's part in range did not go back on: " + combat.partsFor(target.getUUID()));
            helper.assertTrue(combat.partsFor(castersTarget.getUUID()).contains(DetachedPartType.RIGHT_ARM)
                            && combat.isPartActive(castersArm.getUUID()) && !castersArm.isRemoved(),
                    "The caster's own part went back on");
            helper.assertTrue(combat.partsFor(farTarget.getUUID()).contains(DetachedPartType.LEFT_ARM)
                            && combat.isPartActive(farArm.getUUID()) && !farArm.isRemoved(),
                    "A part out of range went back on");
            helper.succeed();
        }
        finally {
            spawned.forEach(Entity::discard);
            users.forEach(StickyFingersNullificationGameTests::closeUser);
        }
    }

    // R773 SF4 (evidence row 55): a user who hid in a mob with Hide in Mob, through the press and its 30-tick charge, is let
    // out by another user's Disabler in his own game mode, standing beside the mob and not inside it.
    @GameTest(template = "empty", batch = BATCH + "_hide", timeoutTicks = 40)
    public static void aUserHiddenInAMobComesOutBesideItOnAnotherUsersDisabler(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<Entity> spawned = new ArrayList<>();
        FakePlayer hider = null;
        try {
            hider = summonedStickyUser(helper, "NullifyHider", new Vec3(2.5D, 3.0D, 0.5D));
            Mob host = creature(helper, EntityType.COW, helper.absoluteVec(new Vec3(2.5D, 3.0D, 2.5D)), spawned);
            GameType own = hider.gameMode.getGameModeForPlayer();
            StandPower power = StandPower.get(hider);
            StandEntity stand = power.getSummonedStandEntity();
            LivingComponentAction.getComponent(hider).entityAim.setTarget(new ActionTarget(host));
            power.setStamina(100.0F);
            BufferingState buffering = BufferingState.clickOnly();
            power.getAbility(StickyFingersAddon.HIDE_IN_MOB_NAME)
                    .onKeyPress(level, hider, null, InputMethod.CLICK, 0.0F, buffering);
            helper.assertTrue(buffering.isActionSuccess, "Fixture: the Hide in Mob press did not start");
            EntityActionInstance action = LivingComponentAction.getComponent(stand).getAction();
            for (int tick = 0; action != null && !action.isOver() && tick < 60; tick++) {
                action._tickAction();
            }
            helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(hider) == host
                            && hider.gameMode.getGameModeForPlayer() == GameType.SPECTATOR && own != GameType.SPECTATOR,
                    "Fixture: the charge did not hide the user in the cow");
            // the server tick's follow, which keeps the hidden user at the mob's position
            hider.getData(ModDataAttachmentTypes.ENTITY_POSSESSION.get()).updatePosition();
            helper.assertTrue(hider.position().equals(host.position()),
                    "Fixture: the hidden user is not where the cow is: " + hider.position());
            Mob caster = EntityType.ZOMBIE.create(level);
            helper.assertTrue(caster != null, "Fixture: no caster");
            caster.moveTo(host.getX() + 12.0D, host.getY(), host.getZ(), 0.0F, 0.0F);

            StandNullificationEvent.post(caster, host.position(), 16.0D, DISABLER);

            helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(hider) == null,
                    "The Disabler did not end the hide: still in " + LivingComponentPossession.getEntityPossessedBy(hider));
            helper.assertTrue(hider.gameMode.getGameModeForPlayer() == own && !hider.noPhysics,
                    "The user left the mob in game mode " + hider.gameMode.getGameModeForPlayer()
                            + ", noPhysics " + hider.noPhysics);
            helper.assertTrue(!hider.getBoundingBox().intersects(host.getBoundingBox()) && level.noCollision(hider),
                    "The user was let out inside the mob at " + hider.position() + " (the cow at " + host.position()
                            + ")");
            helper.succeed();
        }
        finally {
            if (hider != null) {
                LivingComponentPossession.setPossessionTarget(hider, null, null);
                StandPower power = StandPower.get(hider);
                if (power != null && power.hasPower() && power.isSummoned()) {
                    power.getPowerType().forceUnsummon(hider, power);
                }
                closeUser(hider);
            }
            spawned.forEach(Entity::discard);
        }
    }

    // R773 UC-D26: the 20-tick release of a player whose Stand is not out must end the hide in a mob only; one the core
    // sealed in an Angelo rock stays in it and alive, as leaving a rock kills him as rock_broken.
    @GameTest(template = "empty", batch = BATCH + "_rock", timeoutTicks = 40)
    public static void aPlayerSealedInAnAngeloRockStaysInItThroughTheTickRelease(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Hider sealed = null;
        AngeloRockEntity rock = null;
        try {
            sealed = plainPlayer(helper, "NullifySealed", new Vec3(2.5D, 2.0D, 2.5D));
            rock = new AngeloRockEntity(ModEntityTypes.ANGELO_ROCK.get(), level);
            Vec3 at = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
            rock.setPos(at.x, at.y, at.z);
            helper.assertTrue(level.addFreshEntity(rock), "Fixture: could not add the Angelo rock");
            LivingComponentPossession.setPossessionTarget(sealed, rock, ANGELO_ROCK_POSSESSION);
            helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(sealed) == rock
                            && !StickyFingersAddon.isStickyFingersActive(sealed) && sealed.hurtSources.isEmpty(),
                    "Fixture: the player is not sealed in the rock");

            tickRelease(sealed);

            boolean inRock = LivingComponentPossession.getEntityPossessedBy(sealed) == rock;
            helper.assertTrue(inRock && sealed.isAlive() && sealed.hurtSources.isEmpty(),
                    "The tick freed the player sealed in the Angelo rock: in the rock " + inRock + ", alive "
                            + sealed.isAlive() + ", hurt by "
                            + sealed.hurtSources.stream().map(source -> source.typeHolder().getRegisteredName()).toList());
            helper.succeed();
        }
        finally {
            if (sealed != null) {
                LivingComponentPossession.setPossessionTarget(sealed, null, null);
                closeUser(sealed);
            }
            if (rock != null) {
                rock.discard();
            }
        }
    }

    // R773 UC-D26: and the same release still lets a user whose Stand is not out leave the hide in a mob he began himself.
    @GameTest(template = "empty", batch = BATCH + "_release", timeoutTicks = 40)
    public static void aUserWhoseStandIsNotOutLeavesHisHideInAMobThroughTheTickRelease(GameTestHelper helper) {
        List<Entity> spawned = new ArrayList<>();
        List<FakePlayer> users = new ArrayList<>();
        try {
            FakePlayer user = stickyUser(helper, "NullifyTickHider", new Vec3(2.5D, 3.0D, 0.5D), users);
            StandPower.get(user).setSummonedStand(null);
            Mob host = creature(helper, EntityType.COW, helper.absoluteVec(new Vec3(2.5D, 3.0D, 2.5D)), spawned);
            GameType own = user.gameMode.getGameModeForPlayer();
            LivingComponentPossession.setPossessionTarget(user, host, StickyFingersHideInMobAbility.POSSESSION_TYPE);
            helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(user) == host
                            && user.gameMode.getGameModeForPlayer() == GameType.SPECTATOR
                            && !StickyFingersAddon.isStickyFingersActive(user),
                    "Fixture: the user is not hidden in the cow with his Stand away");

            tickRelease(user);

            helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(user) == null,
                    "The tick left a user whose Stand is not out in his hide: still in "
                            + LivingComponentPossession.getEntityPossessedBy(user));
            helper.assertTrue(user.gameMode.getGameModeForPlayer() == own && !user.noPhysics,
                    "The user left the mob in game mode " + user.gameMode.getGameModeForPlayer() + ", noPhysics "
                            + user.noPhysics);
            helper.succeed();
        }
        finally {
            users.forEach(user -> LivingComponentPossession.setPossessionTarget(user, null, null));
            spawned.forEach(Entity::discard);
            users.forEach(StickyFingersNullificationGameTests::closeUser);
        }
    }

    // A fake player's connection drops teleports; a real one moves the player on the server as it tells his client. A fake
    // player is deaf to damage too, so the hits are kept and a lethal one counts as death, which is how a rock shows it.
    static final class Hider extends FakePlayer {
        final List<DamageSource> hurtSources = new ArrayList<>();

        Hider(ServerLevel level, GameProfile profile) {
            super(level, profile);
        }

        @Override
        public void teleportTo(double x, double y, double z) {
            absMoveTo(x, y, z, getYRot(), getXRot());
        }

        @Override
        public boolean hurt(DamageSource source, float amount) {
            hurtSources.add(source);
            if (amount >= Float.MAX_VALUE) {
                setHealth(0.0F);
            }
            return true;
        }
    }

    // A user with Sticky Fingers summoned through its Stand type, whose Stand performs the presses.
    private static FakePlayer summonedStickyUser(GameTestHelper helper, String name, Vec3 relative) {
        ServerLevel level = helper.getLevel();
        FakePlayer player = new Hider(level, new GameProfile(UUID.randomUUID(), name));
        Vec3 at = helper.absoluteVec(relative);
        // a Stand added in a chunk only a temporary ticket holds would come back as another entity
        for (int x = Mth.floor(at.x - 3.0D) >> 4; x <= Mth.floor(at.x + 3.0D) >> 4; x++) {
            for (int z = Mth.floor(at.z - 3.0D) >> 4; z <= Mth.floor(at.z + 3.0D) >> 4; z++) {
                level.setChunkForced(x, z, true);
            }
        }
        player.setNoGravity(true);
        player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        level.addNewPlayer(player);
        StandPower power = PowerClass.STAND.attachGet(player);
        helper.assertTrue(StandPowerTransitions.insert(power,
                        new StandInstance(StickyFingersAddon.STICKY_FINGERS.get())).status()
                        == StandPowerTransitions.Status.APPLIED,
                "Could not grant the registered Sticky Fingers Stand");
        power.skipProgression();
        power.setResolveLevel(power.getMaxResolveLevel());
        helper.assertTrue(StickyFingersAddon.STICKY_FINGERS.get().summon(player, power)
                        && power.getSummonedStandEntity() != null,
                "Could not summon Sticky Fingers");
        StandEntity stand = power.getSummonedStandEntity();
        stand.summonLockTicks = 0;
        stand.gradualSummonWeaknessTicks = 0;
        return player;
    }

    // A player with no Stand, as any other on the server.
    private static Hider plainPlayer(GameTestHelper helper, String name, Vec3 relative) {
        Hider player = new Hider(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
        player.setNoGravity(true);
        Vec3 at = helper.absoluteVec(relative);
        player.setPos(at.x, at.y, at.z);
        helper.getLevel().addNewPlayer(player);
        return player;
    }

    // A fake player does not tick, so the ticks of the release (every 20th one acts) are handed to its handler.
    private static void tickRelease(FakePlayer player) {
        for (int tick = 1; tick <= 20; tick++) {
            player.tickCount = tick;
            StickyFingersGameEvents.onPlayerTick(new PlayerTickEvent.Post(player));
        }
    }

    private static DetachedBodyPartEntity takeOff(GameTestHelper helper, FakePlayer owner, Mob target,
            DetachedPartType part, List<Entity> spawned) {
        ServerLevel level = helper.getLevel();
        DetachedBodyPartEntity entity = new DetachedBodyPartEntity(StickyFingersAddon.PLAYER_ARM.get(), level);
        entity.moveTo(target.getX(), target.getY() + 0.5D, target.getZ(), 0.0F, 0.0F);
        helper.assertTrue(ZipperCombatData.get(level).registerDetachedPart(level, owner, target, part, entity),
                "Fixture: could not take off the " + part);
        helper.assertTrue(level.addFreshEntity(entity), "Fixture: could not add the detached part");
        spawned.add(entity);
        return entity;
    }

    private static Mob creature(GameTestHelper helper, EntityType<? extends Mob> type, Vec3 at, List<Entity> spawned) {
        Mob mob = type.create(helper.getLevel());
        helper.assertTrue(mob != null, "Fixture: could not create " + type);
        mob.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        mob.setNoAi(true);
        mob.setNoGravity(true);
        helper.assertTrue(helper.getLevel().addFreshEntity(mob), "Fixture: could not add " + type);
        spawned.add(mob);
        return mob;
    }

    // A world that is played alone is loaded by its host under another name; a game test server has no host of its own.
    @GameTest(template = "empty", batch = BATCH + "_host_renamed", timeoutTicks = 40)
    public static void theStoragesStayWithTheHostUnderAnotherName(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ZipperStorageData storages = ZipperStorageData.get(level.getServer());
        BlockPos block = helper.absolutePos(new BlockPos(2, 2, 2));
        List<ServerPlayer> users = new ArrayList<>();
        try {
            ground(helper);
            put(helper, block, Blocks.STONE.defaultBlockState());
            ServerPlayer before = connectedUser(helper, "StorageHostBefore", users);
            helper.assertTrue(storages.openEntityStorage(before, before, true) == ZipperStorageData.OpenResult.OPENED,
                    "Fixture: the inner storage did not open");
            lastSlot(before).set(new ItemStack(Items.DIAMOND, 5));
            before.closeContainer();
            helper.assertTrue(storages.openBlockStorage(before, block) == ZipperStorageData.OpenResult.OPENED,
                    "Fixture: the storage in the block did not open");
            lastSlot(before).set(new ItemStack(Items.EMERALD, 3));
            before.closeContainer();
            CompoundTag world = before.saveWithoutId(new CompoundTag());
            level.getServer().getPlayerList().remove(before);

            ServerPlayer host = connectedUser(helper, "StorageHostNow", users);
            StandUniqueness.hostGoesOn(host, world);
            helper.assertTrue(storages.openEntityStorage(host, host, true) == ZipperStorageData.OpenResult.OPENED
                            && lastSlot(host).getItem().is(Items.DIAMOND) && lastSlot(host).getItem().getCount() == 5,
                    "What the host kept in themselves stayed with the name they had before");
            host.closeContainer();
            helper.assertTrue(storages.openBlockStorage(host, block) == ZipperStorageData.OpenResult.OPENED
                            && lastSlot(host).getItem().is(Items.EMERALD) && lastSlot(host).getItem().getCount() == 3,
                    "The storage in the block is still that of the name the host had before");
            host.closeContainer();
            helper.succeed();
        }
        finally {
            for (ServerPlayer user : users) {
                StandPower.get(user).setSummonedStand(null);
                if (!user.hasDisconnected()) {
                    level.getServer().getPlayerList().remove(user);
                }
            }
            storages.onBlockBroken(level, block);
            put(helper, block, Blocks.AIR.defaultBlockState());
        }
    }

    private static Slot lastSlot(ServerPlayer viewer) {
        return viewer.containerMenu.slots.getLast();
    }

    // on the server's list: a FakePlayer opens no menu
    private static ServerPlayer connectedUser(GameTestHelper helper, String name, List<ServerPlayer> users) {
        ServerLevel level = helper.getLevel();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), name), false);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        users.add(player);
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        Vec3 at = helper.absoluteVec(CASTER_AT);
        player.teleportTo(level, at.x, at.y, at.z, 0.0F, 0.0F);
        bringOutStickyFingers(helper, player);
        return player;
    }

    private static FakePlayer stickyUser(GameTestHelper helper, String name, Vec3 relative, List<FakePlayer> users) {
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
        users.add(player);
        player.setNoGravity(true);
        Vec3 at = helper.absoluteVec(relative);
        player.setPos(at.x, at.y, at.z);
        helper.getLevel().addNewPlayer(player);
        bringOutStickyFingers(helper, player);
        return player;
    }

    private static void bringOutStickyFingers(GameTestHelper helper, ServerPlayer player) {
        StandPower power = PowerClass.STAND.attachGet(player);
        helper.assertTrue(StandPowerTransitions.insert(power,
                        new StandInstance(StickyFingersAddon.STICKY_FINGERS.get())).status()
                        == StandPowerTransitions.Status.APPLIED,
                "Could not grant the registered Sticky Fingers Stand");
        StandEntity stand = StickyFingersAddon.STICKY_FINGERS_ENTITY.get().create(helper.getLevel());
        helper.assertTrue(stand != null, "Could not create the Stand entity");
        stand.withStandType(StickyFingersAddon.STICKY_FINGERS.get());
        power.setSummonedStand(stand);
        helper.assertTrue(StickyFingersAddon.isStickyFingersActive(player), "The fixture's Stand is not out");
    }

    private static void closeUser(FakePlayer player) {
        StandPower power = StandPower.get(player);
        if (power != null) {
            power.setSummonedStand(null);
        }
        EventHooks.firePlayerLoggedOut(player);
        player.discard();
    }

    // One press of the zipper ability on the north face of a block, as the server receives it.
    private static ZipperLeaseData.UseResult press(ServerLevel level, FakePlayer player, BlockPos pos, boolean shift) {
        player.setShiftKeyDown(shift);
        Vec3 hit = Vec3.atCenterOf(pos).add(Vec3.atLowerCornerOf(Direction.NORTH.getNormal()).scale(0.5D));
        return ZipperLeaseData.get(level).use(player, new BlockHitResult(hit, Direction.NORTH, pos, false));
    }

    // A stone floor with free air above it, so that every zipper placed on a lone block is a single one.
    private static void ground(GameTestHelper helper) {
        for (BlockPos pos : BlockPos.betweenClosed(helper.absolutePos(new BlockPos(0, 1, 0)),
                helper.absolutePos(new BlockPos(7, 1, 5)))) {
            put(helper, pos, Blocks.STONE.defaultBlockState());
        }
        for (BlockPos pos : BlockPos.betweenClosed(helper.absolutePos(new BlockPos(0, 2, 0)),
                helper.absolutePos(new BlockPos(7, 5, 5)))) {
            put(helper, pos, Blocks.AIR.defaultBlockState());
        }
    }

    private static void put(GameTestHelper helper, BlockPos absolute, BlockState state) {
        helper.getLevel().setBlock(absolute, state, QUIET);
    }
}
