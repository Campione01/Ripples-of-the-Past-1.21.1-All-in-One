package rotp.addons.tusk.client;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.TuskEntity;

/** Mounted Assault on the client: the rider's arm pose, the prone target, the two voice cues (0.8.0). */
@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class MountedSkillClient {
    private static final Map<Integer, Integer> VOICES = new HashMap<>();
    private static final Map<Integer, TuskEntity> PRONE = new HashMap<>();
    private static final Set<Integer> SEEN = new HashSet<>();
    private static Level level;

    /** 0.8.0 ArmPose TUSK_MOUNTED_RIDER (two-handed). */
    public static final TuskArmPoses.Transform RIDER = (model, part, entity, side, partial) -> {
        TuskEntity stand = TuskClientState.act4Stand(entity);
        if (stand == null) {
            return;
        }
        float p = Math.min(1.0F, stand.getNailAnimationTicks(partial) / 16.0F);
        model.body.xRot = -0.14F * (float) Math.sin(p * Math.PI);
        model.head.xRot -= 0.12F;
        if (side == HumanoidArm.RIGHT) {
            model.rightArm.xRot = -1.45F - 0.65F * (float) Math.sin(p * Math.PI);
            model.rightArm.yRot = -0.3F;
            model.rightArm.zRot = -0.25F;
        } else {
            model.leftArm.xRot = -0.95F;
            model.leftArm.yRot = 0.6F;
            model.leftArm.zRot = -0.28F;
        }
    };

    private MountedSkillClient() {}

    public static boolean intro(LivingEntity user) {
        TuskEntity stand = TuskClientState.act4Stand(user);
        return stand != null && stand.getNailPhase() == 6;
    }

    public static float proneAmount(LivingEntity user, float partial) {
        TuskEntity stand = PRONE.get(user.getId());
        if (stand == null || !stand.isAlive() || stand.getNailPhase() < 11) {
            return 0.0F;
        }
        return Math.min(1.0F, (stand.getNailPhase() == 11 ? stand.getNailAnimationTicks(partial) : 4.0F) / 4.0F);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (level != mc.level) {
            VOICES.clear();
            PRONE.clear();
            level = mc.level;
        }
        if (level == null) {
            return;
        }
        PRONE.clear();
        SEEN.clear();
        for (TuskEntity stand : TuskSceneIndex.stands()) {
            if (!TuskSceneIndex.live(stand) || !stand.isAlive() || !stand.isMountedAssault()) {
                continue;
            }
            SEEN.add(stand.getId());
            int phase = stand.getNailPhase();
            int voice = phase >= 11 ? 2 : 1;
            if (phase >= 11) {
                PRONE.put(stand.getNailEntityId(), stand);
            }
            if (VOICES.getOrDefault(stand.getId(), 0) != voice) {
                VOICES.put(stand.getId(), voice);
                if ((phase == 6 || phase == 11) && stand.getNailTicks() <= 4) {
                    mc.getSoundManager().play(new Voice(stand, voice));
                }
            }
        }
        VOICES.keySet().retainAll(SEEN);
    }

    private static final class Voice extends AbstractTickableSoundInstance {
        private final TuskEntity stand;
        private final int stage;

        Voice(TuskEntity stand, int stage) {
            super(stage == 1
                    ? (stand.isMountedGolden() ? TuskAddon.JOHNNY_PERFECT_GOLDEN_SPIN.get()
                            : TuskAddon.JOHNNY_WHO_IS_SACRIFICE.get())
                    : TuskAddon.JOHNNY_BARRAGE3.get(), SoundSource.PLAYERS, RandomSource.create());
            this.stand = stand;
            this.stage = stage;
            this.volume = 1.0F;
            this.pitch = 1.0F;
            follow();
        }

        private void follow() {
            LivingEntity source = stage == 2 ? stand : stand.getUser();
            if (source != null) {
                x = source.getX();
                y = source.getEyeY();
                z = source.getZ();
            }
        }

        @Override
        public void tick() {
            if (stand.isAlive() && stand.isMountedAssault() && stand.level() == Minecraft.getInstance().level
                    && (stand.getNailPhase() >= 11 ? 2 : 1) == stage) {
                follow();
            } else {
                stop();
            }
        }
    }
}
