package rotp.addons.whitesnake;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import rotp.addons.whitesnake.buffdisc.DiscItem;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.core.JojoRegistries;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;

import rotp.addons.whitesnake.blindness.BlindnessState;
import rotp.addons.whitesnake.blockentity.MeltHeartBlockEntity;
import rotp.addons.whitesnake.disc.DiscPayload;
import rotp.addons.whitesnake.disguise.WhitesnakeDisguiseState;
import rotp.addons.whitesnake.entity.WhitesnakeEntity;
import rotp.addons.whitesnake.entity.projectile.DiscProjectile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Whitesnake's answer to the Stand nullification (R773): another user's Whitesnake gives up what it keeps up in range,
 * the caster's own and what lies outside the range stay. Everything stands in the structure's own column: the range is
 * the 2-block box around the caster, and "far" is 6 blocks above it.
 */
@GameTestHolder(WhitesnakeAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WhitesnakeNullificationGameTests {
    private static final String TEMPLATES = "rotp_ws_memory";
    private static final String BATCH = "rotp_whitesnake_stand_nullification";
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");
    private static final ResourceLocation STAR_PLATINUM =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "star_platinum");
    private static final ResourceLocation DISGUISE = ResourceLocation.withDefaultNamespace("villager");
    private static final double RADIUS = 2.0D;
    private static final Vec3 CENTRE = new Vec3(0.5D, 2.0D, 0.5D);
    private static final Vec3 NEAR = new Vec3(0.5D, 3.0D, 0.5D);
    private static final Vec3 FAR = new Vec3(0.5D, 8.0D, 0.5D);

    private WhitesnakeNullificationGameTests() {}

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = BATCH, timeoutTicks = 20)
    public static void aDiscAnotherUserThrewDropsItsDiscWhereItFlies(GameTestHelper helper) {
        List<Player> users = new ArrayList<>();
        List<Entity> added = new ArrayList<>();
        try {
            Player caster = whitesnakeUser(helper, users, "ws-null-disc-a", CENTRE);
            Player other = whitesnakeUser(helper, users, "ws-null-disc-b", NEAR);
            DiscProjectile thrown = disc(helper, added, other, NEAR);
            DiscProjectile own = disc(helper, added, caster, CENTRE);
            DiscProjectile far = disc(helper, added, other, FAR);
            Vec3 where = thrown.position();

            nullify(helper, caster);

            List<ItemEntity> dropped = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
                    new AABB(where, where).inflate(0.5D),
                    item -> StandDiscItem.getStandInstance(item.getItem()) != null);
            added.addAll(dropped);
            helper.assertTrue(thrown.isRemoved(), "Another user's disc in flight in range flew on");
            helper.assertTrue(dropped.size() == 1 && STAR_PLATINUM.equals(
                            StandDiscItem.getStandInstance(dropped.get(0).getItem()).getStandId()),
                    "The Stand disc it carried did not drop where it was: " + dropped.size());
            helper.assertTrue(!own.isRemoved(), "The caster's own disc in flight ended");
            helper.assertTrue(!far.isRemoved(), "A disc above the range ended");
            helper.succeed();
        }
        finally {
            cleanUp(users, added);
        }
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = BATCH, timeoutTicks = 20)
    public static void anotherUsersMeltAndDiscExplosionsInRangeEnd(GameTestHelper helper) {
        List<Player> users = new ArrayList<>();
        List<Entity> added = new ArrayList<>();
        List<BlockPos> melts = new ArrayList<>();
        try {
            Player caster = whitesnakeUser(helper, users, "ws-null-melt-a", CENTRE);
            Player other = whitesnakeUser(helper, users, "ws-null-melt-b", NEAR);
            BlockPos othersMelt = melt(helper, melts, other, new BlockPos(0, 1, 0));
            BlockPos ownMelt = melt(helper, melts, caster, new BlockPos(0, 0, 0));
            BlockPos farMelt = melt(helper, melts, other, new BlockPos(0, 8, 0));
            Pig marked = pig(helper, added, CENTRE);
            Pig ownMark = pig(helper, added, CENTRE);
            Pig farPig = pig(helper, added, FAR);
            marked.addEffect(new MobEffectInstance(WhitesnakeAddon.MELT_HEART_EFFECT, 200, 0));
            farPig.addEffect(new MobEffectInstance(WhitesnakeAddon.MELT_HEART_EFFECT, 200, 0));
            explosionBy(other, marked);
            explosionBy(other, farPig);
            explosionBy(other, caster);
            explosionBy(caster, ownMark);

            nullify(helper, caster);

            ServerLevel level = helper.getLevel();
            helper.assertTrue(level.getBlockState(othersMelt).isAir(), "Another user's melt in range stayed");
            helper.assertTrue(level.getBlockState(ownMelt).is(WhitesnakeAddon.MELT_HEART_BLOCK.get()),
                    "The caster's own melt went");
            helper.assertTrue(level.getBlockState(farMelt).is(WhitesnakeAddon.MELT_HEART_BLOCK.get()),
                    "A melt above the range went");
            helper.assertTrue(!marked.hasEffect(WhitesnakeAddon.MELT_HEART_EFFECT),
                    "Melt Your Heart stayed on a creature in range");
            helper.assertTrue(!pending(marked) && !pending(caster),
                    "Another user's disc explosion waits on in range, the caster's included");
            helper.assertTrue(pending(ownMark), "The caster's own disc explosion ended");
            helper.assertTrue(farPig.hasEffect(WhitesnakeAddon.MELT_HEART_EFFECT) && pending(farPig),
                    "A creature above the range lost its melt or explosion");
            helper.succeed();
        }
        finally {
            for (BlockPos pos : melts) {
                helper.getLevel().removeBlock(pos, false);
            }
            cleanUp(users, added);
        }
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = BATCH, timeoutTicks = 20)
    public static void anotherUsersBlindnessAndDisguiseInRangeEnd(GameTestHelper helper) {
        List<Player> users = new ArrayList<>();
        try {
            Player caster = whitesnakeUser(helper, users, "ws-null-look-a", CENTRE);
            Player other = whitesnakeUser(helper, users, "ws-null-look-b", NEAR);
            Player far = whitesnakeUser(helper, users, "ws-null-look-c", FAR);
            for (Player user : users) {
                WhitesnakeAddon.blindnessState(user).activate(user);
                disguise(helper, user);
            }

            nullify(helper, caster);

            BlindnessState blindness = WhitesnakeAddon.blindnessState(other);
            helper.assertTrue(!blindness.isActive() && !other.hasEffect(MobEffects.BLINDNESS),
                    "Another user's own Blindness in range stayed");
            helper.assertTrue(!WhitesnakeDisguiseState.of(other).isDisguised() && !stand(other).isDisguised(),
                    "Another user's disguise in range stayed");
            for (Player kept : List.of(caster, far)) {
                helper.assertTrue(WhitesnakeAddon.blindnessState(kept).isActive()
                                && kept.hasEffect(MobEffects.BLINDNESS)
                                && WhitesnakeDisguiseState.of(kept).isDisguised()
                                && stand(kept).isDisguised(),
                        "The Blindness or disguise of " + kept.getGameProfile().getName() + " ended");
            }
            helper.succeed();
        }
        finally {
            cleanUp(users, List.of());
        }
    }

    // The blast of an explosion disc is as wide as its strength at size 1; the body size of its user scales it.
    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = BATCH, timeoutTicks = 20)
    public static void theDiscExplosionReachesByTheUsersBodySize(GameTestHelper helper) {
        List<Player> users = new ArrayList<>();
        List<Entity> added = new ArrayList<>();
        try {
            Player user = whitesnakeUser(helper, users, "ws-size-blast", CENTRE);
            for (double size : new double[] {0.5D, 1.0D, 2.0D}) {
                user.getAttribute(Attributes.SCALE).setBaseValue(size);
                boolean near = blastReaches(helper, added, user, 1.6D);
                boolean far = blastReaches(helper, added, user, 2.6D);
                helper.assertTrue(near == size >= 1.0D && far == size > 1.0D, "At size " + size
                        + " a blast of strength 2 reached 1.6 blocks: " + near + ", 2.6 blocks: " + far);
            }
            helper.succeed();
        }
        finally {
            cleanUp(users, added);
        }
    }

    private static boolean blastReaches(GameTestHelper helper, List<Entity> added, Player user, double up) {
        Pig marked = pig(helper, added, FAR);
        Pig bystander = pig(helper, added, FAR.add(0.0D, up, 0.0D));
        explosionBy(user, marked);
        for (int tick = 0; tick <= 40; tick++) {
            DiscItem.tickPendingExplosion(marked);
        }
        helper.assertTrue(!pending(marked) && marked.getHealth() < marked.getMaxHealth(),
                "Fixture: the disc explosion did not go off");
        boolean reached = bystander.getHealth() < bystander.getMaxHealth();
        marked.discard();
        bystander.discard();
        return reached;
    }

    private static void nullify(GameTestHelper helper, Player caster) {
        StandNullificationEvent.post(caster, helper.absoluteVec(CENTRE), RADIUS, DISABLER);
    }

    // A fake server player in the level with Whitesnake out beside him; it never ticks, so nothing changes until asked.
    private static Player whitesnakeUser(GameTestHelper helper, List<Player> users, String name, Vec3 relative) {
        ServerLevel level = helper.getLevel();
        Player user = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), name));
        user.getAbilities().instabuild = false;
        Vec3 pos = helper.absoluteVec(relative);
        user.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
        helper.assertTrue(level.addFreshEntity(user), "Fixture: could not add " + name);
        users.add(user);
        StandPower power = StandPower.get(user);
        helper.assertTrue(power != null, "Fixture: " + name + " has no Stand attachment");
        power.setStand(WhitesnakeAddon.WHITESNAKE.get());
        power.skipProgression();
        helper.assertTrue(WhitesnakeAddon.WHITESNAKE.get().summon(user, power)
                        && power.getSummonedStandEntity() instanceof WhitesnakeEntity,
                "Fixture: " + name + "'s Whitesnake did not come out");
        power.getSummonedStandEntity().setPos(user.position());
        return user;
    }

    private static WhitesnakeEntity stand(Player user) {
        return (WhitesnakeEntity) StandPower.get(user).getSummonedStandEntity();
    }

    private static DiscProjectile disc(GameTestHelper helper, List<Entity> added, Player thrower, Vec3 relative) {
        StandType standType = JojoRegistries.DEFAULT_STANDS_REG.get(STAR_PLATINUM);
        helper.assertTrue(standType != null, "Fixture: no Star Platinum to put on a disc");
        StandEntity stand = StandPower.get(thrower).getSummonedStandEntity();
        DiscProjectile disc = new DiscProjectile(stand, helper.getLevel());
        disc.setPayload(new DiscPayload(DiscPayload.Type.STAND_DISC, InteractionHand.MAIN_HAND,
                StandDiscItem.withStand(new StandInstance(standType)), new CompoundTag()), true);
        Vec3 pos = helper.absoluteVec(relative);
        disc.setPos(pos.x, pos.y, pos.z);
        disc.setDeltaMovement(Vec3.ZERO);
        disc.setNoGravity(true);
        helper.assertTrue(helper.getLevel().addFreshEntity(disc), "Fixture: could not add a disc");
        added.add(disc);
        return disc;
    }

    private static BlockPos melt(GameTestHelper helper, List<BlockPos> melts, Player owner, BlockPos relative) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(relative);
        level.setBlock(pos, WhitesnakeAddon.MELT_HEART_BLOCK.get().defaultBlockState(), 3);
        melts.add(pos);
        helper.assertTrue(level.getBlockEntity(pos) instanceof MeltHeartBlockEntity,
                "Fixture: the melt at " + relative + " has no block entity");
        ((MeltHeartBlockEntity) level.getBlockEntity(pos)).initialize(owner.getUUID());
        return pos;
    }

    private static Pig pig(GameTestHelper helper, List<Entity> added, Vec3 relative) {
        Pig pig = helper.spawn(EntityType.PIG, relative);
        pig.setNoAi(true);
        pig.setNoGravity(true);
        added.add(pig);
        return pig;
    }

    // As a thrown disc's effect sets it: inside the thrower's Stand damage context, which names him its owner.
    private static void explosionBy(Player owner, LivingEntity target) {
        try (var running = StandDamageContext.enter(StandPower.get(owner))) {
            WhitesnakeAddon.buffDiscState(target).scheduleExplosion(40, 2.0F);
        }
    }

    private static boolean pending(LivingEntity entity) {
        return WhitesnakeAddon.buffDiscState(entity).hasPendingExplosion();
    }

    private static void disguise(GameTestHelper helper, Player user) {
        WhitesnakeEntity stand = stand(user);
        WhitesnakeEntity.SelectionSession session = stand.beginDisguiseSelection(user);
        helper.assertTrue(session != null && stand.applyDisguise(session.id(), DISGUISE,
                        helper.getLevel().getGameTime()),
                "Fixture: the disguise of " + user.getGameProfile().getName() + " did not go on");
    }

    private static void cleanUp(List<Player> users, List<Entity> added) {
        for (Entity entity : added) {
            entity.discard();
        }
        for (Player user : users) {
            WhitesnakeAddon.buffDiscState(user).cancelExplosion();
            StandPower power = StandPower.get(user);
            if (power != null && power.hasPower() && power.isSummoned()) {
                power.getPowerType().forceUnsummon(user, power);
            }
            user.discard();
        }
    }
}
