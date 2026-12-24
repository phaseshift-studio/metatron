# bin/lib/build_password.sh — the build password that unlocks this machine (booger) as a build
# host for an unprivileged caller.
#
# This machine takes builds only from root, or from a caller who presents the build password
# as METATRON_BUILD_PASSWORD: agents run unprivileged (in the container or as their own user),
# so keeping them off it is what makes "no AI builds on booger" true — unless the human hands
# an agent the password.
#
# The expected hash is NOT in this repository: it is machine-local, one line, in the gitignored
# ${METATRON_BUILD_PASSWORD_FILE:-$HOME/.config/metatron/build-password.sha256} (the password's
# SHA-256), or in METATRON_BUILD_PASSWORD_SHA256 for a caller that sets it. Without either the
# gate is closed (root still builds). The password itself is never written to a file or printed:
# ask the human for it.
#
# Sourced by bin/metatron-remote and bin/metatron-docker (POSIX sh).
build_password_sha256() {
    if [ -n "${METATRON_BUILD_PASSWORD_SHA256:-}" ]; then
        printf '%s' "$METATRON_BUILD_PASSWORD_SHA256"
        return 0
    fi
    _bp_file="${METATRON_BUILD_PASSWORD_FILE:-${HOME:-}/.config/metatron/build-password.sha256}"
    [ -r "$_bp_file" ] || return 1
    tr -d ' \t\r\n' < "$_bp_file"
}

build_password_ok() {
    [ -n "${METATRON_BUILD_PASSWORD:-}" ] || return 1
    _bp_expected="$(build_password_sha256)" || return 1
    [ -n "$_bp_expected" ] || return 1
    _bp_hash=""
    if command -v sha256sum >/dev/null 2>&1; then
        _bp_hash="$(printf '%s' "$METATRON_BUILD_PASSWORD" | sha256sum | awk '{print $1}')"
    elif command -v shasum >/dev/null 2>&1; then
        _bp_hash="$(printf '%s' "$METATRON_BUILD_PASSWORD" | shasum -a 256 | awk '{print $1}')"
    elif command -v openssl >/dev/null 2>&1; then
        _bp_hash="$(printf '%s' "$METATRON_BUILD_PASSWORD" | openssl dgst -sha256 | awk '{print $NF}')"
    else
        return 1
    fi
    [ "$_bp_hash" = "$_bp_expected" ]
}
