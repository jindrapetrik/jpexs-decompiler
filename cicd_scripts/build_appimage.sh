#!/usr/bin/env bash
set -euo pipefail

dist=$(realpath "$1")
jre_sdk=$(realpath "$2")
export VERSION=$3
output=$(realpath -m "$4")
export OUTPATH=$(dirname -- "$output")
export OUTNAME=${output##*/}

if [[ ! -r "$dist/ffdec.jar" || ! -r "$dist/lib/ffdec_lib.jar" ]]; then
    echo "Expected a complete FFDec distribution in $dist" >&2
    exit 1
fi
if [[ ! -x "$jre_sdk/bin/jlink" || ! -d "$jre_sdk/jmods" ]]; then
    echo "Expected a JetBrains Runtime SDK in $jre_sdk" >&2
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
export TMPDIR=$work APPDIR=$work/AppDir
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

# Build a minimal JBR runtime with the modules FFDec uses.
jre=$work/jre
"$jre_sdk/bin/jlink" \
    --add-modules java.base,java.compiler,java.desktop,java.logging,java.scripting,jdk.unsupported \
    --strip-debug --no-header-files --no-man-pages --compress=zip-6 \
    --output "$jre"
if [[ ! -x "$jre/bin/java" || ! -x "$jre/lib/jspawnhelper" || ! -f "$jre/lib/server/libjvm.so" ]]; then
    echo "Expected a Linux JRE with a server JVM after jlink" >&2
    exit 1
fi
find "$jre/lib" -type f -name '*.so' -exec strip --strip-unneeded {} +

# Stage the non-ELF FFDec files as a quick-sharun share directory.
mkdir -p "$work/share"
cp -a "$dist" "$work/share/ffdec"

# Pass the launcher through quick-sharun so it generates AppRun.sh normally.
cat > "$work/ffdec" <<'EOF'
#!/bin/sh
set -eu
export VLC_VERBOSE=-1
set -- -jar "$APPDIR/share/ffdec/ffdec.jar" "$@"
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
chmod +x "$work/ffdec"
# Arch's ldd expects executable inputs.
chmod u+x "$jre"/lib/*.so "$jre/lib/server/libjvm.so"
fontconfig=$(ldconfig -p | awk '$1 == "libfontconfig.so.1" && !found {print $NF; found=1}')
: "${fontconfig:?Install fontconfig to package Java desktop support}"
LD_LIBRARY_PATH="$jre/lib/server:$jre/lib" STRACE_MODE=0 MAIN_BIN=ffdec \
    ./quick-sharun "$jre/bin/java" "$work/ffdec" "$jre/lib/jspawnhelper" \
        "$jre"/lib/*.so "$jre/lib/server/libjvm.so" "$fontconfig" "$work/share/ffdec"

# Keep the JRE layout at AppDir/ because Java derives java.home from libjli.so.
rm -rf "$APPDIR/lib$work"
cp -a "$jre/lib" "$jre/conf" "$jre/legal" "$jre/release" "$APPDIR/"
# ProcessBuilder launches this helper by its fixed path under java.home.
ln -sf ../bin/jspawnhelper "$APPDIR/lib/jspawnhelper"
"$APPDIR/sharun" -g
mkdir -p "$APPDIR/share/metainfo"
cp "$dist/$id.metainfo.xml" "$APPDIR/share/metainfo/"

unset GITHUB_REPOSITORY
./quick-sharun --make-appimage
./quick-sharun --test "$output"
