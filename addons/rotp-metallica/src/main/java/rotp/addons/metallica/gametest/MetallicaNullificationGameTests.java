package rotp.addons.metallica.gametest;

import java.util.ArrayList;
import java.util.List;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.metallica.MetallicaAddon;
import rotp.addons.metallica.state.MetallicaInvisibilityState.ClearReason;
import rotp.core.api.stand.StandNullificationEvent;

/** R773: Gold Experience Requiem's Disabler against Metallica's lack of iron (MT1) and invisibility (MT2). */
@GameTestHolder(MetallicaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MetallicaNullificationGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");

    private MetallicaNullificationGameTests() {}

    // MT1: another user's lack of iron in range ends, state and effect; one out of range and the caster's own stay
    @GameTest(template = "empty", batch = "metallica_stand_nullification_iron", timeoutTicks = 40)
    public static void aDisablerEndsAnotherUsersLackOfIronInRange(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        Zombie caster = zombie(level, centre);
        Zombie other = zombie(level, centre);
        List<Entity> made = new ArrayList<>();
        try {
            Zombie near = victim(level, helper.absoluteVec(new Vec3(2.5D, 2.0D, 1.5D)), other, made);
            Zombie away = victim(level, helper.absoluteVec(new Vec3(8.5D, 2.0D, 1.5D)), other, made);
            Zombie casters = victim(level, helper.absoluteVec(new Vec3(1.5D, 2.0D, 0.5D)), caster, made);
            helper.assertTrue(near.hasEffect(MetallicaAddon.LACK_OF_IRON)
                            && MetallicaAddon.ironState(near).sourceCount() == 1,
                    "Fixture: the near victim does not carry another user's lack of iron");

            StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);

            helper.assertTrue(!near.hasEffect(MetallicaAddon.LACK_OF_IRON)
                            && MetallicaAddon.ironState(near).sourceCount() == 0,
                    "Another user's lack of iron in range ends, the effect and the state");
            helper.assertTrue(away.hasEffect(MetallicaAddon.LACK_OF_IRON)
                            && MetallicaAddon.ironState(away).sourceCount() == 1,
                    "A lack of iron out of range stays");
            helper.assertTrue(casters.hasEffect(MetallicaAddon.LACK_OF_IRON)
                            && MetallicaAddon.ironState(casters).sourceCount() == 1,
                    "A lack of iron the caster put on stays");
            LOGGER.info("R773_METALLICA_NULLIFY_PASS iron near_ended={} away_kept={} casters_kept={}",
                    !near.hasEffect(MetallicaAddon.LACK_OF_IRON), away.hasEffect(MetallicaAddon.LACK_OF_IRON),
                    casters.hasEffect(MetallicaAddon.LACK_OF_IRON));
        }
        finally {
            made.forEach(Entity::discard);
        }
        helper.succeed();
    }

    // Owner #856: who nullifies gets back the iron somebody else took; a nullification of one creature leaves whoever
    // stands beside it alone
    @GameTest(template = "empty", batch = "metallica_stand_nullification_self", timeoutTicks = 40)
    public static void whoNullifiesIsFreedOfAnothersLackOfIron(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        Zombie other = zombie(level, centre);
        List<Entity> made = new ArrayList<>();
        try {
            Zombie caster = victim(level, centre, other, made);
            StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);
            helper.assertTrue(!caster.hasEffect(MetallicaAddon.LACK_OF_IRON)
                            && MetallicaAddon.ironState(caster).sourceCount() == 0,
                    "Another user's lack of iron stayed on who nullifies");

            Zombie target = victim(level, centre, other, made);
            Zombie beside = victim(level, centre, other, made);
            StandNullificationEvent.postStandTarget(caster, target, DISABLER);
            helper.assertTrue(!target.hasEffect(MetallicaAddon.LACK_OF_IRON)
                            && beside.hasEffect(MetallicaAddon.LACK_OF_IRON)
                            && MetallicaAddon.ironState(beside).sourceCount() == 1,
                    "The nullification of one creature reached the one beside it, or not its target");
        }
        finally {
            made.forEach(Entity::discard);
        }
        helper.succeed();
    }

    // MT2: another user's invisibility in range ends by the user's own clear; one out of range and the caster's stay
    @GameTest(template = "empty", batch = "metallica_stand_nullification_invisibility", timeoutTicks = 40)
    public static void aDisablerEndsAnotherUsersInvisibilityInRange(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer caster = user(helper, new BlockPos(1, 2, 1));
        ServerPlayer near = user(helper, new BlockPos(2, 2, 2));
        ServerPlayer away = user(helper, new BlockPos(8, 2, 1));
        try {
            Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
            helper.assertTrue(MetallicaAddon.invisibility(caster).activate(caster)
                            && MetallicaAddon.invisibility(near).activate(near)
                            && MetallicaAddon.invisibility(away).activate(away),
                    "Fixture: the three users' invisibility did not start");

            StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);

            helper.assertTrue(!MetallicaAddon.invisibility(near).active()
                            && MetallicaAddon.invisibility(near).lastClearReason() == ClearReason.NULLIFIED,
                    "Another user's invisibility in range ends by the user's own clear: "
                            + MetallicaAddon.invisibility(near).lastClearReason());
            helper.assertTrue(MetallicaAddon.invisibility(away).active() && away.hasEffect(MobEffects.INVISIBILITY),
                    "An invisibility out of range stays");
            helper.assertTrue(MetallicaAddon.invisibility(caster).active() && caster.hasEffect(MobEffects.INVISIBILITY),
                    "The caster's own invisibility stays");
            LOGGER.info("R773_METALLICA_NULLIFY_PASS invisibility near_ended={} away_kept={} caster_kept={}",
                    !MetallicaAddon.invisibility(near).active(), MetallicaAddon.invisibility(away).active(),
                    MetallicaAddon.invisibility(caster).active());
        }
        finally {
            caster.discard();
            near.discard();
            away.discard();
        }
        helper.succeed();
    }

    // an un-added mob stands for a user: only its UUID and its place matter to the answers
    private static Zombie zombie(ServerLevel level, Vec3 at) {
        Zombie zombie = EntityType.ZOMBIE.create(level);
        zombie.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        return zombie;
    }

    private static Zombie victim(ServerLevel level, Vec3 at, Zombie owner, List<Entity> made) {
        Zombie victim = zombie(level, at);
        victim.setNoAi(true);
        victim.setNoGravity(true);
        victim.setSilent(true);
        level.addFreshEntity(victim);
        made.add(victim);
        MetallicaAddon.ironState(victim).mark(victim, owner);
        victim.addEffect(new MobEffectInstance(MetallicaAddon.LACK_OF_IRON, 600, 0, false, false, true));
        return victim;
    }

    private static ServerPlayer user(GameTestHelper helper, BlockPos pos) {
        ServerPlayer player = MetallicaNoCapGameTests.makeServerPlayer(helper.getLevel(), helper.absolutePos(pos));
        player.setNoGravity(true);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }
}
