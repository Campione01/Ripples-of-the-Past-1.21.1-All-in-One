package rotp.core.client.entityrender.stand.aura;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import rotp.core.api.client.render.StandAuraFx;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.StandAuraLook;
import rotp.core.config.client.StandAuraSettings;

public final class StandAuraFxIntegrationSmokeTest {
    private StandAuraFxIntegrationSmokeTest() {}

    public static void main(String[] args) throws Exception {
        verifyDefaults();
        verifyModeAndSanitization();
        verifyLookTable();
        verifyChoosingALook();
        verifySettingsFiles();
        verifyDrawing();
        verifyTargetAndColor();
        verifyPersistence();
        verifyIdentityQueue();
        verifyMistRequests();
        verifyStrength();
        verifySkinOptOut();
        verifyMistParameters();
        verifyMistPuffParity();
        verifyMistPuffPlacement();
        verifyQuadRecorder();
        verifyMistTexture();
        Path root = Path.of(requiredProperty("standAuraProjectDir"));
        verifyProductionWiring(root);
        verifyMistWiring(root);
        verifyMistShaderContract(root);
        verifyBandReach(root);
        verifyLookShader(root);
        System.out.println(
                "Stand Aura FX integration smoke test passed: "
                        + "upstreamMode=AUTO, parameters=23, "
                        + "persistentPanel=true, coreMask=true, mist=true.");
    }

    private static void verifyDefaults() {
        StandAuraSettings settings = new StandAuraSettings();
        check(settings.enabled, "upstream AUTO must start enabled");
        check(settings.mode == StandAuraSettings.Mode.AUTO,
                "upstream mode default changed");
        List<String> expected = List.of(
                "chaos:0.2:0.0:1.0",
                "globalAlpha:0.9:0.0:2.0",
                "framebufferScale:0.5:0.25:1.0",
                "shapeScaleX:0.42:0.05:2.0",
                "shapeScaleY:0.68:0.05:2.0",
                "shapeOffsetX:0.0:-1.0:1.0",
                "shapeOffsetY:0.05:-1.0:1.0",
                "baseAuraWidth:0.05:0.0:0.5",
                "auraWidthChaos:0.028:0.0:0.5",
                "edgeWarpStrength:0.01:0.0:0.2",
                "auraThickness:0.45:0.0:2.0",
                "noiseScale:10.0:0.0:100.0",
                "fillAlphaBase:0.32:0.0:2.0",
                "fillAlphaFlow:0.2:0.0:2.0",
                "coreAlpha:0.16:0.0:2.0",
                "edgeAlphaBase:0.8:0.0:2.0",
                "edgeAlphaFlow:0.25:0.0:2.0",
                "rimAlpha:0.42:0.0:2.0",
                "innerHighlightBase:0.35:0.0:2.0",
                "innerHighlightFlow:0.2:0.0:2.0",
                "outerHighlightBase:0.7:0.0:2.0",
                "outerHighlightFlow:0.25:0.0:2.0",
                "edgeHighlightStrength:0.55:0.0:2.0");
        check(StandAuraSettings.PARAMETERS.size() == expected.size(),
                "upstream parameter count changed");
        for (int index = 0; index < expected.size(); index++) {
            String[] spec = expected.get(index).split(":");
            StandAuraSettings.Parameter parameter =
                    StandAuraSettings.PARAMETERS.get(index);
            check(parameter.name().equals(spec[0])
                            && parameter.defaultValue()
                                    == Float.parseFloat(spec[1])
                            && parameter.minimum()
                                    == Float.parseFloat(spec[2])
                            && parameter.maximum()
                                    == Float.parseFloat(spec[3])
                            && parameter.get(settings)
                                    == parameter.defaultValue(),
                    "upstream parameter drifted: " + spec[0]);
        }
    }

    private static void verifyModeAndSanitization() {
        StandAuraSettings settings = new StandAuraSettings();
        check(!settings.automaticAura(false, true),
                "AUTO ignored Resolve ownership");
        check(settings.automaticAura(true, false),
                "AUTO lost Resolve ownership");
        settings.mode = StandAuraSettings.Mode.OPEN;
        check(settings.automaticAura(false, true),
                "OPEN lost Stand-power ownership");
        settings.enabled = false;
        check(!settings.automaticAura(true, true),
                "disabled aura retained visual behavior");
        check(!settings.visible(), "a disabled aura counts as visible");
        settings.enabled = true;
        check(settings.visible(), "the aura at its default opacity counts as invisible");
        settings.globalAlpha = 0.0F;
        check(!settings.visible(), "an aura at opacity 0 is still drawn");
        settings.enabled = false;

        settings.chaos = Float.NaN;
        settings.globalAlpha = 99.0F;
        settings.framebufferScale = -1.0F;
        settings.mode = null;
        settings.sanitize();
        check(settings.chaos == 0.2F
                        && settings.globalAlpha == 2.0F
                        && settings.framebufferScale == 0.25F
                        && settings.mode == StandAuraSettings.Mode.AUTO,
                "persistent aura values were not sanitized");
    }

    private static void verifyIdentityQueue() {
        FrameRequestQueue<EqualTarget> queue =
                new FrameRequestQueue<>();
        EqualTarget first = new EqualTarget("same");
        EqualTarget second = new EqualTarget("same");
        queue.queue(first, null);
        queue.queue(second, 0x123456);
        check(queue.sizeForTest() == 2,
                "equal targets were merged by value");
        check(queue.consume(first).color() == null
                        && queue.consume(second).color() == 0x123456,
                "exact-target request color drifted");
        queue.queue(first, 0xABCDEF);
        queue.queue(first, null);
        check(queue.consume(first).color() == 0xABCDEF,
                "default request erased explicit color");
        queue.queue(first, null);
        queue.clear();
        check(queue.sizeForTest() == 0,
                "frame request leaked after cleanup");
    }

    // R773 TWOH armament (ADDENDUM-52 2, gate A rulings): renderAura(entity, color, Style.MIST). A frame's explicit
    // request carries its style; a default request never replaces it; the decision keeps the style it was asked for.
    private static void verifyMistRequests() {
        FrameRequestQueue<EqualTarget> queue = new FrameRequestQueue<>();
        EqualTarget body = new EqualTarget("body");
        queue.queue(body, 0xFFE3A0, StandAuraFx.Style.MIST);
        queue.queue(body, null, StandAuraFx.Style.NORMAL);
        FrameRequestQueue.Request kept = queue.consume(body);
        check(kept.color() == 0xFFE3A0 && kept.style() == StandAuraFx.Style.MIST,
                "a default request replaced an explicit mist request");
        queue.queue(body, 0x111111, StandAuraFx.Style.MIST);
        queue.queue(body, 0x222222, StandAuraFx.Style.NORMAL);
        FrameRequestQueue.Request replaced = queue.consume(body);
        check(replaced.color() == 0x222222 && replaced.style() == StandAuraFx.Style.NORMAL,
                "a later explicit request did not replace the earlier style");
        queue.queue(body, null);
        check(queue.consume(body).style() == StandAuraFx.Style.NORMAL,
                "a default request asked for something other than the normal aura");
        queue.queue(body, 0x123456);
        check(queue.consume(body).style() == StandAuraFx.Style.NORMAL,
                "the colour-only request lost the normal style");
        check(List.of(StandAuraFx.Style.values()).equals(
                        List.of(StandAuraFx.Style.NORMAL, StandAuraFx.Style.MIST)),
                "the public aura styles changed");
        StandAuraRenderRequests.Decision mist =
                new StandAuraRenderRequests.Decision(true, 0xFFE3A0, StandAuraFx.Style.MIST);
        check(mist.mist() && StandAuraRenderRequests.withSkinOptOut(mist, true).mist(),
                "a mist decision lost its style");
        check(!StandAuraRenderRequests.withSkinOptOut(mist, false).render(),
                "a skin with no aura still got a mist");
        check(!new StandAuraRenderRequests.Decision(true, 0x123456).mist(),
                "the two-value decision is not the normal aura");
    }

    /** Who asks without a strength gets the whole aura; a strength is held to 0 to 1 and goes with its request. */
    private static void verifyStrength() {
        FrameRequestQueue<EqualTarget> queue = new FrameRequestQueue<>();
        EqualTarget body = new EqualTarget("body");
        queue.queue(body, 0x123456);
        check(queue.consume(body).strength() == 1.0F, "a request without a strength is not the whole aura");
        queue.queue(body, null);
        check(queue.consume(body).strength() == 1.0F, "a default request is not the whole aura");
        check(new StandAuraRenderRequests.Decision(true, 0x123456).strength() == 1.0F
                        && new StandAuraRenderRequests.Decision(true, 0x123456, StandAuraFx.Style.MIST).strength() == 1.0F,
                "a decision without a strength is not the whole aura");
        queue.queue(body, 0x123456, StandAuraFx.Style.NORMAL, 0.25F);
        queue.queue(body, null);
        check(queue.consume(body).strength() == 0.25F, "a default request changed the strength that was asked for");
        for (float[] asked : new float[][] {{-1.0F, 0.0F}, {0.0F, 0.0F}, {1.0F, 1.0F}, {3.0F, 1.0F}, {Float.NaN, 0.0F}}) {
            queue.queue(body, 0x123456, StandAuraFx.Style.NORMAL, asked[0]);
            check(queue.consume(body).strength() == asked[1], "the strength " + asked[0] + " was not held to 0 to 1");
        }
    }

    private static void verifySkinOptOut() {
        StandAuraRenderRequests.Decision wanted =
                new StandAuraRenderRequests.Decision(true, 0x123456);
        StandAuraRenderRequests.Decision kept =
                StandAuraRenderRequests.withSkinOptOut(wanted, true);
        check(kept.render() && kept.color() == 0x123456,
                "a skin that draws an aura lost its decision");
        StandAuraRenderRequests.Decision refused =
                StandAuraRenderRequests.withSkinOptOut(wanted, false);
        check(!refused.render() && refused.color() == null,
                "a skin with no aura still got a ring");
        check(!StandAuraRenderRequests.withSkinOptOut(
                        new StandAuraRenderRequests.Decision(false, null),
                        true).render(),
                "the opt-out gate turned an aura on");
        check(!StandAuraRenderRequests.decisionFor(null, false).render(),
                "a skin with no aura drew one for an unqueued entity");
    }

    private static void verifyMistParameters() {
        StandAuraSettings settings = new StandAuraSettings();
        check(close(StandAuraMist.widthBlocks(settings), 0.30F, 1.0E-6F)
                        && close(StandAuraMist.reachBlocks(settings), 0.69F, 1.0E-6F),
                "the mist's width at the default thickness is not the gated 0.30 block (reach 0.69)");
        settings.auraThickness = 0.9F;
        check(close(StandAuraMist.widthBlocks(settings), 0.60F, 1.0E-6F),
                "the mist does not follow the aura thickness setting");
        settings.auraThickness = 0.45F;
        check(StandAuraMist.noiseTime(12000 + 7, 0.25F) == 7.25F
                        && StandAuraMist.noiseTime(-3, 0.5F) == 11997.5F,
                "the mist's noise time does not wrap");
        check(StandAuraMist.PUFFS_PER_TICK == 28 && StandAuraMist.PUFF_LIFE == 22
                        && StandAuraMist.PUFF_OUT == 0.02F && StandAuraMist.PUFF_OUT_SPAN == 0.06F
                        && StandAuraMist.PUFF_START_RADIUS == 0.07F && StandAuraMist.PUFF_END_RADIUS == 0.15F
                        && StandAuraMist.PUFF_ALPHA == 0.1F && StandAuraMist.PUFF_RISE == 0.011F
                        && StandAuraMist.PUFF_TOP_DAMPING == 0.7F,
                "the shader-pack mist drifted from gate A's ruling (smaller, more, fainter, nearer)");
    }

    /**
     * The band's reach against the shader's own width, evaluated with its patterns at every corner of their range: what is
     * cut off past the reach would be seen as a straight edge.
     */
    private static void verifyBandReach(Path root) throws Exception {
        String fragment = compact(read(root,
                "src/main/resources/assets/jojo_ripples/shaders/core/stand_aura_composite.fsh"));
        require(fragment, "constfloatWIDEST=" + StandAuraMaskCompositor.WIDEST + ";");
        require(fragment, "constfloatOUTLINE_LEAD=0.00158;");
        check(StandAuraMaskCompositor.OUTLINE_LEAD == 0.00158F, "the band's reach leaves out what its shader takes off the distance");
        require(fragment, "if(sampleMask(vUv)>=MASK_THRESHOLD){discard;}floatdistanceToMask=NONE;");
        require(fragment, "constintRAYS=" + StandAuraMaskCompositor.RAYS + ";constfloatRAY_STEP=0.16/48.0;");
        check(StandAuraMaskCompositor.RAY_STEP == 0.16F / 48.0F, "the reads along rays are reckoned with another step");
        require(fragment, "if(distanceToMask>WIDEST){discard;}");
        require(fragment, "floatshellPosition=min(auraWidth+edgeWarp,widest-antiAlias);");
        // no farther than the trail is long, which StandAuraMotion.longest leaves room for
        require(fragment, "floatwidest=WIDEST;if(uTrail!=vec2(0.0)){");
        require(fragment, "widest/=1.0+length(uTrail);");
        // the nearest pixel, the rays and the distance drawn by go by one stretch, or the band is cut between two limbs
        String stretch = compact(read(root, "src/main/resources/assets/jojo_ripples/shaders/include/outline_stretch.glsl"));
        require(stretch, "floatalong=dot(outward,trail)/max(length(outward),0.5);return1.0+(along>0.0?along:along*TRAIL_FRONT);");
        String outline = compact(read(root, "src/main/resources/assets/jojo_ripples/shaders/core/mask_outline.fsh"));
        for (String shader : new String[] {fragment, outline}) {
            require(shader, "#moj_import<jojo_ripples:outline_stretch.glsl>");
        }
        require(outline, "if(uTrail!=vec2(0.0)){floatstretch=stretchToward(-toPixel,uTrail);squared/=stretch*stretch;}");
        require(outline, "floatsquared=measured(found-0.5-middle);");
        require(outline, "floatsquared=measured(vec2(x,y)+0.5-middle);");
        require(fragment, "if(uTrail!=vec2(0.0)){distanceToMask/=stretchToward(vUv*uMaskSize-(nearestPlace-0.5),uTrail);}");
        require(fragment, "stretch=stretchToward(-vec2(cos(angle),sin(angle)),uTrail);");
        require(fragment, "while(before<min(uRaysReach,best*stretch)){");
        require(fragment, "found/=stretch;if(found<best){");
        require(fragment, "floatspikePulse=(mix(0.012,0.020,chaos)*tongue1+mix(0.010,0.018,chaos)*tongue2"
                + "+mix(0.008,0.016,chaos)*tongue3)*uAuraThickness;");
        require(fragment, "floatauraWidth=mix(uBaseAuraWidth,uBaseAuraWidth*0.80,chaos)"
                + "+mix(uAuraWidthChaos*0.54,uAuraWidthChaos,chaos)*jagged+spikePulse"
                + "+mix(0.000,uAuraWidthChaos*0.36,chaos)*smoothstep(0.55,0.95,n4);");
        require(fragment, "floatedgeWarp=mix(0.000,uEdgeWarpStrength,chaos)*(n4-0.5)"
                + "+mix(0.000,uEdgeWarpStrength*0.8,chaos)*(tongue-0.5);");
        require(fragment, "floatouterMask=1.0-smoothstep(shellPosition-antiAlias,shellPosition+antiAlias,distanceToMask);");
        for (float chaos : new float[] {0.0F, 0.2F, 0.5F, 1.0F}) {
            for (float share : new float[] {0.0F, 0.1F, 0.5F, 1.0F}) {
                for (float scale : new float[] {0.18F, 1.0F, 2.6F}) {
                    StandAuraSettings settings = new StandAuraSettings();
                    settings.chaos = chaos;
                    settings.baseAuraWidth = 0.5F * share;
                    settings.auraWidthChaos = 0.5F * share;
                    settings.edgeWarpStrength = 0.2F * share;
                    settings.auraThickness = 2.0F * share;
                    float thickness = scale * settings.auraThickness;
                    float widest = thickness * (settings.baseAuraWidth * (1.0F - 0.2F * chaos)
                            + settings.auraWidthChaos * (0.54F + 0.46F * chaos)
                            + 0.030F + 0.024F * chaos
                            + settings.auraWidthChaos * 0.36F * chaos
                            + settings.edgeWarpStrength * chaos * 0.9F);
                    float needed = Math.min(widest, StandAuraMaskCompositor.WIDEST) + StandAuraMaskCompositor.OUTLINE_LEAD;
                    check(close(reachAtRest(settings, scale), needed, 1.0E-6F),
                            "the band's reach at chaos " + chaos + ", settings at " + share + ", scale " + scale
                                    + " is not what the shader can draw: " + needed);
                }
            }
        }
        StandAuraSettings usual = new StandAuraSettings();
        check(reachAtRest(usual, 0.18F) < 0.013F && reachAtRest(usual, 2.6F) < 0.13F,
                "the usual band asks for more of the screen than it can fill");
    }

    private static float reachAtRest(StandAuraSettings settings, float thicknessScale) {
        return StandAuraMaskCompositor.bandReach(StandAuraDrawing.of(settings, false), thicknessScale, 1.0F);
    }

    // The puffs are the gated prototype's (realm work realfx lane-electric tools/core_aura.py puffs, PUFF after ruling
    // 4; reference from tools/mist_puff_ref.py): a unit box at (0, 1, 0), the eye at (0.4, 1.3, 6), tick 1234, seed 7,
    // seen at 1235.
    private static void verifyMistPuffParity() {
        StandAuraMist.Quads box = recordBox();
        List<float[]> puffs = new ArrayList<>();
        StandAuraMist.emit(box, 0.4D, 1.3D, 6.0D, 1234, 7,
                (x, y, z, driftX, driftY, driftZ, birth, seed) -> {
                    float age = 1235.0F - birth;
                    puffs.add(new float[] {
                            (float) (x + driftX * age), (float) (y + driftY * age), (float) (z + driftZ * age),
                            birth, seed});
                });
        float[][] reference = {
                {-0.538213490F, 1.034161015F, 0.023034280F},
                {0.347923644F, 0.453587655F, -0.153522838F},
                {-0.491999028F, 0.470510254F, 0.303066656F}};
        check(puffs.size() == StandAuraMist.PUFFS_PER_TICK,
                "a tick did not give " + StandAuraMist.PUFFS_PER_TICK + " puffs: " + puffs.size());
        for (int index = 0; index < reference.length; index++) {
            float[] puff = puffs.get(index);
            check(close(puff[0], reference[index][0], 2.0E-5F) && close(puff[1], reference[index][1], 2.0E-5F)
                            && close(puff[2], reference[index][2], 2.0E-5F)
                            && puff[4] == 7 * 31 + 1234 * 7 + index,
                    "puff " + index + " is not the gated prototype's: " + puff[0] + ", " + puff[1] + ", " + puff[2]);
        }
    }

    private static void verifyMistPuffPlacement() {
        StandAuraMist.Quads box = recordBox();
        int[] byFace = new int[6];
        int[] perTick = new int[400];
        float[] offsetRange = {Float.MAX_VALUE, -Float.MAX_VALUE};
        boolean[] ordered = {true};
        List<Double> first = new ArrayList<>();
        for (int tick = 0; tick < 400; tick++) {
            int current = tick;
            StandAuraMist.emit(box, 0.0D, 1.0D, 10.0D, tick, 41,
                    (x, y, z, driftX, driftY, driftZ, birth, seed) -> {
                        perTick[current]++;
                        double[] local = {x, y - 1.0D, z};
                        int axis = 0;
                        for (int k = 1; k < 3; k++) {
                            if (Math.abs(local[k]) > Math.abs(local[axis])) {
                                axis = k;
                            }
                        }
                        byFace[axis * 2 + (local[axis] > 0.0D ? 0 : 1)]++;
                        float out = (float) (Math.abs(local[axis]) - 0.5D);
                        offsetRange[0] = Math.min(offsetRange[0], out);
                        offsetRange[1] = Math.max(offsetRange[1], out);
                        ordered[0] &= birth >= current && birth < current + 1
                                && driftY >= 0.011F * 0.8F - 1.0E-7F && driftY <= 0.011F * 1.2F + 1.0E-7F
                                && Math.abs(driftX) <= 0.003F && Math.abs(driftZ) <= 0.003F;
                        if (current == 0) {
                            first.add(x);
                        }
                    });
        }
        for (int count : perTick) {
            check(count == 28, "a tick gave " + count + " puffs instead of 28");
        }
        check(ordered[0], "a puff was born outside its tick or drifts outside 0.0088-0.0132 up, 0.003 sideways");
        check(offsetRange[0] >= 0.02F - 1.0E-5F && offsetRange[1] <= 0.08F + 1.0E-5F
                        && offsetRange[0] < 0.025F && offsetRange[1] > 0.075F,
                "puffs are not born 0.02 to 0.08 out along their face's normal: "
                        + offsetRange[0] + " to " + offsetRange[1]);
        // byFace: +x, -x, +y (top), -y, +z (toward the eye), -z
        double side = (byFace[0] + byFace[1]) / 2.0D;
        check(byFace[4] < 0.08D * side,
                "a face seen square-on got as many puffs as the edge-on sides: " + byFace[4] + " vs " + side);
        check(byFace[2] > 0.22D * side && byFace[2] < 0.38D * side,
                "the top face is not damped to about 0.3 of an equally edge-on side: " + byFace[2] + " vs " + side);
        check(byFace[3] > 0.8D * side && byFace[3] < 1.2D * side,
                "the bottom face, as edge-on as the sides, is not weighted like them: " + byFace[3] + " vs " + side);
        // From a diagonal eye the +x face is seen at about 46 degrees (edge 0.31) and the top almost edge-on (0.96):
        // with the weight's edge cubed, +x gets about a quarter of the damped top's puffs (edge squared: 0.47; plain: 1.16).
        int[] diagonal = new int[2];
        for (int tick = 0; tick < 400; tick++) {
            StandAuraMist.emit(box, 10.0D, 1.0D, 10.0D, tick, 43,
                    (x, y, z, driftX, driftY, driftZ, birth, seed) -> {
                        if (x > 0.5D && Math.abs(y - 1.0D) <= 0.5D && Math.abs(z) <= 0.5D) {
                            diagonal[0]++;
                        }
                        else if (y > 1.5D && Math.abs(x) <= 0.5D && Math.abs(z) <= 0.5D) {
                            diagonal[1]++;
                        }
                    });
        }
        double ratio = diagonal[0] / (double) Math.max(diagonal[1], 1);
        check(ratio > 0.17D && ratio < 0.33D,
                "a face's share does not follow its edge-on part cubed: +x / top = " + ratio);
        List<Double> again = new ArrayList<>();
        StandAuraMist.emit(box, 0.0D, 1.0D, 10.0D, 0, 41, (x, y, z, a, b, c, birth, seed) -> again.add(x));
        check(again.equals(first), "the same tick and seed gave other puffs");
        List<Double> other = new ArrayList<>();
        StandAuraMist.emit(box, 0.0D, 1.0D, 10.0D, 0, 42, (x, y, z, a, b, c, birth, seed) -> other.add(x));
        check(!other.equals(first), "another entity got the same puffs");
    }

    private static void verifyQuadRecorder() {
        StandAuraMist.QuadRecorder recorder = new StandAuraMist.QuadRecorder();
        // A renderer that sends no normal: the face's own, from its corners.
        recorder.addVertex(0.0F, 0.0F, 0.0F).setNormal(0.0F, 0.0F, 0.0F);
        recorder.addVertex(1.0F, 0.0F, 0.0F).setNormal(0.0F, 0.0F, 0.0F);
        recorder.addVertex(1.0F, 1.0F, 0.0F).setNormal(0.0F, 0.0F, 0.0F);
        recorder.addVertex(0.0F, 1.0F, 0.0F).setNormal(0.0F, 0.0F, 0.0F);
        recorder.addVertex(0.0F, 0.0F, 2.0F).setNormal(0.0F, 3.0F, 0.0F);
        recorder.addVertex(1.0F, 0.0F, 2.0F).setNormal(0.0F, 3.0F, 0.0F);
        recorder.addVertex(1.0F, 0.0F, 3.0F).setNormal(0.0F, 3.0F, 0.0F);
        recorder.addVertex(0.0F, 0.0F, 3.0F).setNormal(0.0F, 3.0F, 0.0F);
        recorder.addVertex(9.0F, 9.0F, 9.0F);
        StandAuraMist.Quads quads = recorder.finish();
        check(quads.size() == 2, "the recorder kept a partial quad or lost one: " + quads.size());
        check(close(Math.abs(quads.normals[2]), 1.0F, 1.0E-6F) && close(quads.normals[4], 1.0F, 1.0E-6F)
                        && quads.points[12 + 8] == 3.0F,
                "recorded normals are not unit length, or a missing normal was not rebuilt from the corners");
        StandAuraMist.QuadRecorder many = new StandAuraMist.QuadRecorder();
        for (int quad = 0; quad < StandAuraMist.MAX_QUADS + 10; quad++) {
            for (int corner = 0; corner < 4; corner++) {
                many.addVertex(quad, corner & 1, corner >> 1).setNormal(0.0F, 0.0F, 1.0F);
            }
        }
        check(many.finish().size() == StandAuraMist.MAX_QUADS, "the recorder is not capped");
    }

    private static void verifyMistTexture() {
        float peak = 0.0F;
        for (int tile = 0; tile < 4; tile++) {
            double inner = 0.0D;
            double outer = 0.0D;
            for (int step = 0; step < 64; step++) {
                double angle = step * Math.PI / 32.0D;
                inner += StandAuraMistTexture.alpha(tile, (float) (0.2D * Math.cos(angle)), (float) (0.2D * Math.sin(angle)));
                outer += StandAuraMistTexture.alpha(tile, (float) (0.8D * Math.cos(angle)), (float) (0.8D * Math.sin(angle)));
            }
            check(inner > 4.0D * outer, "a puff tile is not soft-edged (" + inner + " vs " + outer + ")");
            check(StandAuraMistTexture.alpha(tile, 1.0F, 0.0F) == 0.0F
                            && StandAuraMistTexture.alpha(tile, 0.75F, 0.75F) == 0.0F,
                    "a puff tile draws outside its disc");
            int seed = tile * 31 + 7;
            for (float[] at : new float[][] {{0.0F, 0.0F}, {0.3F, -0.2F}, {-0.55F, 0.4F}}) {
                double radius = Math.sqrt(at[0] * at[0] + at[1] * at[1]);
                double expected = Math.exp(-(1.9D * radius) * (1.9D * radius))
                        * (0.55D + 0.7D * StandAuraMistTexture.noise(at[0] * 1.1D + (seed % 97) * 0.37D,
                                at[1] * 1.1D + (seed % 89) * 0.53D)) / 1.25D;
                check(Math.abs(StandAuraMistTexture.alpha(tile, at[0], at[1]) - expected) < 1.0E-6D,
                        "the puff texture is not the gated shape exp(-(1.9 r)^2) (0.55 + 0.7 noise) over its peak");
            }
            for (float du = -1.0F; du <= 1.0F; du += 0.05F) {
                for (float dv = -1.0F; dv <= 1.0F; dv += 0.05F) {
                    peak = Math.max(peak, StandAuraMistTexture.alpha(tile, du, dv));
                }
            }
            float[] corners = StandAuraMistTexture.tileCorners(tile);
            float u0 = (tile & 1) * 0.5F;
            float v0 = (tile >> 1) * 0.5F;
            for (int corner = 0; corner < 4; corner++) {
                float u = corners[corner * 2];
                float v = corners[corner * 2 + 1];
                float nu = corners[((corner + 1) & 3) * 2];
                float nv = corners[((corner + 1) & 3) * 2 + 1];
                check((u == u0 || u == u0 + 0.5F) && (v == v0 || v == v0 + 0.5F)
                                && ((u == nu) != (v == nv)),
                        "puff texture corners leave their tile or skip across it");
            }
        }
        check(peak <= 1.0F && peak > 0.5F, "the puff texture is not its shape over its peak: " + peak);
        check(StandAuraMistTexture.PEAK == 1.25F, "the puff texture's peak is not 0.55 + 0.7");
        for (int seed = 0; seed < 32; seed++) {
            float[] corners = StandAuraMistTexture.tileCorners(seed);
            check(corners.length == 8, "puff texture corners are not four");
        }
    }

    private static StandAuraMist.Quads recordBox() {
        float[][][] faces = {
                {{0.5F, 0.5F, -0.5F}, {0.5F, 1.5F, -0.5F}, {0.5F, 1.5F, 0.5F}, {0.5F, 0.5F, 0.5F}, {1.0F, 0.0F, 0.0F}},
                {{-0.5F, 0.5F, -0.5F}, {-0.5F, 1.5F, -0.5F}, {-0.5F, 1.5F, 0.5F}, {-0.5F, 0.5F, 0.5F}, {-1.0F, 0.0F, 0.0F}},
                {{-0.5F, 1.5F, -0.5F}, {-0.5F, 1.5F, 0.5F}, {0.5F, 1.5F, 0.5F}, {0.5F, 1.5F, -0.5F}, {0.0F, 1.0F, 0.0F}},
                {{-0.5F, 0.5F, -0.5F}, {-0.5F, 0.5F, 0.5F}, {0.5F, 0.5F, 0.5F}, {0.5F, 0.5F, -0.5F}, {0.0F, -1.0F, 0.0F}},
                {{-0.5F, 0.5F, 0.5F}, {0.5F, 0.5F, 0.5F}, {0.5F, 1.5F, 0.5F}, {-0.5F, 1.5F, 0.5F}, {0.0F, 0.0F, 1.0F}},
                {{-0.5F, 0.5F, -0.5F}, {0.5F, 0.5F, -0.5F}, {0.5F, 1.5F, -0.5F}, {-0.5F, 1.5F, -0.5F}, {0.0F, 0.0F, -1.0F}}};
        StandAuraMist.QuadRecorder recorder = new StandAuraMist.QuadRecorder();
        for (float[][] face : faces) {
            for (int corner = 0; corner < 4; corner++) {
                recorder.addVertex(face[corner][0], face[corner][1], face[corner][2])
                        .setColor(255, 255, 255, 255)
                        .setUv(0.0F, 0.0F)
                        .setOverlay(0)
                        .setLight(0xF000F0)
                        .setNormal(face[4][0], face[4][1], face[4][2]);
            }
        }
        StandAuraMist.Quads quads = recorder.finish();
        check(quads.size() == 6, "the box did not record six faces");
        return quads;
    }

    private static boolean close(float a, float b, float tolerance) {
        return Math.abs(a - b) <= tolerance;
    }

    private static void verifyMistWiring(Path root) throws Exception {
        String api = read(root, "src/main/java/rotp/core/api/client/render/StandAuraFx.java");
        String layer = read(root, "src/main/java/rotp/core/client/entityrender/stand/aura/StandAuraLayer.java");
        String livingLayer = read(root,
                "src/main/java/rotp/core/client/entityrender/stand/aura/LivingAuraLayer.java");
        String shell = read(root,
                "src/main/java/rotp/core/client/entityrender/stand/aura/EntityAuraShellRenderer.java");
        String compositor = read(root,
                "src/main/java/rotp/core/client/entityrender/stand/aura/StandAuraMaskCompositor.java");
        String requests = read(root,
                "src/main/java/rotp/core/client/entityrender/stand/aura/StandAuraRenderRequests.java");
        String mist = read(root, "src/main/java/rotp/core/client/entityrender/stand/aura/StandAuraMist.java");
        String shaders = read(root, "src/main/java/rotp/core/client/entityrender/stand/aura/StandAuraShaders.java");

        require(api, "public static void renderAura(Entity entity, int auraColor, Style style)");
        require(api, "StandAuraFxClient.queue(entity, auraColor & 0xFFFFFF, Objects.requireNonNull(style, \"style\"));");
        require(api, "StandAuraFxClient.queue(entity, null, Style.NORMAL);");
        require(api, "public static void renderAura(Entity entity, int auraColor, Style style, float strength)");
        require(requests, "return new Decision(true, request.color(), request.style(), request.strength());");
        requireOrder(layer, "alpha *= decision.strength();", "if (alpha <= 0.0F) {", "StandAuraMaskCompositor.queue(");
        requireOrder(layer, "alpha *= decision.strength();", "alpha *= state.bodyOutlineShare();", "if (alpha <= 0.0F) {");
        requireOrder(livingLayer, "float strength = decision.strength();", "strength <= 0.0F", "StandAuraMaskCompositor.queue(");
        // A pack's shadow map also draws the viewer's own body and whoever is behind the camera, and a screen its figures: no
        // aura is asked for there, and the request is not taken from the world's pass.
        require(compact(requests), "staticbooleaninTheWorldsPass(){ModShadersshaders=ModShaders.getInstance();"
                + "returnshaders!=null&&shaders.standTranslucencyFramebuffer!=null"
                + "&&shaders.standTranslucencyFramebuffer.drawsLevel()&&!ClientRenderCompatibility.isIrisShadowPass();}");
        require(compact(read(root, "src/main/java/rotp/core/client/shader/StandTranslucencyFramebuffer.java")),
                "publicbooleandrawsLevel(){returnacceptingSurfaceDraws;}");
        for (String asker : new String[] {layer, livingLayer, shell}) {
            requireOrder(asker, "if (!settings.visible()", "return;", "StandAuraRenderRequests.decisionFor(entity");
            requireOrder(asker, "|| !StandAuraRenderRequests.inTheWorldsPass()) {", "return;",
                    "StandAuraRenderRequests.decisionFor(entity");
        }
        require(requests, "StandAuraMist.endFrame();");
        require(requests, "StandAuraMist.clear();");
        requireOrder(compositor, "boolean mist = decision.mist();",
                "? StandAuraShaders.mist()", "mist ? StandAuraFx.Style.MIST : StandAuraFx.Style.NORMAL,");
        // The shader's own uniforms: uWidth is widthBlocks x blockScale and the search ends at uWidth x (1 + uPlume).
        require(compact(compositor), "Reachreach=mist?(auraThicknessScale,blockScale)->StandAuraMist.reachBlocks(settings)*blockScale"
                + ":(auraThicknessScale,blockScale)->bandReach(drawing,auraThicknessScale,blockScale);");
        require(compositor, "private record AuraGroup(int entityId, int color, int alphaBits, StandAuraFx.Style style, StandAuraDrawing drawing)");
        require(compact(compositor), "newAuraGroup(entity.getId(),color&0xFFFFFF,");
        requireOrder(compositor, "boolean mist = group.style() == StandAuraFx.Style.MIST;",
                "StandAuraShaders.applyMistUniforms(", "StandAuraShaders.applyCompositeUniforms(");
        require(compact(compositor), "if(mist){StandAuraShaders.applyMistUniforms(activeShader,activeContext,"
                + "group.color(),group.alpha(),roughOutline);}else{StandAuraShaders.applyCompositeUniforms(");
        // Told that it has the outline without having it, the mist's shader would begin its rays anywhere.
        require(compact(compositor), "booleanroughOutline=mist&&EntityMaskCompositeContext.canFindOutline()"
                + "&&context.roughOutlinePays(MIST_READS_SAVED);if(roughOutline){context.findRoughOutline();}");
        require(shaders, "shader.safeGetUniform(\"uRoughOutline\").set(roughOutline ? 1.0F : 0.0F);");
        require(compact(compositor), "ShaderInstanceshader=mist?StandAuraShaders.mist():StandAuraShaders.composite();"
                + "if(shader==null){return;}");
        require(shell, "StandAuraMaskCompositor.queue(entity, color, decision.strength(), decision);");
        requireOrder(layer, "entity, color, alpha, decision)) {", "if (decision.mist()) {",
                "StandAuraMist.render(");
        requireOrder(layer, "StandAuraMist.render(", "return;", "ModRenderTypes.standTranslucent(texture, false)");
        requireOrder(livingLayer, "entity, color, strength, decision)) {", "if (decision.mist()) {",
                "StandAuraMist.render(");
        requireOrder(livingLayer, "StandAuraMist.render(", "return;", "ModRenderTypes.standTranslucent(texture(entity))");
        requireOrder(mist, "if (EntityMaskPostEffect.isCapturePass()", "|| ClientRenderCompatibility.isIrisShadowPass()",
                "return;");
        // Under a pack the puffs go the Stands' way (the core's private target, composited after the pack's final
        // image): ITRP's beacon beam discards alpha under 0.9 and its entities ignore vertex alpha.
        String compactMist = compact(mist);
        require(compactMist,
                "buffers.apply(ModRenderTypes.standEmissiveNoDepthWrite(StandAuraMistTexture.id()));");
        require(compactMist, "float[]rgb={(color>>16&0xFF)/255.0F,(color>>8&0xFF)/255.0F,(color&0xFF)/255.0F};");
        require(compactMist, ".setOverlay(OverlayTexture.NO_OVERLAY).setLight(ClientUtil.MAX_LIGHT)"
                + ".setNormal(0.0F,1.0F,0.0F);");
        require(mist, "* StandAuraMistTexture.PEAK;");
        require(shaders, "JojoMod.resLoc(\"stand_aura_mist\")");
        require(shaders, "StandAuraMist.widthBlocks(settings) * blockScale);");
        require(shaders, "StandAuraMist.ALPHA * settings.globalAlpha * alpha);");
        require(compact(shaders), "shader.safeGetUniform(\"uTime\").set(drawing.seconds("
                + "context.primaryEntity().tickCount,context.partialTick()));");
    }

    /** One table of numbers, and the classic look is nothing but the parameters' own defaults. */
    private static void verifyLookTable() {
        StandAuraSettings classic = new StandAuraSettings();
        for (StandAuraLook look : StandAuraLook.values()) {
            for (StandAuraSettings.Parameter parameter : StandAuraSettings.PARAMETERS) {
                float number = look.number(parameter);
                check(number >= parameter.minimum() && number <= parameter.maximum(),
                        look + " sets " + parameter.name() + " past its bounds: " + number);
                boolean usual = number == parameter.defaultValue();
                check(usual || look != StandAuraLook.CLASSIC && look != StandAuraLook.CUSTOM, look + " changes " + parameter.name());
                // the mist, an add-on's own aura and the player's machine go by these
                check(usual || !List.of("globalAlpha", "auraThickness", "framebufferScale").contains(parameter.name()),
                        look + " changes " + parameter.name() + ", which is not of the ordinary aura alone");
            }
            for (float share : new float[] {look.waves(), look.glow(), look.haze()}) {
                check(share >= 0.0F && share <= 1.0F, look + " has a share outside 0 to 1: " + share);
            }
            boolean plain = look.waves() == 0.0F && look.glow() == 0.0F && look.haze() == 0.0F;
            check(plain == (look == StandAuraLook.CLASSIC || look == StandAuraLook.CUSTOM), look + " takes the shader's other branch or not");
            StandAuraSettings settings = new StandAuraSettings();
            settings.choose(look);
            check(reachAtRest(settings, 2.6F) < 1.3F * reachAtRest(classic, 2.6F),
                    look + " reaches more than three tenths farther than the classic look");
        }
    }

    private static void verifyChoosingALook() {
        StandAuraSettings settings = new StandAuraSettings();
        settings.framebufferScale = 0.75F;
        settings.choose(StandAuraLook.ANIME_FLAME);
        check(settings.style == StandAuraLook.ANIME_FLAME && settings.shape() == StandAuraLook.ANIME_FLAME
                        && holds(settings, StandAuraLook.ANIME_FLAME) && settings.framebufferScale == 0.75F,
                "choosing a look does not load its numbers and leave the fineness alone");
        parameter("framebufferScale").set(settings, 1.0F);
        check(settings.style == StandAuraLook.ANIME_FLAME, "the fineness turned the look");
        settings.sanitize();
        check(settings.style == StandAuraLook.ANIME_FLAME, "a look does not stand its own check");

        parameter("chaos").set(settings, 0.5F);
        check(settings.style == StandAuraLook.CUSTOM && settings.shape() == StandAuraLook.ANIME_FLAME && settings.chaos == 0.5F
                        && settings.baseAuraWidth == StandAuraLook.ANIME_FLAME.number(parameter("baseAuraWidth")),
                "a moved slider does not make the look the player's own, begun from the one it was");
        check(parameter("chaos").defaultIn(settings) == StandAuraLook.ANIME_FLAME.number(parameter("chaos")),
                "a slider's default is not the number of the look it was begun from");
        settings.choose(StandAuraLook.SUBTLE);
        settings.choose(StandAuraLook.INTENSE);
        check(holds(settings, StandAuraLook.INTENSE), "the second look chosen in a row did not load its numbers");
        settings.choose(StandAuraLook.CUSTOM);
        check(settings.style == StandAuraLook.CUSTOM && settings.shape() == StandAuraLook.ANIME_FLAME && settings.chaos == 0.5F,
                "the player's own numbers did not come back");
        parameter("chaos").reset(settings);
        check(settings.style == StandAuraLook.ANIME_FLAME, "with every number the look's again it is not that look");

        parameter("rimAlpha").set(settings, 1.5F);
        parameter("globalAlpha").set(settings, 0.4F);
        settings.resetParameters();
        check(settings.style == StandAuraLook.ANIME_FLAME && holds(settings, StandAuraLook.ANIME_FLAME)
                        && settings.framebufferScale == 0.5F,
                "the reset does not go back to the look the numbers were begun from");
        settings.choose(StandAuraLook.CUSTOM);
        check(settings.style == StandAuraLook.CUSTOM && holds(settings, StandAuraLook.ANIME_FLAME),
                "CUSTOM with nothing put aside does not begin with the numbers in force");
        settings.resetParameters();
        check(settings.style == StandAuraLook.ANIME_FLAME, "the reset leaves CUSTOM standing");
    }

    /** Old files, broken ones, and what is saved: read as the game reads them. */
    private static void verifySettingsFiles() throws Exception {
        Path directory = Files.createTempDirectory("stand-aura-looks-");
        Path file = directory.resolve("client_settings.json");
        try {
            for (String old : new String[] {
                    "{}", "{\"standAura\": {\"enabled\": true}}", "{\"standAura\": null}", "{\"standAura\": 5}",
                    "{\"standAura\": {\"chaos\": 0.2, \"globalAlpha\": 0.9, \"auraWidthChaos\": 0.028}}"}) {
                StandAuraSettings read = readSettings(file,old).standAura;
                check(read.style == StandAuraLook.CLASSIC && holds(read, StandAuraLook.CLASSIC)
                                && read.target == StandAuraSettings.Target.STAND_AND_USER
                                && read.colorSource == StandAuraSettings.ColorSource.STAND && read.flowSpeed == 1.0F
                                && read.reactToMovement,
                        "a file with the aura's defaults is not the classic look: " + old);
            }
            StandAuraSettings fine = readSettings(file,"{\"standAura\": {\"framebufferScale\": 0.75}}").standAura;
            check(fine.style == StandAuraLook.CLASSIC && fine.framebufferScale == 0.75F, "the fineness alone made an old file CUSTOM");
            StandAuraSettings moved = readSettings(file,"{\"standAura\": {\"enabled\": false, \"mode\": \"OPEN\", \"noiseScale\": 12.5}}").standAura;
            check(moved.style == StandAuraLook.CUSTOM && moved.shape() == StandAuraLook.CLASSIC && moved.noiseScale == 12.5F
                            && !moved.enabled && moved.mode == StandAuraSettings.Mode.OPEN && moved.chaos == 0.2F && moved.reactToMovement,
                    "an old file with a slider moved lost something or is not the player's own");

            ClientModSettings.Settings broken = readSettings(file,"""
                    {
                      "standTransparency": 40.0,
                      "standAura": {
                        "enabled": "yes", "mode": 3, "style": {}, "target": 7, "colorSource": "NOWHERE", "customColor": "red",
                        "flowSpeed": "fast", "reactToMovement": 0, "chaos": "much", "globalAlpha": [], "rimAlpha": 1e999, "coreAlpha": 99,
                        "ownNumbers": 5
                      }
                    }
                    """);
            StandAuraSettings kept = broken.standAura;
            check(broken.standTransparency == 40.0F, "a broken aura value cost the player the rest of the file");
            check(kept.enabled && kept.mode == StandAuraSettings.Mode.AUTO && kept.target == StandAuraSettings.Target.STAND_AND_USER
                            && kept.colorSource == StandAuraSettings.ColorSource.STAND && kept.flowSpeed == 1.0F && kept.reactToMovement
                            && kept.customColor == StandAuraSettings.FALLBACK_COLOR
                            && kept.chaos == 0.2F && kept.globalAlpha == 0.9F && kept.rimAlpha == 0.42F && kept.coreAlpha == 2.0F
                            && kept.style == StandAuraLook.CUSTOM,
                    "broken aura values did not fall back one by one");
            StandAuraSettings bounds = readSettings(file,"{\"standAura\": {\"flowSpeed\": 9, \"customColor\": -4.5}}").standAura;
            check(bounds.flowSpeed == StandAuraSettings.MAX_FLOW_SPEED && bounds.customColor == 0, "values past their bounds were not held");

            StandAuraSettings tuned = readSettings(file,"{\"standAura\": {\"style\": \"SUBTLE\", \"chaos\": 0.9, \"flowSpeed\": 0.5}}").standAura;
            check(tuned.style == StandAuraLook.SUBTLE && holds(tuned, StandAuraLook.SUBTLE) && tuned.flowSpeed == 0.5F,
                    "a saved look does not take its numbers from the look");
            check(readSettings(file,"{\"standAura\": {\"style\": \"LATER\", \"chaos\": 0.9}}").standAura.style == StandAuraLook.CUSTOM
                            && readSettings(file,"{\"standAura\": {\"style\": \"LATER\"}}").standAura.style == StandAuraLook.CLASSIC,
                    "a look this version does not know is not told by its numbers");

            Files.deleteIfExists(file);
            ClientModSettings.init(file.toFile());
            ClientModSettings.edit(settings -> {
                settings.standAura.choose(StandAuraLook.INTENSE);
                parameter("noiseScale").set(settings.standAura, 20.0F);
                settings.standAura.customColor = 0x12AB34;
                settings.standAura.reactToMovement = false;
            }, false);
            StandAuraSettings own = ClientModSettings.readDetached(file.toFile()).standAura;
            check(own.style == StandAuraLook.CUSTOM && own.shape() == StandAuraLook.INTENSE && own.noiseScale == 20.0F
                            && own.customColor == 0x12AB34 && !own.reactToMovement,
                    "the player's own look did not survive saving");
            ClientModSettings.edit(settings -> settings.standAura.choose(StandAuraLook.CLASSIC), false);
            StandAuraSettings aside = ClientModSettings.readDetached(file.toFile()).standAura;
            check(aside.style == StandAuraLook.CLASSIC && holds(aside, StandAuraLook.CLASSIC), "the look chosen did not survive saving");
            aside.choose(StandAuraLook.CUSTOM);
            check(aside.shape() == StandAuraLook.INTENSE && aside.noiseScale == 20.0F,
                    "the numbers put aside did not survive saving");
            try (var files = Files.list(directory)) {
                check(files.toList().equals(List.of(file)), "a file was given up as invalid over an aura value");
            }
        }
        finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(directory);
        }
    }

    /** The classic look at the usual speed is the aura as it was, bit for bit; an add-on's scene is out of the look's reach. */
    private static void verifyDrawing() {
        StandAuraSettings settings = new StandAuraSettings();
        StandAuraDrawing usual = StandAuraDrawing.of(settings, false);
        check(usual.numbers() == settings && usual.shape() == StandAuraLook.CLASSIC, "the classic look draws with other numbers");
        for (int tick : new int[] {0, 7, 11999, 12000, 1234567, -3}) {
            for (float partial : new float[] {0.0F, 0.3F, 0.99F}) {
                check(Float.floatToIntBits(usual.seconds(tick, partial))
                                == Float.floatToIntBits(StandAuraMist.noiseTime(tick, partial) * 0.05F),
                        "the classic look's clock is not the one it had");
            }
        }
        settings.flowSpeed = 2.5F;
        StandAuraDrawing fast = StandAuraDrawing.of(settings, false);
        check(close(fast.seconds(101, 0.0F) - fast.seconds(100, 0.0F), 0.05F * 2.5F, 1.0E-5F), "the speed does not count");
        for (int tick = 0; tick < 30000; tick += 13) {
            check(fast.seconds(tick, 0.5F) <= 601.0F, "a fast flow runs past what the shader's hash can tell apart");
        }
        check(StandAuraDrawing.of(settings, true).flowSpeed() == 1.0F, "the speed reaches into an add-on's scene");

        settings.choose(StandAuraLook.INTENSE);
        parameter("globalAlpha").set(settings, 0.4F);
        check(StandAuraDrawing.of(settings, false).shape() == StandAuraLook.INTENSE, "own numbers lost the look they were begun from");
        StandAuraDrawing scene = StandAuraDrawing.of(settings, true);
        check(scene.shape() == StandAuraLook.CLASSIC && scene.numbers().chaos == 0.2F && scene.numbers().rimAlpha == 0.42F
                        && scene.numbers().globalAlpha == 0.4F && settings.chaos == StandAuraLook.INTENSE.number(parameter("chaos")),
                "a look reaches into an add-on's scene, or the player's opacity does not");
        // The drawing is part of the group by which a body gets its mask: two askings in a frame must meet in one.
        check(StandAuraDrawing.of(settings, true).equals(scene), "two askings for one scene are not one group");
        parameter("globalAlpha").set(settings, 0.7F);
        settings.sanitize();
        check(StandAuraDrawing.of(settings, true).numbers().globalAlpha == 0.7F, "a scene keeps the settings of before the edit");
        StandAuraSettings own = new StandAuraSettings();
        parameter("noiseScale").set(own, 20.0F);
        check(StandAuraDrawing.of(own, true).numbers() == own, "numbers of the player's own no longer count for an add-on's aura");
        check(new StandAuraRenderRequests.Decision(true, 0x123456).ofScene()
                        && !new StandAuraRenderRequests.Decision(true, null).ofScene(),
                "a request with a colour is an add-on's scene, one without is the ordinary aura");
    }

    private static void verifyTargetAndColor() {
        check(StandAuraSettings.Target.STAND_AND_USER.includes(true) && StandAuraSettings.Target.STAND_AND_USER.includes(false)
                        && StandAuraSettings.Target.STAND.includes(true) && !StandAuraSettings.Target.STAND.includes(false)
                        && !StandAuraSettings.Target.USER.includes(true) && StandAuraSettings.Target.USER.includes(false),
                "the aura shows on others than chosen");
        StandAuraSettings settings = new StandAuraSettings();
        settings.customColor = 0x12AB34;
        check(StandAuraColors.own(settings, true) == null, "a colour of one's own is used without having been chosen");
        settings.colorSource = StandAuraSettings.ColorSource.CUSTOM;
        check(StandAuraColors.own(settings, true) == 0x12AB34 && StandAuraColors.own(settings, false) == null,
                "a colour of one's own is not for one's own Stand and body alone");
    }

    /** What the looks add to the band's shader stands behind their uniform, and its inputs are all declared on both sides. */
    private static void verifyLookShader(Path root) throws Exception {
        String fragment = read(root, "src/main/resources/assets/jojo_ripples/shaders/core/stand_aura_composite.fsh");
        String json = read(root, "src/main/resources/assets/jojo_ripples/shaders/core/stand_aura_composite.json");
        String shaders = read(root, "src/main/java/rotp/core/client/entityrender/stand/aura/StandAuraShaders.java");
        String requests = read(root, "src/main/java/rotp/core/client/entityrender/stand/aura/StandAuraRenderRequests.java");
        Matcher declared = Pattern.compile("\"name\": \"(u[A-Za-z]+)\"").matcher(json);
        while (declared.find()) {
            check(Pattern.compile("uniform \\w+ " + declared.group(1) + ";").matcher(fragment).find(),
                    "the band's JSON names " + declared.group(1) + ", which its shader lacks");
        }
        Matcher set = Pattern.compile("safeGetUniform\\(\"(u[A-Za-z]+)\"\\)").matcher(
                shaders.substring(shaders.indexOf("static void applyCompositeUniforms(")));
        while (set.find()) {
            require(json, "\"name\": \"" + set.group(1) + "\"");
        }
        requireOrder(fragment, "float shellPosition = min(auraWidth + edgeWarp, widest - antiAlias);", "if (uLook.x > 0.0) {",
                "float outerMask = 1.0 - smoothstep(");
        requireOrder(fragment, "float innerRimAlpha = rim * uRimAlpha;", "if (uLook != vec3(0.0)) {",
                "vec3 auraInnerColor = mix(");
        requireOrder(requests, "if (request != null) {", "if (!settings.target.includes(entity instanceof StandEntity)) {",
                "return new Decision(automaticFor(owner, settings), null);");
    }

    private static ClientModSettings.Settings readSettings(Path file, String json) throws Exception {
        Files.writeString(file, json);
        return ClientModSettings.readDetached(file.toFile());
    }

    private static boolean holds(StandAuraSettings settings, StandAuraLook look) {
        return StandAuraSettings.lookParameters().stream()
                .allMatch(parameter -> parameter.get(settings) == look.number(parameter));
    }

    private static StandAuraSettings.Parameter parameter(String name) {
        return StandAuraSettings.PARAMETERS.stream()
                .filter(parameter -> parameter.name().equals(name)).findFirst().orElseThrow();
    }

    private static void verifyMistShaderContract(Path root) throws Exception {
        String fragment = read(root, "src/main/resources/assets/jojo_ripples/shaders/core/stand_aura_mist.fsh");
        String json = read(root, "src/main/resources/assets/jojo_ripples/shaders/core/stand_aura_mist.json");
        String shaders = read(root, "src/main/java/rotp/core/client/entityrender/stand/aura/StandAuraShaders.java");
        require(json, "\"vertex\": \"jojo_ripples:stand_aura_composite\"");
        require(json, "\"fragment\": \"jojo_ripples:stand_aura_mist\"");
        Matcher declared = Pattern.compile("\"name\": \"(u[A-Za-z]+)\"").matcher(json);
        List<String> names = new ArrayList<>();
        while (declared.find()) {
            names.add(declared.group(1));
        }
        check(names.size() == 23, "the mist shader declares " + names.size() + " samplers and uniforms, not 23");
        for (String name : names) {
            check(Pattern.compile("uniform \\w+ " + name + ";").matcher(fragment).find()
                            && fragment.split("\\b" + name + "\\b", -1).length > 2,
                    "mist shader input " + name + " is declared in the JSON but not used by the fragment shader");
        }
        int mistUniforms = shaders.indexOf("static void applyMistUniforms(");
        int mistUniformsEnd = shaders.indexOf("static void applyCompositeUniforms(", mistUniforms);
        check(mistUniforms >= 0 && mistUniformsEnd > mistUniforms, "the mist uniforms are missing");
        Matcher set = Pattern.compile("safeGetUniform\\(\"(u[A-Za-z]+)\"\\)").matcher(
                shaders.substring(mistUniforms, mistUniformsEnd));
        int setCount = 0;
        while (set.find()) {
            setCount++;
            check(names.contains(set.group(1)), "the mist sets uniform " + set.group(1) + " that its JSON lacks");
        }
        check(setCount == 13, "the mist sets " + setCount + " of its own uniforms, not 13");
        require(fragment, "const int DIRECTION_COUNT = 16;");
        require(fragment, "const int STEP_COUNT = 20;");
        require(fragment, "const int BISECTIONS = 4;");
        require(fragment, "float limit = inside ? width * uInner * 1.2 : width * (1.0 + uPlume);");
        require(fragment, "((float(directionIndex) + turn) / float(DIRECTION_COUNT))");
        // Begun later, in another order and given up early, the rays have to find what they found when each was cast whole:
        // half a texel's diagonal and a whole one is the most the rough field can be off, and of two hits as near the lower wins.
        Matcher margin = Pattern.compile("const float ROUGH_MARGIN = ([0-9.]+);").matcher(fragment);
        check(margin.find() && Float.parseFloat(margin.group(1)) > 1.5F * (float) Math.sqrt(2.0D),
                "the mist's rays begin beyond where the rough outline can still be off");
        require(compact(fragment), "hitDistance<best||hitDistance==best&&directionIndex<bestIndex");
        require(compact(fragment), "stepIndex<=STEP_COUNT&&previousDistance<best;");
        require(fragment, "(blocks.y - uTime * uRise) * uFreq");
        require(fragment, "? exp(-1.8 * outward) * (1.0 - smoothstep(0.55, 1.0, outward))");
        require(fragment, ": smoothstep(-uInner, 0.0, u);");
        require(fragment, "coverage * (0.22 + 0.78 * smoothstep(0.25, 0.85, flow)) * uAlpha,");
        // Both styles let the scene be as much nearer than the body, in blocks, before it hides the aura.
        String band = read(root, "src/main/resources/assets/jojo_ripples/shaders/core/stand_aura_composite.fsh");
        for (String shader : new String[] {fragment, band}) {
            require(shader, "const float HIDDEN_FROM_BLOCKS = 0.25;");
            require(compact(shader), "floatblocksAway(floatdepth){return"
                    + "uDepthRange.x/((1.0-depth)+depth*uDepthRange.y);}");
        }
        require(compact(fragment), "if(nearestEntityDepth<VALID_DEPTH_MAX){alpha*=1.0-smoothstep(0.0,HIDDEN_FROM_BLOCKS,"
                + "blocksAway(nearestEntityDepth)-blocksAway(sceneDepth));}if(alpha<=0.001){discard;}");
        // one pixel's depth alone made stripes beside a foot on the ground; the rays have no field to look beside in
        require(compact(band), "if(nearestEntityDepth<VALID_DEPTH_MAX){"
                + "floatbodyDepth=uRaysReach>0.0?nearestEntityDepth:outlineDepth(nearest,nearestEntityDepth);"
                + "alpha*=1.0-smoothstep(0.0,HIDDEN_FROM_BLOCKS,blocksAway(bodyDepth)-blocksAway(sceneDepth));}"
                + "if(alpha<=0.001){discard;}");
        require(fragment, "gl_FragDepth = alpha >= max(uDepthWriteAlpha, uDepthWriteFloor)");
        // No bright outer edge: nothing here brightens the outside of the band.
        check(!fragment.contains("uEdge") && !fragment.contains("uRim") && !fragment.contains("tongue"),
                "the mist picked up the band's bright edge, rim or flame tongues");
    }

    private static String compact(String text) {
        return text.replaceAll("\\s+", "");
    }

    private static void verifyPersistence() throws Exception {
        Path directory = Files.createTempDirectory(
                "stand-aura-settings-");
        Path settingsFile = directory.resolve("client_settings.json");
        try {
            Files.writeString(settingsFile, """
                    {
                      "standAura": {
                        "enabled": false,
                        "mode": "OPEN",
                        "chaos": 0.73,
                        "globalAlpha": 99.0,
                        "framebufferScale": -1.0
                      }
                    }
                    """);
            ClientModSettings.init(settingsFile.toFile());
            StandAuraSettings loaded =
                    ClientModSettings.getSettingsReadOnly().standAura;
            check(!loaded.enabled
                            && loaded.mode == StandAuraSettings.Mode.OPEN
                            && loaded.chaos == 0.73F
                            && loaded.globalAlpha == 2.0F
                            && loaded.framebufferScale == 0.25F,
                    "nested aura settings did not load or sanitize");
            ClientModSettings.edit(settings -> {
                settings.standAura.enabled = true;
                settings.standAura.mode = StandAuraSettings.Mode.AUTO;
                settings.standAura.noiseScale = 12.5F;
            }, false);
            String saved = Files.readString(settingsFile);
            require(saved, "\"standAura\"");
            require(saved, "\"enabled\": true");
            require(saved, "\"mode\": \"AUTO\"");
            require(saved, "\"noiseScale\": 12.5");
        }
        finally {
            Files.deleteIfExists(settingsFile);
            Files.deleteIfExists(directory);
        }
    }

    private static void verifyProductionWiring(Path root)
            throws Exception {
        String renderer = read(root,
                "src/main/java/rotp/core/client/"
                        + "entityrender/stand/StandEntityRenderer.java");
        String setup = read(root,
                "src/main/java/rotp/core/client/"
                        + "ClientSetup.java");
        String shaders = read(root,
                "src/main/java/rotp/core/client/"
                        + "shader/ModShaders.java");
        String privateTargetShader = read(root,
                "src/main/java/rotp/core/client/"
                        + "shader/core/PrivateTargetShaderInstance.java");
        String standRenderTypes = read(root,
                "src/main/java/rotp/core/client/"
                        + "rendertype/ModRenderTypes.java");
        String standTranslucentFragment = read(root,
                "src/main/resources/assets/jojo_ripples/shaders/core/"
                        + "stand_translucent.fsh");
        String standTranslucencyFramebuffer = read(root,
                "src/main/java/rotp/core/client/"
                        + "shader/StandTranslucencyFramebuffer.java");
        String renderTargetState = read(root,
                "src/main/java/rotp/core/client/"
                        + "shader/core/RenderTargetState.java");
        String entityMask = read(root,
                "src/main/java/rotp/core/api/client/"
                        + "render/EntityMaskPostEffect.java");
        String auraShaders = read(root,
                "src/main/java/rotp/core/client/"
                        + "entityrender/stand/aura/StandAuraShaders.java");
        String screen = read(root,
                "src/main/java/rotp/core/powersystem/"
                        + "standpower/client_screens/"
                        + "StandDisplaySettingsScreen.java");
        String layer = read(root,
                "src/main/java/rotp/core/client/"
                        + "entityrender/stand/aura/StandAuraLayer.java");
        String livingLayer = read(root,
                "src/main/java/rotp/core/client/"
                        + "entityrender/stand/aura/LivingAuraLayer.java");
        String compositor = read(root,
                "src/main/java/rotp/core/client/"
                        + "entityrender/stand/aura/"
                        + "StandAuraMaskCompositor.java");
        String fragment = read(root,
                "src/main/resources/assets/jojo_ripples/shaders/core/"
                        + "stand_aura_composite.fsh");
        String notice = read(root, "THIRD_PARTY_NOTICES.md");
        String packagedNotice = read(root,
                "src/main/resources/META-INF/"
                        + "stand-aura-fx-notice.md");
        String legacyApi = read(root,
                "src/main/java/rotp/standaurafx/api/"
                        + "StandAuraFxApi.java");

        require(renderer, "new StandAuraLayer<>(this)");
        require(setup, "StandAuraFxClient.register()");
        require(shaders, "StandAuraShaders.loadCoreShader(event)");
        require(shaders, "loadPrivateTargetCoreShader(event");
        require(shaders,
                "loadPrivateTargetCoreShader(event, "
                        + "JojoMod.resLoc(\"stand_translucent\")");
        require(shaders, "privateTargetBlit");
        require(shaders, "privateTargetEntityMask");
        require(shaders,
                "ResourceLocation.withDefaultNamespace(\"position_tex\")");
        require(shaders,
                "loadPrivateTargetCoreShader(event, "
                        + "JojoMod.resLoc(\"entity_mask\")");
        check(!shaders.contains(
                        "GameRenderer.getRendertypeEntitySolidShader"),
                "private mask shader can fall back to Iris's world target");
        require(privateTargetShader, "public boolean iris$skipDraw()");
        require(privateTargetShader, "return true;");
        check(!standRenderTypes.contains(
                        "IrisShaderPipelineCompat.isShaderPackInUse()"),
                "Iris still replaces Stand vertex alpha with a pack entity shader");
        // Aura materials now share the Stand body's ordered surface queue.
        String compactRenderTypes = standRenderTypes.replaceAll("\\s+", "");
        require(compactRenderTypes,
                "standTranslucent(ResourceLocationtexture,booleanoutline){"
                        + "returnqueuedStandTranslucent(texture,outline,false);}");
        require(compactRenderTypes,
                "standTranslucentCull(ResourceLocationtexture){"
                        + "returnqueuedStandTranslucent(texture,true,true);}");
        int queueStart = compactRenderTypes.indexOf(
                "privatestaticRenderTypequeuedStandTranslucent(");
        int queueEnd = compactRenderTypes.indexOf(
                "privatestaticObjectsurfaceGroupKey()", queueStart);
        check(queueStart >= 0 && queueEnd > queueStart,
                "Stand translucent queue implementation is missing");
        String queuedMaterial = compactRenderTypes.substring(queueStart, queueEnd);
        require(queuedMaterial, "returnsurfaceType(");
        require(queuedMaterial,
                "STAND_TRANSLUCENT.apply(texture,"
                        + "newStandTranslucentState(outline,cull,false,true).withUnlit(unlit))");
        require(queuedMaterial,
                "STAND_TRANSLUCENT.apply(texture,"
                        + "newStandTranslucentState(outline,cull).withUnlit(unlit))");
        require(queuedMaterial, "surfaceGroupKey(),nextSurfaceOrder(),false,false");
        require(standRenderTypes, "ModRenderTypes::restoreStandOutlineTarget");
        require(standRenderTypes,
                "restoreIrisWorldTargetAfterOutline =");
        require(standRenderTypes,
                "ClientRenderCompatibility.snapshot().irisShaderPackInUse()");
        require(standRenderTypes,
                "!EntityMaskPostEffect.isCapturePass()");
        require(standRenderTypes,
                "STAND_OUTLINE_TARGET_STATE.restoreAfterLogicalMainTarget(");
        require(standTranslucentFragment,
                "color *= vertexColor * ColorModulator;");
        require(standTranslucencyFramebuffer,
                "ModShaders.loadPrivateTargetCoreShader(event, "
                        + "JojoMod.resLoc(\"stand_translucency_composite\")");
        require(standTranslucencyFramebuffer,
                "copySceneDepthFrom(sceneDepthBuffer, world.framebuffer()");
        require(standTranslucencyFramebuffer,
                "targetState.viewportX()");
        require(standTranslucencyFramebuffer,
                "targetState.restore();");
        require(standTranslucencyFramebuffer,
                "compositeIfPending()");
        require(standTranslucencyFramebuffer,
                "ClientRenderCompatibility.snapshot().irisShaderPackInUse()");
        require(standTranslucencyFramebuffer,
                "!EntityMaskPostEffect.isCapturePass()");
        require(standTranslucencyFramebuffer,
                "targetState.restoreAfterLogicalMainTarget(");
        check(!standTranslucencyFramebuffer.contains("target.bindWrite(false)"),
                "Stand depth copy still changes Iris logical target ownership");
        require(standTranslucencyFramebuffer,
                "GlStateManager._glBindFramebuffer(");
        require(standTranslucencyFramebuffer, "new GlStateBackup()");
        require(standTranslucencyFramebuffer,
                "RenderSystem.restoreGlState(glState)");
        requireOrder(
                renderTargetState,
                "mainTarget.bindWrite(false);",
                "restorePhysicalTarget();",
                "captured = false;");
        require(renderTargetState,
                "GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFramebuffer)");
        require(renderTargetState,
                "GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFramebuffer)");
        require(auraShaders, "ModShaders.loadPrivateTargetCoreShader(");
        require(entityMask, "RenderLevelStageEvent.Stage.AFTER_LEVEL");
        require(entityMask, "blitAuraToMain(");
        require(entityMask, "() -> mainTarget.bindWrite(true)");
        check(!entityMask.contains(
                        "RenderLevelStageEvent.Stage.AFTER_ENTITIES"),
                "aura result still enters the pre-composite Iris G-buffer");
        require(entityMask, "ModShaders.privateTargetBlit()");
        require(entityMask, "ModShaders"
                + "::privateTargetEntityMask");
        check(!entityMask.contains("GameRenderer"
                        + "::getRendertypeEntitySolidShader"),
                "mask rerender still uses the Iris-owned world shader");
        requireOrder(
                entityMask,
                "ShaderInstance shader = ModShaders.privateTargetBlit();",
                "shader.setSampler(\"Sampler0\", aura.getColorTextureId());",
                "drawClipQuad(");
        requireOrder(
                entityMask,
                "shader.apply();",
                "bindDrawTarget.run();",
                "BufferUploader.draw(builder.buildOrThrow());");
        check(!entityMask.contains("BufferUploader.drawWithShader("),
                "shader apply can still rebind a private target during draw");
        require(screen, "StandAuraSettings.PARAMETERS");
        require(screen, "settings.standAura.enabled");
        require(layer, "state.visualContext.effectiveAlpha()");
        // without an outline of its own: enlarged, it would widen the line around a Stand that stands in the view
        require(layer, "ModRenderTypes.standTranslucent(texture, false)");
        require(layer, "state.skin == null || state.skin.drawsAura()");
        require(compositor, "EntityMaskPostEffect.register(");
        // R773 G7-D1: the aura is composited over an Iris pack's final image too (EntityMaskPostEffectSmokeTest).
        check(!compositor.contains("irisShaderPackInUse"),
                "the Stand aura still refuses an Iris pack");
        requireOrder(
                compositor,
                "StandAuraSettings settings = settings();",
                "current.setOutputScale(settings.framebufferScale);",
                "return current.queue(");
        requireOrder(
                layer,
                "if (StandAuraMaskCompositor.queue(",
                "return;",
                "ModRenderTypes.standTranslucent(texture, false)");
        requireOrder(
                livingLayer,
                "if (StandAuraMaskCompositor.queue(",
                "return;",
                "ModRenderTypes.standTranslucent(texture(entity))");
        // Under a shader pack a living body's shells drew nothing (MakeUp: Iris's 0.1 test on alpha 22/255) or drew
        // opaque (ITRP's entity program ignores vertex alpha): they go the Stands' way, as the Stand's shells do.
        check(!livingLayer.contains("RenderType.entityTranslucent(")
                        && !layer.contains("RenderType.entityTranslucent("),
                "an aura shell went back to the shader pack's entity program");
        // The band gets its outline from EntityMaskCompositeContext.findOutline; without it the shells are drawn.
        require(fragment, "uniform sampler2D uNearestTex;");
        require(compact(compositor), "||!mist&&!EntityMaskCompositeContext.canFindOutline()");
        require(compact(compositor), "if(!mist&&raysReach<=0.0F){context.findOutline(trail[0],trail[1]);}context.draw(");
        require(fragment, "uniform sampler2D uSceneDepthTex;");
        require(fragment,
                "vec2 relativeScale = max(");
        require(fragment,
                "vec2 relativeOffset = uShapeOffset - vec2(0.0, 0.05);");
        require(fragment,
                "vec2 q = effectCoordinates(p) * mix(");
        require(fragment,
                "mix(uMaskUvMin, uMaskUvMax, vUv)");
        check(!fragment.contains("shapeToMaskUv"),
                "shape controls moved the entity mask or depth lookup");
        require(legacyApi,
                "rotp.core.api.client.render.StandAuraFx");
        require(legacyApi, "public static void renderAura(Entity entity)");
        require(legacyApi,
                "public static void renderAura(Entity entity, int auraColor)");
        require(notice, "6f36008b37bc7165a8c1fd594b246923557dc417");
        require(packagedNotice,
                "6f36008b37bc7165a8c1fd594b246923557dc417");
        check(!readTree(root.resolve(
                        "src/main/java/rotp/core/client/"
                                + "entityrender/stand/aura"))
                        .contains("net.irisshaders")
                        && !readTree(root.resolve(
                                "src/main/java/rotp/core/"
                                        + "client/entityrender/stand/aura"))
                                .contains("superresolution"),
                "aura integration added private Iris/SR hooks");
    }

    private static String read(Path root, String relative)
            throws Exception {
        return Files.readString(root.resolve(relative));
    }

    private static String readTree(Path root) throws Exception {
        StringBuilder result = new StringBuilder();
        try (var files = Files.walk(root)) {
            for (Path file : files.filter(Files::isRegularFile)
                    .sorted().toList()) {
                result.append(Files.readString(file)).append('\n');
            }
        }
        return result.toString().toLowerCase();
    }

    private static String requiredProperty(String name) {
        String value = System.getProperty(name);
        check(value != null && !value.isBlank(),
                "missing system property: " + name);
        return value;
    }

    private static void require(String text, String token) {
        check(text.contains(token), "missing production token: " + token);
    }

    private static void requireOrder(
            String text, String first, String second, String third) {
        int firstIndex = text.indexOf(first);
        int secondIndex = text.indexOf(second, firstIndex + 1);
        int thirdIndex = text.indexOf(third, secondIndex + 1);
        check(firstIndex >= 0
                        && secondIndex > firstIndex
                        && thirdIndex > secondIndex,
                "production tokens are out of order: "
                        + first + " -> " + second + " -> " + third);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private record EqualTarget(String value) {}
}
