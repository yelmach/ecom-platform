#!/usr/bin/env bash
set -euo pipefail

new_tag=${1:?Provide the new image tag}
cd "${2:-.}"
new_compose=${3:-$PWD/docker-compose.yml}
current=$PWD/.deploy/current
rollback=$PWD/.deploy/rollback

# Run Compose with the selected folder's tag and the shared .env.
compose() {
    local folder=$1
    shift
    IMAGE_TAG="$(cat "$folder/image-tag")" docker compose --env-file .env \
        --project-directory "$PWD" -f "$folder/docker-compose.yml" "$@"
}

# Bound the whole retry loop, including request time.
wait_for_health() {
    timeout 60s bash -o pipefail -s -- "$1" <<'BASH'
url=$1
until health=$(curl -fsS --max-time 5 -w '\n%{http_code}' "$url/healthz") &&
    [[ $health == $'ok\n200' || $health == $'ok\n\n200' ]] &&
    curl -fsS --max-time 5 -o /dev/null -w '%{http_code} %{content_type}' "$url/products" |
        grep -Eq '^200 application/json([[:space:]]*;|$)'
do
    sleep 5
done
BASH
}

start_release() {
    local address
    compose "$1" up -d --no-build --pull never --remove-orphans --wait --wait-timeout 300 || return 1
    address=$(compose "$1" port frontend 6100) || return 1
    wait_for_health "http://$address"
}

public_healthy() {
    local gateway url
    gateway=$(compose "$1" ps -q gateway-service) || return 1
    url=$(docker inspect --format '{{range .Config.Env}}{{println .}}{{end}}' "$gateway" |
        sed -n 's/^CORS_ALLOWED_ORIGINS=//p') || return 1
    [[ $url == https://?* ]] && wait_for_health "${url%/}"
}

# 1. Save the current version, then prepare the new version.
if [[ ! -f $current/image-tag ]]; then
    echo 'Set up .deploy/current with your working Compose file and image tag first.' >&2
    exit 1
fi

mkdir -p "$rollback"
cp "$current/docker-compose.yml" "$current/image-tag" "$rollback/"
cp "$new_compose" "$current/docker-compose.yml"
printf '%s\n' "$new_tag" > "$current/image-tag"

# 2. Pull everything before changing any running containers.
if ! compose "$current" pull; then
    cp "$rollback/docker-compose.yml" "$rollback/image-tag" "$current/"
    echo 'Image pull failed; running containers were not changed.' >&2
    exit 20
fi

# 3. Deploy the stack and require both local and public health.
if start_release "$current"; then
    if public_healthy "$current"; then
        echo "DEPLOYMENT SUCCEEDED: $new_tag"
        exit 0
    fi
    echo 'Public HTTPS checks failed.' >&2
else
    echo 'Compose startup or local health checks failed.' >&2
fi

# 4. If deployment failed, run the saved rollback version once.
echo 'Deployment failed. Rolling back.'
if start_release "$rollback"; then
    cp "$rollback/docker-compose.yml" "$rollback/image-tag" "$current/"
    if public_healthy "$rollback"; then
        echo 'ROLLBACK SUCCEEDED: local and public checks passed.'
        exit 21
    fi
    echo 'ROLLBACK RESTORED LOCALLY: public HTTPS checks still fail.' >&2
    exit 22
fi
echo 'ROLLBACK FAILED' >&2
exit 23
