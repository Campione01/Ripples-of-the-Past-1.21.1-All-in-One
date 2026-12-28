package rotp.core.subsystems.soul;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;

import rotp.core.api.client.soul.SoulDescentStyles;
import rotp.core.api.client.soul.SoulDescentStyles.Style;
import rotp.core.api.soul.SoulDescent;
import rotp.core.network.s2c.SoulDescentPayload;
import rotp.core.subsystems.soul.client.SoulDescentPresentation;
import rotp.core.subsystems.soul.descent.SoulDescentViews;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.util.ObfuscationReflectionHelper;

/**
 * A soul's descent onto its body as a client shows it: the soul's height and opacity and the body's at every tick, the
 * crown opening faster than an ascension's and thinning out after the landing; the style a descent takes by its source;
 * the fallback that always shows exactly one of the realistic look, the pixel look or the body; the client's timing of
 * what the server says (the body held, and its look short of the landing, until the server lands it), and the payload
 * that says it.
 */
public final class SoulDescentSmokeTest {
	private static final float EPSILON = 1.0E-4F;
	private static final double OPEN_SKY = SoulAscensionLook.CLOUD_HEIGHT;

	private SoulDescentSmokeTest() {}

	// every fault is gathered, so that one run names all that is wrong
	private static final List<String> FAULTS = new ArrayList<>();

	public static void run() {
		FAULTS.clear();
		timeline();
		styles();
		fallback();
		views();
		payload();
		particles();
		forms();
		if (!FAULTS.isEmpty()) {
			throw new AssertionError("Soul descent: " + String.join("; ", FAULTS));
		}
	}

	public static void main(String[] args) {
		run();
		System.out.println("Soul descent: timeline, styles, fallback, views, payload, particles and forms checked");
	}

	// a form is the size and the age its renderer draws the entity at, so that a body coming through meets the body
	private static void forms() {
		String form = read("src/main/java/rotp/core/subsystems/soul/client/SoulForm.java");
		check(form.contains("model.young = entity.isBaby();\n\t\tmodel.riding = false;\n\t\tmodel.attackTime = 0.0F;")
				&& form.contains("\t\t\tposeStack.popPose();\n\t\t\tmodel.young = young;\n\t\t\tmodel.riding = riding;\n"
						+ "\t\t\tmodel.attackTime = attackTime;"),
				"a form takes the shared model as the last entity drawn left it, or leaves it changed");
		check(form.contains("float scale = entity.getScale();\n\t\t\tposeStack.scale(scale, scale, scale);\n"
				+ "\t\t\tposeStack.scale(-1.0F, -1.0F, 1.0F);\n\t\t\trendererScale(livingRenderer, entity, poseStack,"
				+ " partialTick);\n\t\t\tposeStack.translate(0.0D, -1.501F, 0.0D);"),
				"a form leaves out the entity's scale or its renderer's, which the body is drawn at");
		check(form.contains("ObfuscationReflectionHelper.findMethod(LivingEntityRenderer.class, \"scale\", LivingEntity.class,"
				+ "\n\t\t\t\t\tPoseStack.class, float.class);"),
				"a form looks its renderer's scale up by another name or signature than the living renderer's");
		try {
			ObfuscationReflectionHelper.findMethod(LivingEntityRenderer.class, "scale", LivingEntity.class, PoseStack.class,
					float.class);
		}
		catch (RuntimeException e) {
			check(false, "the living renderer has no scale(LivingEntity, PoseStack, float) for a form to apply: " + e);
		}
	}

	// the motes of a soul or a body hidden from the player are not shed for it: they would show where it is
	private static void particles() {
		String client = read("src/main/java/rotp/core/subsystems/soul/client/SoulDescentClient.java");
		check(client.contains("\t\t\t\t\t&& presentation(entry.getValue()) != SoulDescentPresentation.BODY\n"
				+ "\t\t\t\t\t&& !body.isInvisibleTo(minecraft.player)) {\n\t\t\t\tshedMotes(level, body, entry.getValue());"),
				"a descent sheds its motes round a body hidden from the player");
		String ascension = read("src/main/java/rotp/core/subsystems/soul/client/SoulAscensionParticles.java");
		int hidden = ascension.indexOf("if (minecraft.player != null && soul.isInvisibleTo(minecraft.player)) {\n"
				+ "\t\t\treturn;");
		check(hidden >= 0 && hidden < ascension.indexOf("budgets.motes().hasRoom(now)"),
				"an ascending soul hidden from the player sheds its motes and grains of mist");
		// nor while time stands still: the engine neither ages nor takes in particles, and the count goes by the clock
		int stopped = ascension.indexOf("if (ClientTimeStopHandler.shouldFreezeVisualTick()) {\n\t\t\treturn;");
		check(stopped >= 0 && stopped < ascension.indexOf("budgets.motes().hasRoom(now)")
				&& client.contains("private static void shedMotes(ClientLevel level, LivingEntity body,"
						+ " SoulDescentViews.View view) {\n\t\tif (ClientTimeStopHandler.shouldFreezeVisualTick()) {"),
				"motes are counted and queued while time stands still, to join all at once when it moves again");
	}

	private static void timeline() {
		int ticks = SoulDescent.DEFAULT_TICKS;
		check(SoulDescentLook.startHeight(OPEN_SKY) == 9.0D && SoulDescentLook.startHeight(4.0D) == 2.5D
				&& SoulDescentLook.startHeight(1.0D) == 0.0D,
				"the soul starts 9 blocks up under an open sky, 1.5 under a low crown, at the feet under a ceiling: "
						+ SoulDescentLook.startHeight(OPEN_SKY) + ", " + SoulDescentLook.startHeight(4.0D) + ", "
						+ SoulDescentLook.startHeight(1.0D));
		List<String> heights = new ArrayList<>();
		List<String> alphas = new ArrayList<>();
		boolean descends = true;
		boolean appears = true;
		boolean crosses = true;
		boolean lands = true;
		double last = Double.POSITIVE_INFINITY;
		for (int tick = 0; tick <= ticks + SoulDescentLook.AFTER_TICKS; tick++) {
			double height = SoulDescentLook.soulHeight(Math.min(tick, ticks), ticks, OPEN_SKY);
			float soul = SoulDescentLook.soulAlpha(tick, ticks);
			float body = SoulDescentLook.bodyAlpha(tick, ticks);
			heights.add(String.format("%d:%.2f", tick, height));
			alphas.add(String.format("%d:%.2f/%.2f", tick, soul, body));
			descends &= height <= last && (tick == 0 || tick >= ticks || height < last);
			last = height;
			if (tick < ticks - SoulDescentLook.CROSS_FADE_TICKS) {
				float in = Math.min(1.0F, tick / (float) SoulDescentLook.APPEAR_TICKS);
				appears &= Math.abs(soul - SoulDescentLook.SOUL_ALPHA * in) < EPSILON && body == 0.0F;
			}
			else if (tick > ticks - SoulDescentLook.CROSS_FADE_TICKS && tick < ticks) {
				crosses &= soul > 0.0F && body > 0.0F && Math.abs(soul / SoulDescentLook.SOUL_ALPHA + body - 1.0F) < EPSILON;
			}
			else if (tick >= ticks) {
				lands &= soul == 0.0F && body == 1.0F;
			}
		}
		check(descends, "the soul comes down at every tick until it lands: " + heights);
		check(appears, "the soul shows over its first ticks and the body stays hidden: " + alphas);
		check(crosses, "the soul and the body cross-fade over the last ticks: " + alphas);
		check(lands, "from the landing the body is whole and the soul gone: " + alphas);
		check(SoulDescentLook.soulHeight(0, ticks, OPEN_SKY) == 9.0D && SoulDescentLook.soulHeight(ticks, ticks, OPEN_SKY) == 0.0D
				&& Math.abs(SoulDescentLook.soulHeight(ticks / 2.0F, ticks, OPEN_SKY) - 4.5D) < EPSILON,
				"the soul comes down from 9 blocks, half way at half time, to the feet: " + heights);
		check(SoulDescentLook.soulAlpha(0, ticks) == 0.0F
				&& Math.abs(SoulDescentLook.soulAlpha(ticks / 2.0F, ticks) - SoulDescentLook.SOUL_ALPHA) < EPSILON,
				"the soul fades in from nothing to " + SoulDescentLook.SOUL_ALPHA + ": " + alphas);

		check(SoulDescentLook.flash(ticks - SoulDescentLook.FLASH_RISE_TICKS, ticks) == 0.0F
				&& SoulDescentLook.flash(ticks, ticks) == 1.0F
				&& SoulDescentLook.flash(ticks + SoulDescentLook.FLASH_FALL_TICKS, ticks) == 0.0F,
				"one warm flash peaks at the landing: " + SoulDescentLook.flash(ticks - 3, ticks) + ", "
						+ SoulDescentLook.flash(ticks, ticks) + ", " + SoulDescentLook.flash(ticks + 8, ticks));

		check(SoulDescentLook.domeFade(0, ticks) == 0.0F && SoulDescentLook.domeFade(SoulDescentLook.OPEN_TICKS, ticks) == 1.0F
				&& SoulAscensionLook.domeFade(SoulDescentLook.OPEN_TICKS, 100.0F) < 1.0F,
				"the crown opens within " + SoulDescentLook.OPEN_TICKS + " ticks, faster than an ascension's: "
						+ SoulDescentLook.domeFade(SoulDescentLook.OPEN_TICKS, ticks) + " against "
						+ SoulAscensionLook.domeFade(SoulDescentLook.OPEN_TICKS, 100.0F));
		boolean reached = true;
		for (int i = 0; i < SoulDescentLook.filaments(); i++) {
			reached &= SoulDescentLook.filamentReach(20, ticks, i) == 1.0F
					&& SoulDescentLook.filamentReach(ticks + SoulDescentLook.AFTER_TICKS, ticks, i) == 0.0F;
		}
		check(reached && SoulDescentLook.sourceFade(20, ticks) == 1.0F,
				"the light and its five filaments shine down by tick 20 and draw back after the landing");
		int after = ticks + SoulDescentLook.AFTER_TICKS / 2;
		check(SoulDescentLook.domeFade(ticks, ticks) == 1.0F && SoulDescentLook.domeFade(after, ticks) < 1.0F
				&& SoulDescentLook.sourceFade(after, ticks) < SoulDescentLook.domeFade(after, ticks)
				&& SoulDescentLook.domeScale(after, ticks) > 1.0F && SoulDescentLook.brightClouds(after, ticks)
				&& !SoulDescentLook.brightClouds(ticks - 1, ticks),
				"after the landing the clouds brighten, spread and thin out, the light going out ahead of them");
		check(!SoulDescentLook.over(ticks + SoulDescentLook.AFTER_TICKS - 1, ticks)
				&& SoulDescentLook.over(ticks + SoulDescentLook.AFTER_TICKS, ticks)
				&& SoulDescentLook.domeFade(ticks + SoulDescentLook.AFTER_TICKS, ticks) == 0.0F,
				"the look is over " + SoulDescentLook.AFTER_TICKS + " ticks after the landing, the clouds gone");
		int motes = 0;
		for (int tick = 0; tick <= ticks + SoulDescentLook.AFTER_TICKS; tick++) {
			motes += SoulDescentLook.motesThisTick(tick, ticks);
		}
		check(SoulDescentLook.motesThisTick(ticks, ticks) == 10 && motes == ticks / 2 + 10,
				"motes: one every other tick round the soul, ten at the landing; " + motes + " in all");
	}

	private static void styles() {
		ResourceLocation unregistered = ResourceLocation.fromNamespaceAndPath("rotp_smoke", "no_style");
		ResourceLocation switched = ResourceLocation.fromNamespaceAndPath("rotp_smoke", "switched");
		ResourceLocation broken = ResourceLocation.fromNamespaceAndPath("rotp_smoke", "broken");
		ResourceLocation silent = ResourceLocation.fromNamespaceAndPath("rotp_smoke", "silent");
		check(SoulDescentStyles.resolve(unregistered, Style.PIXEL) == Style.PIXEL
				&& SoulDescentStyles.resolve(unregistered, Style.REALISTIC) == Style.REALISTIC,
				"a source without a style takes the player's own style");
		AtomicBoolean realistic = new AtomicBoolean(true);
		SoulDescentStyles.register(switched, () -> realistic.get() ? Style.REALISTIC : Style.PIXEL);
		SoulDescentStyles.register(broken, () -> {
			throw new IllegalStateException("smoke: a style that fails");
		});
		SoulDescentStyles.register(silent, () -> null);
		try {
			check(SoulDescentStyles.resolve(switched, Style.PIXEL) == Style.REALISTIC,
					"a source registered realistic takes the realistic look over the player's pixel one");
			check(SoulDescentStyles.anyRealistic(),
					"a source registered realistic does not have the realistic look made ready ahead of its descents");
			realistic.set(false);
			check(SoulDescentStyles.resolve(switched, Style.REALISTIC) == Style.PIXEL,
					"a source's style is asked each time: switched off, the pixel look");
			check(!SoulDescentStyles.anyRealistic(), "with no source asking for it, the realistic look is made ready");
			check(SoulDescentStyles.resolve(broken, Style.REALISTIC) == Style.REALISTIC
					&& SoulDescentStyles.resolve(silent, Style.PIXEL) == Style.PIXEL,
					"a style that fails or answers nothing leaves the player's own");
			boolean refused = false;
			try {
				SoulDescentStyles.register(switched, () -> Style.PIXEL);
			}
			catch (IllegalStateException e) {
				refused = true;
			}
			check(refused, "a source registers its style once");
		}
		finally {
			SoulDescentStyles.unregisterForTests(switched);
			SoulDescentStyles.unregisterForTests(broken);
			SoulDescentStyles.unregisterForTests(silent);
		}
	}

	private static void fallback() {
		for (Style style : Style.values()) {
			for (boolean realisticReady : new boolean[] {false, true}) {
				for (boolean pixelReady : new boolean[] {false, true}) {
					SoulDescentPresentation shown = SoulDescentPresentation.choose(style, realisticReady, pixelReady);
					SoulDescentPresentation expected = style == Style.REALISTIC && realisticReady ? SoulDescentPresentation.REALISTIC
							: pixelReady ? SoulDescentPresentation.PIXEL : SoulDescentPresentation.BODY;
					check(shown == expected && shown.hidesBody() == (shown != SoulDescentPresentation.BODY),
							"a " + style + " descent with the realistic look " + (realisticReady ? "ready" : "failed")
									+ " and the pixel look " + (pixelReady ? "ready" : "failed") + " shows " + shown
									+ "; expected " + expected + " (realistic, else pixel, else the body at once)");
				}
			}
		}
	}

	private static void views() {
		ResourceLocation source = ResourceLocation.fromNamespaceAndPath("rotp_smoke", "views");
		int ticks = SoulDescent.DEFAULT_TICKS;
		SoulDescentViews.clear();
		SoulDescentViews.receive(1, source, ticks, 0);
		SoulDescentViews.receive(2, source, ticks, 0);
		SoulDescentViews.receive(3, source, ticks, 20);
		check(SoulDescentViews.isDescending(1) && SoulDescentViews.isDescending(3), "a descent the server began shows at once");
		tick(10);
		check(viewTick(1) == 9 && viewTick(3) == 29, "a view counts from the client's next tick, from where the server said: "
				+ viewTick(1) + ", " + viewTick(3));
		SoulDescentViews.receive(2, source, ticks, ticks);
		tick(1);
		check(!SoulDescentViews.isDescending(2) && viewTick(2) == ticks,
				"a landing the client had not reached lands the body at the next tick, at " + viewTick(2));
		// a server that lags: the client's clock runs past the length of a descent the server has not landed
		tick(ticks - 9);
		check(viewTick(1) == ticks + 1 && SoulDescentViews.isDescending(1)
				&& SoulDescentViews.view(1).tick(SoulDescentViews.clock(), 0.5F) == ticks - 1,
				"a descent the server has not landed is let go on the client's own clock, or its look lands: at "
						+ SoulDescentViews.view(1).tick(SoulDescentViews.clock(), 0.5F) + " of " + ticks);
		// its landing comes late: the body is let go and its landing plays from where the look waited, once
		SoulDescentViews.receive(1, source, ticks, ticks);
		check(!SoulDescentViews.isDescending(1) && SoulDescentViews.view(1).tick(SoulDescentViews.clock(), 0.0F) == ticks - 1,
				"a late landing does not let the body go, or does not take its look up where it waited");
		tick(1);
		check(viewTick(1) == ticks, "a late landing lands the look at " + viewTick(1) + ", not at the next tick");
		long start = SoulDescentViews.view(1).start();
		SoulDescentViews.receive(1, source, ticks, ticks);
		check(SoulDescentViews.view(1).start() == start, "a landing heard twice plays again");
		tick(SoulDescentLook.AFTER_TICKS);
		check(SoulDescentViews.view(1) == null && SoulDescentViews.view(2) == null && SoulDescentViews.isDescending(3),
				"landed views are not dropped once their clouds and light are gone, or a held one is");
		// a landing that never comes: the client lands it itself, the grace after its length
		tick((int) (ticks + SoulDescentViews.HOLD_GRACE_TICKS - viewTick(3) - 1));
		check(SoulDescentViews.isDescending(3), "a descent the server has not landed is let go before the grace ends");
		tick(1);
		check(!SoulDescentViews.isDescending(3) && viewTick(3) == ticks,
				"a descent the server never lands is held for good, or does not play its landing: at " + viewTick(3));
		tick(SoulDescentLook.AFTER_TICKS);
		check(SoulDescentViews.view(3) == null, "a descent the client landed itself is never dropped");
		SoulDescentViews.clear();

		// the local player held by its client drops what it was moving with, as the server drops it
		String client = read("src/main/java/rotp/core/subsystems/soul/client/SoulDescentClient.java");
		check(client.contains("event.setCanceled(true);\n\t\t\tentity.setDeltaMovement(Vec3.ZERO);\n\t\t\tentity.fallDistance = 0.0F;")
				&& client.contains("int tick = (int) view.tick(SoulDescentViews.clock(), 0.0F);"),
				"the held local player keeps its motion, or its motes leave the held look's timeline");
	}

	private static String read(String path) {
		try {
			return Files.readString(Path.of(path), StandardCharsets.UTF_8).replace("\r\n", "\n");
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static long viewTick(int id) {
		return SoulDescentViews.clock() - SoulDescentViews.view(id).start();
	}

	private static void tick(int count) {
		for (int i = 0; i < count; i++) {
			SoulDescentViews.tick();
		}
	}

	private static void payload() {
		ResourceLocation source = ResourceLocation.fromNamespaceAndPath("rotp_smoke", "payload");
		SoulDescentPayload sent = new SoulDescentPayload(42, source, SoulDescent.DEFAULT_TICKS, 7);
		check(sent.equals(roundTrip(sent)) && SoulDescentPayload.landing(42, source, 30).equals(
				roundTrip(SoulDescentPayload.landing(42, source, 30))), "the descent payload must round-trip");
		for (SoulDescentPayload bad : List.of(new SoulDescentPayload(1, source, 50, 51), new SoulDescentPayload(1, source, 50, -1),
				new SoulDescentPayload(1, source, SoulDescent.MIN_TICKS - 1, 0),
				new SoulDescentPayload(1, source, SoulDescent.MAX_TICKS + 1, 0))) {
			boolean refused = false;
			try {
				roundTrip(bad);
			}
			catch (DecoderException e) {
				refused = true;
			}
			check(refused, "a descent payload out of bounds must be refused: " + bad);
		}
	}

	private static SoulDescentPayload roundTrip(SoulDescentPayload payload) {
		ByteBuf buffer = Unpooled.buffer();
		try {
			SoulDescentPayload.STREAM_CODEC.encode(buffer, payload);
			return SoulDescentPayload.STREAM_CODEC.decode(buffer);
		}
		finally {
			buffer.release();
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition && !FAULTS.contains(message)) {
			FAULTS.add(message);
		}
	}
}
