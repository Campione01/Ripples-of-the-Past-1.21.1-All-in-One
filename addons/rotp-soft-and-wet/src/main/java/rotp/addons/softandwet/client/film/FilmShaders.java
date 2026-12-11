package rotp.addons.softandwet.client.film;

/**
 * The film's GLSL (GL 3.3 core). Each bubble is a sphere traced per pixel from a quad that covers it: its wobbling
 * surface, the near and far film with thin-film interference (three wavelengths per channel over a drifting, draining
 * thickness field), Fresnel at the rim, the sky and ground it reflects, the sun's glint and two window highlights, and
 * what it holds drawn faintly between the films. Occluded by the frame's depth copies. The plain program lays each film
 * over what lies behind it with dual-source blending (behind x transmission + reflection); the refracting one (the
 * life-size bubbles) reads a copy of the frame instead and bends it.
 */
final class FilmShaders {
    private FilmShaders() {}

    static final String VERTEX = """
            #version 330 core
            layout(location = 0) in vec4 aCentre;
            layout(location = 1) in vec4 aStyle;
            layout(location = 2) in vec4 aTint;
            layout(location = 3) in vec4 aContent;
            layout(location = 4) in vec4 aShape;

            uniform mat4 ViewProj;
            uniform mat4 InvViewProj;

            out vec3 vRay;
            flat out vec4 vCentre;
            flat out vec4 vStyle;
            flat out vec4 vTint;
            flat out vec4 vContent;
            flat out vec4 vShape;

            void main() {
                vec2 corner = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1)) * 2.0 - 1.0;
                vCentre = aCentre;
                vStyle = aStyle;
                vTint = aTint;
                vContent = aContent;
                vShape = aShape;
                vec3 c = aCentre.xyz;
                float reach = aCentre.w * (1.0 + aShape.x * 1.5 + 0.06);
                if (abs(aStyle.x - 2.0) < 0.5) {
                    reach *= 2.6;
                }
                float d = length(c);
                if (d < reach * 1.15) {
                    vec4 far = InvViewProj * vec4(corner, 1.0, 1.0);
                    vRay = far.xyz / far.w;
                    gl_Position = vec4(corner, 0.0, 1.0);
                    return;
                }
                vec3 f = c / d;
                vec3 up0 = abs(f.y) < 0.99 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0);
                vec3 right = normalize(cross(up0, f));
                vec3 up = cross(f, right);
                float grow = reach * d / sqrt(max(d * d - reach * reach, 1.0e-4));
                vec3 p = c + (right * corner.x + up * corner.y) * grow;
                vRay = p;
                gl_Position = ViewProj * vec4(p, 1.0);
            }
            """;

    private static final String FRAGMENT_BODY = """
            in vec3 vRay;
            flat in vec4 vCentre;
            flat in vec4 vStyle;
            flat in vec4 vTint;
            flat in vec4 vContent;
            flat in vec4 vShape;

            uniform sampler2D DepthA;
            uniform sampler2D DepthB;
            uniform sampler2D Scene;
            uniform mat4 InvViewProj;
            uniform vec2 Screen;
            uniform vec2 DepthScale;
            uniform vec4 SceneRect;
            uniform vec3 CamRight;
            uniform vec3 CamUp;
            uniform vec3 CamFwd;
            uniform vec3 SunDir;
            uniform vec3 SunColor;
            uniform vec3 SkyColor;
            uniform vec3 GroundColor;
            uniform float Time;
            uniform float PixelAngle;
            uniform float FogEnd;

            #ifdef REFRACT
            out vec4 fragColor;
            #else
            layout(location = 0, index = 0) out vec4 fragColor;
            layout(location = 0, index = 1) out vec4 fragTrans;
            #endif

            float gSeed;
            float gTime;
            float gOpen;

            float fall(float lo, float hi, float x) {
                return 1.0 - smoothstep(lo, hi, x);
            }

            float hash(vec3 p) {
                p = fract(p * 0.3183099 + vec3(0.71, 0.113, 0.419));
                p *= 17.0;
                return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
            }

            float vnoise(vec3 x) {
                vec3 i = floor(x);
                vec3 f = fract(x);
                f = f * f * (3.0 - 2.0 * f);
                return mix(mix(mix(hash(i), hash(i + vec3(1.0, 0.0, 0.0)), f.x),
                               mix(hash(i + vec3(0.0, 1.0, 0.0)), hash(i + vec3(1.0, 1.0, 0.0)), f.x), f.y),
                           mix(mix(hash(i + vec3(0.0, 0.0, 1.0)), hash(i + vec3(1.0, 0.0, 1.0)), f.x),
                               mix(hash(i + vec3(0.0, 1.0, 1.0)), hash(i + vec3(1.0, 1.0, 1.0)), f.x), f.y), f.z);
            }

            float fbm3(vec3 p) {
                float s = 0.5 * vnoise(p);
                p = p * 2.03 + vec3(1.7, 9.2, 3.1);
                s += 0.25 * vnoise(p);
                p = p * 2.01 + vec3(4.1, 2.3, 7.7);
                s += 0.125 * vnoise(p);
                return s / 0.875;
            }

            // the scene's distance from the camera along this pixel's ray, from a depth copy
            float sceneDistance(sampler2D tex, vec2 frag) {
                vec2 uv = frag / Screen;
                float z = texture(tex, uv * DepthScale).r;
                if (z >= 0.99999) {
                    return 1.0e9;
                }
                vec4 p = InvViewProj * vec4(uv * 2.0 - 1.0, z * 2.0 - 1.0, 1.0);
                return length(p.xyz / p.w);
            }

            // the surface's radius in direction n: a slow wobble, a little sag for a life-size film, and a charged bomb
            // shivering in its low modes (a real film stays smooth, so no spikes)
            float surfaceRadius(vec3 n, float r0, float wobble, int style, bool life) {
                float w = vnoise(n * 2.3 + vec3(gSeed * 7.0, gTime * 0.9, gSeed * 3.0)) * 0.65
                        + vnoise(n * 4.7 - vec3(gTime * 1.3, gSeed, gTime * 0.7)) * 0.35;
                float r = r0 * (1.0 + wobble * (w * 2.0 - 1.0));
                if (life) {
                    r *= 1.0 - 0.025 * max(n.y, 0.0) + 0.04 * max(-n.y, 0.0);
                }
                if (style == 4) {
                    float shiver = sin(gTime * 17.0 + gSeed * 6.0) * (n.x * n.x - n.y * n.y)
                            + sin(gTime * 13.0 + gSeed * 3.0) * n.y * n.z;
                    r *= 1.0 + 0.035 * shiver;
                }
                return r;
            }

            vec2 sphereHit(float b, float cc, float r) {
                float h = b * b - cc + r * r;
                if (h < 0.0) {
                    return vec2(-1.0);
                }
                float s = sqrt(h);
                return vec2(b - s, b + s);
            }

            // film thickness (nm) at direction n: a swirled field that drifts and turns slowly, thinner on top (one noise
            // field bent by a cheap swirl, not a second field: a full-screen film pays for every octave)
            float filmThickness(vec3 n, float base) {
                float a = gTime * 0.07 + gSeed;
                float ca = cos(a);
                float sa = sin(a);
                vec3 p = vec3(ca * n.x - sa * n.z, n.y, sa * n.x + ca * n.z) * 1.6 + vec3(gSeed * 13.0);
                p += 0.55 * sin(p.zxy * 1.9 + vec3(gTime * 0.11, gTime * 0.07, -gTime * 0.09));
                float f = fbm3(p + vec3(0.0, -gTime * 0.08, 0.0));
                return base * (0.45 + 1.0 * f) * (1.0 + 0.5 * (-n.y));
            }

            // relative reflectance of a film d nm thick at incidence cosI: 0 (destructive) .. 1 (constructive)
            vec3 interference(float d, float cosI) {
                float sinI2 = 1.0 - cosI * cosI;
                float cosT = sqrt(max(1.0 - sinI2 / 1.7689, 0.0));
                float opd = 2.0 * 1.33 * d * cosT;
                vec3 s = 0.5 - 0.5 * cos(6.2831853 * opd / vec3(650.0, 540.0, 455.0));
                s += 0.5 - 0.5 * cos(6.2831853 * opd / vec3(610.0, 515.0, 430.0));
                s += 0.5 - 0.5 * cos(6.2831853 * opd / vec3(690.0, 565.0, 480.0));
                return s / 3.0;
            }

            // a film seen square-on mirrors the sky over everything behind it as an even veil, which a screen shows as
            // haze (the eye forgives it in life): its reflection is halved there and kept whole towards the rim
            float centreClear(float cosI) {
                return mix(0.45, 1.0, smoothstep(0.0, 0.6, 1.0 - cosI));
            }

            float fresnel(float cosI, float f0) {
                float m = 1.0 - clamp(cosI, 0.0, 1.0);
                float m2 = m * m;
                return f0 + (1.0 - f0) * m2 * m2 * m;
            }

            // what the film mirrors: sky and ground in the open, dim warm stone where no sky reaches (gOpen 0..1)
            vec3 environment(vec3 r, float light) {
                vec3 horizon = mix(SkyColor, vec3(1.0), 0.35);
                vec3 c = r.y > 0.0 ? mix(horizon, SkyColor, sqrt(r.y)) : mix(horizon, GroundColor, sqrt(-r.y));
                vec3 cave = vec3(0.34, 0.31, 0.27) * (r.y > 0.0 ? 0.75 : 1.0);
                return mix(cave, c, gOpen) * light;
            }

            // a soft rounded window with a faint cross bar, reflected in direction r, centred on w
            float window(vec3 r, vec3 w, vec2 size) {
                vec3 wr = normalize(cross(w, CamUp));
                vec3 wu = cross(wr, w);
                float z = dot(r, w);
                if (z <= 0.2) {
                    return 0.0;
                }
                vec2 p = vec2(dot(r, wr), dot(r, wu)) / z;
                vec2 q = abs(p) / size;
                q *= q;
                float d = sqrt(sqrt(q.x * q.x + q.y * q.y));
                float bars = smoothstep(0.006, 0.018, abs(p.x)) * smoothstep(0.006, 0.018, abs(p.y + size.y * 0.15));
                return fall(0.45, 1.0, d) * mix(0.62, 1.0, bars);
            }

            // the sun's glint and two windows; film tints them, as it tints everything the bubble reflects
            vec3 highlights(vec3 r, float light, vec3 film) {
                float sunUp = smoothstep(-0.05, 0.1, SunDir.y) * smoothstep(0.55, 1.0, gOpen);
                vec3 h = SunColor * (pow(max(dot(r, SunDir), 0.0), 900.0) * 4.0 + pow(max(dot(r, SunDir), 0.0), 60.0) * 0.1)
                        * sunUp;
                vec3 w1 = normalize(-CamFwd * 0.6 + CamUp * 0.62 - CamRight * 0.55);
                vec3 w2 = normalize(-CamFwd * 0.7 - CamUp * 0.42 + CamRight * 0.5);
                float win = window(r, w1, vec2(0.15, 0.11)) * 0.6 + window(r, w2, vec2(0.065, 0.045)) * 0.28;
                return h + win * smoothstep(0.08, 0.6, light) * (0.55 + 0.45 * gOpen) * mix(vec3(1.0), 0.4 + 1.2 * film, 0.45);
            }

            float star(vec2 p, float r) {
                float a = atan(p.y, p.x) + 1.5707963;
                float k = 6.2831853 / 5.0;
                float m = mod(a + k * 0.5, k) - k * 0.5;
                float d = length(p);
                float edge = r * mix(0.45, 1.0, pow(abs(cos(m * 2.5)), 6.0));
                return fall(edge * 0.82, edge, d);
            }

            // what the bubble holds, on the plane through its centre: alpha in .a, colour in .rgb (emissive when e > 0)
            vec4 contents(int kind, vec2 uv, vec3 colour, float light, out float emissive) {
                emissive = 0.0;
                float r = length(uv);
                if (kind == 1) {
                    return vec4(vec3(1.0, 0.86, 0.4) * light, 0.26 * star(uv, 0.42));
                }
                if (kind == 2) {
                    float ring = fall(0.02, 0.08, abs(r - 0.36));
                    float pupil = fall(0.12, 0.17, r);
                    return vec4(vec3(0.05, 0.07, 0.14), 0.18 * ring + 0.32 * pupil);
                }
                if (kind == 3) {
                    float s = fall(0.0, 0.06, abs(fract((uv.x + uv.y) * 2.6 + gTime * 0.15) - 0.5)) * (1.0 - r);
                    return vec4(vec3(0.85, 0.95, 1.0) * light, 0.22 * s);
                }
                if (kind == 4) {
                    float w = smoothstep(0.7, 1.0, sin(r * 22.0 - gTime * 7.0)) * fall(0.3, 1.0, r);
                    return vec4(vec3(0.78, 0.68, 1.0) * light, 0.28 * w);
                }
                if (kind == 5 || kind == 6) {
                    float level = -0.18 + 0.05 * sin(uv.x * 6.0 + gTime * 2.2);
                    float m = fall(level - 0.03, level + 0.03, uv.y) * fall(0.85, 1.0, r);
                    float meniscus = fall(0.0, 0.03, abs(uv.y - level)) * fall(0.7, 1.0, r);
                    if (kind == 6) {
                        emissive = 1.0;
                        vec3 lava = mix(vec3(0.85, 0.22, 0.03), vec3(1.0, 0.68, 0.18), fbm3(vec3(uv * 4.0, gTime * 0.4)));
                        return vec4(lava * 1.1, 0.55 * m + 0.2 * meniscus * m);
                    }
                    return vec4(mix(vec3(0.22, 0.48, 0.82), vec3(0.85, 0.95, 1.0), meniscus) * light, 0.45 * m + 0.3 * meniscus);
                }
                if (kind == 7) {
                    float a = 0.0;
                    for (int i = 0; i < 6; i++) {
                        float fi = float(i);
                        vec2 c = vec2(fract(sin(fi * 12.9898 + gSeed) * 43758.5453) * 1.1 - 0.55,
                                fract(fract(sin(fi * 78.233 + gSeed) * 12731.17) - gTime * 0.12) * 1.5 - 0.75);
                        float rr = 0.05 + 0.03 * fract(fi * 0.37);
                        a = max(a, fall(0.0, 0.018, abs(length(uv - c) - rr)));
                    }
                    return vec4(vec3(0.95, 0.98, 1.0) * light, 0.35 * a);
                }
                if (kind == 8) {
                    emissive = 1.0;
                    float f = fbm3(vec3(uv * 3.0 - vec2(0.0, gTime * 1.6), gTime * 0.7));
                    float m = fall(-0.3, 0.75, uv.y + 0.4 * f) * fall(0.6, 1.0, r);
                    return vec4(mix(vec3(1.0, 0.3, 0.05), vec3(1.0, 0.85, 0.35), m) * 1.3, 0.7 * m * m);
                }
                if (kind == 9) {
                    emissive = 0.6;
                    float s = 0.5 + 0.5 * sin(uv.y * 16.0 - gTime * 5.0 + 3.0 * fbm3(vec3(uv * 3.0, gTime * 0.5)));
                    return vec4(vec3(1.0, 0.55, 0.22), 0.16 * s * fall(0.4, 1.0, r));
                }
                if (kind == 10) {
                    float d = fbm3(vec3(uv * 2.4, gTime * 0.25) + vec3(gSeed));
                    float m = smoothstep(0.38, 0.72, d) * fall(0.55, 1.0, r);
                    return vec4(colour * (0.35 + 0.65 * light), 0.5 * m);
                }
                if (kind == 11) {
                    emissive = 1.0;
                    float g = exp(-r * r * 9.0) * (0.75 + 0.25 * sin(gTime * 12.0));
                    return vec4(vec3(1.0, 0.82, 0.38) * 1.6, min(1.0, 1.1 * g));
                }
                if (kind == 12) {
                    emissive = 0.8;
                    float a = atan(uv.y, uv.x);
                    float s = smoothstep(0.9, 1.0, sin(a * 2.0 + r * 6.0 - gTime * 14.0)) * fall(0.45, 1.0, r);
                    return vec4(vec3(0.72, 0.38, 1.0), 0.35 * s);
                }
                return vec4(0.0);
            }

            void emit(vec3 reflection, vec3 transmission, float coverage) {
            #ifdef REFRACT
                fragColor = vec4(reflection, coverage);
            #else
                fragColor = vec4(reflection * coverage, 1.0);
                fragTrans = vec4(vec3(1.0) - coverage * (vec3(1.0) - transmission), 1.0);
            #endif
            }

            void main() {
                vec3 D = normalize(vRay);
                vec3 C = vCentre.xyz;
                float r0 = vCentre.w;
                int style = int(vStyle.x + 0.5);
                float alpha = vStyle.y;
                // packed by FilmPass.light: the light in the fraction, twice the sky light (0-15) above it
                float skyLevel = floor(vStyle.z * 0.5);
                float light = vStyle.z - 2.0 * skyLevel;
                gOpen = clamp(skyLevel / 15.0, 0.0, 1.0);
                gSeed = vStyle.w;
                gTime = Time;
                int flags = int(vTint.w + 0.5);
                bool target = (flags & 1) != 0;
                bool life = (flags & 4) != 0;
                vec3 tint = vTint.rgb;
                float tintAmount = vShape.w;
                float wobble = vShape.x;
                float filmBase = vShape.y;
                float progress = vShape.z;

                float occA = sceneDistance(DepthA, gl_FragCoord.xy);
                float occB = sceneDistance(DepthB, gl_FragCoord.xy);
                // the hand, drawn into a pack's frame before us, still hides what is behind it
                float occ = occB < 1.6 ? min(occA, occB) : occA;

                float b = dot(D, C);
                float cc = dot(C, C);
                float pixel = PixelAngle * max(b, 0.05);
                float fog = 1.0 - smoothstep(FogEnd * 0.75, FogEnd, sqrt(cc));
                alpha *= fog;
                if (alpha <= 0.002) {
                    discard;
                }

                if (style == 2) {
                    // the popped film's ring, racing outward in the plane facing the camera
                    if (b <= 0.0 || b > occ) {
                        discard;
                    }
                    vec3 q = D * b - C;
                    float dist = length(q);
                    float ringR = r0 * (1.0 + 0.9 * progress);
                    float width = r0 * 0.035 * (1.0 - 0.5 * progress) + pixel;
                    // squared by hand: pow() of a negative base is undefined in GLSL (NaN on some drivers)
                    float u = (dist - ringR) / width;
                    float band = exp(-u * u);
                    vec3 n = normalize(q + CamFwd * 0.0001);
                    // the torn film thickens as it retracts: its colours run through the higher orders
                    vec3 film = interference(filmBase * (0.8 + 0.9 * progress + 0.6 * vnoise(n * 3.0 + gSeed)), 0.6);
                    vec3 col = (film * 1.1 + vec3(0.12)) * environment(vec3(0.0, 1.0, 0.0), light) + vec3(0.12) * band * light;
                    float a = band * alpha * (0.8 - 0.3 * progress);
                    emit(col, vec3(0.8), a);
                    return;
                }

                // the silhouette: distance from the centre to the ray against the wobbling radius there
                float miss = sqrt(max(cc - b * b, 0.0));
                vec3 nSil = normalize(D * b - C + vec3(1.0e-5));
                float rSil = surfaceRadius(nSil, r0, wobble, style, life);
                float coverage = clamp((rSil - miss) / pixel + 0.5, 0.0, 1.0);
                if (coverage <= 0.0) {
                    discard;
                }
                bool inside = cc < rSil * rSil;
                vec2 hit = sphereHit(b, cc, max(rSil, miss + 1.0e-4));
                float tNear = hit.x;
                float tFar = hit.y;
                // refine each surface once on its own radius (from inside there is no near surface to refine)
                vec3 nN = normalize(D * tNear - C);
                if (!inside) {
                    vec2 hn = sphereHit(b, cc, surfaceRadius(nN, r0, wobble, style, life));
                    if (hn.x > 0.0) {
                        tNear = hn.x;
                        nN = normalize(D * tNear - C);
                    }
                }
                vec3 nF = normalize(D * tFar - C);
                vec2 hf = sphereHit(b, cc, surfaceRadius(nF, r0, wobble, style, life));
                if (hf.y > 0.0) {
                    tFar = hf.y;
                    nF = normalize(D * tFar - C);
                }
                bool front = !inside && tNear > 0.0;
                if (front && tNear > occ) {
                    discard;
                }
                if (!front && tFar > occ) {
                    discard;
                }
                // the near film's normal; ripples run over a sheet of water
                vec3 nView = nN;
                if (front && style == 1) {
                    nView = normalize(nN + 0.07 * (vec3(vnoise(nN * 6.0 + vec3(gTime * 1.7)), vnoise(nN * 6.0 + vec3(3.1, gTime * 1.4, 0.0)),
                            vnoise(nN * 6.0 - vec3(0.0, 0.0, gTime * 1.9))) - 0.5));
                }
                float occSeen = occ;
            #ifdef REFRACT
                // the life-size films bend what lies behind them (a sheet of water more), and a film's flutter a little
                vec2 seen = gl_FragCoord.xy;
                if (front) {
                    vec3 bend = nView - D * dot(nView, D);
                    float reachK = r0 / max(b, 0.5);
                    vec2 offset = vec2(dot(bend, CamRight), dot(bend, CamUp)) * (style == 1 ? 0.06 : 0.018) * reachK * Screen.y;
                    vec3 nf = nN * 3.0 + vec3(gSeed * 5.0, gTime * 0.35, 0.0);
                    offset += (vec2(vnoise(nf), vnoise(nf + vec3(7.3, 1.9, 4.4))) - 0.5) * 0.006 * reachK * Screen.y;
                    seen = clamp(gl_FragCoord.xy + offset, SceneRect.xy + 1.0, SceneRect.zw - 1.0);
                    // the far film shows where what is seen through the near one lies beyond it, not what lies straight behind
                    float seenA = sceneDistance(DepthA, seen);
                    float seenB = sceneDistance(DepthB, seen);
                    occSeen = seenB < 1.6 ? min(seenA, seenB) : seenA;
                }
            #endif
                // a droplet is water through and through: no far film
                bool back = style != 3 && tFar > 0.0 && tFar <= occSeen;

                vec3 R = vec3(0.0);
                vec3 T = vec3(1.0);
                float f0 = style == 1 ? 0.035 : 0.02;
                float iris = style == 1 ? 0.25 : (style == 3 ? 0.0 : 1.0);

                // the far film, seen through the bubble (from inside it reflects what is behind the camera)
                if (back) {
                    float cosB = clamp(dot(D, nF), 0.0, 1.0);
                    float F = fresnel(cosB, f0);
                    float thick = filmThickness(nF, filmBase);
                    vec3 film = mix(vec3(0.5), interference(thick, cosB), iris);
                    vec3 refl = clamp(4.0 * F * film, 0.0, 1.0) * centreClear(cosB);
                    vec3 env = environment(reflect(D, -nF), light);
                    R = refl * env * 0.6;
                    // what the film takes from the light behind it: little at the centre, most at the rim
                    T = vec3(1.0) - clamp(2.0 * F * film, 0.0, 1.0) * 0.9;
                    if (style == 1) {
                        T *= pow(tint, vec3(0.18 / max(cosB, 0.4)));
                    }
                    if (inside && life) {
                        // inside a life-size film (encased, or in one's own water shield) the eye is off the centre, so
                        // the film is seen more aslant towards the screen's edges: a faint veil of its colours there,
                        // a glint where the sun shines through, a water shield's tint at the edges; the crosshair stays
                        // clear
                        vec2 ndc = gl_FragCoord.xy / Screen * 2.0 - 1.0;
                        float radial = length(ndc);
                        float edge = smoothstep(0.25, 1.2, radial);
                        float amount = (0.03 + 0.03 * edge) * smoothstep(0.06, 0.28, radial);
                        vec3 bands = interference(thick * (0.85 + 0.3 * edge), mix(0.95, 0.5, edge));
                        R += bands * amount * (0.45 + 0.55 * light) * mix(1.0, 0.6, float(style == 1));
                        T *= 1.0 - 0.5 * amount;
                        float sunUp = smoothstep(-0.05, 0.1, SunDir.y) * smoothstep(0.55, 1.0, gOpen);
                        // the sun through the film: a small glint in a faint glow of the film's colours
                        vec3 toSun = D - SunDir;
                        float a2 = dot(toSun, toSun);
                        R += SunColor * (exp(-a2 * 2500.0) * 0.6 + exp(-a2 * 150.0) * 0.07 * (0.4 + 1.2 * bands)) * sunUp;
                        if (style == 1) {
                            T *= mix(vec3(1.0), tint, 0.35 * edge);
                        }
                    }
                }

                // what it holds, on the plane through its centre
                if (!inside && b > 0.0 && b <= occ && b > tNear) {
                    vec3 f = C / sqrt(cc);
                    vec3 up0 = abs(f.y) < 0.99 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0);
                    vec3 right = normalize(cross(up0, f));
                    vec3 up = cross(f, right);
                    vec3 q = D * b - C;
                    vec2 uv = vec2(dot(q, right), dot(q, up)) / r0;
                    float emissive;
                    vec4 inner = contents(int(vContent.x + 0.5), uv, vContent.yzw, light, emissive);
                    R = R * (1.0 - inner.a) + inner.rgb * inner.a;
                    T *= 1.0 - inner.a;
                }

                // the near film
                if (front) {
                    vec3 n = nView;
                    float cosF = clamp(-dot(D, n), 0.0, 1.0);
                    float F = fresnel(cosF, f0);
                    vec3 film = mix(vec3(0.5), interference(filmThickness(n, filmBase), cosF), iris);
                    vec3 refl = clamp(4.0 * F * film, 0.0, 1.0) * centreClear(cosF);
                    vec3 rdir = reflect(D, n);
                    vec3 env = environment(rdir, light);
                    vec3 nearR = refl * env + highlights(rdir, light, film) * (style == 3 ? 1.2 : 1.0);
                    if (life || style == 1) {
                        // the film's own thickness shows as a brighter band along the rim
                        nearR += vec3(0.9, 0.95, 1.0) * smoothstep(0.84, 0.985, 1.0 - cosF) * 0.22 * (0.3 + 0.7 * light);
                    }
                    float lensBody = 0.0;
                    if (style == 3) {
                        // a droplet is a tiny ball lens: the world upside down inside it, darker towards its rim
                        vec3 lensDir = normalize(D - 1.6 * (n - D * dot(n, D)));
                        lensBody = 0.7;
                        nearR += environment(lensDir, light) * lensBody * (1.0 - 0.7 * pow(1.0 - cosF, 2.0));
                    }
                    if (target) {
                        nearR += vec3(1.0) * smoothstep(0.62, 0.95, 1.0 - cosF) * (0.55 + 0.25 * sin(gTime * 8.0));
                    }
                    vec3 nearT = vec3(1.0) - clamp(2.0 * F * film, 0.0, 1.0) * 0.9;
                    if (style == 1) {
                        nearT *= pow(tint, vec3(0.18 / max(cosF, 0.4)));
                    } else if (tintAmount > 0.0) {
                        nearT *= mix(vec3(1.0), tint, tintAmount);
                    }
                    nearT *= 1.0 - lensBody;
                    R = R * nearT + nearR;
                    T *= nearT;
                }

            #ifdef REFRACT
                vec3 behind = texture(Scene, seen / Screen).rgb;
                emit(behind * T + R, T, coverage * alpha);
            #else
                emit(R, T, coverage * alpha);
            #endif
            }
            """;

    static final String FRAGMENT = "#version 330 core\n" + FRAGMENT_BODY;
    static final String FRAGMENT_REFRACT = "#version 330 core\n#define REFRACT\n" + FRAGMENT_BODY;

    static final String COPY_VERTEX = """
            #version 330 core
            void main() {
                vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
                gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
            }
            """;

    static final String COPY_FRAGMENT = """
            #version 330 core
            uniform sampler2D Src;
            out vec4 fragColor;
            void main() {
                fragColor = vec4(texelFetch(Src, ivec2(gl_FragCoord.xy), 0).r, 0.0, 0.0, 1.0);
            }
            """;
}
