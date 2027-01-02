package rotp.addons.softandwet.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.encasement.Encasement;
import rotp.addons.softandwet.entity.EncasementBubbleEntity;

@GameTestHolder(SoftAndWetAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EncasementUnloadGameTests {
    @GameTest(template = "empty", batch = "sw_encasement_unload")
    public static void unloadReleasesEitherEndOfAnEncasement(GameTestHelper helper) throws ReflectiveOperationException {
        ServerLevel open = helper.getLevel();
        ServerLevel leaving = open.getServer().getLevel(Level.END);
        helper.assertTrue(leaving != null && leaving != open, "The scene needs two distinct levels");
        LivingEntity local = EntityType.PIG.create(leaving);
        LivingEntity moved = EntityType.PIG.create(open);
        LivingEntity stranded = EntityType.PIG.create(leaving);
        LivingEntity kept = EntityType.PIG.create(open);
        var type = SoftAndWetAddon.ENCASING_BUBBLE.get();
        EncasementBubbleEntity localBubble = type.create(leaving);
        EncasementBubbleEntity oldBubble = type.create(leaving);
        EncasementBubbleEntity movedBubble = type.create(open);
        EncasementBubbleEntity keptBubble = type.create(open);
        // isEncased already hides a pair split across levels, even if the map still owns both.
        Field field = Encasement.class.getDeclaredField("ACTIVE");
        field.setAccessible(true);
        Map<?, ?> active = (Map<?, ?>) field.get(null);
        try {
            Encasement.track(local, localBubble);
            Encasement.track(moved, oldBubble);
            Encasement.track(stranded, movedBubble);
            Encasement.track(kept, keptBubble);
            helper.assertTrue(Encasement.isEncased(local) && Encasement.isEncased(kept)
                            && active.get(moved) == oldBubble && active.get(stranded) == movedBubble,
                    "The four encasements were not tracked");

            // Only notify Encasement. The server still uses the End after this scene.
            for (Method handler : Encasement.class.getDeclaredMethods()) {
                if (handler.getParameterCount() == 1 && handler.getParameterTypes()[0] == LevelEvent.Unload.class) {
                    handler.setAccessible(true);
                    handler.invoke(null, new LevelEvent.Unload(leaving));
                }
            }
            helper.assertFalse(active.containsKey(local), "The unloaded level still owns an encasement");
            helper.assertFalse(active.containsKey(moved), "The bubble still holds the unloaded level");
            helper.assertFalse(active.containsKey(stranded), "The occupant still holds the unloaded level");
            helper.assertTrue(active.get(kept) == keptBubble, "The other level lost its encasement");
        }
        finally {
            Encasement.untrack(local, localBubble);
            Encasement.untrack(moved, oldBubble);
            Encasement.untrack(stranded, movedBubble);
            Encasement.untrack(kept, keptBubble);
        }
        helper.succeed();
    }
}
