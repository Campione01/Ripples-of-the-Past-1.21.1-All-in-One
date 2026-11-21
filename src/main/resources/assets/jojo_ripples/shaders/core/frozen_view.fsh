#version 150

// The still a frozen player keeps for the whole stop (R773 TS-SUSPEND, D04), in greyscale. UvScale crops the still to the
// screen's shape when the window was resized since it was taken: it is never taken again, so nothing of the stop shows.

uniform sampler2D StillSampler;
uniform vec2 UvScale;

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec2 uv = vec2(0.5) + (texCoord - vec2(0.5)) * UvScale;
    vec3 rgb = texture(StillSampler, uv).rgb;
    float luma = dot(rgb, vec3(0.299, 0.587, 0.114));
    fragColor = vec4(vec3(luma), 1.0);
}
