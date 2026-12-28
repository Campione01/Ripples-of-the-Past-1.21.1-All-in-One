package rotp.addons.novemberrain.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;

import rotp.addons.novemberrain.NovemberRainAddon;
import rotp.addons.novemberrain.NovemberRainStandEntity;
import rotp.addons.novemberrain.NovemberRainZones;
import rotp.addons.novemberrain.ability.RainBarrierAbility;
import rotp.addons.novemberrain.ability.RainShieldAbility;
import rotp.addons.novemberrain.rainfx.RainColumnBounds;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * What November Rain's user and those near it see and hear, read on the client from what the server already sends.
 * Jodio is told when the rain over his head leaves him (the Stand more than a step and a quarter away, as
 * NovemberRainZones.isProtectingUser has it) and when it covers him again. A shot the rain curtain turns aside splashes
 * and glances off. When a followed target leaves the range, the rain falls away from the Stand beside the action-bar
 * message.
 */
@EventBusSubscriber(modid = NovemberRainAddon.MOD_ID, value = Dist.CLIENT)
public final class NovemberRainCues {
    static final String FOLLOW_OUT_OF_RANGE = "rotp_november_rain.message.follow_out_of_range";
    static final SoundEvent COVER_LOST = sound("rain_cover_lost");
    static final SoundEvent COVER_BACK = sound("rain_cover_back");
    static final SoundEvent CURTAIN_SPLASH = sound("rain_curtain_splash");
    static final SoundEvent CURTAIN_RICOCHET = sound("rain_curtain_ricochet");
    static final SoundEvent FOLLOW_END = sound("follow_rain_end");
    /** How far past the curtain a shot is still watched: a fast one crosses this much in a tick. */
    static final double SHOT_MARGIN = 2.0D;
    private static final int NO_STAND = -1;
    private static final int NEVER = Integer.MIN_VALUE;
    private static final EntityTypeTest<Entity, Projectile> PROJECTILES = EntityTypeTest.forClass(Projectile.class);
    private static final Predicate<Projectile> FLYING = Entity::isAlive;
    private static final List<Projectile> SHOTS = new ArrayList<>();
    private static final Int2ObjectOpenHashMap<Vec3> MOTION = new Int2ObjectOpenHashMap<>();
    private static final Int2IntOpenHashMap SEEN = new Int2IntOpenHashMap();
    private static final CoverWatch COVER = new CoverWatch();
    private static int ownStand = NO_STAND;
    private static int tick;

    static {
        SEEN.defaultReturnValue(NEVER);
    }

    private NovemberRainCues() {}

    private static SoundEvent sound(String name) {
        return SoundEvent.createVariableRangeEvent(NovemberRainAddon.id(name));
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.isPaused()) {
            return;
        }
        if (!SEEN.isEmpty()) {
            // a shot no curtain saw this tick has flown off or landed
            ObjectIterator<Int2IntMap.Entry> entries = SEEN.int2IntEntrySet().fastIterator();
            while (entries.hasNext()) {
                Int2IntMap.Entry entry = entries.next();
                if (entry.getIntValue() != tick) {
                    MOTION.remove(entry.getIntKey());
                    entries.remove();
                }
            }
        }
        tick++;
    }

    @SubscribeEvent
    public static void onStandTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof NovemberRainStandEntity stand) || !stand.level().isClientSide()
                || !stand.isAlive()) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && stand.getUser() == player) {
            if (ownStand != stand.getId()) {
                COVER.reset();
                ownStand = stand.getId();
            }
            switch (COVER.observe(NovemberRainZones.isProtectingUser(stand, player), tick)) {
                case LOST -> coverLost(player);
                case BACK -> coverBack(player);
                default -> {}
            }
        }
        EntityActionInstance action = stand.getCurStandAction();
        if (action != null && !action.isOver() && action.getPhase() == ActionPhase.PERFORM
                && (action.ability instanceof RainShieldAbility || action.ability instanceof RainBarrierAbility)) {
            watchShots(stand);
        }
    }

    private static void watchShots(NovemberRainStandEntity stand) {
        try {
            stand.level().getEntities(PROJECTILES, NovemberRainZones.bounds(stand).inflate(SHOT_MARGIN), FLYING, SHOTS);
            for (int i = 0; i < SHOTS.size(); i++) {
                Projectile shot = SHOTS.get(i);
                int id = shot.getId();
                int seen = SEEN.put(id, tick);
                if (seen == tick) {
                    continue;
                }
                Vec3 now = shot.getDeltaMovement();
                Vec3 before = MOTION.put(id, now);
                if (seen == tick - 1 && before != null && CurtainDeflection.redirected(before.x, before.y, before.z,
                        now.x, now.y, now.z, shot.getX() - stand.getX(), shot.getZ() - stand.getZ())) {
                    deflected((ClientLevel) stand.level(), shot);
                }
            }
        }
        finally {
            SHOTS.clear();
        }
    }

    @SubscribeEvent
    public static void onSystemChat(ClientChatReceivedEvent.System event) {
        if (!event.isOverlay() || !(event.getMessage().getContents() instanceof TranslatableContents text)
                || !FOLLOW_OUT_OF_RANGE.equals(text.getKey()) || ownStand == NO_STAND) {
            return;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null && level.getEntity(ownStand) instanceof NovemberRainStandEntity stand) {
            followEnded(level, stand);
        }
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity().getId() == ownStand) {
            COVER.reset();
            ownStand = NO_STAND;
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            forget();
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        forget();
    }

    static void forget() {
        SHOTS.clear();
        MOTION.clear();
        MOTION.trim();
        SEEN.clear();
        SEEN.trim();
        COVER.reset();
        ownStand = NO_STAND;
    }

    /** The last drops run off: they fall across the top of the view, so they are seen in the first person too. */
    private static void coverLost(LocalPlayer player) {
        ClientLevel level = player.clientLevel;
        RandomSource random = level.random;
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F);
        double across = Math.max(Math.sqrt(look.x * look.x + look.z * look.z), 1.0E-4D);
        double rightX = -look.z / across;
        double rightZ = look.x / across;
        for (int i = 0; i < 6; i++) {
            double side = (i / 5.0D - 0.5D) * 0.7D + (random.nextDouble() - 0.5D) * 0.08D;
            level.addParticle(ParticleTypes.FALLING_WATER, eye.x + look.x * 0.5D + rightX * side,
                    eye.y + 0.25D + random.nextDouble() * 0.1D, eye.z + look.z * 0.5D + rightZ * side, 0.0D, 0.0D, 0.0D);
        }
        play(level, eye.x, eye.y, eye.z, COVER_LOST, 0.9F, 1.0F);
    }

    /** The rain closes over the head again: drops in front of the eyes and splashes off the shoulders. */
    private static void coverBack(LocalPlayer player) {
        ClientLevel level = player.clientLevel;
        RandomSource random = level.random;
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F);
        for (int i = 0; i < 10; i++) {
            level.addParticle(ParticleTypes.RAIN, eye.x + look.x * 0.5D + (random.nextDouble() - 0.5D) * 0.8D,
                    eye.y + 0.2D + random.nextDouble() * 0.3D, eye.z + look.z * 0.5D + (random.nextDouble() - 0.5D) * 0.8D,
                    0.0D, 0.0D, 0.0D);
        }
        for (int i = 0; i < 8; i++) {
            double angle = i * Mth.TWO_PI / 8.0D + random.nextDouble() * 0.4D;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            level.addParticle(ParticleTypes.SPLASH, eye.x + cos * 0.35D, eye.y - 0.25D, eye.z + sin * 0.35D,
                    cos * 0.08D, 0.0D, sin * 0.08D);
        }
        play(level, eye.x, eye.y, eye.z, COVER_BACK, 0.6F, 1.0F);
    }

    /** The curtain throws the water it took off the shot out round it, and the shot glances off. */
    private static void deflected(ClientLevel level, Projectile shot) {
        RandomSource random = level.random;
        double x = shot.getX();
        double y = shot.getY();
        double z = shot.getZ();
        for (int i = 0; i < 14; i++) {
            double angle = random.nextDouble() * Mth.TWO_PI;
            double speed = 0.1D + random.nextDouble() * 0.12D;
            level.addParticle(ParticleTypes.SPLASH, x, y, z, Math.cos(angle) * speed, 0.0D, Math.sin(angle) * speed);
        }
        for (int i = 0; i < 4; i++) {
            level.addParticle(ParticleTypes.FALLING_WATER, x + (random.nextDouble() - 0.5D) * 0.4D, y,
                    z + (random.nextDouble() - 0.5D) * 0.4D, 0.0D, 0.0D, 0.0D);
        }
        play(level, x, y, z, CURTAIN_SPLASH, 0.7F, 1.0F);
        play(level, x, y, z, CURTAIN_RICOCHET, 0.6F, 1.1F);
    }

    /** The rain the Stand held over the target lets go: it falls round the Stand and splashes off it. */
    private static void followEnded(ClientLevel level, NovemberRainStandEntity stand) {
        RandomSource random = level.random;
        double x = stand.getX();
        double z = stand.getZ();
        for (int i = 0; i < 16; i++) {
            double angle = i * Mth.TWO_PI / 16.0D + random.nextDouble() * 0.3D;
            double radius = 0.4D + random.nextDouble() * 0.4D;
            double px = x + Math.cos(angle) * radius;
            double pz = z + Math.sin(angle) * radius;
            // the spill leaves from the underside, where the zone's rain starts
            double top = RainColumnBounds.top(stand, px, pz);
            level.addParticle(ParticleTypes.FALLING_WATER, px, top - random.nextDouble() * 0.3D, pz, 0.0D, 0.0D, 0.0D);
        }
        double middle = stand.getY() + stand.getBbHeight() * 0.5D;
        for (int i = 0; i < 10; i++) {
            double angle = random.nextDouble() * Mth.TWO_PI;
            level.addParticle(ParticleTypes.SPLASH, x, middle, z, Math.cos(angle) * 0.12D, 0.0D, Math.sin(angle) * 0.12D);
        }
        play(level, x, middle, z, FOLLOW_END, 0.8F, 1.0F);
    }

    private static void play(ClientLevel level, double x, double y, double z, SoundEvent sound, float volume,
            float pitch) {
        level.playLocalSound(x, y, z, sound, SoundSource.PLAYERS, volume,
                pitch * (0.95F + level.random.nextFloat() * 0.1F), false);
    }
}
