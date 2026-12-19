#!/usr/bin/env bash
set -euo pipefail

dist=$(realpath "$1")
jre=$(realpath "$2")
export VERSION=$3
output=$(realpath -m "$4")
export OUTNAME=${output##*/}

if [[ ! -r "$dist/ffdec.jar" || ! -r "$dist/lib/ffdec_lib.jar" ]]; then
    echo "Expected a complete FFDec distribution in $dist" >&2
    exit 1
fi
if [[ ! -x "$jre/bin/java" || ! -x "$jre/lib/jspawnhelper" || ! -f "$jre/lib/server/libjvm.so" ]]; then
    echo "Expected a Linux JRE with a server JVM in $jre" >&2
    exit 1
fi

# Pinned to https://github.com/pkgforge-dev/Anylinux-AppImages/commit/fe3fd90c8199206bec3e83ab154928835cb56930
# When updating, change both the commit in the URL and the expected checksum.
SHARUN_URL="https://raw.githubusercontent.com/pkgforge-dev/Anylinux-AppImages/fe3fd90c8199206bec3e83ab154928835cb56930/useful-tools/quick-sharun.sh"
SHARUN_SHA256="8018db1f62c661c54be2aedef58af0573190ad6c96595ab1d48a57b49537fc87"

# Keep quick-sharun downloads, staging files and output separate from the caller.
work=$(mktemp -d /tmp/ffdec.XXXXXXXX)
trap 'rm -rf -- "$work"' EXIT
cd "$work"
export TMPDIR=$work APPDIR=$work/AppDir OUTPATH=$work
id=com.jpexs.decompiler.flash
export ICON=$work/$id.png DESKTOP=$work/$id.desktop
cp "$dist/icon.png" "$ICON"
cat > "$DESKTOP" <<EOF
[Desktop Entry]
Type=Application
Name=JPEXS Free Flash Decompiler
Exec=ffdec %f
Icon=$id
Categories=Development;
MimeType=application/x-shockwave-flash;
EOF

curl -fsSL --retry 3 "$SHARUN_URL" -o quick-sharun
printf '%s  %s\n' "$SHARUN_SHA256" quick-sharun | sha256sum -c -
chmod +x quick-sharun

# Include dlopen dependencies (especially Swing/AWT) alongside the Java launcher.
cp -a "$jre"/{bin,lib} .
# Arch's ldd expects executable inputs. Only change the copies used for scanning.
chmod u+x lib/*.so lib/server/libjvm.so
fontconfig=$(ldconfig -p | awk '$1 == "libfontconfig.so.1" && !found {print $NF; found=1}')
: "${fontconfig:?Install fontconfig to package Java desktop support}"
LD_LIBRARY_PATH="$work/lib/server:$work/lib" STRACE_MODE=0 MAIN_BIN=java \
    ./quick-sharun "$work/bin/java" "$work/lib/jspawnhelper" \
        "$work"/lib/*.so "$work/lib/server/libjvm.so" "$fontconfig"

# quick-sharun mirrors absolute paths for libraries outside system directories.
# Java derives java.home from libjli.so, so keep a single JRE layout at AppDir/.
mv "$APPDIR/lib$work" "$work/scanned-jre"
cp -a "$jre"/{lib,conf,legal,release} "$APPDIR/"
# ProcessBuilder launches this helper by its fixed path under java.home.
ln -sf ../bin/jspawnhelper "$APPDIR/lib/jspawnhelper"
"$APPDIR/sharun" -g
cp -a "$dist" "$APPDIR/ffdec"
mkdir -p "$APPDIR/share/metainfo"
cp "$dist/$id.metainfo.xml" "$APPDIR/share/metainfo/"

# AppRun is sharun. Its bundled dash reads this file without a host shell.
cat > "$APPDIR/AppRun.sh" <<'EOF'
set -eu
export VLC_VERBOSE=-1
set -- -jar "$APPDIR/ffdec/ffdec.jar" "$@"
if [ -n "${FFDEC_STACK_SIZE:-}" ]; then
    set -- "-Xss$FFDEC_STACK_SIZE" "$@"
fi
memory=${FFDEC_MEMORY-1024m}
if [ -n "$memory" ]; then
    set -- "-Xmx$memory" "$@"
fi
exec "$APPDIR/bin/java" -Djava.net.preferIPv4Stack=true -Djna.nosys=true \
    -Djava.util.Arrays.useLegacyMergeSort=true "$@"
EOF

unset GITHUB_REPOSITORY
./quick-sharun --make-appimage
# uruntime mode 2 falls back to extraction regardless of image size.
LC_ALL=C sed -i '0,/URUNTIME_EXTRACT=[0-9]/s//URUNTIME_EXTRACT=2/' "$OUTNAME"
grep -aq 'URUNTIME_EXTRACT=2' "$OUTNAME"
mkdir -p "$(dirname "$output")"
mv -- "$OUTNAME" "$output"
