package rotp.core.client.render.creature;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.client.standskin.StandSkin;
import rotp.core.client.ui.marker.MarkerRenderer;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.creature.CreatureMark;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Where the local player's own creatures hide (a disguise: in a block or in an entity), as the core's other markers
 * show what a Stand marked: the marker in the creature's theme colour over its hiding place, its spawn egg (an eye for a
 * kind without one) in it, seen through walls; highlighted while the crosshair is on the hiding place.
 */
public class CreatureHidingMarker extends MarkerRenderer {
	public static final double RANGE = 96.0D;

	/** Where a hiding creature's marker stands. */
	public enum Anchor {
		PLACE_ENTITY, PLACE_BLOCK, CREATURE
	}

	public CreatureHidingMarker(Minecraft mc) {
		super((GuiIcon) null, null, mc);
		renderThroughBlocks = true;
	}

	/** Whether the local player ({@code self}) sees this creature's hiding place marked: his own creature, hiding, near. */
	public static boolean shows(@Nullable CreatureMark mark, UUID self, boolean sameLevel, double distanceSqr) {
		return mark != null && mark.disguised() && self.equals(mark.owner()) && sameLevel
				&& distanceSqr <= RANGE * RANGE;
	}

	/** Over the entity it hides in while this client has that entity, else over the block it hides in, else over itself. */
	public static Anchor anchor(CreatureMark mark, boolean placeEntityLoaded) {
		if (mark.hidingEntity() >= 0 && placeEntityLoaded) {
			return Anchor.PLACE_ENTITY;
		}
		if (mark.hidingBlock() != null) {
			return Anchor.PLACE_BLOCK;
		}
		return Anchor.CREATURE;
	}

	/** The marker's tint: the creature's theme colour, opaque. */
	public static int color(CreatureMark mark) {
		return 0xFF000000 | (mark.rgb() & 0xFFFFFF);
	}

	@Override
	protected boolean shouldRender() {
		return mc.player != null && mc.level != null && CreatureMark.hasClientMarked();
	}

	@Override
	protected void updatePositions(List<MarkerInstance> list, float partialTick) {
		UUID self = mc.player.getUUID();
		Vec3 eyes = mc.player.getEyePosition(partialTick);
		for (Entity creature : CreatureMark.clientMarked()) {
			CreatureMark mark = creature.getExistingDataOrNull(ModDataAttachmentTypes.CREATURE_MARK);
			if (creature.isRemoved()
					|| !shows(mark, self, creature.level() == mc.level, creature.position().distanceToSqr(eyes))) {
				continue;
			}
			Entity place = mark.hidingEntity() >= 0 ? mc.level.getEntity(mark.hidingEntity()) : null;
			BlockPos block = mark.hidingBlock();
			Vec3 pos = switch (anchor(mark, place != null)) {
				case PLACE_ENTITY -> entityMarkerPos(place, partialTick);
				case PLACE_BLOCK -> blockMarkerPos(block);
				case CREATURE -> entityMarkerPos(creature, partialTick);
			};
			list.add(new Hiding(pos, aimedAt(place, block), color(mark), egg(creature)));
		}
	}

	private boolean aimedAt(@Nullable Entity place, @Nullable BlockPos block) {
		HitResult hit = mc.hitResult;
		if (hit instanceof EntityHitResult entityHit) {
			return place != null && entityHit.getEntity() == place;
		}
		return block != null && hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK
				&& blockHit.getBlockPos().equals(block);
	}

	private static ItemStack egg(Entity creature) {
		SpawnEggItem egg = SpawnEggItem.byId(creature.getType());
		return new ItemStack(egg != null ? egg : Items.ENDER_EYE);
	}

	@Override
	protected void renderIcon(PoseStack poseStack, MarkerInstance marker, float partialTick, StandSkin standSkin) {
		if (marker instanceof Hiding hiding) {
			renderItem(poseStack, hiding.icon, partialTick);
		}
	}

	@Override
	protected void renderBorder(PoseStack poseStack, MarkerInstance marker, float partialTick, int color) {
		super.renderBorder(poseStack, marker, partialTick, marker instanceof Hiding hiding ? hiding.color : color);
	}

	private static final class Hiding extends MarkerInstance {
		private final int color;
		private final ItemStack icon;

		private Hiding(Vec3 pos, boolean outlined, int color, ItemStack icon) {
			super(pos, outlined);
			this.color = color;
			this.icon = icon;
		}
	}
}
