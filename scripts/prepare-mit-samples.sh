#!/usr/bin/env bash
# Build-time only: prepare the licensed FluidR3Mono sample bank for PENTARIO.
# Supports Ubuntu 24.04 and 26.04, including external ZIP-based GitHub Actions.
# No Android runtime network or external audio dependency is introduced.
set -euo pipefail
trap 'status=$?; echo "PENTARIO sample preparation failed at line $LINENO (exit $status). See the first APT error above." >&2' ERR
cd "$(dirname "$0")/.."

# An existing GitHub repository may retain old files when the user uploads a ZIP.
# Never mix TimGM6mb (GPL-2-only) with the MIT trial.
rm -f soundbank-source/TimGM6mb.sf2 \
      soundbank-source/COPYING.GPL-2 soundbank-source/DEBIAN_COPYRIGHT.txt \
      app/src/main/assets/soundbank/COPYING.GPL-2
OUT=app/src/main/assets/soundbank/pentario-samples-v1.psb
TRACE=app/src/main/assets/soundbank/GENERATED_FROM.txt

# A validated pre-generated MIT bank can be used without calling APT again.
if [ -s "$OUT" ] && [ -s "$TRACE" ] && python3 scripts/check-sampled-bank.py --quiet; then
  echo 'PENTARIO: existing MIT FluidR3Mono bank verified; no download necessary.'
  exit 0
fi
rm -f "$OUT" "$TRACE"

if ! command -v apt-get >/dev/null || ! command -v python3 >/dev/null; then
  echo 'PENTARIO: sample bank is missing and Ubuntu APT/Python is unavailable.' >&2
  echo 'Generate the asset on Ubuntu using scripts/generate-sampled-bank.py.' >&2
  exit 1
fi
if [ "$(id -u)" = 0 ]; then
  run_as_root() { "$@"; }
elif command -v sudo >/dev/null && sudo -n true 2>/dev/null; then
  run_as_root() { sudo -n "$@"; }
else
  echo 'PENTARIO: root/sudo is needed to install build-time audio tools.' >&2
  exit 1
fi

if [ -r /etc/os-release ]; then
  . /etc/os-release
  printf 'PENTARIO build host: %s (%s)\n' "${PRETTY_NAME:-unknown}" "${VERSION_CODENAME:-unknown}"
fi
export DEBIAN_FRONTEND=noninteractive
run_as_root apt-get -o Acquire::Retries=3 update -qq
printf '%s\n' 'PENTARIO: available soundfont package:'
apt-cache policy fluidr3mono-gm-soundfont | head -15
candidate=$(apt-cache policy fluidr3mono-gm-soundfont | sed -n 's/^[[:space:]]*Candidate: //p' | head -1)
if [ -z "$candidate" ] || [ "$candidate" = '(none)' ]; then
  echo 'PENTARIO: FluidR3Mono package unavailable; check Ubuntu Universe repository.' >&2
  exit 1
fi
# IMPORTANT: do not pin =2.315-7. Ubuntu 26.04 distributes 2.315-7build1,
# while Ubuntu 24.04 distributes 2.315-7; both use the same MIT source.
run_as_root apt-get -o Dpkg::Use-Pty=0 install -y --no-install-recommends \
  libfluidsynth3 python3-numpy fluidr3mono-gm-soundfont

FONT=/usr/share/sounds/sf3/FluidR3Mono_GM.sf3
LICENCE=/usr/share/doc/fluidr3mono-gm-soundfont/copyright
if [ ! -s "$FONT" ]; then
  echo "PENTARIO: installed source missing: $FONT" >&2
  exit 1
fi
if [ ! -s "$LICENCE" ] || ! grep -qi 'MIT' "$LICENCE"; then
  echo 'PENTARIO: the package copyright notice did not confirm the MIT licence.' >&2
  exit 1
fi
pkg_version=$(dpkg-query -W -f='${Version}' fluidr3mono-gm-soundfont)
printf 'PENTARIO: verified FluidR3Mono MIT package version %s\n' "$pkg_version"
export PENTARIO_FLUID_PACKAGE_VERSION="$pkg_version"
/usr/bin/python3 scripts/generate-sampled-bank.py --font "$FONT"
python3 scripts/check-sampled-bank.py
printf '%s\n' 'PENTARIO: MIT bank built successfully (104 offline samples).'
