#!/usr/bin/env bash
# Sourced by build-core.sh. No global Go/proxy settings are changed.
configure_go_network() {
    if [[ -n ${YGG_BUILD_PROXY:-} ]]; then
        export HTTPS_PROXY="$YGG_BUILD_PROXY" HTTP_PROXY="$YGG_BUILD_PROXY"
        export https_proxy="$YGG_BUILD_PROXY" http_proxy="$YGG_BUILD_PROXY"
        export NO_PROXY='' no_proxy=''
    fi
}

go_network_retry() {
    local attempts=${YGG_NET_RETRIES:-3}
    local delay=${YGG_NET_RETRY_DELAY:-2}
    local attempt result log_file
    if [[ ! $attempts =~ ^[1-5]$ || ! $delay =~ ^[0-9]+$ ]]; then
        echo 'YGG_NET_RETRIES: 1–5, YGG_NET_RETRY_DELAY: секунды.' >&2
        return 2
    fi
    log_file=$(mktemp)
    for ((attempt=1; attempt<=attempts; attempt++)); do
        if "$@" 2>&1 | tee "$log_file"; then
            rm -f -- "$log_file"
            return 0
        else
            result=${PIPESTATUS[0]}
        fi
        if (( attempt == attempts )) || ! rg_or_grep_network_error "$log_file"; then
            rm -f -- "$log_file"
            return "$result"
        fi
        echo "Сетевая ошибка загрузки Go. Повтор $((attempt+1))/$attempts…" >&2
        sleep "$delay"
    done
}

rg_or_grep_network_error() {
    grep -Eiq 'TLS handshake timeout|i/o timeout|context deadline exceeded|Temporary failure|No address associated|no such host|network is unreachable|connection reset|connection refused|unexpected EOF|net/http:.*timeout|socket: operation not permitted' "$1"
}
