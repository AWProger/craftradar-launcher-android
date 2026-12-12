#!/usr/bin/env bash
set -euo pipefail
component=${1:?choose kopper or turnip}
out=${2:?choose output directory}
# Mesa embeds its configuration paths in the drivers. A fixed clean path keeps
# independent GitHub runs comparable. A pre-existing path must never be reused.
work="${MESA_WORKDIR:-/tmp/craftradar-arm64-mesa-$component}"
mkdir -m 700 "$work"
export SOURCE_DATE_EPOCH=1704067200
mkdir -p "$out"
out=$(realpath "$out")
cd "$work"
recipe=bbe72131b4bae1cbe113728454b3e23eff17cc4c
drm=76a1e97a9a7c29fa3035bb370d654791bdc23d90
kopper=9ea0decb3176d34e578c3c603fd9c8e29b580f71
turnip=769e51468b49b2a42f0a0eaf71cf9eed5ff4e5de
fetch() {
    mkdir -p "$2"
    curl --fail --location --silent --show-error --retry 3 "$1" -o archive.tar.gz
    tar -xzf archive.tar.gz --strip-components=1 -C "$2"
}
fetch "https://codeload.github.com/AngelAuraMC/amethyst-prebuilt-libraries/tar.gz/$recipe" recipe
base="$work/recipe/renderers/mesa-libs/libs/kopper_zink"
fetch "https://gitlab.freedesktop.org/mesa/libdrm/-/archive/$drm/libdrm-$drm.tar.gz" "$base/drm"
export LIBDRM_INSTALL_DIR="$base/libdrm_install_dir"
if [[ "$component" == turnip ]]; then export SDK_VER=29; fi
cd "$base/builddirs"
../crossfiles/generate_libdrm-static_crossfiles.sh "$ANDROID_NDK_ROOT"
meson setup ../drm drm-build --prefix="$LIBDRM_INSTALL_DIR/drm-static-aarch64-android" \
    --cross-file ../crossfiles/libdrm-crossfile-aarch64-android \
    -Ddefault_library=static -Dintel=disabled -Dradeon=disabled -Damdgpu=disabled \
    -Dnouveau=disabled -Dvmwgfx=disabled -Dfreedreno=disabled -Dvc4=disabled -Detnaviv=disabled \
    -Dcairo-tests=disabled -Dfreedreno-kgsl=false
ninja -C drm-build -j3 install
../crossfiles/generate_zink_crossfiles.sh "$ANDROID_NDK_ROOT"
cross="$base/crossfiles/mesa-crossfile-aarch64-android"
cat >> "$cross" <<'OPTIONS'

[built-in options]
c_link_args = ['-Wl,-z,max-page-size=16384']
cpp_link_args = ['-Wl,-z,max-page-size=16384']
OPTIONS
src="$work/mesa"
if [[ "$component" == kopper ]]; then
    fetch "https://gitlab.freedesktop.org/Swung0x48/mesa/-/archive/$kopper/mesa-$kopper.tar.gz" "$src"
    opts=(-Dopengl=true -Dgallium-drivers=zink -Dvulkan-drivers= -Degl=enabled -Degl-lib-suffix=_mesa -Dglvnd=false -Dxlib-lease=disabled)
elif [[ "$component" == turnip ]]; then
    fetch "https://codeload.github.com/FCL-Team/mesa/tar.gz/$turnip" "$src"
    opts=(-Dopengl=false -Dgallium-drivers= -Dvulkan-drivers=freedreno -Dfreedreno-kmds=kgsl -Degl=disabled)
else
    exit 2
fi
meson setup "$src" mesa-build --prefix="$work/dist" --libdir=lib --cross-file "$cross" \
    -Dplatforms=android -Dplatform-sdk-version=30 -Dandroid-stub=true -Dglx=disabled \
    -Dgbm=disabled -Dllvm=disabled -Dzstd=disabled -Dbuildtype=release "${opts[@]}"
ninja -C mesa-build -j3 install
if [[ "$component" == kopper ]]; then
    cp -L "$work/dist/lib/libEGL_mesa.so" "$out/"
    cp -L "$work/dist/lib/libglapi.so" "$out/"
    cp -L "$work/dist/lib/dri/zink_dri.so" "$out/libzink_dri.so"
else
    cp -L "$work/dist/lib/libvulkan_freedreno.so" "$out/"
fi
bin="$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/bin"
for lib in "$out"/*.so; do
    "$bin/llvm-strip" --strip-unneeded "$lib"
    "$bin/llvm-readelf" -lW "$lib" | awk '$1=="LOAD"{count++; if($NF!="0x4000" && $NF!="0x10000") bad=1} END{exit (!count || bad)}'
done
(cd "$out" && sha256sum *.so > SHA256SUMS)
