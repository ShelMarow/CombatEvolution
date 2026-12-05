#version 150

uniform sampler2D DiffuseSampler;
uniform sampler2D CaptureSampler;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec4 scene = texture(DiffuseSampler, texCoord);
    vec4 captured = texture(CaptureSampler, texCoord);
    // 捕获时已经应用源透明度，合成时不能再次相乘。
    fragColor = captured + scene * (1.0 - captured.a);
}
