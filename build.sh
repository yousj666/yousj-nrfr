#!/usr/bin/env bash
# Yousj Nrfr 编译脚本（纯 Java，无 Gradle）：aapt2 + javac + d8 + apksigner
# 大阪 ARM 机器上 aapt2 是 x86_64，经 qemu-x86_64-static + sysroot 运行。
set -euo pipefail
PROJ="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_SDK:-/opt/android-sdk}"
BT="$SDK/build-tools/36.0.0"
ANDROID_JAR="${ANDROID_JAR:-$SDK/platforms/android-37.2/android.jar}"
[ -f "$ANDROID_JAR" ] || ANDROID_JAR="$(find "$SDK/platforms" -name android.jar | sort | tail -1)"
KEYSTORE="${KEYSTORE:-/root/signing/yousj-release.jks}"
KEY_ALIAS="${KEY_ALIAS:-yousj}"
PASS_FILE="${PASS_FILE:-/root/signing/pass.txt}"
VER_NAME="$(python3 -c "import re,pathlib;print(re.search(r'versionName=\"([^\"]+)\"',pathlib.Path('$PROJ/AndroidManifest.xml').read_text()).group(1))")"
OUT="$PROJ/YousjNrfr-v${VER_NAME}.apk"
WORK="$(mktemp -d /tmp/yousj-nrfr-build.XXXXXX)"
trap 'rm -rf "$WORK"' EXIT

run_aapt2() {
  if [ "$(uname -m)" = "aarch64" ]; then
    qemu-x86_64-static -L /usr/x86_64-linux-gnu "$BT/aapt2" "$@"
  else
    "$BT/aapt2" "$@"
  fi
}

mkdir -p "$WORK/compiled" "$WORK/gen" "$WORK/stub_classes" "$WORK/classes" "$WORK/dex"

# 1. 资源编译 + 链接
run_aapt2 compile --dir "$PROJ/res" -o "$WORK/compiled/res.zip"
run_aapt2 link -I "$ANDROID_JAR" --manifest "$PROJ/AndroidManifest.xml" \
  --java "$WORK/gen" --min-sdk-version 26 --target-sdk-version 35 \
  --auto-add-overlay -o "$WORK/unsigned.apk" "$WORK/compiled/res.zip"

# 2. 编译期 stub（隐藏 API 签名，不进 DEX）
find "$PROJ/stubs" -name "*.java" > "$WORK/stubs.list"
javac --release 11 -encoding UTF-8 -cp "$ANDROID_JAR" \
  -d "$WORK/stub_classes" @"$WORK/stubs.list"

# 3. 编译源码
find "$PROJ/src" -name "*.java" > "$WORK/sources.list"
find "$WORK/gen" -name "*.java" >> "$WORK/sources.list"
javac --release 11 -encoding UTF-8 -cp "$ANDROID_JAR:$WORK/stub_classes" \
  -d "$WORK/classes" @"$WORK/sources.list"

# 4. Dex
find "$WORK/classes" -name "*.class" > "$WORK/classes.list"
java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --min-api 26 --lib "$ANDROID_JAR" \
  --output "$WORK/dex" @"$WORK/classes.list"

# 5. 打包（resources.arsc STORED + 4 字节对齐）
python3 - "$WORK/unsigned.apk" "$WORK/dex/classes.dex" "$WORK/aligned.apk" <<'PY'
import sys, zipfile
in_apk, dex_path, out_apk = sys.argv[1], sys.argv[2], sys.argv[3]
def write_aligned(zout, filename, data, ctype):
    zi = zipfile.ZipInfo(filename)
    zi.compress_type = ctype
    if ctype == zipfile.ZIP_STORED:
        pos = zout.fp.tell()
        pad = (4 - ((pos + 30 + len(filename.encode())) % 4)) % 4
        if pad:
            zi.extra = b"\x00" * pad
    zout.writestr(zi, data)
with zipfile.ZipFile(in_apk) as zin, zipfile.ZipFile(out_apk, "w") as zout:
    for item in zin.infolist():
        data = zin.read(item.filename)
        ctype = zipfile.ZIP_STORED if item.filename == "resources.arsc" else item.compress_type
        write_aligned(zout, item.filename, data, ctype)
    with open(dex_path, "rb") as f:
        write_aligned(zout, "classes.dex", f.read(), zipfile.ZIP_DEFLATED)
PY

# 6. 签名（固定签名钥匙，密码只从文件读，不打印）
KS_PASS="$(tr -d '\n' < "$PASS_FILE")"
java -cp "$BT/lib/apksigner.jar" com.android.apksigner.ApkSignerTool sign \
  --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --ks-key-alias "$KEY_ALIAS" --out "$OUT" "$WORK/aligned.apk"
java -cp "$BT/lib/apksigner.jar" com.android.apksigner.ApkSignerTool verify --verbose "$OUT" | head -8
ls -lh "$OUT"
sha256sum "$OUT"
