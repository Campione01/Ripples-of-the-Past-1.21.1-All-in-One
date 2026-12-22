package rotp.core.mixin.entity_like_player.puppetcontrol.mob.accessors;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.monster.Slime;

@Mixin(Slime.class)
public interface SlimeInvoker {
	@Invoker("getJumpSound") SoundEvent callGetJumpSound();
	@Invoker("getSoundVolume") float callGetSoundVolume();
	@Invoker("getSoundPitch") float callGetSoundPitch();
}
