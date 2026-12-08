#!/usr/bin/env bash
# Keep full reports as artifacts and surface actionable errors through Checks API.
# This is useful even when the runner log storage is unavailable to the client.
set -uo pipefail
mkdir -p artifacts/diagnostics
# The Gradle log goes to stderr so that only the exit status ends up in the
# command substitution below; capturing the log itself would compare text to 0.
run_gradle() {
  ./gradlew --no-daemon --console=plain "$@" 2>&1 | tee artifacts/diagnostics/gradle.log >&2
  echo "${PIPESTATUS[0]}"
}
result="$(run_gradle "$@")"

# Robolectric downloads its Android framework jar from Maven Central on first use.
# That download intermittently fails on a fresh runner ("Failed to fetch maven
# artifact org.robolectric:android-all-instrumented:..." with an IOException under
# it), which is a network problem, not a test result — retrying the same command is
# the honest response. A compile error or a red test never matches this pattern and
# is reported immediately, unchanged.
attempt=1
while [ "$result" -ne 0 ] && [ "$attempt" -lt 3 ] && grep -qE 'Failed to fetch maven artifact|Received status code 429 from server: Too Many Requests' artifacts/diagnostics/gradle.log; do
  attempt=$((attempt + 1))
  echo "::warning title=Reprise Maven Central::Téléchargement d'artefact Maven échoué (réseau / HTTP 429) ; tentative $attempt/3."
  sleep $((attempt * 15))
  result="$(run_gradle "$@")"
done
if [ "$result" -ne 0 ]; then
  python3 - <<'PY'
from pathlib import Path
lines = Path('artifacts/diagnostics/gradle.log').read_text(errors='replace').splitlines()
errors = [line for line in lines if line.startswith('e: ') or ' Error:' in line or line.startswith('> ') and not line.startswith('> Task')]
message = '\n'.join(errors[:20] + ['--- tail ---'] + lines[-55:])[-15000:]
value = message.replace('%', '%25').replace('\r', '%0D').replace('\n', '%0A')
print(f'::error title=Android build::{value}')
PY
fi
exit "$result"
