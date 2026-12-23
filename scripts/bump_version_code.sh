#!/usr/bin/env bash
set -euo pipefail

# Safely increments Android versionCode, buildNumber, and (optionally) patch versionName.
# Synchronizes version.properties, version.json, and literal defaults in app/build.gradle.kts if present.

GRADLE_FILE="${GRADLE_FILE:-app/build.gradle.kts}"
VERSION_PROPS="${VERSION_PROPS:-version.properties}"
VERSION_JSON="${VERSION_JSON:-version.json}"
MIN_CODE=0
NEW_VERSION_NAME=""
BUMP_PATCH=false
OFFSET=0

while [[ $# -gt 0 ]]; do
  case "$1" in
    --gradle-file)
      GRADLE_FILE="$2"
      shift 2
      ;;
    --props-file)
      VERSION_PROPS="$2"
      shift 2
      ;;
    --version-json)
      VERSION_JSON="$2"
      shift 2
      ;;
    --min-code)
      MIN_CODE="$2"
      shift 2
      ;;
    --offset)
      OFFSET="$2"
      shift 2
      ;;
    --version-name)
      NEW_VERSION_NAME="$2"
      shift 2
      ;;
    --bump-patch)
      BUMP_PATCH=true
      shift
      ;;
    *)
      echo "Unknown argument: $1" >&2
      exit 1
      ;;
  esac
done

python3 - "$GRADLE_FILE" "$VERSION_PROPS" "$VERSION_JSON" "$MIN_CODE" "$OFFSET" "$NEW_VERSION_NAME" "$BUMP_PATCH" <<'PY'
import datetime
import json
import os
import re
import sys

gradle_path, props_path, json_path, min_code_s, offset_s, override_name, bump_patch_s = sys.argv[1:8]
min_code = int(min_code_s)
offset = int(offset_s)
bump_patch = bump_patch_s.lower() == "true"

def read_props(path):
    props = {}
    if not os.path.isfile(path):
        return props
    with open(path, "r", encoding="utf-8") as f:
        for raw in f:
            line = raw.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            k, v = line.split("=", 1)
            props[k.strip()] = v.strip()
    return props

def bump_semver_patch(name):
    m = re.match(r'^(\d+)\.(\d+)\.(\d+)(.*)$', name.strip())
    if m:
        return f"{m.group(1)}.{m.group(2)}.{int(m.group(3)) + 1}{m.group(4)}"
    m2 = re.match(r'^(\d+)\.(\d+)$', name.strip())
    if m2:
        return f"{m2.group(1)}.{m2.group(2)}.1"
    return f"{name.strip()}.1" if name.strip() else "1.0.1"

props = read_props(props_path)
current_code = int(props.get("versionCode", "0")) if props.get("versionCode", "").isdigit() else 0
current_build = int(props.get("buildNumber", "0")) if props.get("buildNumber", "").isdigit() else current_code
current_name = props.get("versionName", "")
source_hash = props.get("sourceHash", "")

if (current_code <= 0 or not current_name) and os.path.isfile(gradle_path):
    with open(gradle_path, "r", encoding="utf-8") as f:
        gradle_text = f.read()
    if current_code <= 0:
        mc = re.search(r'^\s*versionCode\s*=\s*(\d+)', gradle_text, re.MULTILINE)
        if mc:
            current_code = int(mc.group(1))
    if not current_name:
        mn = re.search(r'^\s*versionName\s*=\s*"([^"]+)"', gradle_text, re.MULTILINE)
        if mn:
            current_name = mn.group(1)

if current_code <= 0:
    raise SystemExit("Error: Could not determine current versionCode.")

next_code = current_code + 1 + offset
if min_code >= next_code:
    next_code = min_code + 1

next_build = max(current_build + 1 + offset, next_code)

if override_name:
    target_name = override_name
elif bump_patch:
    target_name = bump_semver_patch(current_name or "1.0.0")
else:
    target_name = current_name or "1.0.0"

today_iso = datetime.date.today().isoformat()

# Update version.properties
props_lines = [
    "# Automatically maintained by Gradle (AutoVersionValueSource) and scripts/bump_version_code.sh",
    "# Do not edit sourceHash manually; any change in app/src/main or dependencies auto-increments versionCode, buildNumber, and patch versionName.",
    f"versionCode={next_code}",
    f"versionName={target_name}",
    f"buildNumber={next_build}",
    f"lastUpdatedDate={today_iso}",
    f"sourceHash={source_hash}",
    "",
]
with open(props_path, "w", encoding="utf-8") as f:
    f.write("\n".join(props_lines))

# Sync literal defaults in app/build.gradle.kts only if literal assignments exist
if os.path.isfile(gradle_path):
    with open(gradle_path, "r", encoding="utf-8") as f:
        gradle_text = f.read()
    updated = re.sub(r'(\bversionCode\s*=\s*)\d+', rf'\g<1>{next_code}', gradle_text, count=1)
    updated = re.sub(r'(\bversionName\s*=\s*)"[^"]+"', rf'\g<1>"{target_name}"', updated, count=1)
    if updated != gradle_text:
        with open(gradle_path, "w", encoding="utf-8") as f:
            f.write(updated)

# Sync version.json if present
if os.path.isfile(json_path):
    with open(json_path, "r", encoding="utf-8") as f:
        data = json.load(f)
    data["versionCode"] = next_code
    data["versionName"] = target_name
    data["releaseDate"] = today_iso
    with open(json_path, "w", encoding="utf-8") as f:
        json.dump(data, f, indent=2)
        f.write("\n")

print(f"Updated versionCode: {current_code} -> {next_code}")
print(f"Updated buildNumber: {current_build} -> {next_build}")
print(f"Active versionName: {current_name or 'unset'} -> {target_name}")
print(f"Release date: {today_iso}")
PY
