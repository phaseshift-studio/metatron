#!/bin/sh
# Run from a linked checkout to exercise the paths Spotless resolves inside Docker.
set -eu
cd "$(dirname "$0")/../.."
test -f .git
METATRON_BUILD_REMOTE=0 bin/metatron-docker build shell '
    set -eu
    admin=$(git -C /work rev-parse --absolute-git-dir)
    recorded=$(dirname "$(cat "$admin/gitdir")")
    test "$recorded" = "$(git -C "$recorded" rev-parse --show-toplevel)"
    test /work/pom.xml -ef "$recorded/pom.xml"
    case ",$(findmnt -no OPTIONS --target "$admin")," in
        *,ro,*) ;;
        *) echo "expected read-only Git metadata at $admin" >&2; exit 1 ;;
    esac'
