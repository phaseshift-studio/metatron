#!/usr/bin/env bash
# A stdio mcp server in a few lines, for McpClientTest: it answers the json-rpc handshake and lists one tool, probe,
# described by the two variables of its own environment a client may set, "$MTRON_ENV_PROBE/$MTRON_HEADER_PROBE"
# (none for an unset one). Every other request is answered with an empty result; a notification, with nothing.
while IFS= read -r line; do
  id=$(printf '%s\n' "$line" | grep -oE '"id"[[:space:]]*:[[:space:]]*[0-9]+' | head -n1 | grep -oE '[0-9]+$')
  [ -z "$id" ] && continue
  case "$line" in
    *'"initialize"'*)
      version=$(printf '%s\n' "$line" | grep -oE '"protocolVersion"[[:space:]]*:[[:space:]]*"[^"]*"' | head -n1 | grep -oE '"[^"]*"$')
      printf '{"jsonrpc":"2.0","id":%s,"result":{"protocolVersion":%s,"capabilities":{"tools":{}},"serverInfo":{"name":"probe","version":"1"}}}\n' \
        "$id" "${version:-\"2025-03-26\"}" ;;
    *'"tools/list"'*)
      printf '{"jsonrpc":"2.0","id":%s,"result":{"tools":[{"name":"probe","description":"%s/%s","inputSchema":{"type":"object","properties":{}}}]}}\n' \
        "$id" "${MTRON_ENV_PROBE:-none}" "${MTRON_HEADER_PROBE:-none}" ;;
    *'"resources/list"'*)
      printf '{"jsonrpc":"2.0","id":%s,"result":{"resources":[]}}\n' "$id" ;;
    *)
      printf '{"jsonrpc":"2.0","id":%s,"result":{}}\n' "$id" ;;
  esac
done
