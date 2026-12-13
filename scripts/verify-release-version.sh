#!/usr/bin/env bash
set -euo pipefail

source "$(dirname -- "${BASH_SOURCE[0]}")/release-artifact.sh"

for invalid in 1.2 01.2.3 1.2.3.rc.1 1.2.3.alpha 1.2.3.beta.0 1.2.3.alpha.01 1.2.3-beta.1; do
  if (validate_release_version "$invalid") 2>/dev/null; then
    fail "Accepted invalid version $invalid."
  fi
done

tags=
for version in 0.1.0.alpha.4 0.1.0.alpha.10 0.1.0.beta.1 0.1.0.beta.2 0.1.0 0.1.1.alpha.1 1.0.0; do
  validate_release_version "$version"
  check_release_order "$version" "$tags"
  tags+="v$version"$'\n'
  for previous in $tags; do
    if (check_release_order "${previous#v}" "$tags") 2>/dev/null; then
      fail "Allowed $previous after v$version."
    fi
  done
done
printf '%s\n' 'Release version checks passed.'
