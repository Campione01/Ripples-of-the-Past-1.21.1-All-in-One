package rotp.addons.beachboy.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.beachboy.BeachBoyAddon;
import rotp.addons.beachboy.BeachBoyNullification;
import rotp.addons.beachboy.entity.BeachBoyHookEntity;
import rotp.addons.beachboy.util.BeachBoyStandUtil;
import rotp.core.api.stand.StandNullificationEvent;

/**
 * R773 Disabler table, Beach Boy's rows. Each test posts the press with radius 2 around its own cell, in a batch of its
 * own: the press clears the effects and the projectiles of everything in its box.
 */
@GameTestHolder(BeachBoyAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BeachBoyNullificationGameTests {
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");

    private BeachBoyNullificationGameTests() {}

    // BB1: another user's hook on a host in range lets go and goes; one out of range and the caster's own stay.
    @GameTest(template = "empty", templateNamespace = BeachBoyAddon.MOD_ID,
            batch = "rotp_beach_boy_stand_nullification_hook", timeoutTicks = 40)
    public static void anotherUsersHookOnAHostInRangeLetsGo(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        Zombie caster = zombie(level, centre);
        Zombie other = zombie(level, centre);
        Pig ended = pig(level, centre);
        Pig distant = pig(level, centre.add(4.0D, 0.0D, 0.0D));
        Pig mine = pig(level, centre);
        ItemEntity loot = new ItemEntity(level, centre.x, centre.y, centre.z, new ItemStack(Items.DIAMOND));
        loot.setPickUpDelay(32767);
        loot.setNoGravity(true);
        level.addFreshEntity(loot);
        BeachBoyHookEntity endedHook = hook(level, other, ended);
        endedHook.setRemoteControlled(true);
        BeachBoyHookEntity itemHook = hook(level, other, loot);
        BeachBoyHookEntity distantHook = hook(level, other, distant);
        distantHook.setRemoteControlled(true);
        BeachBoyHookEntity mineHook = hook(level, caster, mine);
        mineHook.setRemoteControlled(true);
        helper.assertTrue(BeachBoyStandUtil.isRemotePuppeted(ended) && BeachBoyStandUtil.isRemotePuppeted(distant)
                && BeachBoyStandUtil.isRemotePuppeted(mine), "Fixture: the three creatures are steered by their hooks");

        StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);

        helper.assertTrue(endedHook.isRemoved() && !BeachBoyStandUtil.isRemotePuppeted(ended),
                "Another user's hook on a host in range was not let go and removed");
        helper.assertTrue(itemHook.isRemoved() && !loot.isNoGravity(),
                "Another user's hook on an item in range did not give the item back to the world");
        helper.assertTrue(!distantHook.isRemoved() && BeachBoyStandUtil.isRemotePuppeted(distant),
                "A hook whose host is out of range was ended");
        helper.assertTrue(!mineHook.isRemoved() && BeachBoyStandUtil.isRemotePuppeted(mine),
                "The caster's own hook was ended");
        discard(distantHook, mineHook, distant, mine, ended, loot, caster, other);
        helper.succeed();
    }

    // BB2: another user's planted trap in range is disarmed and goes, on a block or on a creature.
    @GameTest(template = "empty", templateNamespace = BeachBoyAddon.MOD_ID,
            batch = "rotp_beach_boy_stand_nullification_trap", timeoutTicks = 40)
    public static void anotherUsersPlantedTrapInRangeIsDisarmed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        BlockPos block = helper.absolutePos(new BlockPos(1, 2, 1));
        Zombie caster = zombie(level, centre);
        Zombie other = zombie(level, centre);
        Pig trapped = pig(level, centre);
        BeachBoyHookEntity blockTrap = bare(level, other);
        blockTrap.plantTrap(null, block);
        BeachBoyHookEntity creatureTrap = bare(level, other);
        creatureTrap.plantTrap(trapped, null);
        BeachBoyHookEntity distantTrap = bare(level, other);
        distantTrap.plantTrap(null, block.offset(4, 0, 0));
        BeachBoyHookEntity mineTrap = bare(level, caster);
        mineTrap.plantTrap(null, block);
        helper.assertTrue(blockTrap.isTrapArmed() && creatureTrap.isTrapArmed() && distantTrap.isTrapArmed()
                && mineTrap.isTrapArmed(), "Fixture: all four traps are armed");

        StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);

        helper.assertTrue(blockTrap.isRemoved() && !blockTrap.isTrapArmed(),
                "Another user's trap on a block in range stayed planted");
        helper.assertTrue(creatureTrap.isRemoved() && !creatureTrap.isTrapArmed(),
                "Another user's trap on a creature in range stayed planted");
        helper.assertTrue(!distantTrap.isRemoved() && distantTrap.isTrapArmed(),
                "A trap on a block out of range was disarmed");
        helper.assertTrue(!mineTrap.isRemoved() && mineTrap.isTrapArmed(), "The caster's own trap was disarmed");
        discard(distantTrap, mineTrap, trapped, caster, other);
        helper.succeed();
    }

    // BB3: the effect leaves the creatures in range that are not the caster's. Next Album's Collapse is not in this run, so
    // a vanilla effect stands in for it in the answer's own removal; the posted press must leave other effects alone.
    @GameTest(template = "empty", templateNamespace = BeachBoyAddon.MOD_ID,
            batch = "rotp_beach_boy_stand_nullification_effect", timeoutTicks = 40)
    public static void collapseLeavesCreaturesInRangeAndOnlyThatEffect(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        Pig caster = pig(level, centre);
        Pig inRange = pig(level, centre);
        Pig distant = pig(level, centre.add(4.0D, 0.0D, 0.0D));
        for (LivingEntity living : new LivingEntity[] {caster, inRange, distant}) {
            living.addEffect(new MobEffectInstance(MobEffects.GLOWING, 600));
        }
        inRange.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 600, 1));
        StandNullificationEvent.Others event = new StandNullificationEvent.Others(caster, level, centre, 2.0D, DISABLER);

        BeachBoyNullification.clearEffect(event, MobEffects.GLOWING);

        helper.assertTrue(!inRange.hasEffect(MobEffects.GLOWING), "The effect stayed on a creature in range");
        helper.assertTrue(distant.hasEffect(MobEffects.GLOWING), "The effect left a creature out of range");
        helper.assertTrue(caster.hasEffect(MobEffects.GLOWING), "The effect left the caster's own");

        StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);

        helper.assertTrue(inRange.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                "The answer took a vanilla Slowness that is not Collapse off a creature in range");
        discard(caster, inRange, distant);
        helper.succeed();
    }

    private static void discard(Entity... entities) {
        for (Entity entity : entities) {
            entity.discard();
        }
    }

    // not added to the level: a user, or a bare owner, only has to be somebody
    private static Zombie zombie(ServerLevel level, Vec3 at) {
        Zombie zombie = EntityType.ZOMBIE.create(level);
        zombie.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        return zombie;
    }

    private static Pig pig(ServerLevel level, Vec3 at) {
        Pig pig = EntityType.PIG.create(level);
        pig.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        pig.setNoAi(true);
        level.addFreshEntity(pig);
        return pig;
    }

    private static BeachBoyHookEntity bare(ServerLevel level, LivingEntity owner) {
        BeachBoyHookEntity hook = new BeachBoyHookEntity(BeachBoyAddon.BEACH_BOY_HOOK.get(), level);
        hook.setOwner(owner);
        hook.moveTo(owner.getX(), owner.getY(), owner.getZ());
        level.addFreshEntity(hook);
        return hook;
    }

    private static BeachBoyHookEntity hook(ServerLevel level, LivingEntity owner, Entity host) {
        BeachBoyHookEntity hook = bare(level, owner);
        hook.embedIn(host, false);
        return hook;
    }
}
