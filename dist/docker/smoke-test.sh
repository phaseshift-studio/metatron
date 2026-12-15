#!/usr/bin/env bash
# Verify a built metatron image through the shipped compose.yaml.
#
# Usage:
#   dist/docker/smoke-test.sh [IMAGE]
#
# IMAGE defaults to $METATRON_IMAGE or metatron:dev (what bin/metatron-docker image
# builds); CI passes its own tag explicitly.  The test starts the compose
# deployment in its own project/container/volume on free host ports, waits for the
# HTTP surface (/, /portal) and websocket handshakes on /mtron and /portal (the page's session), checks the boot
# marker in the log, and always tears down what it created.  It intentionally runs
# the real boot/docker.boot.mtron over the real image: a boot that completes without
# binding its servers is the failure this test exists to catch.
set -euo pipefail

REPO="$(cd "$(dirname "$0")/../.." && pwd)"
COMPOSE="$REPO/dist/docker/compose.yaml"
IMAGE="${1:-${METATRON_IMAGE:-metatron:dev}}"
PROJECT="${METATRON_SMOKE_PROJECT:-metatron-smoke-$$}"
CONTAINER="$PROJECT"
VOLUME="${PROJECT}-state"
NETWORK="${PROJECT}-net"
DATA="$(mktemp -d "${TMPDIR:-/tmp}/metatron-smoke.XXXXXX")"
TIMEOUT="${METATRON_SMOKE_TIMEOUT:-180}"
DOCKER_SOCK=/var/run/docker.sock

if ! docker image inspect "$IMAGE" >/dev/null 2>&1; then
    echo "smoke: image not found: $IMAGE" >&2
    echo "smoke: build it with: bin/metatron-docker image  (tags metatron:dev)" >&2
    echo "smoke: or pass an existing tag / set METATRON_IMAGE: dist/docker/smoke-test.sh <image>" >&2
    exit 2
fi
if [ ! -S "$DOCKER_SOCK" ]; then
    echo "smoke: $DOCKER_SOCK not found — the compose boot needs the host socket" >&2
    exit 2
fi

# The two probes need distinct free ports; hold both while allocating so they cannot coincide.
read -r HTTP_PORT WS_PORT < <(python3 - <<'PY'
import socket
socks = []
for _ in range(2):
    s = socket.socket()
    s.bind(("127.0.0.1", 0))
    socks.append(s)
print(socks[0].getsockname()[1], socks[1].getsockname()[1])
for s in socks:
    s.close()
PY
)
if [ "$(uname -s)" = Darwin ]; then
    DOCKER_GID="$(stat -f '%g' "$DOCKER_SOCK")"
else
    DOCKER_GID="$(stat -c '%g' "$DOCKER_SOCK")"
fi

# The boot's sqlite helper drives the host daemon and names its stack "metatron".
# Remember whether that stack already existed so cleanup never removes a real one.
HAD_METATRON=0
docker inspect metatron >/dev/null 2>&1 && HAD_METATRON=1
HAD_METATRON_NETWORK=0
docker network inspect metatron_default >/dev/null 2>&1 && HAD_METATRON_NETWORK=1

cleanup() {
    set +e
    docker compose -f "$COMPOSE" -p "$PROJECT" down -v --remove-orphans >/dev/null 2>&1
    docker rm -f "$CONTAINER" "${PROJECT}-probe" >/dev/null 2>&1
    if [ "$HAD_METATRON" = 0 ] && docker inspect metatron >/dev/null 2>&1; then
        docker rm -f metatron >/dev/null 2>&1
    fi
    if [ "$HAD_METATRON_NETWORK" = 0 ] && docker network inspect metatron_default >/dev/null 2>&1; then
        docker network rm metatron_default >/dev/null 2>&1
    fi
    rm -rf "$DATA" >/dev/null 2>&1
}
trap cleanup EXIT INT TERM

export METATRON_IMAGE="$IMAGE"
export COMPOSE_PROJECT_NAME="$PROJECT"
export METATRON_CONTAINER="$CONTAINER"
# network_mode: host keeps the host's /etc/hosts, so a fresh custom hostname does not resolve for
# InetAddress.getLocalHost(); localhost is always there. Override with METATRON_SMOKE_HOSTNAME.
export METATRON_HOSTNAME="${METATRON_SMOKE_HOSTNAME:-localhost}"
export METATRON_STATE_VOLUME="$VOLUME"
export METATRON_NETWORK="$NETWORK"
export METATRON_HTTP_PORT="$HTTP_PORT"
export METATRON_WS_PORT="$WS_PORT"
export METATRON_DATA="$DATA"
export METATRON_DOCKER_GID="$DOCKER_GID"
export METATRON_BIND_IP="${METATRON_BIND_IP:-0.0.0.0}"

echo "==> docker compose up -d (image=$IMAGE, project=$PROJECT, ports http=$HTTP_PORT ws=$WS_PORT)"
docker compose -f "$COMPOSE" -p "$PROJECT" up -d

failed=0
# Probe from a host-network container: the compose service binds the host's network namespace, and
# running the probe there works even when this script itself runs inside a container.
if ! docker run --rm -i --name "${PROJECT}-probe" --network host --entrypoint python3 \
        "$IMAGE" - "$HTTP_PORT" "$WS_PORT" "$TIMEOUT" <<'PY'
import base64
import os
import socket
import sys
import time
import urllib.request

http_port, ws_port, timeout = int(sys.argv[1]), int(sys.argv[2]), float(sys.argv[3])
base = f"http://127.0.0.1:{http_port}"
deadline = time.time() + timeout
last = "no probe ran"


def get(path):
    with urllib.request.urlopen(urllib.request.Request(base + path), timeout=5) as response:
        return response.status, response.read()


def websocket(path):
    key = base64.b64encode(os.urandom(16)).decode()
    with socket.create_connection(("127.0.0.1", ws_port), timeout=5) as sock:
        sock.sendall(
            (
                f"GET {path} HTTP/1.1\r\n"
                f"Host: 127.0.0.1:{ws_port}\r\n"
                "Upgrade: websocket\r\n"
                "Connection: Upgrade\r\n"
                f"Sec-WebSocket-Key: {key}\r\n"
                "Sec-WebSocket-Version: 13\r\n\r\n"
            ).encode()
        )
        data = b""
        while b"\r\n\r\n" not in data:
            chunk = sock.recv(4096)
            if not chunk:
                break
            data += chunk
    return data.split(b"\r\n", 1)[0].decode("latin1")


while time.time() < deadline:
    try:
        status, body = get("/")
        if not (200 <= status < 300 and body):
            last = f"GET / -> {status}"
            time.sleep(2)
            continue
        portal_status, portal_body = get("/portal")
        if not (200 <= portal_status < 300 and portal_body):
            last = f"GET /portal -> {portal_status}"
            time.sleep(2)
            continue
        line = websocket("/mtron")
        if " 101 " not in line:
            last = f"websocket /mtron -> {line}"
            time.sleep(2)
            continue
        # the page served at /portal opens its session here: a boot that serves the page and no session fails
        line = websocket("/portal")
        if " 101 " not in line:
            last = f"websocket /portal -> {line}"
            time.sleep(2)
            continue
        print(f"ok: GET / {status}, GET /portal {portal_status}, websocket /mtron 101, websocket /portal 101")
        sys.exit(0)
    except Exception as error:  # the server is still booting or binding
        last = repr(error)
    time.sleep(2)

print(f"smoke probe failed: {last}", file=sys.stderr)
sys.exit(1)
PY
then
    failed=1
fi

if [ "$failed" = 0 ]; then
    boot_deadline=$((SECONDS + TIMEOUT))
    until docker logs "$CONTAINER" 2>&1 | grep -F 'docker boot complete' >/dev/null; do
        if [ "$SECONDS" -ge "$boot_deadline" ]; then
            echo "smoke: server answered but its log lacks the boot-complete marker" >&2
            failed=1
            break
        fi
        if [ "$(docker inspect -f '{{.State.Running}}' "$CONTAINER" 2>/dev/null || true)" != "true" ]; then
            echo "smoke: container exited before its boot-complete marker" >&2
            failed=1
            break
        fi
        sleep 1
    done
fi

if [ "$failed" != 0 ]; then
    echo "---- container state ----" >&2
    docker compose -f "$COMPOSE" -p "$PROJECT" ps >&2 || true
    echo "---- container log (tail) ----" >&2
    docker logs --tail=200 "$CONTAINER" >&2 2>&1 || true
    exit 1
fi

echo "==> smoke passed: image $IMAGE boots through compose.yaml with HTTP and websocket serving"
