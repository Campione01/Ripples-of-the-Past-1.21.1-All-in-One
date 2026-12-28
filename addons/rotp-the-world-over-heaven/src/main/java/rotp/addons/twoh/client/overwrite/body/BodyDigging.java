package rotp.addons.twoh.client.overwrite.body;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.body.mixin.DigPause;
import rotp.addons.twoh.overwrite.conversion.body.BodyDigPayload;
import rotp.addons.twoh.overwrite.conversion.body.BodyMining;
import rotp.addons.twoh.overwrite.conversion.body.Walkers;
import rotp.addons.twoh.overwrite.conversion.body.WalkingBody;

/** The player's own hand at a walking block, as at one of the world: he mines it for as long as he holds the key and looks at it. */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class BodyDigging {
    /** How long the game waits after a block has been broken before it begins with the next one. */
    private static final int PAUSE_TICKS = 5;
    /** When no crack has shown for so long, the server did not see him at it, and is told again. */
    private static final int UNHEARD_TICKS = 20;
    // ParticleEngine.crack: how far from the edges and off the face a splinter starts, in blocks, its speed and its size.
    private static final double SPLINTER_MARGIN = 0.1;
    private static final float SPLINTER_POWER = 0.2F;
    private static final float SPLINTER_SCALE = 0.6F;

    @Nullable private static WalkingBody digging;
    private static int ticks;
    /** Whether he has gone on with it in this tick. */
    private static boolean held;

    private BodyDigging() {}

    /**
     * He has just pressed the key at this entity.
     *
     * @return whether that is a walking block, which is not fought
     */
    public static boolean start(Entity target) {
        WalkingBody body = Walkers.bodyOf(target);
        if (body == null) return false;
        if (BodyMining.isMinable(body.block())) dig(body);
        return true;
    }

    private static void dig(WalkingBody body) {
        held = true;
        boolean unheard = body == digging && ticks > 0 && ticks % UNHEARD_TICKS == 0 && BodyMining.cracks(body.being()) < 0;
        if (body == digging && !unheard) return;
        if (body != digging) ticks = 0;
        digging = body;
        PacketDistributor.sendToServer(new BodyDigPayload(body.being().getId(), true));
        if (Minecraft.getInstance().player.getAbilities().instabuild) rest();
    }

    private static void rest() {
        ((DigPause) Minecraft.getInstance().gameMode).twoh$pause(PAUSE_TICKS);
    }

    /** One tick in which there is no block of the world under his hand. */
    public static void goOn(boolean leftClick) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!leftClick || !(minecraft.hitResult instanceof EntityHitResult hit)) return;
        WalkingBody body = Walkers.bodyOf(hit.getEntity());
        if (body == null || !BodyMining.isMinable(body.block())) return;
        var click = ClientHooks.onClickInput(0, minecraft.options.keyAttack, InteractionHand.MAIN_HAND);
        if (!click.isCanceled()) {
            DigPause pause = (DigPause) minecraft.gameMode;
            if (pause.twoh$pause() > 0) {
                pause.twoh$pause(pause.twoh$pause() - 1);
                held = true;
            }
            else {
                dig(body);
                if (ticks++ % BodyMining.SOUND_EVERY_TICKS == 0) sound(minecraft, body);
            }
        }
        if (click.shouldSwingHand()) {
            splinter(minecraft, body, hit.getLocation());
            minecraft.player.swing(InteractionHand.MAIN_HAND);
        }
    }

    private static void sound(Minecraft minecraft, WalkingBody body) {
        SoundType sound = body.block().getSoundType(minecraft.level, body.cell(), minecraft.player);
        Vec3 at = body.being().position();
        minecraft.getSoundManager().play(new SimpleSoundInstance(sound.getHitSound(), SoundSource.BLOCKS, (sound.getVolume() + 1) / 8,
                sound.getPitch() * 0.5F, SoundInstance.createUnseededRandom(), at.x, at.y + 0.5, at.z));
    }

    /** ParticleEngine.crack for a block that is in no cell. */
    private static void splinter(Minecraft minecraft, WalkingBody body, Vec3 hit) {
        BlockState block = body.block();
        if (block.getRenderShape() == RenderShape.INVISIBLE || !block.shouldSpawnTerrainParticles()) return;
        ClientLevel level = minecraft.level;
        AABB box = body.being().getBoundingBox();
        Direction side = side(box, hit);
        Vec3 at = new Vec3(along(level, box, side, Direction.Axis.X), along(level, box, side, Direction.Axis.Y),
                along(level, box, side, Direction.Axis.Z));
        BlockPos cell = body.cell();
        minecraft.particleEngine.add(new TerrainParticle(level, at.x, at.y, at.z, 0, 0, 0, block, cell).updateSprite(block, cell)
                .setPower(SPLINTER_POWER).scale(SPLINTER_SCALE));
    }

    private static double along(ClientLevel level, AABB box, Direction side, Direction.Axis axis) {
        if (side.getAxis() == axis) {
            return side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? box.max(axis) + SPLINTER_MARGIN : box.min(axis) - SPLINTER_MARGIN;
        }
        double free = Math.max(0, box.max(axis) - box.min(axis) - 2 * SPLINTER_MARGIN);
        return (box.min(axis) + box.max(axis)) / 2 + (level.random.nextDouble() - 0.5) * free;
    }

    /** The face of this box on which the point lies. */
    private static Direction side(AABB box, Vec3 point) {
        Direction nearest = Direction.UP;
        double least = Double.MAX_VALUE;
        for (Direction side : Direction.values()) {
            Direction.Axis axis = side.getAxis();
            double face = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? box.max(axis) : box.min(axis);
            double off = Math.abs(point.get(axis) - face);
            if (off < least) {
                least = off;
                nearest = side;
            }
        }
        return nearest;
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        if (digging == null) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != digging.being().level()) digging = null;
        else if (!digging.being().isAlive() || Walkers.bodyOf(digging.being()) != digging) {
            digging = null;
            rest();
        }
        else if (!held) {
            PacketDistributor.sendToServer(new BodyDigPayload(digging.being().getId(), false));
            digging = null;
        }
        held = false;
    }
}
