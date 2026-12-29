#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 OutSize;
uniform float TimeSec;
uniform float NightVision;
uniform float NvIntensity;
uniform float TintR;
uniform float TintG;
uniform float TintB;
uniform float Scanline;
uniform float Vignette;
uniform float Grain;
uniform float Chromatic;
uniform float Monochrome;
uniform float Letterbox;

in vec2 texCoord;
out vec4 fragColor;

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

void main() {
    vec2 uv = clamp(texCoord, 0.0, 1.0);

    vec3 col;
    if (Chromatic > 0.001) {
        vec2 shift = vec2((Chromatic * 2.2) / max(1.0, OutSize.x), 0.0);
        float r = texture(DiffuseSampler, clamp(uv + shift, 0.0, 1.0)).r;
        float g = texture(DiffuseSampler, uv).g;
        float b = texture(DiffuseSampler, clamp(uv - shift, 0.0, 1.0)).b;
        col = vec3(r, g, b);
    } else {
        col = texture(DiffuseSampler, uv).rgb;
    }

    float luma = dot(col, vec3(0.299, 0.587, 0.114));
    col = mix(col, vec3(luma), clamp(Monochrome, 0.0, 1.0));

    if (NightVision > 0.5) {
        float gain = 1.6 + NvIntensity * 3.0;
        float lifted = clamp(pow(max(luma, 0.002), 0.55) * gain + 0.06, 0.0, 1.35);
        vec3 nvTint = vec3(0.22, 1.0, 0.36);
        vec3 nvColor = mix(vec3(luma) * nvTint, nvTint * lifted, 0.72);
        col = mix(col, nvColor, clamp(0.45 + 0.50 * NvIntensity, 0.0, 0.96));
    } else {
        col *= vec3(TintR, TintG, TintB);
    }

    if (Scanline > 0.01) {
        float line = sin(uv.y * OutSize.y * 1.45) * 0.5 + 0.5;
        col *= 1.0 - Scanline * 0.22 * (1.0 - line);
    }

    if (Grain > 0.01) {
        float n = hash21(uv * OutSize + vec2(TimeSec * 47.0, TimeSec * 19.0)) - 0.5;
        col += vec3(n * Grain * 0.22);
    }

    if (Vignette > 0.01) {
        vec2 d = (uv - vec2(0.5)) * 1.4142;
        float vig = clamp(1.0 - dot(d, d) * Vignette * 0.72, 0.15, 1.0);
        col *= vig;
    }

    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
