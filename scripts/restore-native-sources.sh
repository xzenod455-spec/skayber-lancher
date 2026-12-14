#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
restore_repo() {
  local dir="$1" url="$2"
  if [[ -f "$ROOT/$dir/CMakeLists.txt" || -f "$ROOT/$dir/build.gradle" ]]; then
    echo "[Skayber] $dir already present; skipping"
    return
  fi
  if [[ -d "$ROOT/$dir" ]]; then
    rmdir "$ROOT/$dir" 2>/dev/null || { echo "Directory $dir is not empty but has no recognized project file." >&2; exit 1; }
  fi
  echo "[Skayber] Fetching $dir from $url"
  git clone --depth 1 "$url" "$ROOT/$dir"
}
restore_repo glfw https://github.com/MojoLauncher/glfw.git
restore_repo mojoexec https://github.com/MojoLauncher/mojoexec.git
restore_repo sdl https://github.com/MojoLauncher/MojoSDL.git
restore_repo NoBlocklist https://github.com/MojoLauncher/NoBlocklist.git
