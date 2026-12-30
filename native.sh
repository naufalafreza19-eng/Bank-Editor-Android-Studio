set -e
git clone -q --depth 1 -b v1.3.5 https://github.com/xiph/ogg
git clone -q --depth 1 -b v1.3.7 https://github.com/xiph/vorbis
git clone -q --depth 1 -b r1980 https://github.com/vgmstream/vgmstream vg
cat > ogg/include/ogg/config_types.h <<H
#include <stdint.h>
typedef int16_t ogg_int16_t; typedef uint16_t ogg_uint16_t;
typedef int32_t ogg_int32_t; typedef uint32_t ogg_uint32_t;
typedef int64_t ogg_int64_t; typedef uint64_t ogg_uint64_t;
H
SRC="$(ls ogg/src/*.c) $(ls vorbis/lib/*.c | grep -vE 'barkmel|tone.c|psytune') $(find vg/src -name '*.c') vg/cli/vgmstream_cli.c vg/cli/vgmstream_cli_utils.c vg/cli/wav_utils.c"
BIN=$ANDROID_NDK_LATEST_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin
for p in arm64-v8a:aarch64-linux-android26 armeabi-v7a:armv7a-linux-androideabi26; do
  mkdir -p jni/${p%:*}
  $BIN/${p#*:}-clang -O2 -w -Wno-error=implicit-function-declaration -DVGM_USE_VORBIS -Iogg/include -Ivorbis/include -Ivorbis/lib -Ivg -Ivg/src -Ivg/ext_includes $SRC -lm -o jni/${p%:*}/libvgm.so
done

