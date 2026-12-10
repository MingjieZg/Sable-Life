#version 150

uniform sampler2D SceneDepth;
uniform mat4 InverseProjection;
uniform vec2 InverseViewport;

flat in vec3 lightCenter;
flat in vec4 lightColor;
flat in float lightRadius;
out vec4 fragColor;

void main() {
    vec2 uv = gl_FragCoord.xy * InverseViewport;
    float depth = texture(SceneDepth, uv).r;
    vec4 view = InverseProjection * vec4(vec3(uv, depth) * 2.0 - 1.0, 1.0);
    vec3 surface = view.xyz / view.w;
    vec3 normal = cross(dFdx(surface), dFdy(surface));
    vec3 offset = lightCenter - surface;
    float distanceSquared = dot(offset, offset);
    if (depth >= 1.0 || distanceSquared >= lightRadius * lightRadius) discard;

    float falloff = 1.0 - sqrt(distanceSquared) / lightRadius;
    float direction = dot(normal, offset) * inversesqrt(max(dot(normal, normal) * distanceSquared, 1e-10));
    // This pass has no albedo buffer, so keep its additive contribution close to Veil's diffuse lighting.
    float intensity = 0.4 * lightColor.a * falloff * falloff * max(direction, 0.0);
    fragColor = vec4(lightColor.rgb * intensity, 0.0);
}
