package rotp.core.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.interplay.*;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.magiciansred.MRFlameEntity;
import rotp.core.init.ModDamageTypes;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public class InterplayElementGameTests {
    @GameTest(template = "empty")
    public static void aliasesAndContact(GameTestHelper h) {
        var level = h.getLevel();
        var s = level.damageSources();
        for (DamageSource fire : new DamageSource[]{s.inFire(), s.onFire(), s.source(ModDamageTypes.STAND_PROJECTILE_FIRE)}) {
            h.assertTrue(Interplay.elementsOf(fire).contains(Element.FIRE), fire.toString());
        }
        h.assertTrue(Interplay.elementsOf(s.freeze()).contains(Element.COLD), "freeze");
        h.assertTrue(Interplay.elementsOf(s.lightningBolt()).contains(Element.ELECTRIC), "lightning");
        h.assertTrue(Interplay.elementsOf(s.drown()).contains(Element.WATER), "drowning");
        h.assertTrue(Interplay.elementsOf(new SmallFireball(EntityType.SMALL_FIREBALL, level)).contains(Element.FIRE), "fireball");
        h.assertTrue(Interplay.elementsOf(new MRFlameEntity(EntityType.COW.create(level), level)).contains(Element.FIRE), "MR flame");
        h.assertTrue(!Interplay.elementsOf(Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false))
                .contains(Element.FIRE), "unlit campfire");
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "CueTest"));
        var id = JojoMod.resLoc("flame_rapier");
        h.assertTrue(InterplayCue.markSeen(player, id) && !InterplayCue.markSeen(player, id), "first cue only");
        player.discard();
        h.succeed();
    }
}
