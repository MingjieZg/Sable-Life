#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;

flat out vec3 lightCenter;
flat out vec4 lightColor;
flat out float lightRadius;

void main() {
    gl_Position = vec4(UV0, 0.0, 1.0);
    lightCenter = Position;
    lightColor = Color;
    lightRadius = float(UV2.x) / 1024.0;
}
