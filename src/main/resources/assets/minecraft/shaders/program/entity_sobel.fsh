#version 150

// Replaces the vanilla pass (same edge alpha, same sampling). Vanilla writes the colour as the sum of the five
// alpha-weighted samples times 0.2, so a pixel with a single covered neighbour carries a fifth of the entity's colour
// at full edge alpha: the outline of a thin or half-covered silhouette fades to black at its outer pixels. The colour
// here is the alpha-weighted mean of the samples, the entity's own colour wherever any sample is covered.

uniform sampler2D DiffuseSampler;

in vec2 texCoord;
in vec2 oneTexel;

out vec4 fragColor;

void main(){
    vec4 center = texture(DiffuseSampler, texCoord);
    vec4 left = texture(DiffuseSampler, texCoord - vec2(oneTexel.x, 0.0));
    vec4 right = texture(DiffuseSampler, texCoord + vec2(oneTexel.x, 0.0));
    vec4 up = texture(DiffuseSampler, texCoord - vec2(0.0, oneTexel.y));
    vec4 down = texture(DiffuseSampler, texCoord + vec2(0.0, oneTexel.y));
    float leftDiff  = abs(center.a - left.a);
    float rightDiff = abs(center.a - right.a);
    float upDiff    = abs(center.a - up.a);
    float downDiff  = abs(center.a - down.a);
    float total = clamp(leftDiff + rightDiff + upDiff + downDiff, 0.0, 1.0);
    vec3 outColor = center.rgb * center.a + left.rgb * left.a + right.rgb * right.a + up.rgb * up.a + down.rgb * down.a;
    float coverage = center.a + left.a + right.a + up.a + down.a;
    fragColor = vec4(coverage > 0.0 ? outColor / coverage : vec3(0.0), total);
}
