#version 150
uniform sampler2D Sampler0;
in vec4 vertexColor;
in vec2 texCoord;
out vec4 fragColor;
void main() {
    vec4 texel = texture(Sampler0, texCoord) * vertexColor;
    if (texel.a < 0.1) discard;
    fragColor = vec4(texel.rgb, 1.0);
}
