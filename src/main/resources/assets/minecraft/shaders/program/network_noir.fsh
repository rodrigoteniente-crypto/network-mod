#version 150

uniform sampler2D DiffuseSampler;
uniform float Amount;
in vec2 texCoord;
out vec4 fragColor;

// black and white with more contrast; only what is clearly red keeps its red
void main() {
    vec4 c = texture(DiffuseSampler, texCoord);
    float l = dot(c.rgb, vec3(0.3, 0.59, 0.11));
    float g = clamp((l - 0.5) * 1.25 + 0.5, 0.0, 1.0);
    float red = clamp((c.r - max(c.g, c.b)) * 3.0 - 0.15, 0.0, 1.0);
    vec3 o = mix(vec3(g), vec3(max(g, c.r), g * 0.12, g * 0.2), red);
    fragColor = vec4(mix(c.rgb, o, Amount), 1.0);
}
