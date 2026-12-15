
#!/bin/bash

set -euo pipefail

BASE_URL="$1"
EXPECTED_VERSION="$2"

CODE_HTTP=$(curl -sS --max-time 5 -o /dev/null -w "%{http_code}" "$BASE_URL/")
HEALTH=$(curl -fsS --max-time 5 "$BASE_URL/health")
VERSION=$(curl -fsS --max-time 5 "$BASE_URL/version")

if [ "$CODE_HTTP" != "200" ]; then
    echo "HTTP test failed: $CODE_HTTP"
    exit 1
fi

if [ "$HEALTH" != "healthy" ]; then
    echo "Health test failed: $HEALTH"
    exit 1
fi

if [ "$VERSION" != "$EXPECTED_VERSION" ]; then
    echo "Version test failed"
    echo "Expected: $EXPECTED_VERSION"
    echo "Actual: $VERSION"
    exit 1
fi

echo "All smoke tests passed"
exit 0
