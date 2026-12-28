package rotp.core.api.client;

import java.util.Collection;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector4f;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.core.JojoMod;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Where something of the world stands on the screen, for a HUD part that keeps beside it or points at it. All places are in
 * GUI pixels with y running down, and hold for the frame just drawn: ask from a GUI layer or a screen, on the client thread.
 * <p>
 * The camera is taken once a frame, from the world's own pass only: a shader pack's shadow pass is left out, and what is
 * kept is where a point falls on the picture, which neither an upscaler's smaller target nor a pack's own targets change.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class WorldOnScreen {
	/** How far in front of the camera, in blocks, something must be to be seen: the game's own near plane. */
	private static final float NEAR = 0.05F;
	/** How far off a block's face, in blocks, a point is taken to stand in front of it. */
	private static final double OFF_FACE = 0.05;
	/** A line of sight that ends this near its goal, in blocks, has reached it. */
	private static final double REACHED = 1.0E-3;

	private static final Matrix4f WORLD_TO_CLIP = new Matrix4f();
	private static Vec3 camera = Vec3.ZERO;
	private static boolean taken;

	/** A point on the screen, in GUI pixels; it may lie outside the picture. */
	public record Spot(double x, double y) {}

	/**
	 * The rectangle a box covers on the screen, in GUI pixels; it may reach past the picture's edges.
	 *
	 * @param cut a part of the box lies behind the camera, and the rectangle is that of the part in front of it
	 */
	public record Area(double left, double top, double right, double bottom, boolean cut) {
		public double width() {
			return right - left;
		}

		public double height() {
			return bottom - top;
		}

		public double centreX() {
			return (left + right) / 2;
		}

		public double centreY() {
			return (top + bottom) / 2;
		}

		/** Whether any of it is in a picture of this size. */
		public boolean within(double screenWidth, double screenHeight) {
			return right > 0 && bottom > 0 && left < screenWidth && top < screenHeight;
		}

		/** The smallest rectangle holding both. */
		public Area with(Area other) {
			return new Area(Math.min(left, other.left), Math.min(top, other.top), Math.max(right, other.right),
					Math.max(bottom, other.bottom), cut || other.cut);
		}
	}

	private WorldOnScreen() {}

	@SubscribeEvent
	public static void takeCamera(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || ClientRenderCompatibility.isIrisShadowPass()) {
			return;
		}
		// the view's bobbing sits in either of the two, by whether a shader pack is on: only their product is the camera
		WORLD_TO_CLIP.set(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
		camera = event.getCamera().getPosition();
		taken = true;
	}

	@SubscribeEvent
	public static void forget(ClientPlayerNetworkEvent.LoggingOut event) {
		taken = false;
	}

	/** Where an entity's box falls as it is drawn this frame; null when all of it is behind the camera. */
	@Nullable
	public static Area of(Entity entity) {
		return of(drawnBox(entity));
	}

	/** Where a box of the world falls; null when all of it is behind the camera or no world has been drawn yet. */
	@Nullable
	public static Area of(AABB box) {
		return taken ? project(box, camera, WORLD_TO_CLIP, width(), height()) : null;
	}

	/** Where a block falls, by the outline the game draws round it (its whole cell when it has none); null as above. */
	@Nullable
	public static Area of(Level level, BlockPos pos) {
		return of(outline(level, pos));
	}

	/** Where a patch of whole cells falls; null as above, and for no cells. */
	@Nullable
	public static Area of(Collection<BlockPos> cells) {
		Area all = null;
		for (BlockPos cell : cells) {
			Area each = of(new AABB(cell));
			all = all == null ? each : each == null ? all : all.with(each);
		}
		return all;
	}

	/** Where a point falls; null when it is behind the camera or no world has been drawn yet. */
	@Nullable
	public static Spot of(Vec3 point) {
		return taken ? project(point, camera, WORLD_TO_CLIP, width(), height()) : null;
	}

	/** An entity's box where it is drawn this frame, between two ticks as the game places it (stopped time included). */
	public static AABB drawnBox(Entity entity) {
		float partial = ClientUtil.partialTick(entity);
		return entity.getBoundingBox().move(
				Mth.lerp(partial, entity.xOld, entity.getX()) - entity.getX(),
				Mth.lerp(partial, entity.yOld, entity.getY()) - entity.getY(),
				Mth.lerp(partial, entity.zOld, entity.getZ()) - entity.getZ());
	}

	private static AABB outline(Level level, BlockPos pos) {
		VoxelShape shape = level.getBlockState(pos).getShape(level, pos);
		return shape.isEmpty() ? new AABB(pos) : shape.bounds().move(pos);
	}

	/**
	 * Whether something solid stands between the camera and an entity: something one would bump into, so grass and water do
	 * not count. True only when its head, its middle and its feet are all hidden. It casts up to three lines through the
	 * world: ask once a tick rather than once a frame.
	 */
	public static boolean walled(Entity entity) {
		AABB box = entity.getBoundingBox();
		Vec3 middle = box.getCenter();
		double head = box.maxY - box.getYsize() / 10;
		double feet = box.minY + box.getYsize() / 10;
		return walled(entity.level(), middle) && walled(entity.level(), new Vec3(middle.x, head, middle.z))
				&& walled(entity.level(), new Vec3(middle.x, feet, middle.z));
	}

	/** The same of a block: true when the middle of none of the faces turned to the camera can be seen. */
	public static boolean walled(Level level, BlockPos pos) {
		AABB box = outline(level, pos);
		boolean faced = false;
		for (Direction face : Direction.values()) {
			Vec3 before = faceMiddle(box, face);
			if (camera.subtract(before).dot(Vec3.atLowerCornerOf(face.getNormal())) > 0) {
				if (!walled(level, before)) {
					return false;
				}
				faced = true;
			}
		}
		// no face is turned to a camera inside the block or against it
		return faced;
	}

	/** Whether something solid stands between the camera and a point. */
	public static boolean walled(Level level, Vec3 point) {
		HitResult hit = level.clip(new ClipContext(camera, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
				CollisionContext.empty()));
		return hit.getType() != HitResult.Type.MISS && hit.getLocation().distanceToSqr(point) > REACHED * REACHED;
	}

	/** The middle of a block's face, just in front of it, by the outline the game draws round the block. */
	public static Vec3 faceMiddle(Level level, BlockPos pos, Direction face) {
		return faceMiddle(outline(level, pos), face);
	}

	private static Vec3 faceMiddle(AABB box, Direction face) {
		Vec3 middle = box.getCenter();
		return new Vec3(
				middle.x + face.getStepX() * (box.getXsize() / 2 + OFF_FACE),
				middle.y + face.getStepY() * (box.getYsize() / 2 + OFF_FACE),
				middle.z + face.getStepZ() * (box.getZsize() / 2 + OFF_FACE));
	}

	private static double width() {
		return Minecraft.getInstance().getWindow().getGuiScaledWidth();
	}

	private static double height() {
		return Minecraft.getInstance().getWindow().getGuiScaledHeight();
	}

	/**
	 * The projection itself, for a camera at {@code camera} whose matrix takes a place relative to it to clip space. A box
	 * that reaches behind the camera is cut at the near plane, so the rectangle is right for what is left of it. Null when
	 * nothing is left.
	 */
	@Nullable
	static Area project(AABB box, Vec3 camera, Matrix4f worldToClip, double screenWidth, double screenHeight) {
		Vector4f[] corners = new Vector4f[8];
		for (int i = 0; i < 8; i++) {
			corners[i] = clip((i & 1) == 0 ? box.minX : box.maxX, (i & 2) == 0 ? box.minY : box.maxY,
					(i & 4) == 0 ? box.minZ : box.maxZ, camera, worldToClip);
		}
		Area area = null;
		boolean cut = false;
		for (int i = 0; i < 8; i++) {
			Vector4f corner = corners[i];
			boolean front = corner.w >= NEAR;
			cut |= !front;
			if (front) {
				area = grown(area, spot(corner, screenWidth, screenHeight));
			}
			for (int axis = 1; axis <= 4; axis *= 2) {
				Vector4f next = corners[i | axis];
				// an edge from this corner that passes the near plane is seen up to where it passes it
				if ((i & axis) == 0 && front != next.w >= NEAR) {
					Vector4f at = corner.lerp(next, (NEAR - corner.w) / (next.w - corner.w), new Vector4f());
					area = grown(area, spot(at, screenWidth, screenHeight));
				}
			}
		}
		return area == null || !cut ? area : new Area(area.left(), area.top(), area.right(), area.bottom(), true);
	}

	private static Area grown(@Nullable Area area, Spot by) {
		Area dot = new Area(by.x(), by.y(), by.x(), by.y(), false);
		return area == null ? dot : area.with(dot);
	}

	/** The same of a point; null when it is behind the camera. */
	@Nullable
	static Spot project(Vec3 point, Vec3 camera, Matrix4f worldToClip, double screenWidth, double screenHeight) {
		Vector4f at = clip(point.x, point.y, point.z, camera, worldToClip);
		return at.w < NEAR ? null : spot(at, screenWidth, screenHeight);
	}

	private static Spot spot(Vector4f clip, double screenWidth, double screenHeight) {
		return new Spot((clip.x / clip.w * 0.5 + 0.5) * screenWidth, (0.5 - clip.y / clip.w * 0.5) * screenHeight);
	}

	/** Relative to the camera before it becomes a float, so that a place far from the world's middle keeps its pixels. */
	private static Vector4f clip(double x, double y, double z, Vec3 camera, Matrix4f worldToClip) {
		return worldToClip.transform(new Vector4f((float) (x - camera.x), (float) (y - camera.y), (float) (z - camera.z), 1.0F));
	}
}
