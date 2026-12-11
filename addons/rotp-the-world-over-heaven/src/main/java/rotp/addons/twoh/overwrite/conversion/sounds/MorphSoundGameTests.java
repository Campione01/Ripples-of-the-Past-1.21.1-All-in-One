package rotp.addons.twoh.overwrite.conversion.sounds;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.addons.twoh.overwrite.conversion.sounds.mixin.MorphSoundAccess;
import rotp.addons.twoh.overwrite.conversion.sounds.mixin.MorphWaterAccess;

/** ADDENDUM-61 M6: a morphed player's hurt, death and ambient sounds are his species', and a player's again after. */
@GameTestHolder("rotp_twoh")
@PrefixGameTestTemplate(false)
public final class MorphSoundGameTests {
    private MorphSoundGameTests() {}

    private static String said(SoundEvent sound) {
        return sound == null ? "none" : sound.getLocation().toString();
    }

    @GameTest(template = "empty", batch = "morph_sounds")
    public static void morphedPlayerHurtsAndDiesInHisSpeciesVoice(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        var voice = (MorphSoundAccess) (Object) player;
        var generic = player.damageSources().generic();
        try {
            helper.assertTrue(voice.twoh$hurtSound(generic) == SoundEvents.PLAYER_HURT
                    && voice.twoh$deathSound() == SoundEvents.PLAYER_DEATH && voice.twoh$soundVolume() == 1.0F,
                    "A61_M6_PLAYER_VOICE_BEFORE_MORPH: " + said(voice.twoh$hurtSound(generic)));
            helper.assertTrue(ConversionMorphs.apply(player, EntityType.ZOMBIE, false), "A61_M6_ZOMBIE_FORM_REFUSED");
            helper.assertTrue(voice.twoh$hurtSound(generic) == SoundEvents.ZOMBIE_HURT
                    && voice.twoh$deathSound() == SoundEvents.ZOMBIE_DEATH && voice.twoh$soundVolume() == 1.0F,
                    "A61_M6_ZOMBIE_VOICE_MISSING: " + said(voice.twoh$hurtSound(generic)) + " " + said(voice.twoh$deathSound()));
            helper.assertTrue(ConversionMorphs.apply(player, EntityType.GHAST, false), "A61_M6_GHAST_FORM_REFUSED");
            helper.assertTrue(voice.twoh$hurtSound(generic) == SoundEvents.GHAST_HURT
                    && voice.twoh$deathSound() == SoundEvents.GHAST_DEATH && voice.twoh$soundVolume() == 5.0F,
                    "A61_M6_GHAST_VOICE_OR_VOLUME_MISSING: " + said(voice.twoh$hurtSound(generic)) + " "
                            + voice.twoh$soundVolume());
            ConversionMorphs.clear(player);
            helper.assertTrue(voice.twoh$hurtSound(generic) == SoundEvents.PLAYER_HURT
                    && voice.twoh$deathSound() == SoundEvents.PLAYER_DEATH && voice.twoh$soundVolume() == 1.0F,
                    "A61_M6_PLAYER_VOICE_NOT_RESTORED: " + said(voice.twoh$hurtSound(generic)));
        } finally {
            ConversionMorphs.clear(player);
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "morph_sounds")
    public static void morphedGuardianSoundsWetOnlyInWater(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        var voice = (MorphSoundAccess) (Object) player;
        var generic = player.damageSources().generic();
        try {
            helper.assertTrue(ConversionMorphs.apply(player, EntityType.GUARDIAN, false), "A61_M6_GUARDIAN_FORM_REFUSED");
            ((MorphWaterAccess) (Object) player).twoh$setTouchingWater(false);
            SoundEvent land = voice.twoh$hurtSound(generic);
            ((MorphWaterAccess) (Object) player).twoh$setTouchingWater(true);
            SoundEvent water = voice.twoh$hurtSound(generic);
            helper.assertTrue(land == SoundEvents.GUARDIAN_HURT_LAND && water == SoundEvents.GUARDIAN_HURT,
                    "A61_M6_GUARDIAN_WATER_VOICE_WRONG: " + said(land) + " " + said(water));
        } finally {
            ConversionMorphs.clear(player);
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "morph_sounds")
    public static void morphedPlayerMakesHisSpeciesAmbientSound(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        try {
            helper.assertTrue(MorphSounds.tickAmbient(player) == null && MorphSounds.ambientTime(player) == 0,
                    "A61_M6_AMBIENT_WITHOUT_FORM");
            helper.assertTrue(ConversionMorphs.apply(player, EntityType.ZOMBIE, false), "A61_M6_ZOMBIE_FORM_REFUSED");
            MorphSounds.tickAmbient(player);
            MorphSounds.setAmbientTime(player, 1000);
            SoundEvent sound = MorphSounds.tickAmbient(player);
            helper.assertTrue(sound == SoundEvents.ZOMBIE_AMBIENT && MorphSounds.ambientTime(player) == -80,
                    "A61_M6_ZOMBIE_AMBIENT_MISSING: " + said(sound) + " " + MorphSounds.ambientTime(player));
            MorphSounds.setAmbientTime(player, 500);
            player.invulnerableTime = 0;
            // a fresh player is spawn-invulnerable for 3 s; this source is not stopped by it
            boolean hurt = player.hurt(player.damageSources().fellOutOfWorld(), 1.0F);
            helper.assertTrue(hurt && MorphSounds.ambientTime(player) == -80,
                    "A61_M6_AMBIENT_NOT_QUIET_AFTER_HURT: hurt " + hurt + ", timer " + MorphSounds.ambientTime(player));
            ConversionMorphs.clear(player);
            MorphSounds.setAmbientTime(player, 1000);
            helper.assertTrue(MorphSounds.tickAmbient(player) == null && MorphSounds.ambientTime(player) == 0,
                    "A61_M6_AMBIENT_AFTER_FORM_ENDED");
        } finally {
            ConversionMorphs.clear(player);
            player.discard();
        }
        helper.succeed();
    }
}
