package app.akaread.ui.reader.viewer.webgpu

import ca.mpreg.webgpuviewer.renderer.ImageFilter
import ca.mpreg.webgpuviewer.renderer.ImageFilterWgsl
import java.util.Locale

enum class WebGpuColorizationPreset(
    val prefValue: String,
    val shaderIndex: Int,
) {
    NONE("none", -1),
    PALE_YELLOW_BROWN("pale_yellow_brown", 0),
    BLUE_CARNATION("blue_carnation", 1),
    VIOLET_BROWN("violet_brown", 2),
    ;

    companion object {
        fun fromPreference(value: String?): WebGpuColorizationPreset = entries.find { it.prefValue == value } ?: NONE
    }
}

enum class WebGpuEinkPreset(
    val prefValue: String,
) {
    NONE("none"),
    KALEIDO_3("kaleido_3"),
    GRAYSCALE_DITHER("grayscale_dither"),
    ;

    companion object {
        fun fromPreference(value: String?): WebGpuEinkPreset = entries.find { it.prefValue == value } ?: NONE
    }
}

data class WebGpuShaderSettings(
    val anime4kEnabled: Boolean = false,
    val autoLevelsEnabled: Boolean = false,
    val autoLevelsWhiteThresholdPercent: Int = DEFAULT_AUTO_LEVELS_WHITE_THRESHOLD_PERCENT,
    val autoLevelsStrengthPercent: Int = DEFAULT_AUTO_LEVELS_STRENGTH_PERCENT,
    val colorizationPreset: WebGpuColorizationPreset = WebGpuColorizationPreset.NONE,
    val einkPreset: WebGpuEinkPreset = WebGpuEinkPreset.NONE,
) {
    companion object {
        const val DEFAULT_AUTO_LEVELS_WHITE_THRESHOLD_PERCENT = 92
        const val DEFAULT_AUTO_LEVELS_STRENGTH_PERCENT = 80
    }
}

object WebGpuShaderPack {
    const val LABEL_ANIME4K = "Anime4K 2x Restore"
    const val LABEL_AUTO_LEVELS = "Auto-Levels & White Balance"
    const val LABEL_COLORIZATION = "B&W Gradient Colorization"
    const val LABEL_KALEIDO_EINK = "Kaleido 3 E-Ink & Dither"

    const val ANIME4K_2X_WGSL: String =
        """
//!HOOK MAIN
//!DESC Anime4K Luma & Gradient
//!BIND HOOKED
//!SAVE A4K_GRAD
//!WHEN OUTPUT.w HOOKED.w / 1.15 >
//!HALO 1
//!COMPUTE 8 8

@group(0) @binding(0) var hooked_tex: texture_2d<f32>;
@group(0) @binding(1) var out_tex: texture_storage_2d<rgba16float, write>;

fn luma709(c: vec3<f32>) -> f32 {
    return dot(c, vec3<f32>(0.2126, 0.7152, 0.0722));
}

fn load_luma(coord: vec2<i32>, max_coord: vec2<i32>) -> f32 {
    let clamped = clamp(coord, vec2<i32>(0), max_coord);
    return luma709(textureLoad(hooked_tex, clamped, 0).rgb);
}

@compute @workgroup_size(8, 8)
fn main(@builtin(global_invocation_id) gid: vec3<u32>) {
    let dims = textureDimensions(out_tex);
    if (gid.x >= dims.x || gid.y >= dims.y) {
        return;
    }
    let src_dims = vec2<i32>(textureDimensions(hooked_tex));
    let max_c = src_dims - vec2<i32>(1);
    let p = vec2<i32>(gid.xy);

    let tl = load_luma(p + vec2<i32>(-1, -1), max_c);
    let tc = load_luma(p + vec2<i32>(0, -1), max_c);
    let tr = load_luma(p + vec2<i32>(1, -1), max_c);
    let ml = load_luma(p + vec2<i32>(-1, 0), max_c);
    let mc = load_luma(p, max_c);
    let mr = load_luma(p + vec2<i32>(1, 0), max_c);
    let bl = load_luma(p + vec2<i32>(-1, 1), max_c);
    let bc = load_luma(p + vec2<i32>(0, 1), max_c);
    let br = load_luma(p + vec2<i32>(1, 1), max_c);

    let gx = (tr + 2.0 * mr + br) - (tl + 2.0 * ml + bl);
    let gy = (bl + 2.0 * bc + br) - (tl + 2.0 * tc + tr);
    let grad = sqrt(gx * gx + gy * gy);
    let local_min = min(min(min(tl, tc), min(tr, ml)), min(min(mc, mr), min(min(bl, bc), br)));
    let local_max = max(max(max(tl, tc), max(tr, ml)), max(max(mc, mr), max(max(bl, bc), br)));

    textureStore(out_tex, p, vec4<f32>(mc, grad, local_min, local_max));
}

//!HOOK MAIN
//!DESC Anime4K Line-Art Restore
//!BIND HOOKED
//!BIND A4K_GRAD
//!SAVE A4K_RESTORED
//!WHEN OUTPUT.w HOOKED.w / 1.15 >
//!HALO 1
//!COMPUTE 8 8

@group(0) @binding(0) var hooked_tex: texture_2d<f32>;
@group(0) @binding(1) var grad_tex: texture_2d<f32>;
@group(0) @binding(2) var out_tex: texture_storage_2d<rgba16float, write>;

fn load_rgb(coord: vec2<i32>, max_c: vec2<i32>) -> vec3<f32> {
    return textureLoad(hooked_tex, clamp(coord, vec2<i32>(0), max_c), 0).rgb;
}

@compute @workgroup_size(8, 8)
fn main(@builtin(global_invocation_id) gid: vec3<u32>) {
    let dims = textureDimensions(out_tex);
    if (gid.x >= dims.x || gid.y >= dims.y) {
        return;
    }
    let src_dims = vec2<i32>(textureDimensions(hooked_tex));
    let max_c = src_dims - vec2<i32>(1);
    let p = vec2<i32>(gid.xy);

    let center = textureLoad(hooked_tex, clamp(p, vec2<i32>(0), max_c), 0);
    let g = textureLoad(grad_tex, clamp(p, vec2<i32>(0), max_c), 0);

    let c_l = load_rgb(p + vec2<i32>(-1, 0), max_c);
    let c_r = load_rgb(p + vec2<i32>(1, 0), max_c);
    let c_u = load_rgb(p + vec2<i32>(0, -1), max_c);
    let c_d = load_rgb(p + vec2<i32>(0, 1), max_c);

    let darkest = min(min(c_l, c_r), min(c_u, c_d));
    let avg = 0.25 * (c_l + c_r + c_u + c_d);

    let edge_weight = smoothstep(0.08, 0.35, g.y);
    let line_pull = clamp(edge_weight * 0.28, 0.0, 0.35);
    let restored = mix(center.rgb, min(center.rgb, darkest), line_pull);
    let sharpen = clamp(restored + (restored - avg) * (0.22 * edge_weight), vec3<f32>(0.0), vec3<f32>(1.0));

    textureStore(out_tex, p, vec4<f32>(sharpen, center.a));
}

//!HOOK MAIN
//!DESC Anime4K 2x Edge-Directed Upscale
//!BIND A4K_RESTORED
//!BIND A4K_GRAD
//!WIDTH HOOKED.w 2 *
//!HEIGHT HOOKED.h 2 *
//!WHEN OUTPUT.w HOOKED.w / 1.15 >
//!HALO 4
//!COMPUTE 8 8

@group(0) @binding(0) var restored_tex: texture_2d<f32>;
@group(0) @binding(1) var grad_tex: texture_2d<f32>;
@group(0) @binding(2) var linear_sampler: sampler;
@group(0) @binding(3) var out_tex: texture_storage_2d<rgba16float, write>;

@compute @workgroup_size(8, 8)
fn main(@builtin(global_invocation_id) gid: vec3<u32>) {
    let out_dims = textureDimensions(out_tex);
    if (gid.x >= out_dims.x || gid.y >= out_dims.y) {
        return;
    }
    let src_dims = vec2<f32>(textureDimensions(restored_tex));
    let uv = (vec2<f32>(gid.xy) + vec2<f32>(0.5)) / vec2<f32>(out_dims);
    let px = vec2<f32>(1.0) / max(src_dims, vec2<f32>(1.0));

    let base = textureSampleLevel(restored_tex, linear_sampler, uv, 0.0);
    let n = textureSampleLevel(restored_tex, linear_sampler, uv + vec2<f32>(0.0, -px.y), 0.0).rgb;
    let s = textureSampleLevel(restored_tex, linear_sampler, uv + vec2<f32>(0.0, px.y), 0.0).rgb;
    let w = textureSampleLevel(restored_tex, linear_sampler, uv + vec2<f32>(-px.x, 0.0), 0.0).rgb;
    let e = textureSampleLevel(restored_tex, linear_sampler, uv + vec2<f32>(px.x, 0.0), 0.0).rgb;

    let grad = textureSampleLevel(grad_tex, linear_sampler, uv, 0.0);
    let edge = smoothstep(0.06, 0.30, grad.y);
    let blur = 0.25 * (n + s + w + e);
    let lo = min(min(n, s), min(w, e));
    let hi = max(max(n, s), max(w, e));

    let sharpened = base.rgb + (base.rgb - blur) * (0.45 * edge);
    let clamped = clamp(sharpened, min(base.rgb, lo), max(base.rgb, hi));

    textureStore(out_tex, vec2<i32>(gid.xy), vec4<f32>(clamp(clamped, vec3<f32>(0.0), vec3<f32>(1.0)), base.a));
}
"""

    // ca.mpreg:webgpuviewer:60 omits //!REDUCE, so Auto-Levels builds smoothed tile stats via //!SAVE + //!BIND.
    fun autoLevelsWgsl(
        whiteThresholdPercent: Int = WebGpuShaderSettings.DEFAULT_AUTO_LEVELS_WHITE_THRESHOLD_PERCENT,
        strengthPercent: Int = WebGpuShaderSettings.DEFAULT_AUTO_LEVELS_STRENGTH_PERCENT,
    ): String {
        val whiteThreshold = String.format(Locale.US, "%.2f", whiteThresholdPercent.coerceIn(75, 100) / 100f)
        val strength = String.format(Locale.US, "%.2f", strengthPercent.coerceIn(0, 100) / 100f)
        return """
//!PARAM white_threshold
//!DESC Dewatermark white clip threshold
//!TYPE float
//!MINIMUM 0.75
//!MAXIMUM 1.0
//!DEFAULT $whiteThreshold

//!PARAM strength
//!DESC Auto-levels blend strength
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 1.0
//!DEFAULT $strength

//!HOOK MAIN
//!DESC Auto-Levels Tile Stats
//!BIND HOOKED
//!SAVE AL_STATS
//!WIDTH HOOKED.w 8 /
//!HEIGHT HOOKED.h 8 /
//!HALO 8
//!COMPUTE 8 8

@group(0) @binding(0) var hooked_tex: texture_2d<f32>;
@group(0) @binding(1) var out_tex: texture_storage_2d<rgba16float, write>;

@compute @workgroup_size(8, 8)
fn main(@builtin(global_invocation_id) gid: vec3<u32>) {
    let out_dims = textureDimensions(out_tex);
    if (gid.x >= out_dims.x || gid.y >= out_dims.y) {
        return;
    }
    let src_dims = vec2<i32>(textureDimensions(hooked_tex));
    let max_c = src_dims - vec2<i32>(1);
    let base = vec2<i32>(gid.xy) * 8;

    var min1: f32 = 1.0;
    var min2: f32 = 1.0;
    var max1: f32 = 0.0;
    var max2: f32 = 0.0;
    var sum_bright = vec3<f32>(0.0);
    var bright_count: f32 = 0.0;

    for (var dy: i32 = 0; dy < 8; dy = dy + 1) {
        for (var dx: i32 = 0; dx < 8; dx = dx + 1) {
            let c = textureLoad(hooked_tex, clamp(base + vec2<i32>(dx, dy), vec2<i32>(0), max_c), 0).rgb;
            let lum = dot(c, vec3<f32>(0.2126, 0.7152, 0.0722));
            if (lum < min1) {
                min2 = min1;
                min1 = lum;
            } else if (lum < min2) {
                min2 = lum;
            }
            if (lum > max1) {
                max2 = max1;
                max1 = lum;
            } else if (lum > max2) {
                max2 = lum;
            }
            let chroma = max(c.r, max(c.g, c.b)) - min(c.r, min(c.g, c.b));
            if (lum >= 0.60 && chroma <= 0.22) {
                sum_bright = sum_bright + c;
                bright_count = bright_count + 1.0;
            }
        }
    }

    var r_ratio: f32 = 1.0;
    var g_ratio: f32 = 1.0;
    if (bright_count >= 4.0) {
        let paper = sum_bright / bright_count;
        let ref_b = max(paper.b, 0.05);
        r_ratio = clamp(paper.r / ref_b, 0.90, 1.35);
        g_ratio = clamp(paper.g / ref_b, 0.90, 1.25);
    }

    textureStore(out_tex, vec2<i32>(gid.xy), vec4<f32>(min2, max2, r_ratio, g_ratio));
}

//!HOOK MAIN
//!DESC Auto-Levels Smooth Stats
//!BIND AL_STATS
//!SAVE AL_SMOOTH
//!WIDTH AL_STATS.w
//!HEIGHT AL_STATS.h
//!HALO 4
//!COMPUTE 8 8

@group(0) @binding(0) var stats_tex: texture_2d<f32>;
@group(0) @binding(1) var out_tex: texture_storage_2d<rgba16float, write>;

@compute @workgroup_size(8, 8)
fn main(@builtin(global_invocation_id) gid: vec3<u32>) {
    let dims = textureDimensions(out_tex);
    if (gid.x >= dims.x || gid.y >= dims.y) {
        return;
    }
    let max_c = vec2<i32>(textureDimensions(stats_tex)) - vec2<i32>(1);
    let p = vec2<i32>(gid.xy);

    var acc = vec4<f32>(0.0);
    var count: f32 = 0.0;
    for (var dy: i32 = -2; dy <= 2; dy = dy + 1) {
        for (var dx: i32 = -2; dx <= 2; dx = dx + 1) {
            acc = acc + textureLoad(stats_tex, clamp(p + vec2<i32>(dx, dy), vec2<i32>(0), max_c), 0);
            count = count + 1.0;
        }
    }
    textureStore(out_tex, p, acc / count);
}

//!HOOK MAIN
//!DESC Auto-Levels Stretch & Dewatermark
//!BIND HOOKED
//!BIND AL_SMOOTH
//!HALO 24
//!COMPUTE 8 8

override white_threshold: f32 = $whiteThreshold;
override strength: f32 = $strength;

@group(0) @binding(0) var hooked_tex: texture_2d<f32>;
@group(0) @binding(1) var smooth_stats: texture_2d<f32>;
@group(0) @binding(2) var linear_sampler: sampler;
@group(0) @binding(3) var out_tex: texture_storage_2d<rgba16float, write>;

@compute @workgroup_size(8, 8)
fn main(@builtin(global_invocation_id) gid: vec3<u32>) {
    let dims = textureDimensions(out_tex);
    if (gid.x >= dims.x || gid.y >= dims.y) {
        return;
    }
    let p = vec2<i32>(gid.xy);
    let src = textureLoad(hooked_tex, p, 0);
    let uv = (vec2<f32>(gid.xy) + vec2<f32>(0.5)) / vec2<f32>(dims);
    let stats = textureSampleLevel(smooth_stats, linear_sampler, uv, 0.0);

    let neutral_paper = vec3<f32>(src.r / max(stats.z, 0.90), src.g / max(stats.w, 0.90), src.b);
    let paper_chroma = max(src.r, max(src.g, src.b)) - min(src.r, min(src.g, src.b));
    let wb_weight = 1.0 - smoothstep(0.16, 0.32, paper_chroma);
    let balanced = clamp(mix(src.rgb, neutral_paper, wb_weight * 0.75), vec3<f32>(0.0), vec3<f32>(1.0));

    let black_pt = min(stats.x, 0.25);
    let white_pt = max(stats.y, 0.72);
    let span = max(white_pt - black_pt, 0.35);
    let stretched = clamp((balanced - vec3<f32>(black_pt)) / span, vec3<f32>(0.0), vec3<f32>(1.0));

    let lum = dot(stretched, vec3<f32>(0.2126, 0.7152, 0.0722));
    let dewatermark_w = smoothstep(white_threshold - 0.04, white_threshold, lum) * wb_weight;
    let cleaned = mix(stretched, vec3<f32>(1.0), dewatermark_w);

    let final_rgb = mix(src.rgb, cleaned, clamp(strength, 0.0, 1.0));
    textureStore(out_tex, p, vec4<f32>(final_rgb, src.a));
}
"""
    }

    val AUTO_LEVELS_WGSL: String = autoLevelsWgsl()

    fun colorizationWgsl(
        preset: WebGpuColorizationPreset = WebGpuColorizationPreset.PALE_YELLOW_BROWN,
        strength: Float = 0.85f,
    ): String {
        require(preset != WebGpuColorizationPreset.NONE) { "Cannot generate colorization WGSL for NONE preset" }
        val strengthText = String.format(Locale.US, "%.2f", strength.coerceIn(0f, 1f))
        return """
//!PARAM preset
//!DESC Gradient-map palette preset
//!TYPE enum
//!OPTIONS pale_yellow_brown blue_carnation violet_brown
//!DEFAULT ${preset.prefValue}

//!PARAM strength
//!DESC Colorization blend strength
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 1.0
//!DEFAULT $strengthText

//!HOOK MAIN
//!DESC Colorization Chroma Probe
//!BIND HOOKED
//!SAVE CHROMA_GRID
//!WIDTH HOOKED.w 16 /
//!HEIGHT HOOKED.h 16 /
//!HALO 16
//!COMPUTE 8 8

@group(0) @binding(0) var hooked_tex: texture_2d<f32>;
@group(0) @binding(1) var out_tex: texture_storage_2d<rgba16float, write>;

@compute @workgroup_size(8, 8)
fn main(@builtin(global_invocation_id) gid: vec3<u32>) {
    let out_dims = textureDimensions(out_tex);
    if (gid.x >= out_dims.x || gid.y >= out_dims.y) {
        return;
    }
    let src_dims = vec2<i32>(textureDimensions(hooked_tex));
    let max_c = src_dims - vec2<i32>(1);
    let base = vec2<i32>(gid.xy) * 16;

    var sum_chroma: f32 = 0.0;
    var max_chroma: f32 = 0.0;
    var samples: f32 = 0.0;
    for (var dy: i32 = 0; dy < 16; dy = dy + 2) {
        for (var dx: i32 = 0; dx < 16; dx = dx + 2) {
            let c = textureLoad(hooked_tex, clamp(base + vec2<i32>(dx, dy), vec2<i32>(0), max_c), 0).rgb;
            let ch = max(c.r, max(c.g, c.b)) - min(c.r, min(c.g, c.b));
            sum_chroma = sum_chroma + ch;
            max_chroma = max(max_chroma, ch);
            samples = samples + 1.0;
        }
    }
    textureStore(out_tex, vec2<i32>(gid.xy), vec4<f32>(sum_chroma / samples, max_chroma, 0.0, 1.0));
}

//!HOOK MAIN
//!DESC B&W Multi-Stop Gradient Map
//!BIND HOOKED
//!BIND CHROMA_GRID
//!HALO 0
//!COMPUTE 8 8

override preset: u32 = ${preset.shaderIndex}u;
override strength: f32 = $strengthText;

@group(0) @binding(0) var hooked_tex: texture_2d<f32>;
@group(0) @binding(1) var chroma_tex: texture_2d<f32>;
@group(0) @binding(2) var linear_sampler: sampler;
@group(0) @binding(3) var out_tex: texture_storage_2d<rgba16float, write>;

fn gradient_map(lum: f32, p: u32) -> vec3<f32> {
    var c0 = vec3<f32>(0.14, 0.08, 0.05);
    var c1 = vec3<f32>(0.48, 0.30, 0.18);
    var c2 = vec3<f32>(0.84, 0.72, 0.52);
    var c3 = vec3<f32>(0.98, 0.95, 0.86);

    if (p == 1u) {
        c0 = vec3<f32>(0.07, 0.10, 0.22);
        c1 = vec3<f32>(0.26, 0.38, 0.62);
        c2 = vec3<f32>(0.86, 0.56, 0.64);
        c3 = vec3<f32>(0.99, 0.95, 0.96);
    } else if (p == 2u) {
        c0 = vec3<f32>(0.13, 0.07, 0.18);
        c1 = vec3<f32>(0.44, 0.28, 0.52);
        c2 = vec3<f32>(0.76, 0.56, 0.46);
        c3 = vec3<f32>(0.97, 0.94, 0.90);
    }

    let t = clamp(lum, 0.0, 1.0);
    if (t < 0.3333) {
        return mix(c0, c1, t * 3.0);
    } else if (t < 0.6667) {
        return mix(c1, c2, (t - 0.3333) * 3.0);
    }
    return mix(c2, c3, (t - 0.6667) * 3.0);
}

@compute @workgroup_size(8, 8)
fn main(@builtin(global_invocation_id) gid: vec3<u32>) {
    let dims = textureDimensions(out_tex);
    if (gid.x >= dims.x || gid.y >= dims.y) {
        return;
    }
    let p = vec2<i32>(gid.xy);
    let src = textureLoad(hooked_tex, p, 0);
    let uv = (vec2<f32>(gid.xy) + vec2<f32>(0.5)) / vec2<f32>(dims);

    let local_ch = textureSampleLevel(chroma_tex, linear_sampler, uv, 0.0).x;
    let center_ch = textureSampleLevel(chroma_tex, linear_sampler, vec2<f32>(0.5, 0.5), 0.0).x;
    let tl_ch = textureSampleLevel(chroma_tex, linear_sampler, vec2<f32>(0.25, 0.25), 0.0).x;
    let br_ch = textureSampleLevel(chroma_tex, linear_sampler, vec2<f32>(0.75, 0.75), 0.0).x;
    let page_chroma = max(local_ch, (center_ch + tl_ch + br_ch) / 3.0);
    let pixel_chroma = max(src.r, max(src.g, src.b)) - min(src.r, min(src.g, src.b));

    let bw_mask = (1.0 - smoothstep(0.05, 0.13, page_chroma)) * (1.0 - smoothstep(0.08, 0.18, pixel_chroma));
    let lum = dot(src.rgb, vec3<f32>(0.2126, 0.7152, 0.0722));
    let tinted = gradient_map(lum, preset);

    let out_rgb = mix(src.rgb, tinted, clamp(strength, 0.0, 1.0) * bw_mask);
    textureStore(out_tex, p, vec4<f32>(out_rgb, src.a));
}
"""
    }

    val COLORIZATION_WGSL: String = colorizationWgsl()

    fun kaleidoEinkWgsl(preset: WebGpuEinkPreset = WebGpuEinkPreset.KALEIDO_3): String {
        require(preset != WebGpuEinkPreset.NONE) { "Cannot generate e-ink WGSL for NONE preset" }
        val (gamma, saturation, shadowLift) =
            when (preset) {
                WebGpuEinkPreset.KALEIDO_3 -> Triple("1.65", "1.45", "0.06")
                WebGpuEinkPreset.GRAYSCALE_DITHER -> Triple("1.35", "0.00", "0.04")
                WebGpuEinkPreset.NONE -> Triple("1.65", "1.45", "0.06")
            }
        return """
//!PARAM gamma
//!DESC E-Ink gamma lift
//!TYPE float
//!MINIMUM 1.0
//!MAXIMUM 2.4
//!DEFAULT $gamma

//!PARAM saturation
//!DESC Rec.601 saturation multiplier
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 2.0
//!DEFAULT $saturation

//!PARAM shadow_lift
//!DESC Shadow floor lift
//!TYPE float
//!MINIMUM 0.0
//!MAXIMUM 0.15
//!DEFAULT $shadowLift

//!PARAM dither_levels
//!DESC Ordered Bayer quantization levels
//!TYPE float
//!MINIMUM 2.0
//!MAXIMUM 16.0
//!DEFAULT 16.0

//!HOOK MAIN
//!DESC Kaleido 3 Color E-Ink & Bayer Dither
//!BIND HOOKED
//!HALO 0
//!COMPUTE 8 8

override gamma: f32 = $gamma;
override saturation: f32 = $saturation;
override shadow_lift: f32 = $shadowLift;
override dither_levels: f32 = 16.0;

@group(0) @binding(0) var hooked_tex: texture_2d<f32>;
@group(0) @binding(1) var out_tex: texture_storage_2d<rgba8unorm, write>;

fn bayer4x4(x: u32, y: u32) -> f32 {
    let idx = ((y & 3u) << 2u) | (x & 3u);
    let table = array<f32, 16>(
        0.0,  8.0,  2.0, 10.0,
        12.0, 4.0, 14.0,  6.0,
        3.0, 11.0,  1.0,  9.0,
        15.0, 7.0, 13.0,  5.0,
    );
    return (table[idx] + 0.5) / 16.0 - 0.5;
}

@compute @workgroup_size(8, 8)
fn main(@builtin(global_invocation_id) gid: vec3<u32>) {
    let dims = textureDimensions(out_tex);
    if (gid.x >= dims.x || gid.y >= dims.y) {
        return;
    }
    let p = vec2<i32>(gid.xy);
    let src = textureLoad(hooked_tex, p, 0);

    var rgb = clamp(src.rgb, vec3<f32>(0.0), vec3<f32>(1.0));
    rgb = rgb + vec3<f32>(shadow_lift) * (vec3<f32>(1.0) - rgb);
    rgb = pow(max(rgb, vec3<f32>(0.0)), vec3<f32>(1.0 / max(gamma, 0.01)));

    let luma601 = dot(rgb, vec3<f32>(0.299, 0.587, 0.114));
    rgb = clamp(mix(vec3<f32>(luma601), rgb, saturation), vec3<f32>(0.0), vec3<f32>(1.0));

    let steps = max(dither_levels - 1.0, 1.0);
    let dither = bayer4x4(gid.x, gid.y) / steps;
    let quantized = clamp(floor((rgb + vec3<f32>(dither)) * steps + vec3<f32>(0.5)) / steps, vec3<f32>(0.0), vec3<f32>(1.0));

    textureStore(out_tex, p, vec4<f32>(quantized, src.a));
}
"""
    }

    val KALEIDO_EINK_WGSL: String = kaleidoEinkWgsl()

    fun createAnime4kFilter(): ImageFilterWgsl = ImageFilterWgsl(ANIME4K_2X_WGSL, LABEL_ANIME4K)

    fun createAutoLevelsFilter(
        whiteThresholdPercent: Int = WebGpuShaderSettings.DEFAULT_AUTO_LEVELS_WHITE_THRESHOLD_PERCENT,
        strengthPercent: Int = WebGpuShaderSettings.DEFAULT_AUTO_LEVELS_STRENGTH_PERCENT,
    ): ImageFilterWgsl =
        ImageFilterWgsl(
            autoLevelsWgsl(
                whiteThresholdPercent = whiteThresholdPercent,
                strengthPercent = strengthPercent,
            ),
            LABEL_AUTO_LEVELS,
        )

    fun createColorizationFilter(
        preset: WebGpuColorizationPreset,
        strength: Float = 0.85f,
    ): ImageFilterWgsl =
        ImageFilterWgsl(
            colorizationWgsl(preset = preset, strength = strength),
            LABEL_COLORIZATION,
        )

    fun createKaleidoEinkFilter(preset: WebGpuEinkPreset): ImageFilterWgsl =
        ImageFilterWgsl(
            kaleidoEinkWgsl(preset = preset),
            LABEL_KALEIDO_EINK,
        )
}

fun buildWebGpuImageFilters(settings: WebGpuShaderSettings): List<ImageFilter> =
    buildList {
        if (settings.autoLevelsEnabled) {
            add(
                WebGpuShaderPack.createAutoLevelsFilter(
                    whiteThresholdPercent = settings.autoLevelsWhiteThresholdPercent,
                    strengthPercent = settings.autoLevelsStrengthPercent,
                ),
            )
        }
        if (settings.anime4kEnabled) {
            add(WebGpuShaderPack.createAnime4kFilter())
        }
        if (settings.colorizationPreset != WebGpuColorizationPreset.NONE) {
            add(WebGpuShaderPack.createColorizationFilter(settings.colorizationPreset))
        }
        if (settings.einkPreset != WebGpuEinkPreset.NONE) {
            add(WebGpuShaderPack.createKaleidoEinkFilter(settings.einkPreset))
        }
    }
