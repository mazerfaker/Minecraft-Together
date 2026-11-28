#version 150
in vec3 Position;
in vec4 Color;
in vec2 UV0;
layout(std140) uniform GuestView { mat4 GuestMvp; };
out vec4 vertexColor;
out vec2 texCoord;
void main() {
    gl_Position = GuestMvp * vec4(Position, 1.0);
    vertexColor = Color;
    texCoord = UV0;
}
