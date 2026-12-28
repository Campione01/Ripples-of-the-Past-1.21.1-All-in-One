package rotp.addons.twoh.client.morph;

import java.util.Map;

import com.google.common.collect.MapMaker;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;

/**
 * The turn, the bend and the wings of an Ender Dragon that is only drawn in a player's place. The game draws a dragon from what it
 * notes in its own tick, and this one has none. Client side.
 */
final class MorphDragonPose {
    /** The dragon of the game is modelled the other way round. */
    private static final float MODEL_TURN_DEGREES = 180;
    /** The tick each picture was last moved on in, for the picture itself: its number is not its own. */
    private static final Map<EnderDragon, Integer> MOVED_IN = new MapMaker().weakKeys().makeMap();

    private MorphDragonPose() {}

    /** Moves the picture on to the wearer's present tick; a second call in the same tick changes nothing. */
    static void follow(LivingEntity wearer, LivingEntity body) {
        if (!(body instanceof EnderDragon dragon)) return;
        Integer before = MOVED_IN.put(dragon, wearer.tickCount);
        int ticks = before == null || wearer.tickCount < before ? dragon.positions.length
                : Math.min(wearer.tickCount - before, dragon.positions.length);
        // As EnderDragon.aiStep has it.
        double speed = Math.hypot(wearer.getX() - wearer.xo, wearer.getZ() - wearer.zo);
        float beat = 0.2F / ((float) speed * 10 + 1) * (float) Math.pow(2, wearer.getY() - wearer.yo);
        for (int tick = 0; tick < ticks; tick++) {
            dragon.posPointer = (dragon.posPointer + 1) % dragon.positions.length;
            dragon.positions[dragon.posPointer][0] = Mth.wrapDegrees(wearer.getYRot() + MODEL_TURN_DEGREES);
            dragon.positions[dragon.posPointer][1] = wearer.getY();
            dragon.oFlapTime = dragon.flapTime;
            dragon.flapTime += beat;
        }
    }
}
