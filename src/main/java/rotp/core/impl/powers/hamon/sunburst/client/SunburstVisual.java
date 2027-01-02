package rotp.core.impl.powers.hamon.sunburst.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;

import rotp.core.api.hamon.UndeadHamonBurn.Limb;
import rotp.core.client.entityrender.ModelUtil;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.impl.powers.hamon.sunburst.SunburstState;
import rotp.core.impl.powers.hamon.sunburst.SunburstState.Course;
import rotp.core.impl.powers.hamon.sunburst.client.CrackPainter.Blow;
import rotp.core.impl.powers.hamon.sunburst.client.CrackPainter.Look;
import rotp.core.impl.powers.hamon.sunburst.client.LightBrush.Ends;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstPieces.Flight;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstPlan.Part;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstPlan.Site;
import rotp.core.init.ModSoundEvents;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What a client shows of one body's SunburstState: its pictures, its light, its embers and its pieces. Made when the server
 * first tells of the body, gone some seconds after it is whole. The burst runs on by itself after the state has said that the
 * body is gone, and even when the body has left the world. Render thread.
 */
public final class SunburstVisual {
	/** From here on nobody sees the body any more, but its pieces. */
	private static final float BREAK_SECONDS = 0.12F;
	private static final float BURST_SECONDS = 1.6F;
	private static final int IDLE_TICKS = 200;
	private static final int MOST_EMBERS = 90;
	private static final int MOST_CHIPS = 28;
	/** The large holes of the face and the arm, by their place among the sites. */
	private static final int FACE_HOLE = 5;
	private static final int ARM_HOLE = 9;
	/** The breath the numbers of embers are meant for. */
	private static final float USUAL_BREATH_TICKS = 40.0F;
	/** From here on a few pieces fall off before the body bursts. */
	private static final float FIRST_PIECES_FROM = 0.95F;
	/** Half as wide at its end a beam is looked after at five places of its width where it meets a block, and at nine. */
	private static final float BROAD_BEAM_BLOCKS = 0.15F;
	private static final float VERY_BROAD_BEAM_BLOCKS = 0.6F;
	private static final double FAR_BLOCKS = 48.0;
	private static final double COARSE_BLOCKS = 24.0;
	/** No flash is that old. */
	private static final float NO_FLASH_SECONDS = 9.0F;
	private static final float LONG_SPARKS_FROM = 0.45F;
	/** Of the game's 15: from the first on a place is as bright as day, up to the second it is dark. */
	private static final float DAYLIGHT = 13.0F;
	private static final float DARK_LIGHT = 6.0F;

	// by identity: an entity equals every other with its number, the next life of a player his last
	private static final Map<LivingEntity, SunburstVisual> ALL = new IdentityHashMap<>();

	private final LivingEntity entity;
	private final SunburstState state;
	private final RandomSource random = RandomSource.create();
	/** From each part's own space to the world's axes, the entity its origin; null until the body was drawn once. */
	@Nullable
	private Limbs limbs;
	/** The right and the left hand in the view, null for one not drawn now. */
	private final Matrix4f[] hands = new Matrix4f[2];
	private final List<Ember> embers = new ArrayList<>();
	private final List<Chip> chips = new ArrayList<>();
	private Ends[] beamEnds = freeBeams();
	@Nullable
	private CrackSheets sheets;
	@Nullable
	private ResourceLocation sheetsSkin;
	private boolean slim;
	private boolean near = true;
	private long bodyFrame = -1L;
	private int burstTicks = -1;
	/** Where the camera was when the pieces were first drawn: they turn towards that, not after a camera that goes round them. */
	@Nullable
	private Vec3 seenFrom;
	private int idleTicks;
	private int time;
	private float opennessHeard;
	/** The openness a tick ago. */
	private float openedBefore;

	private static final class Ember {
		private Vec3 place;
		private Vec3 before;
		private Vec3 speed;
		private final float radius;
		private final boolean white;
		private final int life;
		private int age;

		private Ember(Vec3 place, Vec3 speed, float radius, boolean white, int life) {
			this.place = place;
			before = place;
			this.speed = speed;
			this.radius = radius;
			this.white = white;
			this.life = life;
		}
	}

	/** A loose corner of skin that turns before the light it broke out of. */
	private static final class Chip {
		private static final float[][] COLOURS = { CrackPainter.rgb(0x7A2C14), CrackPainter.rgb(0x4A1A0C), CrackPainter.rgb(0xB0421E),
				CrackPainter.rgb(0xD8B070), CrackPainter.rgb(0xD8B070) };

		private Vec3 place;
		private Vec3 before;
		private Vec3 speed;
		private final Vector3f[] corners = new Vector3f[3];
		private final Quaternionf rest;
		private final Vector3f axis;
		private final float turnPerTick;
		private final float[] colour;
		private final int life;
		private int age;

		private Chip(Vec3 place, Vec3 speed, RandomSource random) {
			this.place = place;
			before = place;
			this.speed = speed;
			float radius = Mth.lerp(random.nextFloat(), 0.008F, 0.030F);
			float turn = 0.0F;
			for (int k = 0; k < corners.length; k++) {
				turn += Mth.lerp(random.nextFloat(), 1.3F, 2.7F);
				corners[k] = new Vector3f(Mth.cos(turn) * radius, Mth.sin(turn) * radius, 0.0F);
			}
			axis = new Vector3f((float) random.nextGaussian(), (float) random.nextGaussian(), (float) random.nextGaussian() + 0.01F).normalize();
			rest = new Quaternionf().rotationXYZ(random.nextFloat() * Mth.TWO_PI, random.nextFloat() * Mth.TWO_PI, 0.0F);
			turnPerTick = Mth.lerp(random.nextFloat(), 0.1F, 0.4F);
			colour = COLOURS[random.nextInt(COLOURS.length)];
			life = 8 + random.nextInt(9);
		}

		private void draw(LightBrush brush, Vec3 eye, float partialTick) {
			Vec3 at = before.lerp(place, partialTick).subtract(eye);
			Quaternionf turned = new Quaternionf().rotationAxis((age + partialTick) * turnPerTick, axis).mul(rest);
			float size = Math.min((life - age - partialTick) / 4.0F, 1.0F);
			Vector3f[] now = new Vector3f[corners.length];
			for (int k = 0; k < now.length; k++) {
				now[k] = turned.transform(new Vector3f(corners[k])).mul(Math.max(size, 0.0F));
			}
			brush.chip(new Vector3f((float) at.x, (float) at.y, (float) at.z), now[0], now[1], now[2], colour);
		}
	}

	private SunburstVisual(LivingEntity entity) {
		this.entity = entity;
		state = SunburstState.get(entity);
	}

	/** The server has said something of the body. */
	public static void wake(LivingEntity entity) {
		ALL.computeIfAbsent(entity, SunburstVisual::new).idleTicks = 0;
	}

	@Nullable
	static SunburstVisual of(LivingEntity entity) {
		return ALL.get(entity);
	}

	/** Whether the entity's skin shows the cracks of its own Hamon now. */
	public static boolean isCracked(LivingEntity entity) {
		SunburstVisual visual = of(entity);
		return visual != null && visual.isCracked();
	}

	static Iterable<SunburstVisual> all() {
		return ALL.values();
	}

	static boolean isAnyLit() {
		for (SunburstVisual visual : ALL.values()) {
			if (visual.isLit()) {
				return true;
			}
		}
		return false;
	}

	static void clear() {
		ALL.values().forEach(SunburstVisual::close);
		ALL.clear();
	}

	static void tickAll() {
		var each = ALL.values().iterator();
		while (each.hasNext()) {
			SunburstVisual visual = each.next();
			if (!visual.belongsHere() || !visual.tick()) {
				visual.close();
				each.remove();
			}
		}
	}

	/** Whether there is still something of the body to show in this world. */
	private boolean belongsHere() {
		return entity.level() == Minecraft.getInstance().level
				&& (!entity.isRemoved() || burstTicks >= 0 && burstSeconds(0.0F) < BURST_SECONDS);
	}

	LivingEntity entity() {
		return entity;
	}

	private boolean isFlashing() {
		return state.flashTicks() < SunburstState.FLASH_TICKS;
	}

	/** Burnt open by breathing, or burst. */
	boolean isOpen() {
		return state.course() != Course.WHOLE;
	}

	/** Whether the body burns now, by breathing, by a move, or in its end. */
	boolean isBurning() {
		return isFlashing() || (burstTicks < 0 ? isOpen() : burstSeconds(0.0F) < BURST_SECONDS);
	}

	boolean isLit() {
		return isBurning() || !embers.isEmpty();
	}

	/** Whether the skin shows cracks now. */
	boolean isCracked() {
		return (isFlashing() || isOpen()) && !isBroken(0.0F);
	}

	private float burstSeconds(float partialTick) {
		return burstTicks < 0 ? -1.0F : (burstTicks + partialTick) / 20.0F;
	}

	/** Whether the body has gone to pieces: neither it nor what it wears and holds is drawn, until it is whole again. */
	boolean isBroken(float partialTick) {
		return burstTicks >= 0 && burstSeconds(partialTick) >= BREAK_SECONDS;
	}

	/** The part of a tick gone by for this body: in stopped time it stands at the end of its last one. */
	float steady(float partialTick) {
		return isStopped() ? 1.0F : partialTick;
	}

	private boolean isStopped() {
		return state.isTimeStopped() || entity.level().tickRateManager().isEntityFrozen(entity);
	}

	private float openness(float partialTick) {
		return burstTicks >= 0 ? 1.0F : CrackPainter.clamp(state.openness(partialTick));
	}

	/** The gold at the edge of the user's own view, 0 to 1. */
	float edgeOfView(float partialTick) {
		float seconds = burstSeconds(partialTick);
		return seconds >= 0.0F ? 0.75F * CrackPainter.smooth(0.9F, 0.25F, seconds) : CrackPainter.smooth(0.05F, 1.0F, openness(partialTick));
	}

	/** The flash over the whole of it. */
	float flashOfView(float partialTick) {
		float seconds = burstSeconds(partialTick);
		return seconds < 0.0F ? 0.0F : CrackPainter.smooth(0.0F, 0.08F, seconds) * CrackPainter.smooth(0.30F, 0.13F, seconds);
	}

	// ------------------------------------------------------------------------------------------------ ticks

	/** @return whether it is still needed */
	private boolean tick() {
		if (isStopped()) {
			return true;
		}
		time++;
		if (state.course() == Course.LOCKED || state.course() == Course.GONE) {
			// who comes later sees the rest of it: the state has counted this tick already
			burstTicks = burstTicks < 0 ? Math.max(state.lockedTicks() - 1, 0) : burstTicks + 1;
		}
		else if (burstTicks >= 0) {
			burstTicks = -1;
			seenFrom = null;
			if (sheets != null) {
				sheets.forgetPieces();
			}
		}
		tickEmbers();
		if (!isLit() && !isOpen()) {
			opennessHeard = 0.0F;
			openedBefore = 0.0F;
			if (sheets != null) {
				// what is worn may have changed until the next time
				sheets.forgetPieces();
			}
			return ++idleTicks < IDLE_TICKS;
		}
		idleTicks = 0;
		near = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(entity.position()) < FAR_BLOCKS * FAR_BLOCKS;
		tickSounds();
		if (near) {
			spawnEmbers();
		}
		openedBefore = state.openness();
		tickBeamEnds();
		if (burstTicks >= 0 && sheets == null && entity instanceof AbstractClientPlayer player) {
			// drawn as something else, or not at all so far: its pieces are still his
			sheets(player.getSkin().texture());
		}
		if (sheets != null) {
			if (isCracked() && near) {
				sheets.paint(look());
			}
			if (burstTicks >= 0 || state.openness() > FIRST_PIECES_FROM - 0.1F && state.course() == Course.OPENING) {
				sheets.preparePieces();
			}
		}
		return true;
	}

	private Look look() {
		Blow blow = burstTicks >= 0 ? Blow.NONE : Blow.at(isFlashing() ? state.flashTicks() / 20.0F : NO_FLASH_SECONDS, state.flashStrength(),
				flashLimb(), isLeftHanded());
		float dimness = 1.0F - entity.level().getMaxLocalRawBrightness(BlockPos.containing(entity.getEyePosition())) / 15.0F;
		return new Look(openness(1.0F), time, blow, dimness);
	}

	private boolean isLeftHanded() {
		return entity.getMainArm() == HumanoidArm.LEFT;
	}

	private void tickSounds() {
		if (burstTicks == 0) {
			play(ModSoundEvents.AJA_STONE_BEAM.get(), 0.8F, 0.7F);
		}
		else if (burstTicks == 2) {
			play(SoundEvents.GLASS_BREAK, 1.0F, 0.55F);
			play(SoundEvents.GLASS_BREAK, 0.7F, 0.8F);
		}
		else if (burstTicks == 16) {
			play(SoundEvents.FIRE_EXTINGUISH, 0.25F, 0.8F);
		}
		if (burstTicks >= 0) {
			return;
		}
		float openness = state.openness();
		for (Site site : plan().sites) {
			if (opennessHeard <= site.opensAt() && openness > site.opensAt()) {
				play(ModSoundEvents.HAMON_SPARK_SHORT.get(), 0.5F, 0.8F + random.nextFloat() * 0.3F);
				break;
			}
		}
		if (opennessHeard <= LONG_SPARKS_FROM && openness > LONG_SPARKS_FROM) {
			play(ModSoundEvents.HAMON_SPARKS_LONG.get(), 0.6F, 0.9F);
		}
		opennessHeard = openness;
		if (state.flashTicks() == 1) {
			play(ModSoundEvents.HAMON_SPARK_SHORT.get(), 0.4F + 0.3F * state.flashStrength(), 0.9F + random.nextFloat() * 0.2F);
		}
	}

	private void play(SoundEvent sound, float volume, float pitch) {
		entity.level().playLocalSound(entity.getX(), entity.getY(0.6), entity.getZ(), sound, SoundSource.PLAYERS, volume, pitch, false);
	}

	private void tickEmbers() {
		embers.removeIf(ember -> ++ember.age >= ember.life);
		for (Ember ember : embers) {
			ember.before = ember.place;
			ember.place = ember.place.add(ember.speed);
			ember.speed = ember.speed.scale(0.90).add(0.0, burstTicks >= 0 ? -0.004 : 0.0025, 0.0);
		}
		chips.removeIf(chip -> ++chip.age >= chip.life);
		for (Chip chip : chips) {
			chip.before = chip.place;
			chip.place = chip.place.add(chip.speed);
			chip.speed = chip.speed.scale(0.86).add(0.0, -0.003, 0.0);
		}
	}

	private void spawnEmbers() {
		if (isOwnView() && !isOwnBodyInView()) {
			spawnEmbersInView();
			return;
		}
		float seconds = burstSeconds(0.0F);
		float many = seconds >= 0.0F ? seconds < 0.4F ? 9.0F : seconds < 0.9F ? 2.5F : 0.0F
				: (isFlashing() ? 3.0F * CrackPainter.smooth(0.5F, 0.1F, state.flashTicks() / 20.0F) : 0.0F)
						+ (state.course() == Course.OPENING ? embersWhileOpening() : 0.0F);
		if (many <= 0.0F) {
			return;
		}
		Limbs places = limbs(Vec3.ZERO);
		if (state.course() == Course.OPENING) {
			float openness = state.openness();
			spawnChips(places, FACE_HOLE, 1.4F * CrackPainter.smooth(0.42F, 0.50F, openness) * CrackPainter.smooth(0.80F, 0.66F, openness));
			spawnChips(places, ARM_HOLE, 0.9F * CrackPainter.smooth(0.66F, 0.72F, openness) * CrackPainter.smooth(0.92F, 0.82F, openness));
		}
		for (int k = Mth.floor(many + random.nextFloat()); k > 0; k--) {
			Part part = Part.ALL[random.nextInt(Part.ALL.length)];
			SunburstPlan.Box box = plan().boxes[part.ordinal()];
			Vector3f at = places.place(part, new Vector3f(Mth.lerp(random.nextFloat(), box.low().x, box.high().x),
					Mth.lerp(random.nextFloat(), box.low().y, box.high().y), Mth.lerp(random.nextFloat(), box.low().z, box.high().z)));
			Vec3 place = entity.position().add(at.x, at.y, at.z);
			Vec3 away = place.subtract(entity.getX(), entity.getY(0.6), entity.getZ()).normalize();
			double force = (seconds >= 0.0F ? 0.13 : 0.06) * (0.4 + random.nextDouble());
			addEmber(place, away.scale(force).add(random.nextGaussian() * 0.02, random.nextDouble() * 0.03, random.nextGaussian() * 0.02), 1.0F);
		}
	}

	/** Most of them early, while the light still comes in single beams; as many for a body that opens fast as for a slow one. */
	private float embersWhileOpening() {
		float openness = state.openness();
		float many = 1.0F + 4.0F * Math.min(openness, 0.4F) - 1.6F * CrackPainter.smooth(0.5F, 0.8F, openness);
		return many * Math.clamp((openness - openedBefore) * USUAL_BREATH_TICKS, 0.5F, 2.5F);
	}

	/** Loose corners of skin out of a large hole; {@code places} has the entity at its origin. */
	private void spawnChips(Limbs places, int hole, float many) {
		Site site = plan().sites[hole];
		for (int k = Mth.floor(many + random.nextFloat()); k > 0 && many > 0.0F && chips.size() < MOST_CHIPS; k--) {
			Vector3f at = places.place(site.part(), new Vector3f(site.place()).fma(1.0F + 3.0F * random.nextFloat(), site.face().normal())
					.fma(site.holeTexels() * (random.nextFloat() - 0.5F) * 1.4F, site.face().across())
					.fma(site.holeTexels() * (random.nextFloat() - 0.5F) * 1.4F, site.face().down()));
			Vector3f away = SunburstLights.direction(places, site.part(), site.place(), site.face(), site.aside(), site.up())
					.mul(0.015F + 0.035F * random.nextFloat());
			chips.add(new Chip(entity.position().add(at.x, at.y, at.z), new Vec3(away.x + random.nextGaussian() * 0.008,
					away.y + random.nextGaussian() * 0.008, away.z + random.nextGaussian() * 0.008), random));
		}
	}

	/** Single sparks before the eyes of whoever burns and does not see his own body. */
	private void spawnEmbersInView() {
		float seconds = burstSeconds(0.0F);
		float many = seconds >= 0.0F ? seconds < 0.3F ? 6.0F : 0.0F : state.course() == Course.OPENING ? 0.2F + 1.2F * state.openness() : 0.0F;
		if (many <= 0.0F) {
			return;
		}
		Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
		for (int k = Mth.floor(many + random.nextFloat()); k > 0; k--) {
			Vector3f place = new Vector3f(camera.getLookVector()).mul(0.7F + 0.6F * random.nextFloat())
					.fma(1.8F * random.nextFloat() - 0.9F, camera.getLeftVector()).fma(random.nextFloat() - 0.65F, camera.getUpVector());
			addEmber(camera.getPosition().add(place.x, place.y, place.z),
					new Vec3(random.nextGaussian() * 0.012, 0.01 + random.nextDouble() * 0.02, random.nextGaussian() * 0.012), 0.42F);
		}
	}

	private void addEmber(Vec3 place, Vec3 speed, float size) {
		if (embers.size() < MOST_EMBERS) {
			boolean white = random.nextInt(6) == 0;
			embers.add(new Ember(place, speed, Mth.lerp(random.nextFloat(), 0.030F, 0.078F) * (white ? 0.6F : 1.0F) * size, white,
					10 + random.nextInt(18)));
		}
	}

	private static Ends[] freeBeams() {
		Ends[] ends = new Ends[SunburstLights.BEAM_IDS];
		Arrays.fill(ends, Ends.FREE);
		return ends;
	}

	/** Where each beam ends on a block; looked for once a tick. A broad one ends at several places of its width by themselves. */
	private void tickBeamEnds() {
		if (!isOpen() || isBroken(0.0F) || isOwnView() && !isOwnBodyInView()) {
			return;
		}
		Ends[] ends = freeBeams();
		Vector3f eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(entity.position()).toVector3f();
		new SunburstLights(plan(), limbs(Vec3.ZERO), null).beams(openness(1.0F), beam -> {
			Vector3f fromEye = new Vector3f(beam.from()).sub(eye);
			float width = LightBrush.drawnWidth(beam.endWidth(), fromEye, beam.direction());
			Vector3f aside = LightBrush.aside(fromEye, beam.direction());
			Vector3f middle = new Vector3f(beam.direction()).mul(beam.length());
			BlockHitResult middleHit = firstBlock(beam.from(), middle);
			float[] across = new float[!near || width < BROAD_BEAM_BLOCKS ? 3 : width < VERY_BROAD_BEAM_BLOCKS ? 5 : 9];
			Arrays.fill(across, freeShare(middleHit, beam.from(), middle));
			Ends end = new Ends(across, middleHit.getType() == HitResult.Type.MISS ? null : middleHit.getDirection().step());
			for (int place = 0; across.length > 3 && place < across.length; place++) {
				if (place != across.length / 2) {
					Vector3f way = new Vector3f(middle).fma(width * end.side(place), aside);
					across[place] = freeShare(firstBlock(beam.from(), way), beam.from(), way);
				}
			}
			ends[beam.id()] = end;
		});
		beamEnds = ends;
	}

	/** {@code from}: from the entity's place. */
	private BlockHitResult firstBlock(Vector3f from, Vector3f way) {
		Vec3 start = entity.position().add(from.x, from.y, from.z);
		return entity.level().clip(new ClipContext(start, start.add(way.x, way.y, way.z), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, entity));
	}

	/** How much of that way is free of blocks, 1 for all of it. */
	private float freeShare(BlockHitResult hit, Vector3f from, Vector3f way) {
		return hit.getType() == HitResult.Type.MISS ? 1.0F
				: (float) hit.getLocation().distanceTo(entity.position().add(from.x, from.y, from.z)) / way.length();
	}

	// ------------------------------------------------------------------------------------------------ the body as it was drawn

	private SunburstPlan plan() {
		return SunburstPlans.of(slim);
	}

	/** The body is drawn in the camera's own pass of this frame, or would be if it were not in pieces. */
	void bodyInView() {
		bodyFrame = SunburstClientEvents.frame();
	}

	/** Whether this is the body through whose eyes the player looks. */
	boolean isOwnView() {
		Minecraft minecraft = Minecraft.getInstance();
		return entity == minecraft.getCameraEntity() && minecraft.options.getCameraType().isFirstPerson();
	}

	/** Whether something draws the user's own body in his own view: then his hands are that body's. */
	boolean isOwnBodyInView() {
		return bodyFrame == SunburstClientEvents.frame();
	}

	/** Keeps where the limbs are, for the light now and for the pieces later. {@code poseStack}: the model's space. */
	void keepPose(HumanoidModel<?> model, PoseStack poseStack, float partialTick) {
		Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
		Vec3 at = entity.getPosition(partialTick).subtract(eye);
		limbs = Limbs.of(model, new Matrix4f().translation((float) -at.x, (float) -at.y, (float) -at.z).mul(poseStack.last().pose()));
	}

	/** The limbs with the entity at {@code origin}; a body never drawn stands upright. */
	private Limbs limbs(Vec3 origin) {
		Limbs own = limbs != null ? limbs : Limbs.standing(entity.getScale(), entity.yBodyRot);
		return own.then(new Matrix4f().translation((float) origin.x, (float) origin.y, (float) origin.z));
	}

	// ------------------------------------------------------------------------------------------------ pictures

	/** The pictures there are, null for none yet. */
	@Nullable
	CrackSheets sheets() {
		return sheets;
	}

	/** The body's pictures, made when first asked for and anew for another skin. */
	CrackSheets sheets(ResourceLocation skin) {
		if (sheets == null || !skin.equals(sheetsSkin)) {
			if (sheets != null) {
				sheets.close();
			}
			slim = ModelUtil.isSlimModel(entity);
			sheets = new CrackSheets(plan(), skin);
			sheetsSkin = skin;
		}
		return sheets;
	}

	/** Not to wait for the next tick with the very first pictures: a move's flash is over in half a second. */
	void paintIfNew() {
		if (sheets != null && sheets.isNew()) {
			sheets.paint(look());
		}
	}

	/** Before the body is drawn. */
	void updateSheets() {
		if (sheets != null) {
			sheets.update();
		}
	}

	// ------------------------------------------------------------------------------------------------ drawing

	/** The pieces of a broken body, as what the game draws among its entities. */
	void drawPieces(MultiBufferSource.BufferSource buffers, LightBrush brush, Vec3 eye, float partialTick) {
		boolean whole = !isBroken(partialTick);
		float early = openness(partialTick) - FIRST_PIECES_FROM;
		float seconds = whole ? 0.05F + early * 3.4F + Math.max(burstSeconds(partialTick), 0.0F) : burstSeconds(partialTick) - BREAK_SECONDS;
		if (!isOpen() || whole && (early <= 0.0F || state.course() == Course.CLOSING) || seconds > SunburstPieces.LIFE || sheets == null
				|| isOwnView() && !isOwnBodyInView()) {
			return;
		}
		ResourceLocation picture = sheets.pieces();
		if (picture == null) {
			return;
		}
		if (seenFrom == null || whole) {
			seenFrom = eye;
		}
		Vec3 at = entity.getPosition(ClientUtil.partialTick(entity)).subtract(eye);
		Limbs places = limbs(at);
		RenderType type = RenderType.entityCutoutNoCull(picture);
		float floor = entity.onGround() ? (float) at.y + 0.03F : Float.NEGATIVE_INFINITY;
		SunburstPieces.draw(whole ? plan().firstPieces() : plan().pieces, part -> true,
				new Flight(places, SunburstLights.middle(places), floor, new Vector3f(), seenFrom.subtract(eye).toVector3f(), false), seconds,
				placeLight(), placeDarkness(partialTick), at.lengthSqr() < COARSE_BLOCKS * COARSE_BLOCKS, buffers.getBuffer(type),
				LightBrush.surface(picture), brush);
		buffers.endBatch(type);
	}

	private int placeLight() {
		return LevelRenderer.getLightColor(entity.level(), BlockPos.containing(entity.getEyePosition()));
	}

	/** How much the place lacks the light of day, 0 to 1. */
	private float placeDarkness(float partialTick) {
		int light = placeLight();
		float sky = entity.level() instanceof ClientLevel level ? LightTexture.sky(light) * level.getSkyDarken(partialTick) : 0.0F;
		return CrackPainter.smooth(DAYLIGHT, DARK_LIGHT, Math.max(LightTexture.block(light), sky));
	}

	/** Everything of the body that is light. */
	void drawLight(LightBrush brush, Vec3 eye, float partialTick) {
		if (!isOwnView() || isOwnBodyInView()) {
			Limbs places = limbs(entity.getPosition(ClientUtil.partialTick(entity)).subtract(eye));
			SunburstLights lights = new SunburstLights(plan(), places, brush);
			float seconds = burstSeconds(partialTick);
			if (!isBroken(partialTick) && isOpen()) {
				float openness = openness(partialTick);
				lights.beams(openness, beam -> lights.draw(beam, beamEnds[beam.id()]));
				lights.glares(openness);
				if (near) {
					lights.fireAndSmoke(openness, time + partialTick);
				}
			}
			if (isFlashing() && burstTicks < 0) {
				lights.needles((state.flashTicks() + partialTick) / 20.0F, state.flashStrength(), state.flashLimb(), isLeftHanded(), 1.0F);
			}
			if (seconds >= 0.0F && seconds < 1.0F && isSeenFrom(eye)) {
				SunburstLights.burst(brush, SunburstLights.middle(places), seconds, entity.getScale());
			}
		}
		for (Chip chip : chips) {
			chip.draw(brush, eye, partialTick);
		}
		for (Ember ember : embers) {
			Vec3 place = ember.before.lerp(ember.place, partialTick).subtract(eye);
			float left = 1.0F - (ember.age + partialTick) / ember.life;
			brush.speck(ember.white ? LightBrush.Cell.WHITE_EMBER : LightBrush.Cell.EMBER,
					new Vector3f((float) place.x, (float) place.y, (float) place.z), ember.radius, 0.0F, Math.min(left * 3.0F, 1.0F), 0.0F);
		}
	}

	/** The flash reaches far around the body, so it asks for itself whether a wall stands before that. */
	private boolean isSeenFrom(Vec3 eye) {
		Vec3 middle = entity.position().add(0.0, entity.getBbHeight() * 0.6, 0.0);
		return entity.level().clip(new ClipContext(eye, middle, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, entity))
				.getType() == HitResult.Type.MISS;
	}

	// ------------------------------------------------------------------------------------------------ the user's own hands

	/** A new frame's hands are to be drawn; while the hands fly in pieces, they fly from where they were last. */
	void forgetHands() {
		hands[0] = null;
		hands[1] = null;
	}

	/** Keeps where a hand is in the view. {@code fromView}: undoes what the game put before the hand's own place. */
	void keepHand(HumanoidArm side, Matrix4f fromView, PoseStack poseStack, ModelPart arm) {
		PoseStack limb = new PoseStack();
		arm.translateAndRotate(limb);
		hands[side == HumanoidArm.RIGHT ? 0 : 1] = new Matrix4f(fromView).mul(poseStack.last().pose()).mul(limb.last().pose());
	}

	/** Where that hand is in the view; one that holds something is not drawn, but light comes out behind that, and it breaks too. */
	private Matrix4f hand(HumanoidArm side) {
		Matrix4f drawn = hands[side == HumanoidArm.RIGHT ? 0 : 1];
		return drawn != null ? drawn : Limbs.restingHand(side);
	}

	/** Where a move's flash breaks out: in the user's own view, where only his hands are seen, out of both. */
	private Limb flashLimb() {
		return isOwnView() && !isOwnBodyInView() ? Limb.BOTH_ARMS : state.flashLimb();
	}

	/** What the user sees of the light out of him and of his hands' pieces. {@code view}: from the view's space to the drawn one. */
	void drawHands(MultiBufferSource buffers, LightBrush brush, Matrix4f view, float partialTick, int light) {
		Limbs arms = Limbs.ofArms(hand(HumanoidArm.RIGHT), hand(HumanoidArm.LEFT)).then(view);
		float seconds = burstSeconds(partialTick);
		if (isFlashing() && burstTicks < 0) {
			new SunburstLights(plan(), arms, brush).needles((state.flashTicks() + partialTick) / 20.0F, state.flashStrength(),
					flashLimb(), isLeftHanded(), 0.40F);
		}
		if (!isBroken(partialTick)) {
			if (isOpen()) {
				HandLights.draw(brush, plan(), arms, view, openness(partialTick));
			}
			return;
		}
		ResourceLocation picture = sheets != null && seconds - BREAK_SECONDS < SunburstPieces.LIFE ? sheets.pieces() : null;
		if (picture != null) {
			SunburstPieces.draw(plan().pieces, part -> part == Part.RIGHT_ARM || part == Part.LEFT_ARM,
					new Flight(arms, view.transformPosition(new Vector3f(0.0F, -0.55F, -0.55F)), Float.NEGATIVE_INFINITY,
							view.transformDirection(new Vector3f(0.0F, 0.10F, -0.42F)), view.transformPosition(new Vector3f()), true),
					seconds - BREAK_SECONDS, light, placeDarkness(partialTick), true, buffers.getBuffer(RenderType.entityCutoutNoCull(picture)),
					LightBrush.surface(picture), brush);
		}
		// the flash itself lies over the whole view
		SunburstLights.burst(brush, view.transformPosition(new Vector3f(0.0F, -0.42F, -0.8F)), Math.max(seconds, 0.24F), 0.45F);
	}

	private void close() {
		if (sheets != null) {
			sheets.close();
			sheets = null;
		}
		embers.clear();
		chips.clear();
	}
}
