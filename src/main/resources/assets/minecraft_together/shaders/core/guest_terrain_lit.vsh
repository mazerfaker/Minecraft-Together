#version 150
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;
uniform sampler2D Sampler2;
layout(std140) uniform GuestView { mat4 GuestMvp; };
out vec4 vertexColor;
out vec2 texCoord;
void main() {
    gl_Position = GuestMvp * vec4(Position, 1.0);
    vec3 light = texelFetch(Sampler2, clamp(UV2 / 16, ivec2(0), ivec2(15)), 0).rgb;
    vertexColor = vec4(Color.rgb * light, Color.a);
    texCoord = UV0;
}
