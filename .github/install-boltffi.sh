#!/usr/bin/env bash
# Downloads one boltffi CLI release archive, checks its SHA-256 and puts the binary on the PATH.
#
# Usage: install-boltffi.sh <archive name>, for example boltffi-linux-x86_64.tar.gz.
# Needs BOLTFFI_VERSION (a release tag), GH_TOKEN and GITHUB_PATH, which GitHub Actions sets.
# Stops with an error when the checksum does not match.
set -euo pipefail

archive="$1"
dir="${RUNNER_TEMP}/boltffi"
mkdir -p "${dir}"
cd "${dir}"

gh release download "${BOLTFFI_VERSION}" -R boltffi/boltffi -p "${archive}" -p "${archive}.sha256" --clobber
if command -v sha256sum >/dev/null; then
    sha256sum -c "${archive}.sha256"
else
    shasum -a 256 -c "${archive}.sha256"
fi

case "${archive}" in
    *.zip) 7z x -y "${archive}" >/dev/null ;;
    *) tar -xzf "${archive}" ;;
esac

echo "${dir}" >> "${GITHUB_PATH}"
"${dir}/boltffi" --version
