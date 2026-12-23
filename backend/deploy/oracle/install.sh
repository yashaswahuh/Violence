#!/usr/bin/env bash
# Sets up, or updates, the Violence Jam server with online friends on one Ubuntu machine:
# PostgreSQL (only reachable from the machine itself), the Go server, Caddy for HTTPS, a firewall
# opening for ports 80 and 443, and a daily database backup.
#
# Run from the folder that contains backend/ (see backend/friends/SETUP_DB.md):
#
#     sudo bash backend/deploy/oracle/install.sh your-name.duckdns.org
#
# Running it again rebuilds the server from the backend/ folder next to it and restarts it. The
# database, its password and the settings in /etc/violence-jam/env are kept.
set -euo pipefail

DOMAIN="${1:-}"
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BACKEND="$(cd "$HERE/../.." && pwd)"
APP_DIR=/opt/violence-jam
ETC_DIR=/etc/violence-jam
ENV_FILE="$ETC_DIR/env"
BACKUP_DIR=/var/backups/violence
SERVICE_USER=violence-jam
DB_NAME=violence
DB_USER=violence

say() { printf '\n==> %s\n' "$*"; }
fail() { printf '\nERROR: %s\n' "$*" >&2; exit 1; }

[ "$(id -u)" -eq 0 ] || fail "Run with sudo."
[ -f "$BACKEND/go.mod" ] || fail "Cannot find backend/go.mod next to this script."
if [ -z "$DOMAIN" ]; then
    fail "Give the domain name, for example: sudo bash $0 my-jam.duckdns.org"
fi
case "$DOMAIN" in
    http://* | https://* | */* | *" "*) fail "Give only the name, like my-jam.duckdns.org (no https://, no slash)." ;;
esac
. /etc/os-release
[ "${ID:-}" = ubuntu ] || fail "This script is written for Ubuntu (found ${ID:-unknown})."
# Caddy comes from Ubuntu's own packages from 24.04 on.
[ "${VERSION_ID%%.*}" -ge 24 ] || fail "Use the Ubuntu 24.04 image (found ${VERSION_ID:-unknown})."

case "$(uname -m)" in
    aarch64 | arm64) GOARCH=arm64 ;;
    x86_64 | amd64) GOARCH=amd64 ;;
    *) fail "Unsupported processor: $(uname -m)" ;;
esac

# --------------------------------------------------------------------------- packages --
say "Installing PostgreSQL, Caddy and tools"
export DEBIAN_FRONTEND=noninteractive
apt-get update -q
apt-get install -y -q postgresql caddy curl ca-certificates python3 openssl iptables-persistent

# ----------------------------------------------------------------------------- Go --
# Ubuntu's own Go is too old for go.mod, so the current release comes from go.dev, checked
# against the checksum go.dev publishes for it.
say "Installing Go"
read -r GO_FILE GO_SHA < <(curl -fsSL 'https://go.dev/dl/?mode=json' | python3 -c '
import json, sys
arch = sys.argv[1]
for release in json.load(sys.stdin):
    if not release.get("stable"):
        continue
    for f in release["files"]:
        if f["os"] == "linux" and f["arch"] == arch and f["kind"] == "archive":
            print(f["filename"], f["sha256"])
            sys.exit(0)
sys.exit("no Go download found")
' "$GOARCH") || fail "Could not find the Go download for $GOARCH on go.dev."
[ -n "${GO_SHA:-}" ] || fail "Could not find the Go download for $GOARCH on go.dev."
GO_VERSION="${GO_FILE%%.linux-*}"
if [ "$(/usr/local/go/bin/go env GOVERSION 2>/dev/null || true)" != "$GO_VERSION" ]; then
    TMP_GO="$(mktemp)"
    curl -fsSL "https://go.dev/dl/$GO_FILE" -o "$TMP_GO"
    echo "$GO_SHA  $TMP_GO" | sha256sum -c --quiet - || fail "The Go download did not match its checksum."
    rm -rf /usr/local/go
    tar -C /usr/local -xzf "$TMP_GO"
    rm -f "$TMP_GO"
fi
/usr/local/go/bin/go version

# ------------------------------------------------------------------------ database --
say "Setting up the database"
systemctl enable --now postgresql
install -d -m 0750 -o root -g root "$ETC_DIR"
if ! id "$SERVICE_USER" >/dev/null 2>&1; then
    useradd --system --no-create-home --home-dir /nonexistent --shell /usr/sbin/nologin "$SERVICE_USER"
fi
chgrp "$SERVICE_USER" "$ETC_DIR"

if [ -f "$ENV_FILE" ]; then
    DB_PASSWORD="$(sed -n 's|^DATABASE_URL=postgres://[^:]*:\([^@]*\)@.*|\1|p' "$ENV_FILE")"
    [ -n "$DB_PASSWORD" ] || fail "$ENV_FILE has no DATABASE_URL. Fix or delete that line and run again."
else
    # Hex only, so it never needs escaping in a URL.
    DB_PASSWORD="$(openssl rand -hex 24)"
fi

as_postgres() { (cd / && sudo -u postgres "$@"); }
# The password reaches psql on its standard input, never on a command line where other users
# of the machine could see it.
as_postgres psql -v ON_ERROR_STOP=1 -q <<SQL
\set name '$DB_USER'
\set password '$DB_PASSWORD'
SELECT format('CREATE ROLE %I LOGIN', :'name')
WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = :'name') \gexec
SELECT format('ALTER ROLE %I WITH LOGIN PASSWORD %L', :'name', :'password') \gexec
SQL
if ! as_postgres psql -tAc "SELECT 1 FROM pg_database WHERE datname = '$DB_NAME'" | grep -q 1; then
    as_postgres createdb --owner="$DB_USER" "$DB_NAME"
fi

# PostgreSQL must only ever listen on this machine. Ubuntu's default already does; make sure.
LISTEN="$(as_postgres psql -tAc 'SHOW listen_addresses')"
case "$LISTEN" in
    localhost | 127.0.0.1 | "127.0.0.1,::1" | "localhost,127.0.0.1") ;;
    *) fail "PostgreSQL listens on '$LISTEN'. Set listen_addresses = 'localhost' in its postgresql.conf." ;;
esac

# ------------------------------------------------------------------------ settings --
if [ ! -f "$ENV_FILE" ]; then
    say "Writing $ENV_FILE"
    umask 027
    cat >"$ENV_FILE" <<EOF
# Settings for the Violence Jam server. Holds the database password: never share or commit it.
PORT=8000
# This setup is for online friends, which the server otherwise leaves off.
JAM_FRIENDS_ENABLED=true
# Only Caddy, on this machine, talks to the server.
JAM_LISTEN_HOST=127.0.0.1
DATABASE_URL=postgres://$DB_USER:$DB_PASSWORD@127.0.0.1:5432/$DB_NAME?sslmode=disable
JAM_PUBLIC_ORIGIN=https://$DOMAIN
# Caddy passes on the real address of each phone.
JAM_TRUST_PROXY=true
JAM_MAX_MEMBERS=15
JAM_STATE_HEARTBEAT_MS=5000
JAM_MAX_UPCOMING_QUEUE=25
JAM_MAX_PARTIES=100
JAM_CREATE_RATE_PER_MINUTE=6
JAM_CONNECTION_IDLE_MS=900000
JAM_ALLOWED_ORIGINS=https://yashaswahuh.is-a.dev,http://localhost,http://localhost:5173
JAM_FRIENDS_MAX_ACCOUNTS=5000
# Oracle includes 10 TB of outbound data a month, so friends need no monthly cap here.
JAM_FRIENDS_MONTHLY_MB=0
EOF
    umask 022
else
    say "Keeping $ENV_FILE"
    sed -i "s|^JAM_PUBLIC_ORIGIN=.*|JAM_PUBLIC_ORIGIN=https://$DOMAIN|" "$ENV_FILE"
fi
chown root:"$SERVICE_USER" "$ENV_FILE"
chmod 0640 "$ENV_FILE"

# --------------------------------------------------------------------------- build --
say "Building the server"
BUILD_DIR="$(mktemp -d)"
cp -a "$BACKEND/." "$BUILD_DIR/"
(
    cd "$BUILD_DIR"
    export HOME=/root GOPATH=/root/go GOCACHE=/root/.cache/go-build GOTOOLCHAIN=auto CGO_ENABLED=0
    /usr/local/go/bin/go build -trimpath -o server .
)
install -d -m 0755 "$APP_DIR"
install -m 0755 "$BUILD_DIR/server" "$APP_DIR/server.new"
mv -f "$APP_DIR/server.new" "$APP_DIR/server"
rm -rf "$BUILD_DIR"

# ----------------------------------------------------------------- service & backups --
say "Installing the service and the daily backup"
install -m 0644 "$HERE/violence-jam.service" /etc/systemd/system/violence-jam.service
install -m 0644 "$HERE/violence-db-backup.service" /etc/systemd/system/violence-db-backup.service
install -m 0644 "$HERE/violence-db-backup.timer" /etc/systemd/system/violence-db-backup.timer
install -m 0755 "$HERE/backup.sh" "$APP_DIR/backup.sh"
# Readable by the adm group, which the ubuntu login user is in, so backups can be copied off.
install -d -m 0750 -o postgres -g adm "$BACKUP_DIR"
systemctl daemon-reload
systemctl enable violence-jam.service violence-db-backup.timer
systemctl restart violence-jam.service
systemctl start violence-db-backup.timer

# ------------------------------------------------------------------------ HTTPS --
say "Configuring Caddy for https://$DOMAIN"
cat >/etc/caddy/Caddyfile <<EOF
# Managed by backend/deploy/oracle/install.sh. Caddy gets and renews the certificate itself.
$DOMAIN {
	reverse_proxy 127.0.0.1:8000 {
		# Only the address Caddy saw, never one a phone made up.
		header_up X-Forwarded-For {remote_host}
	}
}
EOF
caddy validate --config /etc/caddy/Caddyfile --adapter caddyfile >/dev/null
systemctl enable caddy
systemctl reload-or-restart caddy

# ------------------------------------------------------------------------- firewall --
# Oracle's Ubuntu images reject every new connection except SSH. Open 80 (certificate checks)
# and 443 (the app) ahead of that rule, and keep the change across reboots.
say "Opening ports 80 and 443 in the machine's firewall"
for port in 80 443; do
    if ! iptables -C INPUT -p tcp -m state --state NEW --dport "$port" -j ACCEPT 2>/dev/null; then
        reject_line="$(iptables -L INPUT --line-numbers -n | awk '$2 == "REJECT" { print $1; exit }')"
        if [ -n "$reject_line" ]; then
            iptables -I INPUT "$reject_line" -p tcp -m state --state NEW --dport "$port" -j ACCEPT
        else
            iptables -A INPUT -p tcp -m state --state NEW --dport "$port" -j ACCEPT
        fi
    fi
done
netfilter-persistent save >/dev/null

# --------------------------------------------------------------------------- check --
say "Checking"
for _ in $(seq 1 30); do
    if curl -fsS http://127.0.0.1:8000/healthz >/dev/null 2>&1; then break; fi
    sleep 1
done
curl -fsS http://127.0.0.1:8000/healthz >/dev/null || fail "The server did not start. See: sudo journalctl -u violence-jam -n 50"
sleep 2
if journalctl -u violence-jam --since "-2 min" --no-pager | grep -q "friends: ready"; then
    echo "Server running, database connected (friends: ready)."
else
    echo "Server running. 'friends: ready' not seen yet; check: sudo journalctl -u violence-jam -n 50"
fi
cat <<EOF

Done. Next:
  1. In Oracle Cloud, allow TCP 80 and 443 in the subnet's security list (friends/SETUP_DB.md, step 6).
  2. Open https://$DOMAIN/healthz in a browser. It can take a minute the first time,
     while Caddy gets the certificate.
  3. In the app: Listen together -> server -> https://$DOMAIN
EOF
