#!/bin/bash

set -eu

ARCH=$(uname -m)
VERSION=$(pacman -Q ffdec-git | awk '{print $2; exit}')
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
chmod +x ./quick-sharun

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

# Deploy dependencies
./quick-sharun \
	/usr/bin/ffdec \
	/usr/share/java/ffdec/ffdec.jar

# Bundle jbr (passing the path to sharun doesn't bundle it properly)
JBR_DIR=$(echo ./jbr-*)
[ -d "$JBR_DIR" ] || { echo "JBR directory not found"; exit 1; }
mkdir -p ./AppDir/opt
cp -a "$JBR_DIR" ./AppDir/opt/jbr
ln -sfn ../opt/jbr/bin/java ./AppDir/bin/java

# Turn AppDir into AppImage
./quick-sharun --make-appimage
