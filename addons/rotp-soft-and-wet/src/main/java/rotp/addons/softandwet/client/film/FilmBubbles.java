package rotp.addons.softandwet.client.film;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.entity.CombatBubbleEntity;
import rotp.addons.softandwet.entity.EncasementBubbleEntity;
import rotp.addons.softandwet.entity.PlunderBubbleEntity;
import rotp.addons.softandwet.plunder.PlunderContents.Liquid;
import rotp.addons.softandwet.plunder.PlunderKind;

/**
 * What each of our bubbles is as a film (the owner's realistic look): its size, style, what it holds (a tint or a faint
 * sign between the films, never an icon), and the twin that clings to a flying plunder bubble. The renderers and the pop
 * call these; sizes are the bubbles' real diameters (DESIGN.md 6.1) halved.
 */
public final class FilmBubbles {
    /** Film thicknesses in nm: thin enough for bright first-order colours, thicker for the big sagging films. */
    private static final float FILM = 380F;
    private static final float FILM_LIFE = 520F;
    private static final int WATER_TINT = 0xB4DCFF;

    private FilmBubbles() {}

    private static long key(int kind, Entity entity, int part) {
        return (long) kind << 40 | (long) entity.getId() << 4 | part;
    }

    private static float seed(Entity entity) {
        return (entity.getId() * 0.6180339F) % 1F * 10F;
    }

    public static void plunder(PlunderBubbleEntity bubble, Vec3 centre, float partialTick, int light, boolean target) {
        boolean carrying = bubble.isCarrying();
        float grow = Math.min(1F, (bubble.tickCount + partialTick) / 4F);
        float radius = carrying ? 0.3F : 0.25F * (0.35F + 0.65F * grow);
        int content = FilmQueue.STAR;
        int colour = 0;
        if (carrying) {
            PlunderKind kind = bubble.getPlunderKind();
            Liquid liquid = bubble.getCarriedLiquid();
            content = switch (kind) {
                case SIGHT -> FilmQueue.SIGHT;
                case FRICTION -> FilmQueue.FRICTION;
                case SOUND -> FilmQueue.SOUND;
                case ITEMS -> FilmQueue.NONE;
                case MOISTURE -> liquid == Liquid.LAVA ? FilmQueue.LAVA_IN : FilmQueue.WATER_IN;
                case OXYGEN -> bubble.carriesFire() ? FilmQueue.FIRE : FilmQueue.AIR;
                case HEAT -> FilmQueue.HEAT;
                case GAS -> FilmQueue.GAS;
            };
            colour = kind == PlunderKind.GAS && bubble.getGasColor() != 0 ? bubble.getGasColor() : 0x8FA06A;
        }
        float seed = seed(bubble);
        FilmPass.bubble(key(1, bubble, 0), centre, radius, FilmQueue.SOAP, 1F, light, seed, 0, 0F,
                target ? FilmQueue.TARGET : 0, content, colour, 0.035F, FILM);
        if (!carrying) {
            // the smaller twin clinging to its upper side
            Vec3 side = twinOffset(centre, radius);
            FilmPass.bubble(key(1, bubble, 1), centre.add(side), radius * 0.38F, FilmQueue.SOAP, 1F, light, seed + 3F,
                    0, 0F, 0, FilmQueue.NONE, 0, 0.03F, FILM * 0.85F);
        }
    }

    private static Vec3 twinOffset(Vec3 centre, float radius) {
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Vec3 toCam = cam.subtract(centre);
        Vec3 right = toCam.lengthSqr() > 1.0E-6 ? new Vec3(0, 1, 0).cross(toCam).normalize() : new Vec3(1, 0, 0);
        return right.scale(radius * 0.78).add(0, radius * 0.74, 0);
    }

    public static void combat(CombatBubbleEntity bubble, Vec3 centre, int light, boolean spin, boolean target) {
        float seed = seed(bubble);
        int flags = target ? FilmQueue.TARGET : 0;
        if (bubble.getType() == SoftAndWetAddon.EXPLOSIVE_BUBBLE.get()) {
            FilmPass.bubble(key(2, bubble, 0), centre, 0.2F, FilmQueue.SOAP, 1F, light, seed, 0, 0F, flags,
                    spin ? FilmQueue.SPIN : FilmQueue.NONE, 0, 0.04F, FILM);
        } else if (bubble.getType() == SoftAndWetAddon.CHARGED_BOMB_BUBBLE.get()) {
            FilmPass.bubble(key(2, bubble, 0), centre, 0.35F, FilmQueue.CHARGED, 1F, light, seed, 0xFFE2B0, 0.15F, flags,
                    FilmQueue.CORE, 0, 0.03F, FILM);
        } else {
            FilmPass.bubble(key(2, bubble, 0), centre, 0.3F, FilmQueue.SOAP, 1F, light, seed, 0, 0F, flags,
                    FilmQueue.NONE, 0, 0.035F, FILM);
        }
    }

    /** {@code size} is the encasement's diameter around its occupant (or alone, at its placed size). */
    public static void encasement(EncasementBubbleEntity bubble, Vec3 centre, float size, int light, boolean occupied,
            boolean target) {
        int flags = FilmQueue.LIFE | FilmQueue.REFRACT | (target ? FilmQueue.TARGET : 0);
        FilmPass.bubble(key(3, bubble, 0), centre, size / 2F, FilmQueue.SOAP, 1F, light, seed(bubble), 0xE6F4FF,
                occupied ? 0.12F : 0.06F, flags, FilmQueue.NONE, 0, 0.03F, FILM_LIFE);
    }

    /** The water shield round {@code user}'s body, {@code size} across, faded by {@code fade}. */
    public static void waterShield(Entity user, Vec3 centre, float size, float fade, int light) {
        FilmPass.bubble(key(4, user, 0), centre, size / 2F, FilmQueue.WATER, fade, light, seed(user), WATER_TINT, 1F,
                FilmQueue.LIFE | FilmQueue.REFRACT, FilmQueue.NONE, 0, 0.045F, 900F);
    }

    /** The pop of one of our bubbles that left the world at {@code centre}: its film tears and sprays. */
    public static boolean pop(Entity entity, Vec3 centre) {
        if (!FilmPass.active() || !(Minecraft.getInstance().level instanceof net.minecraft.client.multiplayer.ClientLevel level)) {
            return false;
        }
        float radius;
        if (entity instanceof PlunderBubbleEntity bubble) {
            radius = bubble.isCarrying() ? 0.3F : 0.25F;
        } else if (entity instanceof CombatBubbleEntity bubble) {
            radius = bubble.getType() == SoftAndWetAddon.CHARGED_BOMB_BUBBLE.get() ? 0.35F
                    : bubble.getType() == SoftAndWetAddon.EXPLOSIVE_BUBBLE.get() ? 0.2F : 0.3F;
        } else if (entity instanceof EncasementBubbleEntity) {
            radius = 0.95F;
        } else {
            return false;
        }
        int light = LevelRenderer.getLightColor(level, BlockPos.containing(centre));
        FilmPass.pop(level, centre, radius, FilmQueue.SOAP, 0xEAF4FF, light, entity.getId() * 31L + level.getGameTime());
        return true;
    }
}
