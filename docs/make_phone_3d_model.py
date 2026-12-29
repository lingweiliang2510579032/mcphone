#!/usr/bin/env python3
"""
Procedural generator for the de-branded flagship gaming phone 3D item models,
2x supersampled item textures, and 20x20 app icons.

Outputs all assets directly into shared/src/main/resources/assets/mcphone/
and renders 4 Z-buffered 3D QA views to %TEMP%/mcphone_model_preview/.
"""

from __future__ import annotations

import json
import math
import pathlib
import tempfile
from typing import Dict, List, Tuple

from PIL import Image, ImageDraw, ImageFilter

REPO_ROOT = pathlib.Path(__file__).resolve().parent.parent
RES_ROOT = REPO_ROOT / "shared" / "src" / "main" / "resources" / "assets" / "mcphone"
MODELS_DIR = RES_ROOT / "models" / "item"
TEX_ITEM_DIR = RES_ROOT / "textures" / "item"
TEX_APP_DIR = RES_ROOT / "textures" / "app"

MIN_BOUND = -16.0
MAX_BOUND = 32.0
SUPPORTED_ANGLES = (-45.0, -22.5, 0.0, 22.5, 45.0)

# Normalized [0..16] tiles in 512x512 phone_chassis.png
UV_TITANIUM = (0.25, 0.25, 1.75, 1.75)
UV_TITANIUM_DARK = (2.25, 0.25, 3.75, 1.75)
UV_POLISHED_EDGE = (4.25, 0.25, 5.75, 1.75)
UV_TRIGGER_PAD = (6.25, 0.25, 7.75, 1.75)
UV_RED_SWITCH = (8.25, 0.25, 9.75, 1.75)
UV_VENT_DARK = (10.25, 0.25, 11.75, 1.75)
UV_CAMERA_RING = (12.25, 0.25, 13.75, 1.75)
UV_LENS_OPTIC = (0.25, 2.25, 1.75, 3.75)
UV_LENS_GLINT = (2.25, 2.25, 3.75, 3.75)
UV_LED_FLASH = (4.25, 2.25, 5.75, 3.75)
UV_RGB_ACCENT = (6.25, 2.25, 7.75, 3.75)
UV_FAN_BLADE = (8.25, 2.25, 9.75, 3.75)
UV_FAN_HUB = (10.25, 2.25, 11.75, 3.75)
UV_USB_PORT = (12.25, 2.25, 13.75, 3.75)
UV_BEZEL_BLACK = (0.25, 4.25, 1.75, 5.75)
UV_FAN_GLOW_OFF = (2.25, 4.25, 3.75, 5.75)
UV_FAN_GLOW_ON = (4.25, 4.25, 5.75, 5.75)
UV_SWITCH_ACCENT = (6.25, 4.25, 7.75, 5.75)
UV_CORAL_ON = (8.25, 4.25, 9.75, 5.75)
UV_CORAL_OFF = (10.25, 4.25, 11.75, 5.75)


def clamp_int(v: int, lo: int, hi: int) -> int:
    return max(lo, min(hi, v))


def r4(v: float) -> float:
    return round(v, 4)


def uv_rect(uv: Tuple[float, float, float, float]) -> List[float]:
    return [r4(uv[0]), r4(uv[1]), r4(uv[2]), r4(uv[3])]


def make_box(
    name: str,
    x0: float,
    y0: float,
    z0: float,
    x1: float,
    y1: float,
    z1: float,
    tex: str,
    uv_all: Tuple[float, float, float, float],
    face_uvs: Dict[str, Tuple[float, float, float, float]] | None = None,
    rotation: Dict | None = None,
    shade: bool = True,
) -> Dict:
    for val in (x0, y0, z0, x1, y1, z1):
        assert MIN_BOUND <= val <= MAX_BOUND, f"Coordinate out of bounds in {name}: {val}"
    assert x0 < x1 and y0 < y1 and z0 < z1, f"Degenerate box {name}: {(x0, y0, z0)} -> {(x1, y1, z1)}"

    faces = {}
    for d in ("north", "east", "south", "west", "up", "down"):
        fuv = face_uvs.get(d, uv_all) if face_uvs else uv_all
        faces[d] = {"uv": uv_rect(fuv), "texture": tex}
    elem: Dict = {
        "name": name,
        "from": [r4(x0), r4(y0), r4(z0)],
        "to": [r4(x1), r4(y1), r4(z1)],
        "shade": shade,
        "faces": faces,
    }
    if rotation is not None:
        assert rotation["angle"] in SUPPORTED_ANGLES, f"Bad angle {rotation['angle']}"
        elem["rotation"] = rotation
    return elem


def add_rounded_slab(
    out: List[Dict],
    prefix: str,
    x0: float,
    x1: float,
    y0: float,
    y1: float,
    z0: float,
    z1: float,
    corner_r: float,
    tex: str,
    uv_edge: Tuple[float, float, float, float],
    planar_uv_face: str | None = None,
    shade: bool = True,
) -> None:
    """
    Construct a 5-slice vertical rounded slab with proportional [0..16] planar UVs on north or south.
    """
    r = corner_r
    c1_h = r * 0.48
    c2_h = r - c1_h
    inset_shoulder = r * 0.22
    inset_end = r * 0.56

    slices = [
        ("end_bot", x0 + inset_end, x1 - inset_end, y0, y0 + c2_h),
        ("shl_bot", x0 + inset_shoulder, x1 - inset_shoulder, y0 + c2_h, y0 + r),
        ("center", x0, x1, y0 + r, y1 - r),
        ("shl_top", x0 + inset_shoulder, x1 - inset_shoulder, y1 - r, y1 - c2_h),
        ("end_top", x0 + inset_end, x1 - inset_end, y1 - c2_h, y1),
    ]

    full_w = max(1e-4, x1 - x0)
    full_h = max(1e-4, y1 - y0)

    for suffix, sx0, sx1, sy0, sy1 in slices:
        if sx1 <= sx0 or sy1 <= sy0:
            continue
        fuvs = None
        if planar_uv_face is not None:
            u_norm0 = ((sx0 - x0) / full_w) * 16.0
            u_norm1 = ((sx1 - x0) / full_w) * 16.0
            v0 = ((y1 - sy1) / full_h) * 16.0
            v1 = ((y1 - sy0) / full_h) * 16.0
            if planar_uv_face == "north":
                # Looking at north (-Z) toward +Z: +X is left (smaller U), -X is right (larger U)
                fuvs = {"north": (16.0 - u_norm1, v0, 16.0 - u_norm0, v1)}
            else:
                fuvs = {planar_uv_face: (u_norm0, v0, u_norm1, v1)}
        out.append(
            make_box(f"{prefix}_{suffix}", sx0, sy0, z0, sx1, sy1, z1, tex, uv_edge, fuvs, shade=shade)
        )


def add_hollow_ring(
    out: List[Dict],
    name: str,
    cx: float,
    cy: float,
    outer_r: float,
    thickness: float,
    z0: float,
    z1: float,
    tex: str,
    uv: Tuple[float, float, float, float],
    shade: bool = True,
) -> None:
    """Four-bar hollow square/chamfer bezel so interior recessed optics/blades stay cleanly visible."""
    t = thickness
    inner = max(0.05, outer_r - t)
    # Top, bottom full span; left, right fill between
    out.append(make_box(f"{name}_t", cx - outer_r, cy + inner, z0, cx + outer_r, cy + outer_r, z1, tex, uv, shade=shade))
    out.append(make_box(f"{name}_b", cx - outer_r, cy - outer_r, z0, cx + outer_r, cy - inner, z1, tex, uv, shade=shade))
    out.append(make_box(f"{name}_l", cx - outer_r, cy - inner, z0, cx - inner, cy + inner, z1, tex, uv, shade=shade))
    out.append(make_box(f"{name}_r", cx + inner, cy - inner, z0, cx + outer_r, cy + inner, z1, tex, uv, shade=shade))


def build_phone_elements(screen_on: bool) -> List[Dict]:
    el: List[Dict] = []

    back_tex = "#back"
    scr_tex = "#screen"
    chassis_tex = "#chassis"
    fan_glow_uv = UV_FAN_GLOW_ON if screen_on else UV_FAN_GLOW_OFF
    coral_glow_uv = UV_CORAL_ON if screen_on else UV_CORAL_OFF

    # 1. Titanium Mid-Frame (X: 4.20..11.80, Y: 0.20..15.80, Z: 7.64..8.36)
    add_rounded_slab(
        el, "chassis_core", 4.20, 11.80, 0.20, 15.80, 7.64, 8.36,
        corner_r=0.56, tex=chassis_tex, uv_edge=UV_TITANIUM
    )

    # 2.5D Micro-Curved Chamfer Rims (clean 0.045 Z separation)
    add_rounded_slab(
        el, "rim_front", 4.24, 11.76, 0.24, 15.76, 8.36, 8.405,
        corner_r=0.52, tex=chassis_tex, uv_edge=UV_POLISHED_EDGE
    )
    add_rounded_slab(
        el, "rim_rear", 4.24, 11.76, 0.24, 15.76, 7.595, 7.64,
        corner_r=0.52, tex=chassis_tex, uv_edge=UV_POLISHED_EDGE
    )

    # 2. Front True-Fullscreen Glass Bezel + Display Panel (zero notch!)
    add_rounded_slab(
        el, "front_bezel", 4.30, 11.70, 0.30, 15.70, 8.405, 8.45,
        corner_r=0.45, tex=chassis_tex, uv_edge=UV_BEZEL_BLACK, shade=False
    )
    add_rounded_slab(
        el, "front_screen", 4.42, 11.58, 0.44, 15.56, 8.45, 8.495,
        corner_r=0.33, tex=scr_tex, uv_edge=UV_BEZEL_BLACK,
        planar_uv_face="south", shade=False
    )
    el.append(make_box(
        "earpiece_slit", 7.35, 15.59, 8.455, 8.65, 15.65, 8.50,
        chassis_tex, UV_VENT_DARK
    ))

    # 3. Rear Flat Transparent Armored Backplate (Z: 7.55..7.595)
    add_rounded_slab(
        el, "rear_backplate", 4.30, 11.70, 0.30, 15.70, 7.55, 7.595,
        corner_r=0.45, tex=back_tex, uv_edge=UV_TITANIUM_DARK,
        planar_uv_face="north", shade=not screen_on
    )

    # 4. Rear Flush Dual-Camera Bay (located on +X half -> appears Top-Left when looking at back!)
    for tag, cy in (("cam1", 14.32), ("cam2", 12.60)):
        cx = 10.28
        # Flush anodized titanium outer ring + dark bezel ring + recessed optic well + glint
        add_hollow_ring(el, f"{tag}_outer", cx, cy, 0.66, 0.14, 7.505, 7.55, chassis_tex, UV_CAMERA_RING)
        add_hollow_ring(el, f"{tag}_inner", cx, cy, 0.52, 0.12, 7.495, 7.535, chassis_tex, UV_TITANIUM_DARK)
        el.append(make_box(f"{tag}_optic", cx - 0.40, cy - 0.40, 7.50, cx + 0.40, cy + 0.40, 7.545, chassis_tex, UV_LENS_OPTIC))
        el.append(make_box(f"{tag}_glint", cx - 0.18, cy + 0.08, 7.488, cx + 0.06, cy + 0.28, 7.502, chassis_tex, UV_LENS_GLINT, shade=False))

    # Auxiliary Macro/Spectral Micro-Sensor + Dual-Tone Flash Bar beside main cameras
    add_hollow_ring(el, "cam3_ring", 9.02, 14.32, 0.32, 0.09, 7.51, 7.55, chassis_tex, UV_CAMERA_RING)
    el.append(make_box("cam3_lens", 9.02 - 0.23, 14.32 - 0.23, 7.505, 9.02 + 0.23, 14.32 + 0.23, 7.545, chassis_tex, UV_LENS_OPTIC))
    add_hollow_ring(el, "flash_rim", 9.02, 12.92, 0.24, 0.07, 7.51, 7.55, chassis_tex, UV_TITANIUM_DARK)
    el.append(make_box("flash_led", 9.02 - 0.17, 12.92 - 0.26, 7.50, 9.02 + 0.17, 12.92 + 0.26, 7.54, chassis_tex, UV_LED_FLASH, shade=False))

    # 5. Centrifugal Cooling Turbine Window (Top-Right of back view, aligned beside left air vents at X=4.2!)
    fan_cx, fan_cy = 6.28, 13.38
    add_hollow_ring(el, "fan_shroud_outer", fan_cx, fan_cy, 1.24, 0.18, 7.505, 7.55, chassis_tex, UV_TITANIUM_DARK)
    add_hollow_ring(el, "fan_glow_ring", fan_cx, fan_cy, 1.06, 0.12, 7.495, 7.535, chassis_tex, fan_glow_uv, shade=not screen_on)
    # Recessed fan chamber floor (well behind blades!)
    el.append(make_box("fan_chamber", fan_cx - 0.94, fan_cy - 0.94, 7.51, fan_cx + 0.94, fan_cy + 0.94, 7.548, chassis_tex, UV_VENT_DARK))

    # Multi-blade centrifugal rotor inside hollow shroud
    for idx, angle in enumerate((-45.0, -22.5, 0.0, 22.5, 45.0)):
        el.append(make_box(
            f"fan_blade_h_{idx}",
            fan_cx - 0.84, fan_cy - 0.07, 7.475,
            fan_cx + 0.84, fan_cy + 0.07, 7.505,
            chassis_tex, UV_FAN_BLADE,
            rotation={"origin": [r4(fan_cx), r4(fan_cy), 7.49], "axis": "z", "angle": angle},
        ))
    for idx, angle in enumerate((-22.5, 22.5)):
        el.append(make_box(
            f"fan_blade_v_{idx}",
            fan_cx - 0.07, fan_cy - 0.84, 7.472,
            fan_cx + 0.07, fan_cy + 0.84, 7.502,
            chassis_tex, UV_FAN_BLADE,
            rotation={"origin": [r4(fan_cx), r4(fan_cy), 7.487], "axis": "z", "angle": angle},
        ))
    el.append(make_box("fan_hub_ring", fan_cx - 0.28, fan_cy - 0.28, 7.458, fan_cx + 0.28, fan_cy + 0.28, 7.478, chassis_tex, UV_FAN_HUB))
    el.append(make_box("fan_hub_led", fan_cx - 0.12, fan_cy - 0.12, 7.448, fan_cx + 0.12, fan_cy + 0.12, 7.460, chassis_tex, fan_glow_uv, shade=not screen_on))

    # 6. Dual-Ring RGB Liquid Cooling Loop & Thermal Armor Bridge (Lower Back Center)
    lc_cx, lc_cy = 8.00, 6.20
    # Sleek titanium bridge + micro cooling conduit accents aligned flush with backplate dual-ring glow
    el.append(make_box("lc_bridge_v", lc_cx - 0.20, lc_cy - 0.86, 7.515, lc_cx + 0.20, lc_cy + 0.86, 7.548, chassis_tex, UV_POLISHED_EDGE))
    el.append(make_box("lc_bridge_h", lc_cx - 0.86, lc_cy - 0.20, 7.515, lc_cx + 0.86, lc_cy + 0.20, 7.548, chassis_tex, UV_TITANIUM_DARK))
    el.append(make_box("lc_diag_a", lc_cx - 1.12, lc_cy - 0.08, 7.518, lc_cx + 1.12, lc_cy + 0.08, 7.548, chassis_tex, UV_TITANIUM_DARK, rotation={"origin": [lc_cx, lc_cy, 7.533], "axis": "z", "angle": 45.0}))
    el.append(make_box("lc_diag_b", lc_cx - 1.12, lc_cy - 0.08, 7.518, lc_cx + 1.12, lc_cy + 0.08, 7.548, chassis_tex, UV_TITANIUM_DARK, rotation={"origin": [lc_cx, lc_cy, 7.533], "axis": "z", "angle": -45.0}))
    el.append(make_box("lc_core_hub", lc_cx - 0.34, lc_cy - 0.34, 7.508, lc_cx + 0.34, lc_cy + 0.34, 7.548, chassis_tex, UV_CAMERA_RING))
    el.append(make_box("lc_core_dot", lc_cx - 0.14, lc_cy - 0.14, 7.498, lc_cx + 0.14, lc_cy + 0.14, 7.515, chassis_tex, fan_glow_uv, shade=not screen_on))

    # Exposed armored heatpipe spine & dual rails
    el.append(make_box("spine_conduit", 7.90, 8.15, 7.512, 8.10, 11.45, 7.548, chassis_tex, fan_glow_uv, shade=not screen_on))
    el.append(make_box("heatpipe_l", 5.20, 8.40, 7.518, 5.42, 11.15, 7.548, chassis_tex, UV_POLISHED_EDGE))
    el.append(make_box("heatpipe_r", 10.58, 8.40, 7.518, 10.80, 11.15, 7.548, chassis_tex, UV_POLISHED_EDGE))

    # 7. Right Edge Gaming Controls (+X Side)
    el.append(make_box("shoulder_r1_rim", 11.79, 12.52, 7.68, 11.83, 14.38, 8.32, chassis_tex, UV_TITANIUM_DARK))
    el.append(make_box("shoulder_r1_pad", 11.83, 12.60, 7.72, 11.89, 14.30, 8.28, chassis_tex, UV_TRIGGER_PAD))

    # Signature tactile crimson competitive slider switch
    el.append(make_box("comp_switch_rim", 11.79, 10.55, 7.76, 11.84, 11.65, 8.24, chassis_tex, UV_TITANIUM_DARK))
    el.append(make_box("comp_switch_slider", 11.84, 10.70, 7.82, 11.98, 11.50, 8.18, chassis_tex, UV_RED_SWITCH))
    el.append(make_box("comp_switch_ridge", 11.98, 10.88, 7.88, 12.04, 11.32, 8.12, chassis_tex, UV_SWITCH_ACCENT))

    # Power button & volume rocker
    el.append(make_box("power_gasket", 11.79, 9.00, 7.82, 11.84, 10.02, 8.18, chassis_tex, UV_VENT_DARK))
    el.append(make_box("power_key", 11.84, 9.06, 7.86, 11.94, 9.96, 8.14, chassis_tex, UV_POLISHED_EDGE))
    el.append(make_box("volume_gasket", 11.79, 6.80, 7.82, 11.84, 8.45, 8.18, chassis_tex, UV_VENT_DARK))
    el.append(make_box("volume_key", 11.84, 6.86, 7.86, 11.94, 8.39, 8.14, chassis_tex, UV_POLISHED_EDGE))

    el.append(make_box("shoulder_r2_rim", 11.79, 1.82, 7.68, 11.83, 3.68, 8.32, chassis_tex, UV_TITANIUM_DARK))
    el.append(make_box("shoulder_r2_pad", 11.83, 1.90, 7.72, 11.89, 3.60, 8.28, chassis_tex, UV_TRIGGER_PAD))

    # 8. Left Edge Air Intake/Exhaust Vents (-X Side) & Antenna Slits
    for tag, vy in (("upper", 12.60), ("lower", 3.40)):
        el.append(make_box(f"vent_{tag}_collar", 4.15, vy, 7.70, 4.20, vy + 1.40, 8.30, chassis_tex, UV_TITANIUM_DARK))
        el.append(make_box(f"vent_{tag}_cavity", 4.11, vy + 0.12, 7.76, 4.15, vy + 1.28, 8.24, chassis_tex, UV_VENT_DARK))
        for fin_i in range(3):
            fy = vy + 0.24 + fin_i * 0.36
            el.append(make_box(f"vent_{tag}_fin_{fin_i}", 4.08, fy, 7.80, 4.12, fy + 0.12, 8.20, chassis_tex, UV_POLISHED_EDGE))

    for side_tag, ax0, ax1 in (("l", 4.17, 4.22), ("r", 11.78, 11.83)):
        el.append(make_box(f"ant_bot_{side_tag}", ax0, 1.35, 7.68, ax1, 1.44, 8.32, chassis_tex, UV_VENT_DARK))
        el.append(make_box(f"ant_top_{side_tag}", ax0, 14.56, 7.68, ax1, 14.65, 8.32, chassis_tex, UV_VENT_DARK))

    # 9. Bottom Edge USB-C Cavity & Stereo Speaker Grilles
    el.append(make_box("usbc_rim", 7.42, 0.15, 7.82, 8.58, 0.20, 8.18, chassis_tex, UV_TITANIUM_DARK))
    el.append(make_box("usbc_cavity", 7.52, 0.12, 7.88, 8.48, 0.155, 8.12, chassis_tex, UV_USB_PORT))
    el.append(make_box("usbc_tongue", 7.68, 0.105, 7.96, 8.32, 0.125, 8.04, chassis_tex, UV_POLISHED_EDGE))
    for i, sx in enumerate((5.45, 5.75, 6.05, 6.35, 9.65, 9.95, 10.25, 10.55)):
        el.append(make_box(f"bot_spk_{i}", sx, 0.15, 7.92, sx + 0.16, 0.20, 8.08, chassis_tex, UV_VENT_DARK))

    # 10. Top Edge Speaker Slots & IR Blaster
    for i, sx in enumerate((5.80, 6.10, 6.40, 9.60, 9.90, 10.20)):
        el.append(make_box(f"top_spk_{i}", sx, 15.80, 7.92, sx + 0.16, 15.85, 8.08, chassis_tex, UV_VENT_DARK))
    el.append(make_box("top_ir_sensor", 7.85, 15.80, 7.90, 8.15, 15.85, 8.10, chassis_tex, UV_LENS_OPTIC))

    return el


DISPLAY_TRANSFORMS = {
    "thirdperson_righthand": {
        "rotation": [0, 0, 0],
        "translation": [0, 2.2, 0.6],
        "scale": [0.46, 0.46, 0.46],
    },
    "thirdperson_lefthand": {
        "rotation": [0, 0, 0],
        "translation": [0, 2.2, 0.6],
        "scale": [0.46, 0.46, 0.46],
    },
    "firstperson_righthand": {
        "rotation": [-8, -18, 4],
        "translation": [1.3, 3.2, 0.8],
        "scale": [0.54, 0.54, 0.54],
    },
    "firstperson_lefthand": {
        "rotation": [-8, 18, -4],
        "translation": [1.3, 3.2, 0.8],
        "scale": [0.54, 0.54, 0.54],
    },
    "gui": {
        "rotation": [14, -22, 0],
        "translation": [0, 0.2, 0],
        "scale": [0.95, 0.95, 0.95],
    },
    "ground": {
        "rotation": [90, 0, 0],
        "translation": [0, -2.5, 0],
        "scale": [0.48, 0.48, 0.48],
    },
    "fixed": {
        "rotation": [0, 180, 0],
        "translation": [0, 0, -0.5],
        "scale": [0.92, 0.92, 0.92],
    },
}


def write_model_json(path: pathlib.Path, screen_on: bool) -> int:
    elements = build_phone_elements(screen_on)
    suffix = "on" if screen_on else "off"
    doc = {
        "credit": "Original flagship gaming smartphone 3D model (de-branded)",
        "texture_size": [512, 512],
        "ambientocclusion": False,
        "gui_light": "front",
        "textures": {
            "chassis": "mcphone:item/phone_chassis",
            "back": f"mcphone:item/phone_back_{suffix}",
            "screen": f"mcphone:item/phone_screen_{suffix}",
            "particle": "mcphone:item/phone_chassis",
        },
        "elements": elements,
        "display": DISPLAY_TRANSFORMS,
    }
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(doc, indent=2) + "\n", encoding="utf-8")
    return len(elements)


def generate_chassis_texture(out_path: pathlib.Path) -> None:
    W = 1024
    img = Image.new("RGBA", (W, W), (34, 38, 46, 255))

    def tile_box(uv: Tuple[float, float, float, float], base: Tuple[int, int, int], edge: Tuple[int, int, int] | None = None, sheen: bool = False):
        x0 = int(round((uv[0] - 0.2) / 16.0 * W))
        y0 = int(round((uv[1] - 0.2) / 16.0 * W))
        x1 = int(round((uv[2] + 0.2) / 16.0 * W))
        y1 = int(round((uv[3] + 0.2) / 16.0 * W))
        d = ImageDraw.Draw(img)
        d.rectangle([x0, y0, x1, y1], fill=base + (255,))
        if sheen:
            for row in range(y0, y1):
                t = (row - y0) / max(1, y1 - y0)
                boost = int(18 * math.sin(t * math.pi))
                col = tuple(clamp_int(c + boost, 0, 255) for c in base) + (255,)
                d.line([(x0, row), (x1, row)], fill=col)
        if edge is not None:
            d.rectangle([x0 + 2, y0 + 2, x1 - 2, y1 - 2], outline=edge + (255,), width=2)

    tile_box(UV_TITANIUM, (64, 70, 84), (96, 106, 124), sheen=True)
    tile_box(UV_TITANIUM_DARK, (28, 32, 40), (48, 56, 68))
    tile_box(UV_POLISHED_EDGE, (118, 128, 146), (176, 188, 208), sheen=True)
    tile_box(UV_TRIGGER_PAD, (36, 42, 52), (68, 78, 94))
    tile_box(UV_RED_SWITCH, (218, 34, 48), (246, 86, 98), sheen=True)
    tile_box(UV_SWITCH_ACCENT, (248, 74, 86), (255, 144, 152))
    tile_box(UV_VENT_DARK, (13, 16, 21), (26, 31, 40))
    tile_box(UV_CAMERA_RING, (46, 52, 64), (102, 112, 130), sheen=True)
    tile_box(UV_LENS_OPTIC, (10, 18, 34), (24, 62, 104))
    tile_box(UV_LENS_GLINT, (118, 204, 255), (218, 244, 255))
    tile_box(UV_LED_FLASH, (255, 242, 206), (255, 224, 160))
    tile_box(UV_RGB_ACCENT, (0, 218, 255), (128, 244, 255))
    tile_box(UV_FAN_BLADE, (88, 98, 116), (144, 156, 176), sheen=True)
    tile_box(UV_FAN_HUB, (148, 158, 174), (198, 210, 226))
    tile_box(UV_USB_PORT, (12, 14, 18), (52, 58, 68))
    tile_box(UV_BEZEL_BLACK, (10, 12, 16), (22, 25, 32))
    tile_box(UV_FAN_GLOW_OFF, (40, 46, 58), (64, 72, 88))
    tile_box(UV_FAN_GLOW_ON, (16, 222, 255), (168, 248, 255), sheen=True)
    tile_box(UV_CORAL_ON, (242, 62, 112), (255, 138, 172), sheen=True)
    tile_box(UV_CORAL_OFF, (48, 44, 56), (72, 64, 82))

    final = img.resize((512, 512), Image.Resampling.LANCZOS)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    final.save(out_path, "PNG")


def generate_back_texture(out_path: pathlib.Path, screen_on: bool) -> None:
    """
    Backplane planar UV (viewed standing behind phone looking toward screen):
      - Texture X in [0..512] maps to +X half (cameras on Top-Left!)
      - Texture X in [512..1024] maps to -X half (fan on Top-Right beside left air vents!)
    """
    W, H = 1024, 2048
    img = Image.new("RGBA", (W, H), (16, 19, 25, 255))
    draw = ImageDraw.Draw(img)

    for y in range(H):
        t = y / H
        r = int(18 + 10 * math.sin(t * math.pi))
        g = int(21 + 12 * math.sin(t * math.pi))
        b = int(28 + 16 * math.sin(t * math.pi))
        draw.line([(0, y), (W, y)], fill=(r, g, b, 255))

    # Upper & Lower Vapor-Chamber Internal Armor Plates
    draw.rounded_rectangle([72, 110, 952, 920], radius=48, fill=(25, 29, 37, 255), outline=(60, 68, 84, 255), width=4)
    draw.rounded_rectangle([92, 960, 932, 1930], radius=48, fill=(22, 26, 34, 255), outline=(56, 64, 78, 255), width=4)

    for gy in range(990, 1880, 28):
        draw.line([(130, gy), (894, gy)], fill=(30, 36, 46, 255), width=6)

    for k in range(-400, 1200, 44):
        draw.line([(110, 1000 + k), (914, 1400 + k)], fill=(25, 30, 38, 255), width=5)

    # Copper PCB traces in mid-upper chassis linking camera bay to turbine core
    trace_col = (142, 98, 64, 255) if not screen_on else (184, 126, 78, 255)
    for tx in (436, 460, 484, 508):
        draw.line([(tx, 190), (tx, 600)], fill=trace_col, width=4)
        draw.line([(tx, 600), (tx + 84, 684)], fill=trace_col, width=4)
        draw.ellipse([tx - 6, 184, tx + 6, 196], fill=(192, 200, 214, 255))

    # Micro titanium screw heads
    for sx, sy in ((110, 150), (914, 150), (110, 880), (914, 880), (130, 1000), (894, 1000), (130, 1890), (894, 1890)):
        draw.ellipse([sx - 14, sy - 14, sx + 14, sy + 14], fill=(66, 74, 88, 255), outline=(124, 134, 152, 255), width=2)
        draw.line([(sx - 7, sy), (sx + 7, sy)], fill=(22, 26, 32, 255), width=3)

    tick_col = (84, 96, 114, 255) if not screen_on else (112, 174, 212, 255)
    for ty in range(240, 840, 60):
        draw.line([(920, ty), (944, ty)], fill=tick_col, width=4)
        draw.line([(80, ty), (104, ty)], fill=tick_col, width=4)

    # Turbine center in back-view pixel coords: X=(11.7 - 6.28)/7.4 * 1024 = 750, Y=(15.7 - 13.38)/15.4 * 2048 = 309
    # Liquid cooling center in back-view pixel coords: X=512, Y=(15.7 - 6.20)/15.4 * 2048 = 1263
    fan_px, fan_py = 750, 309
    lc_px, lc_py = 512, 1263
    glow_layer = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow_layer)
    if screen_on:
        # Smooth dual-ring RGB liquid cooling loop precisely concentric with 3D lc_core_dot
        gd.rounded_rectangle([lc_px - 240, lc_py - 290, lc_px + 240, lc_py + 290], radius=240, outline=(0, 218, 255, 230), width=14)
        gd.rounded_rectangle([lc_px - 168, lc_py - 216, lc_px + 168, lc_py + 216], radius=168, outline=(248, 62, 112, 210), width=11)
        gd.ellipse([fan_px - 156, fan_py - 156, fan_px + 156, fan_py + 156], outline=(0, 232, 255, 220), width=11)
        gd.line([(512, 560), (512, lc_py - 290)], fill=(0, 210, 255, 205), width=12)
        glow_blur = glow_layer.filter(ImageFilter.GaussianBlur(radius=14))
        img = Image.alpha_composite(img, glow_blur)
        img = Image.alpha_composite(img, glow_layer)
    else:
        gd.rounded_rectangle([lc_px - 240, lc_py - 290, lc_px + 240, lc_py + 290], radius=240, outline=(48, 56, 70, 220), width=10)
        gd.rounded_rectangle([lc_px - 168, lc_py - 216, lc_px + 168, lc_py + 216], radius=168, outline=(40, 46, 58, 220), width=8)
        gd.ellipse([fan_px - 156, fan_py - 156, fan_px + 156, fan_py + 156], outline=(52, 60, 74, 210), width=8)
        img = Image.alpha_composite(img, glow_layer)

    sheen = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    sd = ImageDraw.Draw(sheen)
    sd.polygon([(0, 480), (W, 120), (W, 380), (0, 740)], fill=(255, 255, 255, 18))
    sd.polygon([(0, 1240), (W, 880), (W, 1010), (0, 1370)], fill=(255, 255, 255, 10))
    img = Image.alpha_composite(img, sheen)

    final = img.resize((512, 1024), Image.Resampling.LANCZOS)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    final.save(out_path, "PNG")


def generate_screen_texture(out_path: pathlib.Path, screen_on: bool) -> None:
    W, H = 1024, 2048
    img = Image.new("RGBA", (W, H), (8, 10, 14, 255))
    draw = ImageDraw.Draw(img)

    if not screen_on:
        for y in range(H):
            shade = int(7 + 5 * math.sin(y / H * math.pi))
            draw.line([(0, y), (W, y)], fill=(shade, shade + 2, shade + 6, 255))

        draw.ellipse([392, 410, 632, 650], outline=(48, 74, 96, 170), width=6)
        draw.arc([392, 410, 632, 650], start=210, end=330, fill=(84, 152, 202, 200), width=8)
        draw.ellipse([472, 1660, 552, 1740], outline=(62, 82, 104, 140), width=4)

        sheen = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        sd = ImageDraw.Draw(sheen)
        sd.polygon([(0, 220), (W, 0), (W, 240), (0, 480)], fill=(255, 255, 255, 16))
        img = Image.alpha_composite(img, sheen)
    else:
        for y in range(H):
            t = y / H
            r = int(16 + 22 * math.sin(t * math.pi) + 28 * max(0.0, 1.0 - abs(t - 0.35) * 3.0))
            g = int(28 + 58 * math.sin(t * math.pi) + 46 * max(0.0, 1.0 - abs(t - 0.42) * 2.5))
            b = int(52 + 108 * math.sin(t * math.pi) + 55 * max(0.0, 1.0 - abs(t - 0.30) * 2.2))
            draw.line([(0, y), (W, y)], fill=(clamp_int(r, 0, 255), clamp_int(g, 0, 255), clamp_int(b, 0, 255), 255))

        aura = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        ad = ImageDraw.Draw(aura)
        ad.ellipse([140, 280, 920, 1060], fill=(0, 188, 255, 72))
        ad.ellipse([220, 620, 880, 1280], fill=(242, 62, 114, 58))
        aura = aura.filter(ImageFilter.GaussianBlur(radius=90))
        img = Image.alpha_composite(img, aura)
        draw = ImageDraw.Draw(img)

        draw.rounded_rectangle([54, 42, 166, 70], radius=12, fill=(225, 240, 255, 220))
        draw.rounded_rectangle([878, 44, 962, 68], radius=8, outline=(225, 240, 255, 220), width=4)
        draw.rounded_rectangle([886, 50, 944, 62], radius=4, fill=(76, 232, 152, 240))

        draw.rounded_rectangle([68, 128, 956, 420], radius=46, fill=(24, 34, 54, 175), outline=(120, 198, 255, 95), width=4)
        draw.rounded_rectangle([120, 190, 420, 266], radius=20, fill=(236, 246, 255, 235))
        draw.rounded_rectangle([120, 294, 340, 336], radius=14, fill=(136, 194, 242, 195))
        draw.ellipse([760, 186, 892, 318], fill=(255, 196, 68, 240))

        palette = [
            (58, 146, 248),
            (46, 196, 138),
            (238, 78, 96),
            (156, 98, 242),
            (244, 156, 52),
            (48, 188, 222),
            (92, 114, 146),
            (226, 88, 164),
            (84, 196, 182),
        ]
        idx = 0
        for row in range(3):
            for col in range(3):
                ix = 104 + col * 292
                iy = 510 + row * 310
                size = 232
                base = palette[idx]
                idx += 1
                draw.rounded_rectangle(
                    [ix, iy, ix + size, iy + size],
                    radius=52,
                    fill=base + (245,),
                    outline=(255, 255, 255, 110),
                    width=4,
                )
                draw.rounded_rectangle(
                    [ix + 58, iy + 58, ix + size - 58, iy + size - 58],
                    radius=24,
                    fill=(255, 255, 255, 210),
                )

        draw.rounded_rectangle([64, 1656, 960, 1940], radius=58, fill=(20, 28, 44, 195), outline=(140, 200, 255, 80), width=4)
        dock_cols = [(52, 152, 248), (48, 208, 130), (236, 68, 86), (124, 136, 158)]
        for col, dcol in enumerate(dock_cols):
            dx = 108 + col * 212
            dy = 1702
            draw.rounded_rectangle([dx, dy, dx + 172, dy + 172], radius=40, fill=dcol + (245,), outline=(255, 255, 255, 95), width=3)
            draw.ellipse([dx + 48, dy + 48, dx + 124, dy + 124], fill=(255, 255, 255, 220))
        draw.rounded_rectangle([342, 1986, 682, 2004], radius=9, fill=(230, 242, 255, 220))

    final = img.resize((512, 1024), Image.Resampling.LANCZOS)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    final.save(out_path, "PNG")


def generate_app_icon_public_chat(out_path: pathlib.Path) -> None:
    S = 80
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([4, 4, 76, 76], radius=18, fill=(36, 168, 232, 255), outline=(180, 236, 255, 190), width=3)
    d.rounded_rectangle([16, 20, 64, 52], radius=12, fill=(246, 252, 255, 255))
    d.polygon([(24, 50), (36, 50), (22, 62)], fill=(246, 252, 255, 255))
    for cx in (28, 40, 52):
        d.ellipse([cx - 4, 32, cx + 4, 40], fill=(32, 142, 212, 255))
    out_path.parent.mkdir(parents=True, exist_ok=True)
    img.resize((20, 20), Image.Resampling.LANCZOS).save(out_path, "PNG")


def generate_app_icon_cloud_warehouse(out_path: pathlib.Path) -> None:
    S = 80
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([4, 4, 76, 76], radius=18, fill=(228, 128, 36, 255), outline=(255, 218, 164, 195), width=3)
    d.rounded_rectangle([18, 30, 62, 62], radius=8, fill=(252, 246, 232, 255))
    d.rectangle([24, 38, 56, 56], fill=(208, 114, 34, 255))
    d.rectangle([32, 42, 48, 47], fill=(255, 232, 188, 255))
    d.ellipse([24, 16, 44, 36], fill=(255, 255, 255, 245))
    d.ellipse([38, 18, 56, 36], fill=(255, 255, 255, 245))
    out_path.parent.mkdir(parents=True, exist_ok=True)
    img.resize((20, 20), Image.Resampling.LANCZOS).save(out_path, "PNG")


def generate_app_icon_camcorder(out_path: pathlib.Path) -> None:
    S = 80
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([4, 4, 76, 76], radius=18, fill=(32, 44, 58, 255), outline=(72, 232, 152, 210), width=3)
    d.rounded_rectangle([14, 28, 48, 56], radius=8, fill=(232, 242, 248, 255))
    d.polygon([(48, 34), (66, 24), (66, 58), (48, 48)], fill=(196, 218, 232, 255))
    d.ellipse([22, 36, 34, 48], fill=(240, 48, 62, 255))
    d.rounded_rectangle([18, 18, 38, 26], radius=3, fill=(64, 224, 136, 255))
    out_path.parent.mkdir(parents=True, exist_ok=True)
    img.resize((20, 20), Image.Resampling.LANCZOS).save(out_path, "PNG")


def sample_texture(tex: Image.Image, u: float, v: float) -> Tuple[int, int, int]:
    w, h = tex.size
    px = clamp_int(int(u / 16.0 * (w - 1)), 0, w - 1)
    py = clamp_int(int(v / 16.0 * (h - 1)), 0, h - 1)
    r, g, b, _ = tex.getpixel((px, py))
    return r, g, b


def render_model_preview(
    model_path: pathlib.Path,
    textures: Dict[str, Image.Image],
    out_path: pathlib.Path,
    yaw_deg: float,
    pitch_deg: float,
    bg: Tuple[int, int, int] = (22, 26, 34),
) -> None:
    """
    Z-buffered orthographic triangle rasterizer for accurate occlusion & UV QA of blockmodels.
    """
    doc = json.loads(model_path.read_text(encoding="utf-8"))
    img_w, img_h = 440, 620
    scale = 34.0
    cx, cy_scr = img_w / 2.0, img_h / 2.0

    zbuf = [[-1e9] * img_w for _ in range(img_h)]
    pixels = [[bg] * img_w for _ in range(img_h)]

    yaw = math.radians(yaw_deg)
    pitch = math.radians(pitch_deg)
    cy, sy = math.cos(yaw), math.sin(yaw)
    cp, sp = math.cos(pitch), math.sin(pitch)

    def xform(x: float, y: float, z: float) -> Tuple[float, float, float]:
        px, py, pz = x - 8.0, y - 8.0, z - 8.0
        x1 = px * cy + pz * sy
        z1 = -px * sy + pz * cy
        y2 = py * cp - z1 * sp
        z2 = py * sp + z1 * cp
        return x1, y2, z2

    def to_screen(p: Tuple[float, float, float]) -> Tuple[float, float, float]:
        return cx + p[0] * scale, cy_scr - p[1] * scale, p[2]

    def raster_tri(s0, uv0, s1, uv1, s2, uv2, tex_img, shade_mul: float) -> None:
        # Backface cull in screen space (2D area check; screen Y increases downward!)
        ax, ay = s1[0] - s0[0], s1[1] - s0[1]
        bx, by = s2[0] - s0[0], s2[1] - s0[1]
        denom = ax * by - ay * bx
        if abs(denom) < 1e-6 or denom >= 0:  # Y-down -> CCW world face is negative cross
            return
        min_x = max(0, int(math.floor(min(s0[0], s1[0], s2[0]))))
        max_x = min(img_w - 1, int(math.ceil(max(s0[0], s1[0], s2[0]))))
        min_y = max(0, int(math.floor(min(s0[1], s1[1], s2[1]))))
        max_y = min(img_h - 1, int(math.ceil(max(s0[1], s1[1], s2[1]))))

        inv_denom = 1.0 / denom
        tw, th = tex_img.size
        tex_px = tex_img.load()
        for py in range(min_y, max_y + 1):
            py_c = py + 0.5
            for px in range(min_x, max_x + 1):
                px_c = px + 0.5
                w1 = ((px_c - s0[0]) * by - (py_c - s0[1]) * bx) * inv_denom
                w2 = (ax * (py_c - s0[1]) - ay * (px_c - s0[0])) * inv_denom
                w0 = 1.0 - w1 - w2
                if w0 < -1e-4 or w1 < -1e-4 or w2 < -1e-4:
                    continue
                z = w0 * s0[2] + w1 * s1[2] + w2 * s2[2]
                if z > zbuf[py][px]:
                    zbuf[py][px] = z
                    u = w0 * uv0[0] + w1 * uv1[0] + w2 * uv2[0]
                    v = w0 * uv0[1] + w1 * uv1[1] + w2 * uv2[1]
                    tx = clamp_int(int(u / 16.0 * (tw - 1)), 0, tw - 1)
                    ty = clamp_int(int(v / 16.0 * (th - 1)), 0, th - 1)
                    r, g, b, _ = tex_px[tx, ty]
                    pixels[py][px] = (int(r * shade_mul), int(g * shade_mul), int(b * shade_mul))

    for el in doc["elements"]:
        x0, y0, z0 = el["from"]
        x1, y1, z1 = el["to"]
        verts = [
            (x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0),  # 0..3 north (-Z)
            (x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1),  # 4..7 south (+Z)
        ]
        rot = el.get("rotation")
        if rot:
            ox, oy, oz = rot["origin"]
            ang = math.radians(rot["angle"])
            ca, sa = math.cos(ang), math.sin(ang)
            axis = rot["axis"]
            rverts = []
            for vx, vy, vz in verts:
                dx, dy, dz = vx - ox, vy - oy, vz - oz
                if axis == "z":
                    nx, ny, nz = dx * ca - dy * sa, dx * sa + dy * ca, dz
                elif axis == "y":
                    nx, ny, nz = dx * ca + dz * sa, dy, -dx * sa + dz * ca
                else:
                    nx, ny, nz = dx, dy * ca - dz * sa, dy * sa + dz * ca
                rverts.append((ox + nx, oy + ny, oz + nz))
            verts = rverts

        tverts = [to_screen(xform(*v)) for v in verts]

        # Quad vertices ordered CCW when viewed from outside
        face_defs = [
            ("north", (1, 0, 3, 2), (0, 0, -1)),  # (-Z): TR(+X,+Y)? No: p0=(x1,y0)=BL, p1=(x0,y0)=BR, p2=(x0,y1)=TR, p3=(x1,y1)=TL
            ("south", (4, 5, 6, 7), (0, 0, 1)),   # (+Z): p0=(x0,y0)=BL, p1=(x1,y0)=BR, p2=(x1,y1)=TR, p3=(x0,y1)=TL
            ("west",  (0, 4, 7, 3), (-1, 0, 0)),
            ("east",  (5, 1, 2, 6), (1, 0, 0)),
            ("up",    (7, 6, 2, 3), (0, 1, 0)),
            ("down",  (0, 1, 5, 4), (0, -1, 0)),
        ]
        faces = el["faces"]
        do_shade = el.get("shade", True)
        for fname, (i0, i1, i2, i3), normal in face_defs:
            if fname not in faces:
                continue
            s0, s1, s2, s3 = tverts[i0], tverts[i1], tverts[i2], tverts[i3]
            u0, v0, u1, v1 = faces[fname]["uv"]
            # UV corners for BL, BR, TR, TL -> v1 at bottom, v0 at top!
            uv_bl = (u0, v1)
            uv_br = (u1, v1)
            uv_tr = (u1, v0)
            uv_tl = (u0, v0)
            tkey = faces[fname]["texture"].lstrip("#")
            tex_img = textures[tkey]
            shade_mul = 1.0 if not do_shade else max(0.50, min(1.0, 0.78 + 0.22 * xform(*normal)[2]))
            raster_tri(s0, uv_bl, s1, uv_br, s2, uv_tr, tex_img, shade_mul)
            raster_tri(s0, uv_bl, s2, uv_tr, s3, uv_tl, tex_img, shade_mul)

    out_img = Image.new("RGB", (img_w, img_h))
    flat = [c for row in pixels for c in row]
    out_img.putdata(flat)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    out_img.save(out_path, "PNG")


def main() -> None:
    print("[make_phone_3d_model] Generating textures & icons...")
    generate_chassis_texture(TEX_ITEM_DIR / "phone_chassis.png")
    generate_back_texture(TEX_ITEM_DIR / "phone_back_off.png", screen_on=False)
    generate_back_texture(TEX_ITEM_DIR / "phone_back_on.png", screen_on=True)
    generate_screen_texture(TEX_ITEM_DIR / "phone_screen_off.png", screen_on=False)
    generate_screen_texture(TEX_ITEM_DIR / "phone_screen_on.png", screen_on=True)

    generate_app_icon_public_chat(TEX_APP_DIR / "public_chat.png")
    generate_app_icon_cloud_warehouse(TEX_APP_DIR / "cloud_warehouse.png")
    generate_app_icon_camcorder(TEX_APP_DIR / "camcorder.png")

    print("[make_phone_3d_model] Generating 3D blockmodels...")
    n_off = write_model_json(MODELS_DIR / "phone_black.json", screen_on=False)
    n_on = write_model_json(MODELS_DIR / "phone_white.json", screen_on=True)
    print(f"[make_phone_3d_model] phone_black.json={n_off} elements, phone_white.json={n_on} elements")

    preview_dir = pathlib.Path(tempfile.gettempdir()) / "mcphone_model_preview"
    tex_off = {
        "chassis": Image.open(TEX_ITEM_DIR / "phone_chassis.png").convert("RGBA"),
        "back": Image.open(TEX_ITEM_DIR / "phone_back_off.png").convert("RGBA"),
        "screen": Image.open(TEX_ITEM_DIR / "phone_screen_off.png").convert("RGBA"),
    }
    tex_on = {
        "chassis": tex_off["chassis"],
        "back": Image.open(TEX_ITEM_DIR / "phone_back_on.png").convert("RGBA"),
        "screen": Image.open(TEX_ITEM_DIR / "phone_screen_on.png").convert("RGBA"),
    }

    render_model_preview(MODELS_DIR / "phone_white.json", tex_on, preview_dir / "front_on.png", yaw_deg=18, pitch_deg=-10)
    render_model_preview(MODELS_DIR / "phone_white.json", tex_on, preview_dir / "back_on.png", yaw_deg=162, pitch_deg=-10)
    render_model_preview(MODELS_DIR / "phone_white.json", tex_on, preview_dir / "angle_side.png", yaw_deg=134, pitch_deg=-16)
    render_model_preview(MODELS_DIR / "phone_black.json", tex_off, preview_dir / "back_off.png", yaw_deg=166, pitch_deg=-8)
    print(f"[make_phone_3d_model] Z-buffered previews written to {preview_dir}")


if __name__ == "__main__":
    main()
