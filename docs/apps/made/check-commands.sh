#!/usr/bin/env bash
# Run from the checkout root after packaging the console jar.
set -euo pipefail
app=docs/apps/made
sandbox=$(mktemp -d .docker-target/made-commands.XXXXXXXX)
trap 'rm -rf -- "$sandbox"' EXIT
mkdir -p "$sandbox"/{bin,.made,conf,"$app"}
cp .made/metatron.made.mtron "$sandbox/.made/"
cp "$app/made.instset.mtron" "$sandbox/$app/"
cp -R conf/nanorc "$sandbox/conf/"
for cmd in verify metatron-site; do
    cat >"$sandbox/bin/$cmd" <<'STUB'
#!/bin/sh
echo "fixture $0${*:+ $*}" | tee -a invoked
STUB
    chmod +x "$sandbox/bin/$cmd"
done
cat >"$sandbox/check.steps" <<'STEPS'
WAIT for console features 90
SLEEP 1
MARK verify
SEND /dev/metatron/command/verify()
WAIT_SINCE verify fixture bin/verify 15
SLEEP 1
MARK site
SEND /dev/metatron/command/site()
WAIT_SINCE site fixture bin/metatron-site all 15
STEPS
work="target/${sandbox##*/}"
bin/metatron-docker --harness codex --desc 'Check mADE project command dispatch' build console \
    --cwd "/work/$work" --boot "$app/made.app.mtron" --steps "$work/check.steps" --quiet
printf '%s\n' 'fixture bin/verify' 'fixture bin/metatron-site all' | cmp - "$sandbox/invoked"
