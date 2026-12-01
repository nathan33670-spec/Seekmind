#!/usr/bin/env bash
# Tests of scripts/check-forbidden-apis.sh, scripts/check-elf-alignment.sh (ticket M0-04) and
# scripts/check-logcat-content.sh (ticket M10-05), scripts/check-site.sh (ticket M11-02) and
# scripts/check-store-listing.sh (ticket M11-01) and scripts/check-test-results.sh (ticket M10-04).
# Each guard must accept a compliant input and reject a non-compliant one.
set -uo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
repo="$(cd "$here/../.." && pwd)"
work="$(mktemp -d)"; trap 'rm -rf "$work"' EXIT
failures=0

expect() { # expect <description> <expected exit code> <command…>
  local description="$1" expected="$2"; shift 2
  local output; output="$("$@" 2>&1)"; local status=$?
  if [ "$status" -eq "$expected" ]; then
    echo "ok   - $description"
  else
    echo "FAIL - $description (exit $status, expected $expected)"; echo "$output" | sed 's/^/       /'
    failures=$((failures + 1))
  fi
}

# --- check-forbidden-apis.sh -------------------------------------------------------------------
tree() { # tree <name>: a minimal repository with the real rules
  mkdir -p "$work/$1/gradle" && cp "$repo/gradle/forbidden-apis.txt" "$work/$1/gradle/" && echo "$work/$1"
}
put() { mkdir -p "$(dirname "$1")" && cat > "$1"; }

clean="$(tree clean)"
put "$clean/engine/capture/src/main/kotlin/A.kt" <<'K'
package a
// performGlobalAction is mentioned in a comment only
fun read(node: Any) = node.toString()
K
put "$clean/engine/ads/src/main/kotlin/Ads.kt" <<'K'
import com.google.android.gms.ads.AdRequest
val request = AdRequest.Builder().build()
K
put "$clean/core/common/src/main/kotlin/SmLog.kt" <<'K'
import android.util.Log
fun w(tag: String) = Log.w(tag, "count=1")
K
put "$clean/engine/search/src/test/kotlin/T.kt" <<'K'
import java.net.URL // tests are not scanned
K
put "$clean/engine/embedding/src/main/kotlin/fr/corsicajack/seekmind/engine/embedding/runtime/OrtEnvironments.kt" <<'K'
fun get() = OrtEnvironment.getEnvironment().also { it.setTelemetry(false) }
K
expect "forbidden APIs: compliant tree passes" 0 "$repo/scripts/check-forbidden-apis.sh" "$clean"

check_bad() { # check_bad <description> <relative path> <source>
  local t; t="$(tree "bad$RANDOM")"; printf '%s\n' "$3" | put "$t/$2"
  expect "forbidden APIs: rejects $1" 1 "$repo/scripts/check-forbidden-apis.sh" "$t"
}
check_bad "a network API outside engine/ads" "engine/search/src/main/kotlin/N.kt" "val u = java.net.URL(\"https://x\")"
check_bad "the ads SDK outside engine/ads" "feature/paywall/src/main/kotlin/P.kt" "import com.google.android.gms.ads.MobileAds"
check_bad "ad targeting inside engine/ads" "engine/ads/src/main/kotlin/T.kt" "builder.addKeyword(query)"
check_bad "performGlobalAction" "engine/capture/src/main/kotlin/S.kt" "service.performGlobalAction(1)"
check_bad "a gesture" "engine/capture/src/main/kotlin/G.kt" "val g = GestureDescription.Builder()"
check_bad "Bitmap.compress" "engine/ocr/src/main/kotlin/C.kt" "bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)"
check_bad "a file written by the OCR module" "engine/ocr/src/main/kotlin/F.kt" "val out = FileOutputStream(file)"
check_bad "any compress call in the OCR module" "engine/ocr/src/main/kotlin/E.kt" "bitmap.compress(format, 90, out)"
check_bad "an ImageWriter in the capture module" "engine/capture/src/main/kotlin/I.kt" "val writer = ImageWriter.newInstance(surface, 1)"
check_bad "the cache directory in the OCR module" "engine/ocr/src/main/kotlin/D.kt" "val dir = context.cacheDir"
check_bad "a file stream in the capture module" "engine/capture/src/main/kotlin/O.kt" "File(dir, name).outputStream().use { }"
check_bad "MediaStore in the OCR module" "engine/ocr/src/main/kotlin/M.kt" "val uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI"
check_bad "android.util.Log outside core/common" "engine/index/src/main/kotlin/L.kt" "Log.d(\"tag\", text)"
check_bad "a WebView" "feature/search/src/main/kotlin/W.kt" "val view = WebView(context)"
check_bad "the database key turned into text" "core/database/src/main/kotlin/fr/corsicajack/seekmind/core/database/key/K.kt" "val hex = key.joinToString(\"\")"
check_bad "the database key logged" "core/database/src/main/kotlin/fr/corsicajack/seekmind/core/database/key/L.kt" "SmLog.i(TAG, \"key\")"
check_bad "an ONNX Runtime environment outside OrtEnvironments" "engine/embedding/src/main/kotlin/fr/corsicajack/seekmind/engine/embedding/engine/E.kt" "val environment = OrtEnvironment.getEnvironment()"

# --- check-site.sh -----------------------------------------------------------------------------
csp='<meta http-equiv="Content-Security-Policy" content="default-src '"'"'none'"'"'; style-src '"'"'unsafe-inline'"'"'">'
mkdir -p "$work/site-ok" "$work/site-script" "$work/site-remote" "$work/site-todo"
echo "<html><head>$csp</head><body><p>ok</p></body></html>" > "$work/site-ok/index.html"
echo "<html><head>$csp</head><body><script>1</script></body></html>" > "$work/site-script/index.html"
echo "<html><head>$csp</head><body><img src=\"https://cdn.example/x.png\"></body></html>" > "$work/site-remote/index.html"
echo "<html><head>$csp</head><body><span class=\"todo\">[TO FILL IN]</span></body></html>" > "$work/site-todo/index.html"
expect "site: a strict page passes" 0 "$repo/scripts/check-site.sh" "$work/site-ok"
expect "site: a script outside the relay page is rejected" 1 "$repo/scripts/check-site.sh" "$work/site-script"
expect "site: a remote resource is rejected" 1 "$repo/scripts/check-site.sh" "$work/site-remote"
expect "site: a placeholder passes before publication" 0 "$repo/scripts/check-site.sh" "$work/site-todo"
expect "site: a placeholder is rejected for the release" 1 "$repo/scripts/check-site.sh" --release "$work/site-todo"
expect "site: the shipped site passes" 0 "$repo/scripts/check-site.sh" "$repo/site"

# --- check-store-listing.sh --------------------------------------------------------------------
listing() { # listing <name>: a copy of the shipped listing
  cp -r "$repo/docs/store/listing" "$work/$1" && echo "$work/$1"
}
expect "listing: the shipped texts pass" 0 "$repo/scripts/check-store-listing.sh" "$repo/docs/store/listing"
long="$(listing listing-long)"; printf 'SeekMind, le moteur de recherche de votre mémoire\n' > "$long/ads/fr/title.txt"
expect "listing: a title over 30 characters is rejected" 1 "$repo/scripts/check-store-listing.sh" "$long"
claim="$(listing listing-claim)"; printf 'Zéro cloud, tout reste ici.\n' > "$claim/ads/fr/short-description.txt"
expect "listing: « zéro cloud » is rejected for the ads variant" 1 "$repo/scripts/check-store-listing.sh" "$claim"
offline="$(listing listing-offline)"; printf 'Sans accès à Internet.\n' > "$offline/offline/fr/short-description.txt"
expect "listing: the offline variant may say it has no network" 0 "$repo/scripts/check-store-listing.sh" "$offline"
spy="$(listing listing-spy)"; printf 'An app that records everything.\n' > "$spy/offline/en/short-description.txt"
expect "listing: « records everything » is rejected" 1 "$repo/scripts/check-store-listing.sh" "$spy"
missing="$(listing listing-missing)"; rm "$missing/offline/en/release-notes.txt"
expect "listing: a missing text is rejected" 1 "$repo/scripts/check-store-listing.sh" "$missing"

# --- check-logcat-content.sh -------------------------------------------------------------------
logcat() { put "$work/$1.txt"; echo "$work/$1.txt"; }
quiet="$(logcat quiet <<'L'
11-20 01:30:48.877  6298  6315 I CapturePipeline: capture_stored chars=142 ms=38
11-20 01:30:49.001   512   530 I ActivityTaskManager: Displayed fr.corsicajack.seekmind.fixture/.PlainTextActivity
L
)"
leak="$(logcat leak <<'L'
11-20 01:30:48.877  6298  6315 I CapturePipeline: capture_stored chars=142 ms=38
11-20 01:30:48.900  6298  6315 D SearchScreen: query=Zanzibar
L
)"
runner="$(logcat runner <<'L'
11-20 01:30:48.877  6298  6315 E TestRunner: java.lang.AssertionError: timed out waiting for a capture holding SEEKMIND_FIXTURE_SCROLL
L
)"
expect "logcat: a log without captured content passes" 0 "$repo/scripts/check-logcat-content.sh" "$quiet"
expect "logcat: a distinctive word of the fixture is rejected, whatever its case" 1 "$repo/scripts/check-logcat-content.sh" "$leak"
expect "logcat: the test runner's own failure messages are left out" 0 "$repo/scripts/check-logcat-content.sh" "$runner"
expect "logcat: a missing log is an error" 2 "$repo/scripts/check-logcat-content.sh" "$work/absent.txt"

# --- check-test-results.sh --------------------------------------------------------------------
results() { put "$work/$1/flavors/ads/TEST-emulator.xml"; echo "$work/$1"; }
green="$(results results-green <<'X'
<testsuites><testsuite name="a" tests="2" failures="0" errors="0" skipped="1">
  <testcase name="aScreenSeenIsFoundAgain" classname="fr.corsicajack.seekmind.macrobenchmark.MinifiedAppTest" time="61.2" />
  <testcase name="later" classname="fr.corsicajack.seekmind.macrobenchmark.MinifiedAppTest"><skipped /></testcase>
</testsuite></testsuites>
X
)"
crashed="$(results results-crashed <<'X'
<testsuites><testsuite name="android-test" tests="1" failures="1" errors="0" skipped="0">
  <testcase name="testRunFailed" classname="android-test" time="0.000">
    <failure>Test run failed to complete. Instrumentation run failed due to Process crashed.</failure>
  </testcase>
</testsuite></testsuites>
X
)"
failed="$(results results-failed <<'X'
<testsuites><testsuite name="a" tests="1" failures="1" errors="0" skipped="0">
  <testcase name="aScreenSeenIsFoundAgain" classname="MinifiedAppTest"><failure message="Not shown">trace</failure></testcase>
</testsuite></testsuites>
X
)"
skipped="$(results results-skipped <<'X'
<testsuites><testsuite name="a" tests="1" failures="0" errors="0" skipped="1">
  <testcase name="later" classname="MinifiedAppTest"><skipped /></testcase>
</testsuite></testsuites>
X
)"
mkdir -p "$work/results-empty"
expect "test results: passed tests pass" 0 "$repo/scripts/check-test-results.sh" "$green"
expect "test results: a crashed instrumentation reported as success is rejected" 1 "$repo/scripts/check-test-results.sh" "$crashed"
expect "test results: a failed test is rejected" 1 "$repo/scripts/check-test-results.sh" "$failed"
expect "test results: a run where no test passed is rejected" 1 "$repo/scripts/check-test-results.sh" "$skipped"
expect "test results: a run without reports is rejected" 1 "$repo/scripts/check-test-results.sh" "$work/results-empty"
expect "test results: a missing directory is an error" 2 "$repo/scripts/check-test-results.sh" "$work/results-absent"

# --- check-elf-alignment.sh --------------------------------------------------------------------
if command -v gcc >/dev/null && command -v objdump >/dev/null; then
  printf 'int seekmind_probe(void) { return 1; }\n' > "$work/probe.c"
  apk() { # apk <name> <max page size> [<abi directory>]
    mkdir -p "$work/$1/lib/${3:-x86_64}"
    gcc -shared -fPIC -O2 -Wl,-z,max-page-size="$2" -o "$work/$1/lib/${3:-x86_64}/libprobe.so" "$work/probe.c"
    (cd "$work/$1" && zip -q -r "$work/$1.apk" lib)
    echo "$work/$1.apk"
  }
  good="$(apk aligned16k 16384)"; bad="$(apk aligned4k 4096)"
  expect "ELF alignment: 16 KB aligned library passes" 0 env SKIP_ZIPALIGN=1 "$repo/scripts/check-elf-alignment.sh" "$good"
  expect "ELF alignment: 4 KB aligned library is rejected" 1 env SKIP_ZIPALIGN=1 "$repo/scripts/check-elf-alignment.sh" "$bad"
  # The host compiler builds a 64-bit library; only the directory decides which ABI the script sees.
  bad32="$(apk aligned4k32 4096 armeabi-v7a)"
  expect "ELF alignment: 4 KB aligned 32-bit library is only reported" 0 env SKIP_ZIPALIGN=1 "$repo/scripts/check-elf-alignment.sh" "$bad32"
else
  echo "skip - ELF alignment tests (gcc or objdump missing)"
fi

[ "$failures" -eq 0 ] && echo "All guard script tests passed." || { echo "$failures guard script test(s) failed."; exit 1; }
