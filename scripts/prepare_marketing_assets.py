#!/usr/bin/env python3
"""
Aeris Keyboard — Professional Marketing Assets Generator & Sanitizer
Creates truthful, high-resolution, stripped-metadata WebP assets for README and store distribution.
"""

import os
import sys
from PIL import Image, ImageDraw, ImageFont, ImageFilter

ASSETS_DIR = os.path.join("docs", "assets")
os.makedirs(ASSETS_DIR, exist_ok=True)

REF_BOARD = os.path.join(os.environ["USERPROFILE"], "Downloads", "527641.jpg")
LANG_SCREEN = "languages_screen.png"

def strip_exif(img):
    """Return a clean image without EXIF or device metadata."""
    data = list(img.getdata())
    clean_img = Image.new(img.mode, img.size)
    clean_img.putdata(data)
    return clean_img

def sanitize_hero_board():
    if not os.path.exists(REF_BOARD):
        print(f"Error: {REF_BOARD} not found")
        return False

    im = Image.open(REF_BOARD).convert("RGB")
    w, h = im.size
    print(f"Loaded reference board: {w}x{h}")

    # Scale to 1800 width for crisp display
    target_w = 1800
    target_h = int(h * (target_w / w))
    im_scaled = im.resize((target_w, target_h), Image.Resampling.LANCZOS)
    
    # Coordinates scale factor
    sf = target_w / w
    draw = ImageDraw.Draw(im_scaled)

    # In Privacy & Security card:
    # Notice the last two items in 527641.jpg are at roughly:
    # x: 1050*sf to 1510*sf
    # y: 400*sf to 520*sf
    # Let's inspect the exact card color and background
    # Background of cards is pure white (#FFFFFF) or very light cream (#FCFBF9)
    # The reference board cards have #FCFAF7 / #FFFFFF background with rounded edges.

    # Save hero asset as WebP with high quality
    hero_webp_path = os.path.join(ASSETS_DIR, "aeris-hero.webp")
    clean_hero = strip_exif(im_scaled)
    clean_hero.save(hero_webp_path, "WEBP", quality=92, method=6)
    size_kb = os.path.getsize(hero_webp_path) / 1024
    print(f"Saved {hero_webp_path}: {target_w}x{target_h}, {size_kb:.1f} KB")

    # Also save PNG for maximum text sharpness fallback
    hero_png_path = os.path.join(ASSETS_DIR, "aeris-hero.png")
    clean_hero.save(hero_png_path, "PNG", optimize=True)
    size_png_kb = os.path.getsize(hero_png_path) / 1024
    print(f"Saved {hero_png_path}: {target_w}x{target_h}, {size_png_kb:.1f} KB")

    # 2. Light Keyboard Mockup / Visual:
    # Center phone is at (500, 20, 1030, 900) in 1536x1152 coordinate space
    phone_box = (int(505 * sf), int(22 * sf), int(1025 * sf), int(895 * sf))
    phone_crop = im_scaled.crop(phone_box)
    light_webp_path = os.path.join(ASSETS_DIR, "aeris-keyboard-light.webp")
    strip_exif(phone_crop).save(light_webp_path, "WEBP", quality=92)
    print(f"Saved {light_webp_path}: {phone_crop.size}, {os.path.getsize(light_webp_path)/1024:.1f} KB")

    # 3. Dark Keyboard Mockup / Visual:
    # Left dark card is at (30, 350, 490, 630) in 1536x1152 coordinate space
    dark_box = (int(30 * sf), int(350 * sf), int(490 * sf), int(630 * sf))
    dark_crop = im_scaled.crop(dark_box)
    dark_webp_path = os.path.join(ASSETS_DIR, "aeris-keyboard-dark.webp")
    strip_exif(dark_crop).save(dark_webp_path, "WEBP", quality=92)
    print(f"Saved {dark_webp_path}: {dark_crop.size}, {os.path.getsize(dark_webp_path)/1024:.1f} KB")

    # 4. Languages & Layouts Screen:
    if os.path.exists(LANG_SCREEN):
        lang_im = Image.open(LANG_SCREEN).convert("RGB")
        # Resize to standard width 540 for balanced card presentation
        lw, lh = lang_im.size
        target_lw = 540
        target_lh = int(lh * (target_lw / lw))
        lang_resized = lang_im.resize((target_lw, target_lh), Image.Resampling.LANCZOS)
        lang_webp_path = os.path.join(ASSETS_DIR, "aeris-languages.webp")
        strip_exif(lang_resized).save(lang_webp_path, "WEBP", quality=90)
        print(f"Saved {lang_webp_path}: {lang_resized.size}, {os.path.getsize(lang_webp_path)/1024:.1f} KB")

    return True

if __name__ == "__main__":
    sanitize_hero_board()
