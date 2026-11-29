#!/usr/bin/env bash
# Checks the store listing texts (docs/store/listing/, ticket M11-01, docs/05-conformite-play-store.md §7):
# every variant (ads, offline) and language (fr, en) has its four texts, within the Play Console limits,
# without the words the policy forbids; the ads variant never claims to have no network.
#   scripts/check-store-listing.sh <listing directory>
set -euo pipefail

dir="${1:?usage: check-store-listing.sh <listing directory>}"
[ -d "$dir" ] || { echo "check-store-listing: $dir is not a directory" >&2; exit 2; }

python3 -I - "$dir" <<'PY'
import pathlib, re, sys

root = pathlib.Path(sys.argv[1])
# Play Console limits, in characters.
LIMITS = {"title.txt": 30, "short-description.txt": 80, "full-description.txt": 4000, "release-notes.txt": 500}
# Every variant: words that misdescribe the product (conformité §7).
FORBIDDEN = [r"espion", r"surveill", r"enregistre tout", r"\bspy", r"records? everything"]
# The ads variant reaches the network for its ads: no claim of the contrary.
ADS_FORBIDDEN = [r"sans acc[eè]s [àa] internet", r"z[ée]ro (r[ée]seau|cloud)", r"aucun r[ée]seau",
                 r"hors[- ]ligne", r"sans connexion",
                 r"no internet", r"without (the )?internet", r"zero[- ](network|cloud)", r"no network", r"offline"]

errors = []
for variant in ("ads", "offline"):
    for lang in ("fr", "en"):
        for name, limit in LIMITS.items():
            path = root / variant / lang / name
            if not path.is_file():
                errors.append(f"{path}: missing")
                continue
            text = path.read_text(encoding="utf-8").strip()
            if not text:
                errors.append(f"{path}: empty")
            if len(text) > limit:
                errors.append(f"{path}: {len(text)} characters, limit {limit}")
            patterns = FORBIDDEN + (ADS_FORBIDDEN if variant == "ads" else [])
            for pattern in patterns:
                if re.search(pattern, text, re.IGNORECASE):
                    errors.append(f"{path}: forbidden wording /{pattern}/")

for error in errors:
    print(f"check-store-listing: {error}", file=sys.stderr)
if errors:
    sys.exit(1)
print(f"check-store-listing: OK ({root})")
PY
