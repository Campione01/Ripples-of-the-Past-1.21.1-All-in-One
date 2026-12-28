package rotp.addons.twoh.overwrite.conversion.abilities;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder("rotp_twoh")
@PrefixGameTestTemplate(false)
public final class MorphAreaContactGameTests {
    private static final BlockPos START = new BlockPos(1, 12, 1);

    private MorphAreaContactGameTests() {}

    @GameTest(template = "empty", batch = "m4LineFangsContact")
    public static void lineFangsStrikeZombieAndExposedDragonHead(GameTestHelper helper) {
        var caster = MorphAbilityFixtures.morph(helper, EntityType.EVOKER, START);
        var dragon = aimAtHead(helper, caster);
        var zombie = zombieAt(helper, dragon.head.position().add(0, 0, 0.6));
        float before = zombie.getHealth();
        var level = helper.getLevel();
        var floor = BlockPos.containing(dragon.head.position()).below();
        var previous = level.getBlockState(floor);
        MorphAbilityGameTests.cleanup(helper, () -> level.setBlockAndUpdate(floor, previous));
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());

        helper.assertTrue(MorphAbilityService.cast(caster, 0), "Evoker did not cast the line");
        var fangs = level.getEntitiesOfClass(EvokerFangs.class, caster.getBoundingBox().inflate(22),
                fang -> fang.getOwner() == caster);
        MorphAbilityGameTests.cleanup(helper, () -> fangs.forEach(EvokerFangs::discard));
        helper.assertValueEqual(fangs.size(), 1, "Only the fourth line fang has a floor");
        var fang = fangs.getFirst();
        // Advance just the fang through its three warmup ticks and eight strike ticks.
        for (int i = 0; i < 11; i++) fang.tick();
        var source = zombie.getLastDamageSource();
        helper.assertTrue(before - zombie.getHealth() == 6 && source != null && source.is(DamageTypes.INDIRECT_MAGIC)
                        && source.getEntity() == caster && source.getDirectEntity() == fang,
                "Line fangs lost the ordinary zombie hit or its owner");
        assertHeadHit(helper, dragon, caster, fang, "Line fangs missed the exposed head");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "m4WitchSplashContact")
    public static void dynamicWitchSplashHitsZombieAndExposedDragonHead(GameTestHelper helper) {
        var caster = MorphAbilityFixtures.morph(helper, EntityType.WITCH, START);
        var dragon = aimAtHead(helper, caster);
        var zombie = zombieAt(helper, dragon.head.position().add(0, 0, 1.5));
        zombie.setHealth(10);
        helper.assertTrue(dragon.isAffectedByPotions() && !dragon.isInvertedHealAndHarm(),
                "Dragon must be eligible for instant harm");
        helper.assertTrue(MorphAbilityService.cast(caster, 0), "Witch did not throw a potion");
        var potions = helper.getLevel().getEntitiesOfClass(ThrownPotion.class, caster.getBoundingBox().inflate(3),
                potion -> potion.getOwner() == caster);
        MorphAbilityGameTests.cleanup(helper, () -> potions.forEach(ThrownPotion::discard));
        helper.assertValueEqual(potions.size(), 1, "Owned witch potion count");
        var potion = potions.getFirst();
        var contents = potion.getItem().get(DataComponents.POTION_CONTENTS);
        helper.assertTrue(contents != null && contents.is(Potions.HARMING), "Witch did not choose instant harm");
        // Remove random spread from the last flight step, keeping the native collision and splash.
        potion.setPos(dragon.head.getBoundingBox().getCenter().add(-1, 0, 0));
        potion.setDeltaMovement(1, 0, 0);
        potion.tick();
        helper.assertTrue(potion.isRemoved() && zombie.getHealth() == 12,
                "Witch splash lost the ordinary zombie's distance-scaled healing");
        assertHeadHit(helper, dragon, caster, potion, "Witch splash missed the exposed head");
        helper.succeed();
    }

    private static Zombie zombieAt(GameTestHelper helper, Vec3 position) {
        var zombie = new Zombie(helper.getLevel());
        zombie.removeFreeWill();
        zombie.setPos(position);
        helper.assertTrue(helper.getLevel().addFreshEntity(zombie), "Could not add the zombie");
        MorphAbilityGameTests.cleanup(helper, zombie::discard);
        return zombie;
    }

    private static ObservedDragon aimAtHead(GameTestHelper helper, ServerPlayer caster) {
        var level = helper.getLevel();
        var dragon = new ObservedDragon(level);
        dragon.setPos(caster.position().add(0, 12, 0));
        helper.assertTrue(level.addFreshEntity(dragon), "Could not add the dragon");
        MorphAbilityGameTests.cleanup(helper, dragon::discard);
        for (var part : dragon.getSubEntities()) part.setPos(dragon.position());
        // At five blocks and below eight health the witch skips slowness, poison and weakness.
        dragon.head.setPos(caster.position().add(5, 0, 0));
        dragon.setHealth(7);
        MorphAbilityFixtures.aim(caster, dragon.head.getBoundingBox().getCenter());
        var wire = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var codec = ActionTarget.STREAM_CODEC_UNRESOLVED_ENTITY_ID;
            codec.encode(wire, new ActionTarget(dragon.head));
            LivingComponentAction.getComponent(caster).entityAim.setTargetFromClient(codec.decode(wire), level);
        } finally {
            wire.release();
        }
        return dragon;
    }

    private static void assertHeadHit(GameTestHelper helper, ObservedDragon dragon, ServerPlayer caster,
            Entity attack, String message) {
        var source = dragon.getLastDamageSource();
        helper.assertTrue(dragon.hits == 1 && dragon.hit == dragon.head && dragon.getHealth() == 1
                        && source != null && source.is(DamageTypes.INDIRECT_MAGIC)
                        && source.getEntity() == caster && source.getDirectEntity() == attack, message);
    }

    private static final class ObservedDragon extends EnderDragon {
        private EnderDragonPart hit;
        private int hits;

        ObservedDragon(ServerLevel level) {
            super(EntityType.ENDER_DRAGON, level);
        }

        @Override
        public boolean hurt(EnderDragonPart part, DamageSource source, float damage) {
            hits++;
            hit = part;
            return super.hurt(part, source, damage);
        }
    }
}
