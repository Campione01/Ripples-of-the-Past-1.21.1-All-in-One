package rotp.addons.yellowtemperance.ability;

import java.util.Optional;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.yellowtemperance.YellowTemperanceAddon;
import rotp.addons.yellowtemperance.disguise.DisguiseMode;
import rotp.addons.yellowtemperance.disguise.DisguiseScaleService;
import rotp.addons.yellowtemperance.disguise.YellowTemperanceDisguiseState;
import rotp.addons.yellowtemperance.disguise.YellowTemperanceScaleTypes;
import rotp.addons.yellowtemperance.effect.ErosionService;
import rotp.addons.yellowtemperance.entity.YellowTemperanceControllerEntity;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;

/**
 * R773, the Disabler's answers (YT1, YT2): each test is its own batch, because the nullification sweeps the box of
 * everything in it and no other test's cell may stand inside.
 */
@GameTestHolder(YellowTemperanceAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class YellowTemperanceNullificationGameTests {
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");
    private static final ResourceLocation VILLAGER = ResourceLocation.parse("minecraft:villager");
    private static final EntityDimensions BIG = EntityDimensions.scalable(1.2F, 3.6F);

    private YellowTemperanceNullificationGameTests() {}

    // YT1: the erosion of another user, or of none, ends through ErosionService.remove; one out of the box and the
    // caster's own stay.
    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_nullification_erosion",
            timeoutTicks = 40)
    public static void anotherUsersErosionEndsByItsOwnPath(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        Vec3 far = new Vec3(awayFrom(centre), centre.y, centre.z);
        Zombie caster = EntityType.ZOMBIE.create(level);
        caster.moveTo(centre.x, centre.y, centre.z, 0.0F, 0.0F);
        Cow another = cow(level, centre, UUID.randomUUID());
        Cow nobody = cow(level, centre, null);
        Cow own = cow(level, centre, caster.getUUID());
        Cow outside = cow(level, far, UUID.randomUUID());
        Cow layered = cow(level, centre, null);
        Zombie second = EntityType.ZOMBIE.create(level);
        FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "YTEroded"));
        try {
            player.setPos(centre);
            level.addNewPlayer(player);
            ErosionService.applyPunch(player, caster);
            ErosionService.remove(layered);
            PowerClass.STAND.attachGet(caster).setStand(YellowTemperanceAddon.YELLOW_TEMPERANCE.get());
            PowerClass.STAND.attachGet(second).setStand(YellowTemperanceAddon.YELLOW_TEMPERANCE.get());
            ErosionService.applyPunch(layered, caster);
            int first = layered.getEffect(YellowTemperanceAddon.EROSION).getAmplifier();
            ErosionService.applyPunch(layered, second);
            helper.assertTrue(layered.getEffect(YellowTemperanceAddon.EROSION).getAmplifier() > first
                            && second.getUUID().equals(ErosionService.casterId(layered)),
                    "Fixture: the second user's punch did not raise erosion");
            var before = player.getEffect(YellowTemperanceAddon.EROSION);
            helper.assertTrue(before != null, "Fixture: no erosion from the caster on the player");
            helper.assertTrue(another.hasEffect(YellowTemperanceAddon.EROSION)
                            && own.hasEffect(YellowTemperanceAddon.EROSION),
                    "Fixture: the erosion did not go on");
            StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);
            helper.assertTrue(layered.hasEffect(YellowTemperanceAddon.EROSION)
                            && layered.getEffect(YellowTemperanceAddon.EROSION).getAmplifier() == first
                            && caster.getUUID().equals(ErosionService.casterId(layered)),
                    "The protected erosion did not return to its strength and owner");
            helper.assertTrue(player.getEffect(YellowTemperanceAddon.EROSION) == before
                            && caster.getUUID().equals(ErosionService.casterId(player)),
                    "The generic clear took the caster's erosion from the player");
            helper.assertTrue(!another.hasEffect(YellowTemperanceAddon.EROSION)
                            && !another.getPersistentData().contains(ErosionService.CASTER_KEY),
                    "Another user's erosion in the box is still on");
            helper.assertTrue(!nobody.hasEffect(YellowTemperanceAddon.EROSION),
                    "An erosion that keeps no user is still on");
            helper.assertTrue(own.hasEffect(YellowTemperanceAddon.EROSION)
                            && own.getPersistentData().hasUUID(ErosionService.CASTER_KEY),
                    "The caster's own erosion ended");
            helper.assertTrue(outside.hasEffect(YellowTemperanceAddon.EROSION),
                    "An erosion out of the box ended");
            LogUtils.getLogger().info("R773_YT_NULLIFY_PASS erosion");
        }
        finally {
            PowerClass.STAND.attachGet(caster).setStand(null);
            PowerClass.STAND.attachGet(second).setStand(null);
            another.discard();
            nobody.discard();
            own.discard();
            layered.discard();
            outside.discard();
            level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
        }
        helper.succeed();
    }

    // A nullification of one target takes another's erosion off that target, whoever nullifies, itself too; the erosion
    // the target put on somebody else stays, and so does another's on whoever stands beside.
    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_nullification_target",
            timeoutTicks = 40)
    public static void aFreedTargetLosesTheErosionAndKeepsItsOwnOnOthers(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        Zombie caster = EntityType.ZOMBIE.create(level);
        caster.moveTo(centre.x, centre.y, centre.z, 0.0F, 0.0F);
        Cow target = cow(level, centre, UUID.randomUUID());
        Cow held = cow(level, centre, target.getUUID());
        Cow beside = cow(level, centre, UUID.randomUUID());
        Cow self = null;
        try {
            helper.assertTrue(target.hasEffect(YellowTemperanceAddon.EROSION)
                            && held.hasEffect(YellowTemperanceAddon.EROSION),
                    "Fixture: the erosion did not go on");
            StandNullificationEvent.postStandTarget(caster, target, DISABLER);
            helper.assertTrue(!target.hasEffect(YellowTemperanceAddon.EROSION)
                            && !target.getPersistentData().contains(ErosionService.CASTER_KEY),
                    "The target of another user's nullification is still eroded");
            helper.assertTrue(held.hasEffect(YellowTemperanceAddon.EROSION)
                            && held.getPersistentData().hasUUID(ErosionService.CASTER_KEY),
                    "The target's own erosion on another creature ended");
            helper.assertTrue(beside.hasEffect(YellowTemperanceAddon.EROSION),
                    "The nullification of one creature reached the one beside it");

            self = cow(level, centre, UUID.randomUUID());
            held.getPersistentData().putUUID(ErosionService.CASTER_KEY, self.getUUID());
            helper.assertTrue(self.hasEffect(YellowTemperanceAddon.EROSION), "Fixture: the second erosion did not go on");
            StandNullificationEvent.postStandTarget(self, self, DISABLER);
            helper.assertTrue(!self.hasEffect(YellowTemperanceAddon.EROSION),
                    "One who nullifies for itself is still eroded");
            helper.assertTrue(held.hasEffect(YellowTemperanceAddon.EROSION),
                    "The nullifier's own erosion on another creature ended");
        }
        finally {
            target.discard();
            held.discard();
            beside.discard();
            if (self != null) {
                self.discard();
            }
        }
        helper.succeed();
    }

    // Owner #856: who nullifies is rid of somebody else's erosion; their own on themselves stays.
    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_nullification_self",
            timeoutTicks = 40)
    public static void whoNullifiesIsFreedOfAnothersErosion(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        Cow caster = cow(level, centre, UUID.randomUUID());
        try {
            StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);
            helper.assertTrue(!caster.hasEffect(YellowTemperanceAddon.EROSION)
                            && ErosionService.casterId(caster) == null,
                    "Another user's erosion stayed on who nullifies");

            caster.addEffect(new MobEffectInstance(YellowTemperanceAddon.EROSION, 2000, 0, false, true, true));
            caster.getPersistentData().putUUID(ErosionService.CASTER_KEY, caster.getUUID());
            StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);
            helper.assertTrue(caster.hasEffect(YellowTemperanceAddon.EROSION),
                    "The caster's own erosion on the caster ended");
        }
        finally {
            caster.discard();
        }
        helper.succeed();
    }

    // YT2: another user's disguise, its size and his state end through the module's own end; one out of the box and
    // the caster's own stay.
    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID,
            batch = "yt_nullification_disguise", timeoutTicks = 40)
    public static void anotherUsersDisguiseEndsByItsOwnPath(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        FakePlayer other = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "YTNullifyOther"));
        Zombie caster = disguised(level, centre);
        Zombie outside = disguised(level, new Vec3(awayFrom(centre), centre.y, centre.z));
        try {
            other.setPos(centre.x, centre.y, centre.z);
            other.setNoGravity(true);
            level.addNewPlayer(other);
            StandPower power = PowerClass.STAND.attachGet(other);
            power.setStand(YellowTemperanceAddon.YELLOW_TEMPERANCE.get());
            power.getStandInstance().orElseThrow().addPart(StandPart.ARMS);
            power.skipProgression();
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(YellowTemperanceAddon.YELLOW_TEMPERANCE.get().summon(other, power),
                    "Fixture: Yellow Temperance's summon failed");
            YellowTemperanceControllerEntity controller = YellowTemperanceAddon.controller(other);
            helper.assertTrue(controller != null, "Fixture: the summon made no Yellow Temperance controller");
            controller.beginSelection(DisguiseMode.ENTITY);
            controller.applyEntityOrStandDisguise(DisguiseMode.ENTITY, VILLAGER, BIG);
            controller.setDollEnabled(true);
            helper.assertTrue(controller.isDisguised() && heightScale(other) > 1.1F && controller.isDollEnabled(),
                    "Fixture: the other user's disguise or the doll did not go on");

            StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);

            helper.assertTrue(YellowTemperanceDisguiseState.of(other).isEmpty(),
                    "The other user's state is still on: " + YellowTemperanceDisguiseState.of(other));
            helper.assertTrue(heightScale(other) == 1.0F,
                    "The other user kept the disguise's size: " + heightScale(other));
            helper.assertTrue(YellowTemperanceDisguiseState.of(outside).isDisguised() && heightScale(outside) > 1.1F,
                    "A disguise out of the box ended: " + YellowTemperanceDisguiseState.of(outside));
            helper.assertTrue(YellowTemperanceDisguiseState.of(caster).isDisguised() && heightScale(caster) > 1.1F,
                    "The caster's own disguise ended: " + YellowTemperanceDisguiseState.of(caster));
            LogUtils.getLogger().info("R773_YT_NULLIFY_PASS disguise");
        }
        finally {
            caster.discard();
            outside.discard();
            if (!other.isRemoved()) {
                level.removePlayerImmediately(other, Entity.RemovalReason.DISCARDED);
            }
        }
        helper.succeed();
    }

    // four blocks from the centre, towards the middle of its chunk, so that the entity stays in a loaded chunk
    private static double awayFrom(Vec3 centre) {
        double inChunk = centre.x - Math.floor(centre.x / 16.0D) * 16.0D;
        return inChunk < 8.0D ? centre.x + 4.0D : centre.x - 4.0D;
    }

    private static Cow cow(ServerLevel level, Vec3 at, UUID caster) {
        Cow cow = EntityType.COW.create(level);
        cow.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        cow.setNoAi(true);
        cow.setNoGravity(true);
        level.addFreshEntity(cow);
        cow.addEffect(new MobEffectInstance(YellowTemperanceAddon.EROSION, 2000, 0, false, true, true));
        if (caster != null) {
            cow.getPersistentData().putUUID(ErosionService.CASTER_KEY, caster);
        }
        return cow;
    }

    private static Zombie disguised(ServerLevel level, Vec3 at) {
        Zombie zombie = EntityType.ZOMBIE.create(level);
        zombie.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        zombie.setNoAi(true);
        zombie.setNoGravity(true);
        level.addFreshEntity(zombie);
        YellowTemperanceDisguiseState.put(zombie, YellowTemperanceDisguiseState.NONE.withUserDisguise(
                DisguiseMode.ENTITY, Optional.of(VILLAGER), Optional.empty(), ""));
        DisguiseScaleService.apply(zombie, BIG);
        return zombie;
    }

    private static float heightScale(LivingEntity entity) {
        return YellowTemperanceScaleTypes.heightScale().getScaleData(entity).getTargetScale();
    }
}
