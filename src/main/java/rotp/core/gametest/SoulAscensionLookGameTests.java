package rotp.core.gametest;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import rotp.core.core.JojoMod;
import rotp.core.subsystems.soul.SoulAscensionLook;
import rotp.core.subsystems.soul.SoulAscensionLook.Layout;
import rotp.core.subsystems.soul.SoulAscensionLook.Lod;
import rotp.core.subsystems.soul.SoulAscensionLook.Site;
import rotp.core.subsystems.soul.SoulAscensionLook.Tint;
import rotp.core.subsystems.soul.SoulAscensionMotion;
import rotp.core.subsystems.soul.SoulDescentLook;
import rotp.core.subsystems.soul.SoulRealLook;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The golden ascension's pixel look against the art guide (GUIDE B.2 to B.6, D.2), read from SoulAscensionLook, the
 * common arithmetic the client draws from: the dome forms out of a haze, the curtains and the light follow, the
 * filaments reach down one after another; at the end everything spreads, brightens and thins out smoothly together,
 * the light a little ahead of the clouds; fading in or out, the clouds give off what they lose in opacity as light, so
 * that they melt into light instead of greying the sky; the night makes the clouds deeper and fainter and the light
 * warmer, the filaments bright enough to read as light; the light keeps to a third near the axis; 26 quads near, 12 at
 * middle distance, 2 far; the particles' cadence and caps. The realistic look (SoulRealLook) keeps the same timelines,
 * the ascension's and the descent's.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SoulAscensionLookGameTests {
	private static final String BATCH = "soul_look";
	private static final float EPSILON = 1.0E-4F;

	private SoulAscensionLookGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void pixelAscensionFollowsTheGuidesTimeline(GameTestHelper helper) {
		List<String> faults = new ArrayList<>();
		// 0-22 the dome comes out of a haze to 0.55, from 0.82 of its size; full by 36
		near(faults, "dome size at tick 0", SoulAscensionLook.domeScale(0.0F, 200.0F), 0.82F);
		near(faults, "dome size at tick 11", SoulAscensionLook.domeScale(11.0F, 189.0F), 0.91F);
		near(faults, "dome size at tick 22", SoulAscensionLook.domeScale(22.0F, 178.0F), 1.0F);
		near(faults, "dome opacity at tick 11", SoulAscensionLook.domeFade(11.0F, 189.0F), 0.275F);
		near(faults, "dome opacity at tick 22", SoulAscensionLook.domeFade(22.0F, 178.0F), 0.55F);
		near(faults, "dome opacity at tick 29", SoulAscensionLook.domeFade(29.0F, 171.0F), 0.775F);
		near(faults, "dome opacity at tick 100", SoulAscensionLook.domeFade(100.0F, 100.0F), 1.0F);
		// the curtains come round after the dome stands; the strands rise from the body and hand over to them
		near(faults, "curtain opacity at tick 22", SoulAscensionLook.curtainFade(22.0F, 178.0F), 0.0F);
		near(faults, "curtain opacity at tick 37", SoulAscensionLook.curtainFade(37.0F, 163.0F), 0.5F);
		near(faults, "curtain opacity at tick 52", SoulAscensionLook.curtainFade(52.0F, 148.0F), 1.0F);
		near(faults, "strands at tick 7", SoulAscensionLook.wispAlpha(7.0F), 0.24F);
		near(faults, "strands at tick 14", SoulAscensionLook.wispAlpha(14.0F), 0.48F);
		near(faults, "strands at tick 30", SoulAscensionLook.wispAlpha(30.0F), 0.48F);
		near(faults, "strands at tick 47.5", SoulAscensionLook.wispAlpha(47.5F), 0.24F);
		near(faults, "strands at tick 65", SoulAscensionLook.wispAlpha(65.0F), 0.0F);
		near(faults, "strands risen at tick 65", SoulAscensionLook.wispRise(65.0F), 1.0F);
		// the light comes up behind the dome: 0.65 of 0.88 by tick 22, full by 36
		near(faults, "light at tick 22", SoulAscensionLook.sourceFade(22.0F, 178.0F), 0.74F);
		near(faults, "light at tick 36", SoulAscensionLook.sourceFade(36.0F, 164.0F), 1.0F);
		near(faults, "light size before the resolve-up", SoulAscensionLook.sourceScale(61.0F), 1.0F);
		near(faults, "light size ten ticks into the resolve-up", SoulAscensionLook.sourceScale(50.0F), 1.12F);
		// the filaments: the two thinnest from tick 16, the others five ticks apart, each down in 14 ticks
		near(faults, "first filament at tick 16", SoulAscensionLook.filamentReach(16.0F, 184.0F, 0), 0.0F);
		near(faults, "first filament at tick 23", SoulAscensionLook.filamentReach(23.0F, 177.0F, 0), 0.5F);
		near(faults, "first filament at tick 30", SoulAscensionLook.filamentReach(30.0F, 170.0F, 0), 1.0F);
		near(faults, "second filament at tick 19", SoulAscensionLook.filamentReach(19.0F, 181.0F, 1), 0.0F);
		near(faults, "third filament at tick 26", SoulAscensionLook.filamentReach(26.0F, 174.0F, 2), 0.0F);
		near(faults, "last filament at tick 36", SoulAscensionLook.filamentReach(36.0F, 164.0F, 4), 0.0F);
		near(faults, "last filament at tick 50", SoulAscensionLook.filamentReach(50.0F, 150.0F, 4), 1.0F);
		check(faults, SoulAscensionLook.filamentReach(17.0F, 183.0F, 0) > 0.0F
				&& SoulAscensionLook.filamentReach(20.0F, 180.0F, 1) > 0.0F && SoulAscensionLook.filaments() == 5,
				"five filaments, the first two under way by ticks 17 and 20");
		// the veil fades in over 22-40
		Site day = SoulAscensionLook.site(Double.POSITIVE_INFINITY, false, 1.0F);
		near(faults, "veil at tick 22", SoulAscensionLook.veilAlpha(day, false, 22.0F, 178.0F, 10.0F), 0.0F);
		near(faults, "veil at tick 31", SoulAscensionLook.veilAlpha(day, false, 31.0F, 169.0F, 10.0F), 0.075F);
		// resolve-up: the light wider, the veil 0.20, the filaments a quarter brighter
		check(faults, SoulAscensionLook.isResolveUp(60.0F) && !SoulAscensionLook.isResolveUp(61.0F)
				&& !SoulAscensionLook.isResolveUp(0.0F), "the resolve-up is the last 60 ticks");
		near(faults, "veil in the resolve-up", SoulAscensionLook.veilAlpha(day, true, 150.0F, 50.0F, 10.0F), 0.20F);
		// the end: smooth, spreading 1.12, the light going out with the clouds and never outlasting them, the filaments
		// drawn back up
		near(faults, "dome size at the end", SoulAscensionLook.domeScale(200.0F, 0.0F), 1.12F);
		near(faults, "dome size half way through the dissolve", SoulAscensionLook.domeScale(187.5F, 12.5F), 1.06F);
		near(faults, "dome opacity half way through the dissolve", SoulAscensionLook.domeFade(187.5F, 12.5F), 0.5F);
		near(faults, "light half way through the dissolve", SoulAscensionLook.sourceFade(187.5F, 12.5F), 0.25F);
		near(faults, "dome opacity at the end", SoulAscensionLook.domeFade(200.0F, 0.0F), 0.0F);
		near(faults, "light at the end", SoulAscensionLook.sourceFade(200.0F, 0.0F), 0.0F);
		near(faults, "first filament at tick 190", SoulAscensionLook.filamentReach(190.0F, 10.0F, 0), 0.4F);
		// the veil goes out with the light, ahead of the clouds
		near(faults, "veil half way through the dissolve",
				SoulAscensionLook.veilAlpha(day, false, 187.5F, 12.5F, 10.0F), 0.0375F);
		boolean outshines = false;
		for (float left = 25.0F; left >= 0.0F; left -= 0.5F) {
			outshines |= SoulAscensionLook.sourceFade(200.0F - left, left)
					> SoulAscensionLook.domeFade(200.0F - left, left) + EPSILON;
		}
		check(faults, !outshines, "the light outlasts the thinning clouds; it goes out a little ahead of them");
		float largest = 0.0F;
		boolean rising = false;
		float previous = SoulAscensionLook.domeFade(175.0F, 25.0F);
		for (float left = 24.5F; left >= 0.0F; left -= 0.5F) {
			float fade = SoulAscensionLook.domeFade(200.0F - left, left);
			largest = Math.max(largest, previous - fade);
			rising |= fade > previous + EPSILON;
			previous = fade;
		}
		check(faults, largest < 0.05F && !rising, String.format("the dissolve thins the dome out in steps of %.3f a half"
				+ " tick at most%s; a smooth fade has none over 0.05 and never comes back", largest,
				rising ? ", coming back on the way" : ""));
		helper.assertTrue(faults.isEmpty(), "The golden ascension leaves GUIDE's timeline: " + faults);
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void pixelAscensionWarmsAtNightAndQuietsNearItsAxis(GameTestHelper helper) {
		List<String> faults = new ArrayList<>();
		Site day = SoulAscensionLook.site(Double.POSITIVE_INFINITY, false, 1.0F);
		Site night = SoulAscensionLook.site(Double.POSITIVE_INFINITY, false, 0.0F);
		Site dusk = SoulAscensionLook.site(Double.POSITIVE_INFINITY, false, 0.5F);
		Site end = SoulAscensionLook.site(Double.POSITIVE_INFINITY, true, 1.0F);
		near(faults, "night by day", day.night(), 0.0F);
		near(faults, "night at dusk", dusk.night(), 0.5F);
		near(faults, "night at night", night.night(), 1.0F);
		near(faults, "night where the sky has no daylight", end.night(), 1.0F);
		// clouds: inner 0.74 and outer 0.64 by day, x0.84 at night (0.62, 0.54), a deeper gold
		near(faults, "inner ring at night", SoulAscensionLook.INNER_CLOUD_ALPHA * SoulAscensionLook.cloudNightFactor(night),
				0.6216F);
		near(faults, "outer ring at night", SoulAscensionLook.OUTER_CLOUD_ALPHA * SoulAscensionLook.cloudNightFactor(night),
				0.5376F);
		near(faults, "cloud alpha by day", SoulAscensionLook.cloudNightFactor(day), 1.0F);
		tint(faults, "clouds by day", SoulAscensionLook.cloudTint(day), 1.0F, 1.0F, 1.0F);
		tint(faults, "clouds at night", SoulAscensionLook.cloudTint(night), 1.0F, 0.94F, 0.80F);
		tint(faults, "sky light by day", SoulAscensionLook.beamTint(day), 1.0F, 1.0F, 1.0F);
		tint(faults, "sky light at night", SoulAscensionLook.beamTint(night), 1.0F, 0.88F, 0.55F);
		// the light 0.88 by day and 0.78 at night, the soul's glow 0.42 and 0.38 (their textures hold the day's)
		near(faults, "light at night against by day", SoulAscensionLook.sourceNightFactor(night), 0.78F / 0.88F);
		near(faults, "glow by day", SoulAscensionLook.glowAlpha(0.75F, day), 1.0F);
		near(faults, "glow at night", SoulAscensionLook.glowAlpha(0.75F, night), 0.38F / 0.42F);
		near(faults, "glow as the soul fades", SoulAscensionLook.glowAlpha(0.375F, day), 0.5F);
		// the veil 0.15 by day, 0.06 at night (fainter than GUIDE's 0.11: a faint warm veil reads as smoke at night)
		near(faults, "veil by day", SoulAscensionLook.veilAlpha(day, false, 100.0F, 100.0F, 10.0F), 0.15F);
		near(faults, "veil at night", SoulAscensionLook.veilAlpha(night, false, 100.0F, 100.0F, 10.0F), 0.06F);
		// filaments up to 0.55 by day, 0.90 at night (GUIDE's 0.42 and 0.34 read as grey-brown smoke at night), a quarter
		// more in the resolve-up, a third near the axis
		float[] most = new float[5];
		for (int index = 0; index < SoulAscensionLook.filaments(); index++) {
			for (float age = 0.0F; age < 200.0F; age += 0.5F) {
				most[0] = Math.max(most[0], SoulAscensionLook.filamentAlpha(day, false, age, 100.0F, index, 10.0F));
				most[1] = Math.max(most[1], SoulAscensionLook.filamentAlpha(night, false, age, 100.0F, index, 10.0F));
				most[2] = Math.max(most[2], SoulAscensionLook.filamentAlpha(day, true, age, 50.0F, index, 10.0F));
				most[3] = Math.max(most[3], SoulAscensionLook.filamentAlpha(day, false, age, 100.0F, index, 1.0F));
				most[4] = Math.max(most[4], SoulAscensionLook.veilAlpha(day, false, age, 100.0F, 1.0F));
			}
		}
		check(faults, most[0] <= 0.55F + EPSILON && most[0] >= 0.54F && most[1] <= 0.90F + EPSILON
				&& most[1] >= 0.88F && most[2] <= 0.6875F + EPSILON && most[2] >= 0.67F && most[3] <= 0.177F
				&& most[4] <= 0.05F, String.format("filaments at most %.3f by day, %.3f at night, %.3f in the resolve-up,"
						+ " %.3f within a block of the axis, the veil there %.3f; expected 0.55, 0.90, 0.6875, 0.176 and 0.05",
						most[0], most[1], most[2], most[3], most[4]));
		near(faults, "sky light 1 block from the axis", SoulAscensionLook.nearAxisFactor(1.0F), 0.32F);
		near(faults, "sky light 2.5 blocks from the axis", SoulAscensionLook.nearAxisFactor(2.5F), 0.66F);
		near(faults, "sky light 3.5 blocks from the axis", SoulAscensionLook.nearAxisFactor(3.5F), 1.0F);
		helper.assertTrue(faults.isEmpty(), "The golden ascension's day, night and near look leave GUIDE B.4 and B.6: "
				+ faults);
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void pixelCloudsMeltIntoLightAsTheyFade(GameTestHelper helper) {
		List<String> faults = new ArrayList<>();
		near(faults, "light of a cloud at full strength", SoulAscensionLook.cloudGlow(1.0F), 0.0F);
		near(faults, "light of a cloud gone", SoulAscensionLook.cloudGlow(0.0F), 0.0F);
		near(faults, "light of the dome at rest", SoulAscensionLook.cloudGlow(SoulAscensionLook.domeFade(100.0F, 100.0F)),
				0.0F);
		// fading in or out, opacity and light add up to full: a thin cloud keeps its gold instead of greying the sky
		List<String> dim = new ArrayList<>();
		for (int step = 0; step <= 17; step++) {
			float fade = SoulAscensionLook.CLOUD_GLOW_RAMP + step * 0.05F;
			float sum = Math.min(fade, 1.0F) + SoulAscensionLook.cloudGlow(fade);
			if (Math.abs(sum - 1.0F) > EPSILON) {
				dim.add(String.format("%.2f: %.3f", fade, sum));
			}
		}
		check(faults, dim.isEmpty(), "a fading cloud's opacity and light do not add up to full: " + dim);
		near(faults, "light of a cloud at a tenth of its opacity", SoulAscensionLook.cloudGlow(0.1F), 0.6F);
		// the dome forming at ticks 4 and 16, half way through the dissolve, the curtains coming round
		near(faults, "light of the dome at tick 4", SoulAscensionLook.cloudGlow(SoulAscensionLook.domeFade(4.0F, 196.0F)),
				0.6F);
		near(faults, "light of the dome at tick 16",
				SoulAscensionLook.cloudGlow(SoulAscensionLook.domeFade(16.0F, 184.0F)), 0.6F);
		near(faults, "light of the dome half way through the dissolve",
				SoulAscensionLook.cloudGlow(SoulAscensionLook.domeFade(187.5F, 12.5F)), 0.5F);
		near(faults, "light of the curtains half way in",
				SoulAscensionLook.cloudGlow(SoulAscensionLook.curtainFade(37.0F, 163.0F)), 0.5F);
		// the strands never stand opaque: they glow by their own opacity
		near(faults, "light of the strands at tick 0", SoulAscensionLook.cloudGlow(SoulAscensionLook.wispAlpha(0.0F)), 0.0F);
		near(faults, "light of the strands at tick 14", SoulAscensionLook.cloudGlow(SoulAscensionLook.wispAlpha(14.0F)),
				0.52F);
		near(faults, "light of the strands at tick 65", SoulAscensionLook.cloudGlow(SoulAscensionLook.wispAlpha(65.0F)),
				0.0F);
		// a descent's crown thins out after the landing the same way
		near(faults, "light of a descent's crown half way through its dispersal",
				SoulAscensionLook.cloudGlow(SoulDescentLook.domeFade(60.0F, 50)), 0.5F);
		// the light comes and goes smoothly: never more than 0.11 a half tick over an ascension
		float largest = 0.0F;
		float previous = 0.0F;
		for (float age = 0.0F; age <= 200.0F; age += 0.5F) {
			float glow = SoulAscensionLook.cloudGlow(SoulAscensionLook.domeFade(age, 200.0F - age));
			largest = Math.max(largest, Math.abs(glow - previous));
			previous = glow;
		}
		check(faults, largest <= 0.11F, String.format("the dome's light steps by %.3f in a half tick; at most 0.11", largest));
		helper.assertTrue(faults.isEmpty(), "The fading clouds do not melt into light: " + faults);
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void pixelAscensionKeepsItsQuadsAndParticles(GameTestHelper helper) {
		List<String> faults = new ArrayList<>();
		Layout near = SoulAscensionLook.layout(Lod.NEAR, false);
		Layout mid = SoulAscensionLook.layout(Lod.MID, false);
		Layout far = SoulAscensionLook.layout(Lod.FAR, false);
		Layout low = SoulAscensionLook.layout(Lod.NEAR, true);
		check(faults, near.quads() == 26 && mid.quads() == 12 && far.quads() == 2,
				"quads near, at middle distance, far: " + near.quads() + ", " + mid.quads() + ", " + far.quads()
						+ "; expected 26, 12, 2");
		check(faults, near.equals(new Layout(5, 5, 4, 2, 2, 2, 5, 1)),
				"near: " + near + "; expected the dome's 5 and 5, 4 curtains, 2 strands, the light and its backing, the"
						+ " veil's 2 planes, 5 filaments and the glow");
		check(faults, low.curtains() == 0 && low.wisps() == 0 && low.veilPlanes() == 0 && low.filaments() == 1
				&& low.outerClouds() == 0 && low.innerClouds() > 0,
				"under a low ceiling: " + low + "; expected a small ring, the light and one filament");
		// brighter sheets: the inner ring one cloud after another as the resolve-up begins, all of them for the dissolve
		check(faults, !SoulAscensionLook.brightCloud(61.0F, 0, true) && SoulAscensionLook.brightCloud(60.0F, 0, true)
				&& !SoulAscensionLook.brightCloud(57.0F, 2, true) && SoulAscensionLook.brightCloud(56.0F, 2, true)
				&& !SoulAscensionLook.brightCloud(60.0F, 0, false) && SoulAscensionLook.brightCloud(25.0F, 0, false)
				&& !SoulAscensionLook.brightCloud(20.0F, 3, false) && SoulAscensionLook.brightCloud(19.0F, 3, false),
				"the clouds do not step up to their brighter sheets one after another in the resolve-up and the dissolve");
		near(faults, "inner ring turn at tick 100", SoulAscensionLook.innerRingTurn(100.0F), 18.0F);
		near(faults, "outer ring turn at tick 100", SoulAscensionLook.outerRingTurn(100.0F), -12.0F);
		check(faults, SoulAscensionLook.glowBreathTicks(false) == 48 && SoulAscensionLook.glowBreathTicks(true) == 24,
				"the glow breathes every " + SoulAscensionLook.glowBreathTicks(false) + " and "
						+ SoulAscensionLook.glowBreathTicks(true) + " ticks; expected 48 and 24");
		near(faults, "glow at rest", SoulAscensionLook.glowScale(0.0F, false), 1.0F);
		near(faults, "glow fullest", SoulAscensionLook.glowScale(12.0F, false), 1.05F);
		near(faults, "glow narrowest", SoulAscensionLook.glowScale(36.0F, false), 0.95F);
		near(faults, "resolve-up glow fullest", SoulAscensionLook.glowScale(6.0F, true), 1.12F);
		near(faults, "resolve-up glow narrowest", SoulAscensionLook.glowScale(18.0F, true), 1.0F);
		Site descent = SoulAscensionLook.site(Double.POSITIVE_INFINITY, false, 1.0F);
		SoulAscensionMotion.Span span = SoulAscensionMotion.span(200);
		check(faults, descent.cloudHeight() == 10.5D && span.crownUp() == 10.5D
				&& span.crownUp() - span.rise() == 2.5D && SoulAscensionMotion.span(450).crownUp() == 20.5D,
				"the crown hangs " + span.crownUp() + " up over an ascension of 200 ticks, " + descent.cloudHeight()
						+ " over a descent; 10.5, two and a half over where every soul's rise ends");
		check(faults, SoulAscensionLook.CROWN_REACH >= (2.35D + 2.2D) * 1.12D,
				"the crown reaches " + SoulAscensionLook.CROWN_REACH + " out; its outer ring, spread, reaches 5.1");

		// motes two ticks in three (every tick in the resolve-up), grains of mist every 3 (two as the clouds dissolve)
		int motes = 0;
		int resolveUpMotes = 0;
		int midMotes = 0;
		int farMotes = 0;
		for (int tick = 0; tick < SoulAscensionLook.MOTE_LIFETIME; tick++) {
			motes += SoulAscensionLook.emitsMote(tick, false, Lod.NEAR) ? 1 : 0;
			resolveUpMotes += SoulAscensionLook.emitsMote(tick, true, Lod.NEAR) ? 1 : 0;
			midMotes += SoulAscensionLook.emitsMote(tick, false, Lod.MID) ? 1 : 0;
			farMotes += SoulAscensionLook.emitsMote(tick, true, Lod.FAR) ? 1 : 0;
		}
		int dust = 0;
		int dissolving = 0;
		int forming = 0;
		int midDust = 0;
		for (int tick = 0; tick < SoulAscensionLook.DUST_LIFETIME; tick++) {
			dust += SoulAscensionLook.dustThisTick(tick, 1.0F, false, Lod.NEAR);
			dissolving += SoulAscensionLook.dustThisTick(tick, 0.1F, true, Lod.NEAR);
			forming += SoulAscensionLook.dustThisTick(tick, 0.2F, false, Lod.NEAR);
			midDust += SoulAscensionLook.dustThisTick(tick, 1.0F, false, Lod.MID);
		}
		check(faults, motes == 16 && resolveUpMotes == 24 && midMotes == 8 && farMotes == 0,
				"motes alive at once near, in the resolve-up, at middle distance, far: " + motes + ", " + resolveUpMotes
						+ ", " + midMotes + ", " + farMotes + "; expected 16, 24, 8, 0");
		check(faults, dust == 12 && dissolving == 24 && forming == 0 && midDust == 6,
				"grains of mist alive at once, standing, dissolving, before the dome stands, at middle distance: " + dust
						+ ", " + dissolving + ", " + forming + ", " + midDust + "; expected 12, 24, 0, 6");
		check(faults, SoulAscensionLook.SOUL_PARTICLE_CAP == 36 && SoulAscensionLook.SOUL_MOTE_CAP == 24
				&& SoulAscensionLook.GLOBAL_PARTICLE_CAP == 120 && SoulAscensionLook.END_MOTES == 14
				&& SoulAscensionLook.END_DUST == 6,
				"particle caps " + SoulAscensionLook.SOUL_PARTICLE_CAP + " a soul, " + SoulAscensionLook.SOUL_MOTE_CAP
						+ " motes, " + SoulAscensionLook.GLOBAL_PARTICLE_CAP + " in all, the end's " + SoulAscensionLook.END_MOTES
						+ " motes and " + SoulAscensionLook.END_DUST + " grains; expected 36, 24, 120, 14, 6");
		helper.assertTrue(faults.isEmpty(), "The golden ascension's quads and particles leave GUIDE: " + faults);
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void soulTintPalesInTheResolveUp(GameTestHelper helper) {
		List<String> faults = new ArrayList<>();
		check(faults, SoulAscensionLook.SOUL_TINT == 0xFFEB7A && SoulAscensionLook.SOUL_TINT_RESOLVE_UP == 0xFFF8D6,
				"tints " + Integer.toHexString(SoulAscensionLook.SOUL_TINT) + " and "
						+ Integer.toHexString(SoulAscensionLook.SOUL_TINT_RESOLVE_UP) + "; expected ffeb7a and fff8d6");
		int[] lefts = {100, 61, 60, 50, 40, 10};
		int[] expected = {0xFFEB7A, 0xFFEB7A, 0xFFEB7A, 0xFFF2A8, 0xFFF8D6, 0xFFF8D6};
		for (int i = 0; i < lefts.length; i++) {
			int tint = SoulAscensionLook.soulTint(lefts[i]);
			check(faults, tint == expected[i], "the soul's tint " + lefts[i] + " ticks before its end is "
					+ Integer.toHexString(tint) + "; expected " + Integer.toHexString(expected[i]));
		}
		helper.assertTrue(faults.isEmpty(), "The soul's tint does not pale from ffeb7a to fff8d6: " + faults);
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void realisticAscensionKeepsThePixelTimeline(GameTestHelper helper) {
		List<String> faults = new ArrayList<>();
		// nothing at the spawn; the lights in by tick 8, the clouds gathered by 55
		SoulRealLook.Shot born = SoulRealLook.ascension(0.0F, 200.0F, 0.0F);
		near(faults, "realistic coverage at tick 0", born.coverage(), 0.0F);
		near(faults, "realistic key light at tick 0", born.key(), 0.0F);
		near(faults, "realistic key light at tick 8", SoulRealLook.ascension(8.0F, 192.0F, 0.0F).key(), 1.0F);
		near(faults, "realistic coverage at tick 55", SoulRealLook.ascension(55.0F, 145.0F, 0.0F).coverage(), 0.66F);
		// the opening widens in the resolve-up, as the pixel look's light does, and not before
		near(faults, "realistic opening 61 ticks before the end", SoulRealLook.ascension(139.0F, 61.0F, 0.0F).opening(),
				0.65F);
		near(faults, "realistic opening 60 ticks before the end", SoulRealLook.ascension(140.0F, 60.0F, 0.0F).opening(),
				0.65F);
		near(faults, "realistic opening 25 ticks before the end", SoulRealLook.ascension(175.0F, 25.0F, 0.0F).opening(),
				0.80F);
		check(faults, SoulRealLook.ascension(150.0F, 50.0F, 0.0F).opening() > 0.65F && SoulAscensionLook.isResolveUp(50.0F),
				"the realistic opening does not widen ten ticks into the resolve-up");
		// the end: the clouds thin out smoothly with the pixel dome and are gone with it, the lights with them
		near(faults, "realistic coverage half way through the dissolve",
				SoulRealLook.ascension(187.5F, 12.5F, 0.0F).coverage(), 0.33F);
		SoulRealLook.Shot end = SoulRealLook.ascension(200.0F, 0.0F, 1.0F);
		check(faults, end.coverage() == 0.0F && end.key() == 0.0F && end.portal() == 0.0F && end.soul() == 0.0F
				&& end.glow() == 0.0F && SoulAscensionLook.domeFade(200.0F, 0.0F) == 0.0F,
				"at the soul's end the realistic look keeps coverage " + end.coverage() + ", key " + end.key() + ", soul "
						+ end.soul() + "; it goes with the pixel dome");
		float previous = SoulRealLook.ascension(175.0F, 25.0F, 0.0F).coverage();
		boolean rising = false;
		for (float left = 24.5F; left >= 0.0F; left -= 0.5F) {
			float coverage = SoulRealLook.ascension(200.0F - left, left, 0.0F).coverage();
			rising |= coverage > previous + EPSILON;
			previous = coverage;
		}
		check(faults, !rising, "the realistic clouds come back on the way out");
		check(faults, SoulRealLook.MAX_DISTANCE == SoulAscensionLook.MID_DISTANCE && SoulRealLook.MAX_VOLUMES == 2,
				"volumes within " + SoulRealLook.MAX_DISTANCE + " blocks, " + SoulRealLook.MAX_VOLUMES
						+ " at most; the pixel look's middle distance and two");
		helper.assertTrue(faults.isEmpty(), "The realistic ascension leaves the pixel look's timeline: " + faults);
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void realisticDescentKeepsThePixelTimeline(GameTestHelper helper) {
		List<String> faults = new ArrayList<>();
		Set<String> named = new HashSet<>();
		for (int ticks : new int[] {50, 30}) {
			SoulRealLook.Shot steady = SoulRealLook.descent(ticks * 0.5F, ticks, 0.0F);
			for (float t = 0.0F; t <= ticks + SoulDescentLook.AFTER_TICKS; t += 0.5F) {
				SoulRealLook.Shot s = SoulRealLook.descent(t, ticks, 0.0F);
				String at = " at tick " + t + " of " + ticks;
				// the parts the pixel look draws too keep its curves
				first(faults, named, "flash", s.flash(), SoulDescentLook.flash(t, ticks), at);
				first(faults, named, "light in the opening", s.core(), SoulDescentLook.sourceFade(t, ticks), at);
				first(faults, named, "veil", s.cone(), SoulDescentLook.veilFade(t, ticks), at);
				for (int i = 0; i < SoulRealLook.FILAMENTS; i++) {
					first(faults, named, "filament " + i + "'s reach", s.reach()[i],
							SoulDescentLook.filamentReach(t, ticks, i), at);
				}
				// the soul's light and glow go into the body with its form, and are gone from the landing
				float form = SoulDescentLook.soulAlpha(t, ticks) / SoulDescentLook.SOUL_ALPHA;
				if (t >= SoulDescentLook.APPEAR_TICKS) {
					first(faults, named, "soul's light against its form", s.soul() / steady.soul(), form, at);
					first(faults, named, "soul's glow against its form", s.glow() / steady.glow(), form, at);
				}
				else if ((s.soul() > 0.0F) != (form > 0.0F) || (s.glow() > 0.0F) != (form > 0.0F)) {
					first(faults, named, "soul's light as its form shows", s.soul(), form, at);
				}
				// the crown open within the pixel look's opening, whole until the landing
				if (t >= SoulDescentLook.OPEN_TICKS && t <= ticks) {
					first(faults, named, "coverage", s.coverage(), steady.coverage(), at);
				}
			}
			SoulRealLook.Shot over = SoulRealLook.descent(ticks + SoulDescentLook.AFTER_TICKS, ticks, 1.0F);
			float reach = 0.0F;
			for (float r : over.reach()) {
				reach = Math.max(reach, r);
			}
			check(faults, over.coverage() == 0.0F && over.key() == 0.0F && over.portal() == 0.0F && over.soul() == 0.0F
					&& over.core() == 0.0F && over.glow() == 0.0F && over.cone() == 0.0F && over.filament() == 0.0F
					&& over.ground() == 0.0F && over.flash() == 0.0F && reach == 0.0F,
					"when the pixel look of a descent of " + ticks + " ticks is over, the realistic one keeps coverage "
							+ over.coverage() + ", key " + over.key() + ", ground " + over.ground() + ", reach " + reach);
		}
		near(faults, "realistic coverage of the open crown", SoulRealLook.descent(25.0F, 50, 0.0F).coverage(), 0.66F);
		helper.assertTrue(faults.isEmpty(), "The realistic descent leaves the pixel look's timeline: " + faults);
		helper.succeed();
	}

	// a curve's first fault only, so that one wrong constant names itself once
	private static void first(List<String> faults, Set<String> named, String what, float actual, float expected,
			String at) {
		if (Math.abs(actual - expected) > EPSILON && named.add(what)) {
			faults.add("realistic " + what + at + " " + actual + ", expected " + expected);
		}
	}

	private static void near(List<String> faults, String what, float actual, float expected) {
		if (Math.abs(actual - expected) > EPSILON) {
			faults.add(what + " " + actual + ", expected " + expected);
		}
	}

	private static void tint(List<String> faults, String what, Tint tint, float r, float g, float b) {
		if (Math.abs(tint.r() - r) > EPSILON || Math.abs(tint.g() - g) > EPSILON || Math.abs(tint.b() - b) > EPSILON) {
			faults.add(what + " " + tint + ", expected (" + r + ", " + g + ", " + b + ")");
		}
	}

	private static void check(List<String> faults, boolean ok, String fault) {
		if (!ok) {
			faults.add(fault);
		}
	}
}
