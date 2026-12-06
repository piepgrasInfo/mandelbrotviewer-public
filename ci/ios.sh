#!/bin/bash
# The iOS jobs of MandelbrotViewer. They run on a Mac, from the repository root:
#
#   ci/ios.sh build                     the check that costs nothing: Kotlin framework for the device,
#                                       xcodegen, xcodebuild for a generic iPhone - unsigned, with the UI
#                                       tests compiled. Run it after every change to Swift, project.yml
#                                       or iosMain.
#   ci/ios.sh simulator                 the shared Kotlin tests on the iOS Simulator, then the UI smoke
#                                       walk (SmokeTests.swift): one screenshot per step, the
#                                       accessibility trees, a video, the Simulator log. Needs a Mac
#                                       whose Simulator runs arm64 code - Apple silicon, or GitHub's
#                                       macOS runner (.github/workflows/ios-simulator.yml, by hand only).
#   ci/ios.sh device                    the same smoke walk on the iPhone on this Mac's USB port.
#   ci/ios.sh signing [create] [force]  fastlane match: fetch the App Store certificate and profiles;
#                                       "create" makes what is missing at Apple, "force" renews profiles
#                                       Apple still calls valid. Prints each profile's App Groups.
#   ci/ios.sh testflight [no-upload]    the App Store build, signed with the match profiles, uploaded
#                                       to TestFlight; "no-upload" stops after the signed .ipa.
#   ci/ios.sh screenshots               fastlane deliver: fastlane/screenshots/<language>/ into the
#                                       editable version in App Store Connect.
#
# Normally started over ssh by mac_ci.py of the app-port-apple skill, which pushes the commit to
# build, sets the tool paths and hands in the secrets as environment variables (never files in the
# repository): ASC_KEY_ID, ASC_ISSUER_ID, ASC_KEY_P8 (base64 of the .p8), MATCH_PASSWORD,
# MATCH_GIT_PRIVATE_KEY, KEYCHAIN_PASSWORD (the Mac account's password: over ssh the login keychain
# is locked) and APPLE_TEAM_ID. Everything a job leaves behind is in $IOS_RESULTS (build/ios).
set -euo pipefail

TARGET="MandelbrotViewer"
IOS_DIR="iosApp"
SHARED=":shared"
SHARED_DIR="shared"
MIN_IOS="17.0"
# The Simulator the Kotlin tests and the UI tests run on. IOS_RUNTIME empty: the newest iOS runtime
# this Mac has. The GitHub workflow pins both (StoreKit test sessions are refused on some runtimes).
IOS_SIMULATOR="${IOS_SIMULATOR:-iPhone 17}"
IOS_RUNTIME="${IOS_RUNTIME:-}"

cd "$(dirname "$0")/.."
ROOT="$PWD"
RESULTS="${IOS_RESULTS:-$ROOT/build/ios}"
DERIVED="${IOS_DERIVED_DATA:-$ROOT/build/ios-derived}"
export IOS_RESULTS="$RESULTS" IOS_DERIVED_DATA="$DERIVED"   # the fastlane lanes write there too
PROJECT="$IOS_DIR/$TARGET.xcodeproj"
export LANG="${LANG:-en_US.UTF-8}" LC_ALL="${LC_ALL:-en_US.UTF-8}"
export FASTLANE_SKIP_UPDATE_CHECK=1 FASTLANE_HIDE_CHANGELOG=1
# fastlane asks xcodebuild for the build settings and gives up after 3 seconds, four times over: a
# slow Mac, or a project whose Swift packages have to be resolved first, needs longer than that.
export FASTLANE_XCODEBUILD_SETTINGS_TIMEOUT="${FASTLANE_XCODEBUILD_SETTINGS_TIMEOUT:-120}"
export FASTLANE_XCODEBUILD_SETTINGS_RETRIES="${FASTLANE_XCODEBUILD_SETTINGS_RETRIES:-3}"

step() { echo; echo "==> $*"; }
fail() { echo "error: $*" >&2; exit 1; }
need() { for tool in "$@"; do command -v "$tool" > /dev/null || fail "$tool is not installed on this Mac (mac_ci.py setup)"; done; }
need_env() {
  local missing="" name
  for name in "$@"; do [ -n "${!name:-}" ] || missing="$missing $name"; done
  [ -z "$missing" ] || fail "not set:$missing - start the job through mac_ci.py, which reads them from the key directory"
}

# match clones the certificates repository over ssh; this is GitHub's published Ed25519 key.
pin_github_host_key() {
  mkdir -p ~/.ssh && chmod 700 ~/.ssh
  grep -qs "^github.com ssh-ed25519 " ~/.ssh/known_hosts ||
    echo "github.com ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIOMqqnkVzrm0SdG6UOoqKLsabgH5C9okWi0dh2l9GKJl" >> ~/.ssh/known_hosts
}

generate_project() {
  step "xcodegen generate"
  need xcodegen xcodebuild
  xcodebuild -version
  (cd "$IOS_DIR" && xcodegen generate)
}

# The result bundle holds every screenshot and tree the smoke walk attached. Export them under the
# names the test gave them: on a device this is the only copy (the phone cannot write to the Mac's
# disk), on the Simulator it duplicates what $SCREENSHOT_DIR already has.
export_attachments() {
  local bundle="$RESULTS/$TARGET.xcresult"
  [ -d "$bundle" ] || return 0
  rm -rf "$RESULTS/attachments"
  xcrun xcresulttool export attachments --path "$bundle" --output-path "$RESULTS/attachments" > /dev/null 2>&1 || return 0
  python3 - "$RESULTS/attachments" "$RESULTS/screenshots" <<'PY' || true
import json, os, re, shutil, sys
source, target = sys.argv[1], sys.argv[2]
os.makedirs(target, exist_ok=True)
with open(os.path.join(source, "manifest.json")) as handle:
    manifest = json.load(handle)
for test in manifest:
    for item in test.get("attachments", []):
        exported = item.get("exportedFileName")
        name = item.get("suggestedHumanReadableName") or exported
        if not exported or not name:
            continue
        # "01-first-screen_0_<UUID>.png" -> "01-first-screen.png"
        name = re.sub(r"_\d+_[0-9A-Fa-f-]{36}(?=\.[A-Za-z0-9]+$)", "", name)
        destination = os.path.join(target, name)
        if not os.path.exists(destination):
            shutil.copyfile(os.path.join(source, exported), destination)
PY
}

job_build() {
  mkdir -p "$RESULTS"
  # Linked here, on its own, so that a Kotlin error reads as one and the memory peak of the link
  # does not coincide with Swift compilation; Xcode's pre-build script then finds it up to date.
  step "Kotlin framework (Debug, device)"
  ./gradlew "$SHARED:linkDebugFrameworkIosArm64" --console=plain
  generate_project
  step "xcodebuild build-for-testing (generic iPhone, unsigned)"
  # The whole log goes to the results; the terminal gets the lines that say what went wrong.
  xcodebuild \
    -project "$PROJECT" -scheme "$TARGET" -configuration Debug \
    -destination "generic/platform=iOS" -derivedDataPath "$DERIVED" \
    CODE_SIGNING_ALLOWED=NO \
    build-for-testing > "$RESULTS/xcodebuild.log" 2>&1 || true
  grep -E "error:|^ld: |Undefined symbols|^e: |FAILED|^\*\* " "$RESULTS/xcodebuild.log" | grep -v "^note:" | head -80 || true
  grep -q "\*\* TEST BUILD SUCCEEDED \*\*" "$RESULTS/xcodebuild.log" ||
    fail "the device build failed - the errors are above, the whole log is xcodebuild.log in the results"
  echo "The device build is green: the Kotlin framework, the generated project, Swift and the UI tests compile and link."
}

pick_simulator() {
  xcrun simctl list devices available --json | IOS_SIMULATOR="$IOS_SIMULATOR" IOS_RUNTIME="$IOS_RUNTIME" python3 -c '
import json, os, sys
name, runtime = os.environ["IOS_SIMULATOR"], os.environ["IOS_RUNTIME"]
devices = json.load(sys.stdin)["devices"]
runtimes = sorted((r for r in devices if ".iOS-" in r),
                  key=lambda r: [int(n) for n in r.rsplit("iOS-", 1)[1].split("-")], reverse=True)
if runtime:
    runtimes = [r for r in runtimes if r.endswith("." + runtime)]
for candidate in runtimes:
    for device in devices[candidate]:
        if device["name"] == name:
            print(device["udid"], candidate.rsplit(".", 1)[1])
            sys.exit(0)
sys.exit("no available Simulator named %s on %s; iOS runtimes on this Mac: %s"
         % (name, runtime or "any iOS runtime", ", ".join(r.rsplit(".", 1)[1] for r in devices if ".iOS-" in r) or "none"))
'
}

job_simulator() {
  [ "$(uname -m)" = "arm64" ] || fail "this Mac is $(uname -m): its Simulator runs Intel code, and the shared Kotlin code has no \
Intel Simulator target (Compose Multiplatform publishes none). The Simulator job runs on an Apple-silicon Mac or on \
GitHub's macOS runner (ios-simulator.yml, by hand); 'build' and 'device' work here."
  mkdir -p "$RESULTS/screenshots"
  local picked
  picked="$(pick_simulator)"   # udid stays global: the exit trap reads it after this function has returned
  udid="${picked%% *}"
  echo "Using $IOS_SIMULATOR on ${picked##* } ($udid)"

  collect() {
    local status=$?
    set +e
    step "Stop recording and collect logs"
    if [ -f "$RESULTS/recordvideo.pid" ]; then kill -INT "$(cat "$RESULTS/recordvideo.pid")" 2> /dev/null; sleep 3; fi
    xcrun simctl spawn "$udid" log show --last 60m --style compact \
      --predicate "process BEGINSWITH \"$TARGET\"" > "$RESULTS/simulator.log" 2>&1
    export_attachments
    for kind in reports/tests test-results; do
      [ -d "$SHARED_DIR/build/$kind/iosSimulatorArm64Test" ] &&
        mkdir -p "$RESULTS/kotlin-$kind" && cp -R "$SHARED_DIR/build/$kind/iosSimulatorArm64Test" "$RESULTS/kotlin-$kind/"
    done
    xcrun simctl shutdown "$udid" > /dev/null 2>&1
    exit $status
  }
  trap collect EXIT

  step "Shared Kotlin tests on the iOS Simulator"
  IOS_SIMULATOR="$udid" ./gradlew "$SHARED:iosSimulatorArm64Test" --console=plain
  generate_project
  step "Boot the Simulator and start recording"
  xcrun simctl boot "$udid" || true
  xcrun simctl bootstatus "$udid" -b
  nohup xcrun simctl io "$udid" recordVideo --codec=h264 --force "$RESULTS/ui-test.mov" > "$RESULTS/recordvideo.log" 2>&1 &
  echo $! > "$RESULTS/recordvideo.pid"
  step "Build and run the UI smoke walk"
  rm -rf "$RESULTS/$TARGET.xcresult"
  TEST_RUNNER_SCREENSHOT_DIR="$RESULTS/screenshots" xcodebuild \
    -project "$PROJECT" -scheme "$TARGET" \
    -destination "id=$udid" -derivedDataPath "$DERIVED" \
    -resultBundlePath "$RESULTS/$TARGET.xcresult" \
    CODE_SIGNING_ALLOWED=NO \
    test 2>&1 | tee "$RESULTS/xcodebuild.log"
}

# "Name (17.5) (00008030-000A1B2C3D4E5F26)" lines between "== Devices ==" and the next heading;
# the Mac itself is listed there too, without an OS version.
connected_iphone() {
  xcrun xctrace list devices 2> /dev/null | IOS_DEVICE_UDID="${IOS_DEVICE_UDID:-}" python3 -c '
import os, re, sys
wanted, section, found = os.environ["IOS_DEVICE_UDID"], "", []
for line in sys.stdin:
    line = line.strip()
    if line.startswith("=="):
        section = line
        continue
    match = re.match(r"(.+) \((\d+(?:\.\d+)*)\) \(([0-9A-Fa-f-]{24,40})\)$", line)
    if section == "== Devices ==" and match and (not wanted or wanted == match.group(3)):
        found.append(match.groups())
if not found:
    sys.exit("no iPhone" + (" with the UDID " + wanted if wanted else "") + " is connected to this Mac and trusted "
             "(plug it in, unlock it, answer \"Trust This Computer\")")
print("\t".join(found[0]))
'
}

job_device() {
  need_env ASC_KEY_ID ASC_ISSUER_ID ASC_KEY_P8 APPLE_TEAM_ID
  mkdir -p "$RESULTS/screenshots"
  local found name os udid
  found="$(connected_iphone)"
  IFS=$'\t' read -r name os udid <<< "$found"
  echo "Using $name, iOS $os ($udid)"
  if [ "${os%%.*}" -lt "${MIN_IOS%%.*}" ]; then
    fail "$name runs iOS $os, the app needs iOS $MIN_IOS or later (project.yml). A test phone can only show an app \
whose minimum iOS it meets; lowering the minimum is a product decision (apple.min_ios), not a build setting."
  fi
  generate_project

  # Development signing is Xcode's own, authenticated with the team's API key: it makes the
  # development certificate (into the login keychain), registers this phone and manages the
  # profiles of the app, its extensions and the UI-test runner. The App Store profiles of match
  # are not touched.
  key_dir="$(mktemp -d)"   # global: the exit trap removes it after this function has returned
  cleanup() { local status=$?; set +e; rm -rf "$key_dir"; export_attachments; exit $status; }
  trap cleanup EXIT
  (umask 077; printf %s "$ASC_KEY_P8" | openssl base64 -d -A > "$key_dir/AuthKey_$ASC_KEY_ID.p8")
  if [ -n "${KEYCHAIN_PASSWORD:-}" ]; then
    security unlock-keychain -p "$KEYCHAIN_PASSWORD" ~/Library/Keychains/login.keychain-db
  fi

  step "Build, install and run the UI smoke walk on $name"
  rm -rf "$RESULTS/$TARGET.xcresult"
  xcodebuild \
    -project "$PROJECT" -scheme "$TARGET" \
    -destination "id=$udid" -derivedDataPath "$DERIVED" \
    -resultBundlePath "$RESULTS/$TARGET.xcresult" \
    -allowProvisioningUpdates -allowProvisioningDeviceRegistration \
    -authenticationKeyPath "$key_dir/AuthKey_$ASC_KEY_ID.p8" \
    -authenticationKeyID "$ASC_KEY_ID" -authenticationKeyIssuerID "$ASC_ISSUER_ID" \
    DEVELOPMENT_TEAM="$APPLE_TEAM_ID" CODE_SIGN_STYLE=Automatic \
    test 2>&1 | tee "$RESULTS/xcodebuild.log"
}

job_signing() {
  need fastlane
  need_env ASC_KEY_ID ASC_ISSUER_ID ASC_KEY_P8 MATCH_PASSWORD MATCH_GIT_PRIVATE_KEY
  local create=false force=false word
  for word in "$@"; do
    case "$word" in create) create=true ;; force) force=true ;; *) fail "signing: unknown word '$word' (create, force)" ;; esac
  done
  pin_github_host_key
  step "fastlane match (create: $create, force: $force)"
  fastlane ios signing "create:$create" "force:$force"
}

job_testflight() {
  need fastlane
  need_env ASC_KEY_ID ASC_ISSUER_ID ASC_KEY_P8 MATCH_PASSWORD MATCH_GIT_PRIVATE_KEY
  local upload=true word
  for word in "$@"; do
    case "$word" in no-upload) upload=false ;; *) fail "testflight: unknown word '$word' (no-upload)" ;; esac
  done
  mkdir -p "$RESULTS/release"
  pin_github_host_key
  generate_project
  # The optimized Kotlin/Native link is the memory peak of the whole build. Run it here, on its
  # own, instead of inside Xcode's archive where it competes with Swift compilation. Xcode's
  # pre-build script (embedAndSignAppleFrameworkForXcode) then finds it up to date.
  step "Kotlin framework (Release, device)"
  ./gradlew "$SHARED:linkReleaseFrameworkIosArm64" --console=plain
  step "fastlane ios beta (upload: $upload)"
  fastlane ios beta "upload:$upload"
  # The debug symbols of exactly this build: the only way to read a crash report from it.
  ls "$RESULTS"/release/*.dSYM.zip > /dev/null 2>&1 || fail "the build left no dSYM in $RESULTS/release"
  echo "build number: $(cat "$RESULTS/release/build-number.txt" 2> /dev/null || echo '?')"
}

job_screenshots() {
  need fastlane
  need_env ASC_KEY_ID ASC_ISSUER_ID ASC_KEY_P8
  local count
  count=$(find fastlane/screenshots -name "*.png" 2> /dev/null | wc -l | tr -d " ")
  [ "$count" != "0" ] || fail "no PNG under fastlane/screenshots/ - nothing to upload"
  step "fastlane deliver: $count screenshots"
  fastlane ios screenshots
}

job="${1:-}"
[ $# -gt 0 ] && shift
case "$job" in
  build) job_build "$@" ;;
  simulator) job_simulator "$@" ;;
  device) job_device "$@" ;;
  signing) job_signing "$@" ;;
  testflight) job_testflight "$@" ;;
  screenshots) job_screenshots "$@" ;;
  *) sed -n '2,/^set -euo/p' "$0" | sed -e '$d' -e 's/^# \{0,1\}//'; exit 2 ;;
esac
