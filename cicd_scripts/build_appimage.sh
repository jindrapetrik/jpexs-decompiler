#!/bin/bash

set -eu

ARCH=$(uname -m)
VERSION=$(pacman -Q ffdec-bin | awk '{print $2; exit}')
export ARCH VERSION

SHARUN="https://raw.githubusercontent.com/pkgforge-dev/Anylinux-AppImages/refs/heads/main/useful-tools/quick-sharun.sh"
DEBLOATED_PKGS="https://raw.githubusercontent.com/pkgforge-dev/Anylinux-AppImages/refs/heads/main/useful-tools/get-debloated-pkgs.sh"

export OUTPATH=./dist
export OUTNAME="ffdec_${VERSION}-${ARCH}.AppImage"

export ADD_HOOKS="self-updater.bg.hook"
#export UPINFO="gh-releases-zsync|${GITHUB_REPOSITORY%/*}|${GITHUB_REPOSITORY#*/}|latest|*$ARCH.AppImage.zsync"
export ICON=/usr/share/pixmaps/ffdec.png
export DESKTOP=/usr/share/applications/ffdec.desktop

#Remove leftovers
rm -rf AppDir dist

# ADD LIBRARIES
wget --retry-connrefused --tries=30 "$SHARUN" -O ./quick-sharun
wget --retry-connrefused --tries=30 "$DEBLOATED_PKGS" -O ./get-debloated-pkgs
chmod +x ./quick-sharun ./get-debloated-pkgs

# Debloated pkgs
#./get-debloated-pkgs --add-common --prefer-nano


# Download & extract jetbrains runtime
ARCH=$(uname -m)
[[ "$ARCH" == "x86_64" ]] && ARCH=x64
[[ "$ARCH" == "aarch64" ]] && ARCH=aarch64

URL=$(curl -fsSL https://api.github.com/repos/JetBrains/JetBrainsRuntime/releases/latest |
    jq -r '.body' |
    grep -oE "\]\(https?://[^)]*linux-${ARCH}[^)]*\.tar\.gz\)" |
    head -n1 |
    sed 's/^](//; s/)$//')

[[ -n "$URL" ]] || { echo "JBR archive not found for linux-$ARCH"; exit 1; }

curl -fL "$URL" -O

tar -xzf jbr-*.tar.gz

# Deploy dependencies (bundle ffdec + jar; JBR is copied manually below so its full runtime layout is preserved)
./quick-sharun \
	/usr/bin/ffdec \
	/usr/share/java/ffdec/ffdec.jar

# Bundle the full JetBrains Runtime (quick-sharun doesn't preserve a full JRE/JDK layout).
JBR_DIR=$(echo ./jbr-*)
[ -d "$JBR_DIR" ] || { echo "JBR directory not found"; exit 1; }
mkdir -p ./AppDir/opt
cp -a "$JBR_DIR" ./AppDir/opt/jbr
ln -sfn ../opt/jbr/bin/java ./AppDir/bin/java

# Patch the bundled launcher so it prefers the bundled JBR (AppImage) and
# still works on Arch systems with archlinux-java.
cat > ./AppDir/bin/ffdec << 'FFDEC'
#!/bin/sh

# Since version 4.1.1 onawards FFDec requires Java 8+
ffdec_error_exit() {
	echo "--------------------------------------------------------"
	echo "$1"
	echo "--------------------------------------------------------"
	echo "FFDec requires a full JRE to run the graphical interface."
	echo ""
	echo "Please manually configure your Java environment:"
	echo "1. Install the full JRE: sudo pacman -S jre-openjdk"
	echo "2. Switch environment:   sudo archlinux-java set <full-jre-name>"
	echo "--------------------------------------------------------"
	exit 1
}

find_java_with_awt() {
	_candidate="$1"
	[ -n "$_candidate" ] || return 1
	[ -x "$_candidate" ] || command -v "$_candidate" >/dev/null 2>&1 || return 1
	_resolved=$(readlink -f "$(command -v "$_candidate" 2>/dev/null || echo "$_candidate")" 2>/dev/null || echo "$_candidate")
	# Standard layout: <java-home>/bin/java -> <java-home>/lib/libawt_xawt.so
	_awt=$(printf '%s\n' "$_resolved" | sed 's|/bin/java$|/lib/libawt_xawt.so|')
	[ -f "$_awt" ] && { TARGET_JAVA="$_candidate"; return 0; }
	# Generic fallback: look near the resolved java binary
	_java_home=$(dirname "$(dirname "$_resolved")")
	_awt=$(find "$_java_home/lib" -name 'libawt_xawt.so' 2>/dev/null | head -n 1)
	[ -n "$_awt" ] && [ -f "$_awt" ] && { TARGET_JAVA="$_candidate"; return 0; }
	return 1
}

TARGET_JAVA=""

# Prefer bundled JBR inside the AppImage, then java next to this script, then PATH.
SCRIPT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
if [ -n "${APPDIR:-}" ]; then
	find_java_with_awt "$APPDIR/opt/jbr/bin/java" || true
fi
[ -n "$TARGET_JAVA" ] || find_java_with_awt "$SCRIPT_DIR/../opt/jbr/bin/java" || true
[ -n "$TARGET_JAVA" ] || find_java_with_awt "$SCRIPT_DIR/java" || true
[ -n "$TARGET_JAVA" ] || find_java_with_awt "java" || true

# Arch Linux system fallback (only when no usable bundled/system java was found).
if [ -z "$TARGET_JAVA" ] && command -v archlinux-java >/dev/null 2>&1; then
	INSTALLED_JAVAS=$(archlinux-java status | grep -v "Available Java" | awk '{print $1}')
	for jvm in $INSTALLED_JAVAS; do
		LIB_PATH="/usr/lib/jvm/$jvm/lib/libawt_xawt.so"
		if [ -f "$LIB_PATH" ]; then
			TARGET_JAVA="/usr/lib/jvm/$jvm/bin/java"
			break
		fi
	done
fi

[ -n "$TARGET_JAVA" ] || ffdec_error_exit "No suitable Java runtime with AWT/Swing support was found."

# Resolve FFDec jar location (system install or AppImage bundle).
FFDEC_JAR="/usr/share/java/ffdec/ffdec.jar"
FFDEC_LIB="/usr/share/java/ffdec/lib"
if [ ! -f "$FFDEC_JAR" ]; then
	if [ -n "${APPDIR:-}" ] && [ -f "$APPDIR/share/java/ffdec/ffdec.jar" ]; then
		FFDEC_JAR="$APPDIR/share/java/ffdec/ffdec.jar"
		FFDEC_LIB="$APPDIR/share/java/ffdec/lib"
	elif [ -f "$SCRIPT_DIR/../share/java/ffdec/ffdec.jar" ]; then
		FFDEC_JAR="$SCRIPT_DIR/../share/java/ffdec/ffdec.jar"
		FFDEC_LIB="$SCRIPT_DIR/../share/java/ffdec/lib"
	fi
fi

DEFAULT_JVM_OPTS='-Xms128M -XX:MaxRAMPercentage=70.0 -XX:+UseG1GC -Dawt.useSystemAAFontSettings=on -Dswing.aatext=true'

exec "$TARGET_JAVA" $DEFAULT_JVM_OPTS -Djava.net.preferIPv4Stack=true -cp "$FFDEC_LIB" -jar "$FFDEC_JAR" "$@"
FFDEC
chmod +x ./AppDir/bin/ffdec

# Turn AppDir into AppImage
./quick-sharun --make-appimage
