#!/usr/bin/env python3
"""
Aeris Keyboard — Store-Neutral Distribution Package Generator
Prepares universal release assets for Play, GitHub, Amazon, Samsung, and other Android stores.
"""

import os
import sys
import json
import hashlib
import shutil

OUTPUT_DIR = os.path.join(os.path.dirname(__file__), "output")

def calculate_sha256(filepath):
    h = hashlib.sha256()
    with open(filepath, "rb") as f:
        while chunk := f.read(65536):
            h.update(chunk)
    return h.hexdigest()

def generate_package(version_name="0.1.0", version_code=1):
    os.makedirs(OUTPUT_DIR, exist_ok=True)
    
    metadata = {
        "packageName": "com.aeris.keyboard",
        "versionName": version_name,
        "versionCode": version_code,
        "minSdkVersion": 26,
        "targetSdkVersion": 35,
        "internetPermission": False,
        "privacyPolicyUrl": "https://github.com/Isopleth-Labs/aeris-keyboard/blob/main/PRIVACY.md",
        "supportUrl": "https://github.com/Isopleth-Labs/aeris-keyboard/issues",
        "license": "Apache-2.0",
        "repository": "https://github.com/Isopleth-Labs/aeris-keyboard",
        "contactEmail": "amitkumar.bit@gmail.com",
        "supportedStores": [
            "Google Play Store",
            "GitHub Releases",
            "Amazon Appstore (Ready for Manual Staging)",
            "Samsung Galaxy Store (Ready for Manual Staging)"
        ]
    }
    
    meta_path = os.path.join(OUTPUT_DIR, "release_metadata.json")
    with open(meta_path, "w", encoding="utf-8") as f:
        json.dump(metadata, f, indent=2)
    print(f"Generated {meta_path}")

    # Generate release notes stub if not present
    notes_path = os.path.join(OUTPUT_DIR, "RELEASE_NOTES.md")
    if not os.path.exists(notes_path):
        with open(notes_path, "w", encoding="utf-8") as f:
            f.write(f"""# Aeris Keyboard Release v{version_name}

## Highlights
- Offline-first multilingual typing for English, Hindi, Marathi, Gujarati, and Punjabi.
- Zero network permissions requested or bundled.
- Dynamic touch hit testing for rapid two-thumb typing.
- Pixel-calm theme with warm neutrals and 10dp key curvature.
""")
        print(f"Generated {notes_path}")

if __name__ == "__main__":
    generate_package()
