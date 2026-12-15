
#!/bin/bash

set -euo pipefail

BASE_URL="${1:?Usage: integration_test.sh BASE_URL}"


function check_http_status() {
    local endpoint="$1"
    local expected_status="$2"
    local status

    status=$(curl -sS --max-time 5 -o /dev/null -w "%{http_code}" "${BASE_URL}${endpoint}")

    if [[ "$status" == "$expected_status" ]]; then
        return 0
    else
        echo "FAIL: ${BASE_URL}${endpoint} - Expected $expected_status, got $status" >&2
        return 1
    fi
}

function check_content_type() {
    local endpoint="$1"
    local expected_content="$2"
    local content_type

    content_type=$(curl -sS --max-time 5 -o /dev/null -w "%{content_type}\n" "${BASE_URL}${endpoint}")

    if [ "$content_type" = "$expected_content" ]; then
        return 0
    else
        echo "FAIL: ${BASE_URL}${endpoint} - Expected $expected_content, got $content_type" >&2
        return 1
    fi
}

homepage=$(curl -fsS --max-time 5 "${BASE_URL}/")

if grep -q "DevOps Space Portfolio" <<< "$homepage"; then
    echo "Homepage content: PASS"
else
    echo "Homepage content: FAIL" >&2
    exit 1
fi

check_http_status /style.css 200
echo "CSS availability: PASS"

check_http_status /script.js 200
echo "JavaScript availability: PASS"

check_http_status /config.js 200
echo "Configuration availability: PASS"

check_http_status /nonexistent 404
echo "404 handling: PASS"

check_content_type /style.css text/css
echo "CSS Content-Type: PASS"

check_content_type /script.js application/javascript
echo "JavaScript Content-Type: PASS"

echo "All integration tests passed"

exit 0
