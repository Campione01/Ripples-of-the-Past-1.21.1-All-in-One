package rotp.core.impl.stands.hierophant.client;

import javax.annotation.Nullable;

import rotp.core.impl.stands.hierophant.HGBarrierEntity;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.LivingEntity;

public class HGBarrierRenderer extends HGStringAbstractRenderer<HGBarrierEntity> {

	public HGBarrierRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	/** A barrier not fixed to a block yet hangs from its user, not from the Stand. */
	@Nullable
	@Override
	protected LivingEntity originHolder(HGBarrierEntity entity) {
		return entity.getStandUser();
	}
}
