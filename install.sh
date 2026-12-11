#!/usr/bin/env bash
#
# audcalc v3.5.0 installer for Linux
#
#   curl -fsSL https://raw.githubusercontent.com/arcalc/audcalc/main/install.sh | bash
#   curl -fsSL https://raw.githubusercontent.com/arcalc/audcalc/main/install.sh | bash -s -- --prefix "$HOME/.local"
#
# Everything lives inside functions and main() is called on the last line, so a
# truncated download never executes half a script.

set -euo pipefail

REPO_URL="https://github.com/arcalc/audcalc.git"
PREFIX="/usr/local"
DO_UPDATE=0
DO_UNINSTALL=0
DO_PURGE=0
NO_DEPS=0
AUTO_YES=0
TMP=""
SUDO=""
PKG_SUDO=""
PM=""

if [ -t 2 ]; then
    C_B=$'\033[1;34m'; C_G=$'\033[1;32m'; C_Y=$'\033[1;33m'; C_R=$'\033[1;31m'; C_0=$'\033[0m'
else
    C_B=""; C_G=""; C_Y=""; C_R=""; C_0=""
fi

info() { printf '%s==>%s %s\n' "$C_B" "$C_0" "$*" >&2; }
ok()   { printf '%s ok%s  %s\n' "$C_G" "$C_0" "$*" >&2; }
warn() { printf '%swarn%s %s\n' "$C_Y" "$C_0" "$*" >&2; }
die()  { printf '%serror:%s %s\n' "$C_R" "$C_0" "$*" >&2; exit 1; }

cleanup() {
    if [ -n "${TMP:-}" ] && [ -d "$TMP" ]; then rm -rf "$TMP"; fi
}

usage() {
    cat <<'EOF'
audcalc installer (Linux)

Usage: install.sh [options]

  --prefix <dir>  Install prefix (default: /usr/local). Use ~/.local for a
                  user-local install that needs no sudo.
  --update        Fetch the latest main, rebuild from scratch and reinstall.
  --uninstall     Remove the binary, .desktop file and icon. Your settings in
                  ~/.config/audcalc and ~/.cache/audcalc are kept.
  --purge         With --uninstall: also delete ~/.config/audcalc and
                  ~/.cache/audcalc.
  --no-deps       Do not install packages with the system package manager.
  -y, --yes       Automatically confirm prompts (such as removing a stale
                  /var/lib/pacman/db.lck file).
  -h, --help      Show this help.

Examples:
  curl -fsSL https://raw.githubusercontent.com/arcalc/audcalc/main/install.sh | bash
  curl -fsSL https://raw.githubusercontent.com/arcalc/audcalc/main/install.sh | bash -s -- --prefix ~/.local --update
EOF
}

parse_args() {
    while [ $# -gt 0 ]; do
        case "$1" in
            --prefix)
                [ $# -ge 2 ] || die "--prefix needs a directory"
                PREFIX="$2"; shift 2 ;;
            --prefix=*) PREFIX="${1#--prefix=}"; shift ;;
            --update)    DO_UPDATE=1; shift ;;
            --uninstall) DO_UNINSTALL=1; shift ;;
            --purge)     DO_PURGE=1; shift ;;
            --no-deps)   NO_DEPS=1; shift ;;
            -y|--yes)    AUTO_YES=1; shift ;;
            -h|--help)   usage; exit 0 ;;
            *) die "Unknown option: $1 (see --help)" ;;
        esac
    done

    case "$PREFIX" in
        "~")   PREFIX="$HOME" ;;
        "~/"*) PREFIX="$HOME/${PREFIX#"~/"}" ;;
    esac
    case "$PREFIX" in
        /*) ;;
        *)  PREFIX="$PWD/$PREFIX" ;;
    esac
    PREFIX="${PREFIX%/}"
    [ -n "$PREFIX" ] || die "Refusing to use / as the install prefix"

    if [ "$DO_PURGE" -eq 1 ] && [ "$DO_UNINSTALL" -eq 0 ]; then die "--purge only works together with --uninstall"; fi
    if [ "$DO_UPDATE" -eq 1 ] && [ "$DO_UNINSTALL" -eq 1 ]; then die "--update and --uninstall cannot be combined"; fi
}

find_local_repo() {
    local d
    if [ -n "${BASH_SOURCE[0]:-}" ] && [ -f "${BASH_SOURCE[0]}" ]; then
        d=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
        if [ -f "$d/CMakeLists.txt" ] && grep -q 'project(audcalc' "$d/CMakeLists.txt"; then
            printf '%s\n' "$d"; return 0
        fi
    fi
    if [ -f "$PWD/CMakeLists.txt" ] && grep -q 'project(audcalc' "$PWD/CMakeLists.txt"; then
        printf '%s\n' "$PWD"; return 0
    fi
    return 1
}

nearest_existing() {
    local p="$1"
    while [ ! -e "$p" ]; do p=$(dirname "$p"); done
    printf '%s\n' "$p"
}

# Use sudo only when the prefix is not writable by the current user.
setup_sudo() {
    local d
    d=$(nearest_existing "$PREFIX/bin")
    if [ -w "$d" ]; then
        SUDO=""
    elif [ "$(id -u)" -eq 0 ]; then
        SUDO=""
    elif command -v sudo >/dev/null 2>&1; then
        SUDO="sudo"
        info "$PREFIX is not writable; sudo will be used for the install step"
    else
        die "Cannot write to $PREFIX and sudo is not available. Use --prefix \"\$HOME/.local\"."
    fi
}

detect_pm() {
    local pm
    for pm in pacman apt-get dnf zypper xbps-install apk; do
        if command -v "$pm" >/dev/null 2>&1; then printf '%s\n' "$pm"; return 0; fi
    done
    return 1
}

check_pacman_lock() {
    local lock="/var/lib/pacman/db.lck"
    local active="" reply="n"

    [ -e "$lock" ] || return 0

    info "Detected existing pacman lock file: $lock"
    if command -v pgrep >/dev/null 2>&1; then
        active=$(pgrep -xa 'pacman|yay|paru|pikaur|pamac|packagekitd' || true)
    fi

    if [ -n "$active" ]; then
        warn "An active package manager process is currently running:"
        printf '%s\n' "$active" >&2
        die "Cannot install dependencies while another package manager is active. Wait for it to finish and re-run install.sh."
    fi

    warn "$lock appears to be a stale lock file (no active pacman/AUR helper process found)."
    if [ "$AUTO_YES" -eq 1 ]; then
        reply="y"
    elif [ -r /dev/tty ]; then
        read -r -p "Remove stale $lock and continue? [Y/n] " reply </dev/tty || reply="n"
    else
        die "Stale $lock found in non-interactive mode. Remove it manually or re-run with --yes."
    fi

    case "${reply:-y}" in
        ""|[Yy]|[Yy][Ee][Ss])
            info "Removing stale lock file $lock"
            $PKG_SUDO rm -f "$lock"
            ok "Removed stale $lock"
            ;;
        *)
            die "Aborted: $lock was not removed."
            ;;
    esac
}

pm_install() {
    case "$PM" in
        pacman)       $PKG_SUDO pacman -S --needed --noconfirm "$@" ;;
        apt-get)      $PKG_SUDO env DEBIAN_FRONTEND=noninteractive apt-get install -y "$@" ;;
        dnf)          $PKG_SUDO dnf install -y "$@" ;;
        zypper)       $PKG_SUDO zypper --non-interactive install --no-recommends "$@" ;;
        xbps-install) $PKG_SUDO xbps-install -Sy "$@" ;;
        apk)          $PKG_SUDO apk add --no-cache "$@" ;;
        *)            die "Unsupported package manager: $PM" ;;
    esac
}

install_deps() {
    PM=$(detect_pm) || die "No supported package manager found (pacman, apt-get, dnf, zypper, xbps-install, apk). Install the dependencies yourself and re-run with --no-deps."
    info "Package manager: $PM"

    if [ "$(id -u)" -eq 0 ]; then
        PKG_SUDO=""
    elif command -v sudo >/dev/null 2>&1; then
        PKG_SUDO="sudo"
    else
        die "Installing packages needs root. Install sudo, run as root, or use --no-deps."
    fi

    info "Installing build and runtime dependencies"
    case "$PM" in
        pacman)
            check_pacman_lock
            pm_install base-devel cmake ninja pkgconf git curl qt6-base mpv sqlite mesa
            ;;
        apt-get)
            $PKG_SUDO apt-get update
            pm_install build-essential cmake ninja-build pkg-config git curl ca-certificates \
                qt6-base-dev qt6-base-dev-tools libqt6opengl6-dev libqt6sql6-sqlite \
                libgl1-mesa-dev libmpv-dev libsqlite3-dev
            ;;
        dnf)
            pm_install gcc-c++ cmake ninja-build pkgconf-pkg-config git curl \
                qt6-qtbase-devel mesa-libGL-devel sqlite-devel
            pm_install mpv-devel || pm_install mpv-libs-devel \
                || die "libmpv development files not found. On Fedora, enable RPM Fusion (free) and re-run."
            ;;
        zypper)
            pm_install gcc-c++ cmake ninja pkg-config git curl \
                qt6-base-devel qt6-opengl-devel qt6-sql-sqlite Mesa-libGL-devel mpv-devel sqlite3-devel
            ;;
        xbps-install)
            pm_install base-devel cmake ninja pkg-config git curl qt6-base-devel MesaLib-devel mpv-devel sqlite-devel
            ;;
        apk)
            pm_install build-base cmake samurai pkgconf git curl qt6-qtbase-dev qt6-qtbase-sqlite mesa-dev mpv-dev sqlite-dev
            ;;
    esac

    pm_install yt-dlp || warn "yt-dlp is not in your repositories; a standalone copy will be installed instead."
    ok "Dependencies installed"
}

ver_ge() { [ "$(printf '%s\n%s\n' "$2" "$1" | sort -V | head -n1)" = "$2" ]; }

check_tools() {
    local v
    if ! command -v c++ >/dev/null 2>&1 && ! command -v g++ >/dev/null 2>&1 && ! command -v clang++ >/dev/null 2>&1; then
        die "No C++ compiler found (g++ or clang++)."
    fi
    command -v cmake >/dev/null 2>&1 || die "cmake not found."
    if ! command -v pkg-config >/dev/null 2>&1 && ! command -v pkgconf >/dev/null 2>&1; then die "pkg-config not found."; fi

    v=$(cmake --version | awk 'NR==1{print $3}')
    ver_ge "$v" "3.21.0" || die "cmake $v is too old; audcalc needs 3.21 or newer."
    ok "cmake $v"

    v=$(pkg-config --modversion Qt6Core 2>/dev/null || true)
    if [ -z "$v" ]; then
        warn "Could not detect the Qt 6 version; CMake will check it."
    else
        ver_ge "$v" "6.4.0" || die "Qt $v is too old; audcalc needs Qt 6.4 or newer."
        ok "Qt $v"
    fi
}

ensure_ytdlp() {
    if command -v yt-dlp >/dev/null 2>&1; then
        ok "yt-dlp: $(command -v yt-dlp)"
        return 0
    fi
    if [ "$NO_DEPS" -eq 1 ]; then
        warn "yt-dlp is not on PATH. audcalc needs it at run time."
        return 0
    fi
    local asset
    case "$(uname -m)" in
        x86_64)        asset="yt-dlp_linux" ;;
        aarch64|arm64) asset="yt-dlp_linux_aarch64" ;;
        *)             asset="yt-dlp" ;;
    esac
    info "Installing standalone yt-dlp to $PREFIX/bin"
    curl -fsSL "https://github.com/yt-dlp/yt-dlp/releases/latest/download/$asset" -o "$TMP/yt-dlp"
    $SUDO install -D -m 0755 "$TMP/yt-dlp" "$PREFIX/bin/yt-dlp"
    if command -v yt-dlp >/dev/null 2>&1; then
        ok "yt-dlp: $(command -v yt-dlp)"
    else
        warn "yt-dlp was installed to $PREFIX/bin, which is not on your PATH."
    fi
}

refresh_caches() {
    local apps="$PREFIX/share/applications" icons="$PREFIX/share/icons/hicolor"
    if command -v update-desktop-database >/dev/null 2>&1 && [ -d "$apps" ]; then
        $SUDO update-desktop-database "$apps" >/dev/null 2>&1 || true
    fi
    if command -v gtk-update-icon-cache >/dev/null 2>&1 && [ -d "$icons" ]; then
        $SUDO gtk-update-icon-cache -f -t "$icons" >/dev/null 2>&1 || true
    fi
}

verify() {
    local bin="$PREFIX/bin/audcalc" out
    [ -x "$bin" ] || die "Installation failed: $bin is missing."
    [ -f "$PREFIX/share/applications/audcalc.desktop" ] || warn "Desktop entry was not installed (packaging/linux/audcalc.desktop missing?)."
    [ -f "$PREFIX/share/icons/hicolor/scalable/apps/audcalc.svg" ] || warn "Icon was not installed (resources/icons/audcalc.svg missing?)."

    if command -v audcalc >/dev/null 2>&1; then
        ok "audcalc found at $(command -v audcalc)"
    else
        warn "$PREFIX/bin is not on your PATH. Add it with: export PATH=\"$PREFIX/bin:\$PATH\""
    fi
    if out=$(QT_QPA_PLATFORM=offscreen "$bin" --version 2>&1); then
        ok "$out"
    else
        warn "'audcalc --version' failed: $out"
    fi
}

do_install() {
    local src gen=() jobs ver=""
    [ "$(uname -s)" = "Linux" ] || die "This installer is for Linux. On Windows use install.ps1."

    if [ "$NO_DEPS" -eq 0 ]; then install_deps; else info "Skipping dependency installation (--no-deps)"; fi
    check_tools
    setup_sudo
    TMP=$(mktemp -d "${TMPDIR:-/tmp}/audcalc-install.XXXXXX")

    if src=$(find_local_repo); then
        info "Using local repository: $src"
        if [ "$DO_UPDATE" -eq 1 ] && [ -d "$src/.git" ]; then
            git -C "$src" pull --ff-only || warn "Could not fast-forward the local repository; building what is checked out."
        fi
    else
        command -v git >/dev/null 2>&1 || die "git not found."
        info "Cloning $REPO_URL (main)"
        git clone --depth 1 --branch main "$REPO_URL" "$TMP/src"
        src="$TMP/src"
    fi
    [ -f "$src/VERSION" ] && ver=$(tr -d '[:space:]' < "$src/VERSION")
    info "Building audcalc ${ver:-unknown} into $PREFIX"

    if command -v ninja >/dev/null 2>&1; then gen=(-G Ninja); fi
    jobs=$(nproc 2>/dev/null || getconf _NPROCESSORS_ONLN 2>/dev/null || echo 2)

    cmake -S "$src" -B "$TMP/build" ${gen[@]+"${gen[@]}"} \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_INSTALL_PREFIX="$PREFIX"
    cmake --build "$TMP/build" -j"$jobs"

    info "Installing"
    $SUDO cmake --install "$TMP/build"

    ensure_ytdlp
    refresh_caches
    verify
    ok "audcalc ${ver:-} is installed. Run: audcalc"
}

do_uninstall() {
    local f removed=0 d
    setup_sudo
    for f in "$PREFIX/bin/audcalc" \
             "$PREFIX/share/applications/audcalc.desktop" \
             "$PREFIX/share/icons/hicolor/scalable/apps/audcalc.svg"; do
        if [ -e "$f" ]; then
            $SUDO rm -f "$f"
            ok "removed $f"
            removed=1
        fi
    done
    [ "$removed" -eq 1 ] || warn "No audcalc files found under $PREFIX."
    refresh_caches

    if [ "$DO_PURGE" -eq 1 ]; then
        for d in "${XDG_CONFIG_HOME:-$HOME/.config}/audcalc" "${XDG_CACHE_HOME:-$HOME/.cache}/audcalc"; do
            case "$d" in
                */audcalc)
                    if [ -d "$d" ]; then rm -rf "$d"; ok "removed $d"; fi
                    ;;
            esac
        done
    else
        info "Kept ~/.config/audcalc and ~/.cache/audcalc (use --uninstall --purge to delete them)"
    fi
    ok "audcalc has been uninstalled"
}

main() {
    trap cleanup EXIT
    trap 'exit 130' INT
    trap 'exit 143' TERM
    parse_args "$@"
    if [ "$DO_UNINSTALL" -eq 1 ]; then do_uninstall; else do_install; fi
}

main "$@"