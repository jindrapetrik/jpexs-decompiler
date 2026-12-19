#!/bin/bash

set -eu

ARCH=$(uname -m)
[[ "$ARCH" == "x86_64" ]] && ARCH=x64
[[ "$ARCH" == "aarch64" ]] && ARCH=aarch64

VERSION=${FFDEC_VERSION:-$(pacman -Q ffdec-git | awk '{print $2; exit}')}
export ARCH VERSION

# Pinned to https://github.com/pkgforge-dev/Anylinux-AppImages/commit/fe3fd90c8199206bec3e83ab154928835cb56930
# When updating, change both the commit in the URL and the expected checksum.
SHARUN_URL="https://raw.githubusercontent.com/pkgforge-dev/Anylinux-AppImages/fe3fd90c8199206bec3e83ab154928835cb56930/useful-tools/quick-sharun.sh"
SHARUN_SHA256="8018db1f62c661c54be2aedef58af0573190ad6c96595ab1d48a57b49537fc87"

export OUTPATH=${OUTPATH:-./dist}
export OUTNAME=${OUTNAME:-"ffdec_${VERSION}-${ARCH}.AppImage"}

#export UPINFO="gh-releases-zsync|${GITHUB_REPOSITORY%/*}|${GITHUB_REPOSITORY#*/}|latest|*$ARCH.AppImage.zsync"
export ICON=/usr/share/pixmaps/ffdec.png
export DESKTOP=/usr/share/applications/ffdec.desktop

#Remove leftovers
rm -rf AppDir "$OUTPATH"

# ADD LIBRARIES
wget --retry-connrefused --tries=30 "$SHARUN_URL" -O ./quick-sharun
printf '%s  %s\n' "$SHARUN_SHA256" "./quick-sharun" | sha256sum -c -
chmod +x ./quick-sharun

# Download & extract latest JetBrains Runtime
URL=$(curl -fsSL https://github.com/JetBrains/JetBrainsRuntime/releases/latest |
    grep -oE 'href="https://cache-redirector\.jetbrains\.com/[^"]*linux-'"$ARCH"'[^"]*\.tar\.gz"' |
    head -n1 |
    cut -d '"' -f2)

[[ -n "$URL" ]] || { echo "JBR archive not found for linux-$ARCH"; exit 1; }

curl -fL "$URL" -o jbr.tar.gz
tar -xzf jbr.tar.gz

# Deploy dependencies
./quick-sharun \
	/usr/bin/ffdec \
	/usr/share/java/ffdec/ffdec.jar

# Bundle jbr (passing the path to sharun doesn't bundle it properly)
mkdir -p ./AppDir/opt
cp -a jbr*/ ./AppDir/opt/jbr
ln -sfn ../opt/jbr/bin/java ./AppDir/bin/java

cp -a /usr/share/java/ffdec/ffdec.jar /usr/share/java/ffdec/lib ./AppDir/bin/

# Turn AppDir into AppImage
./quick-sharun --make-appimage
