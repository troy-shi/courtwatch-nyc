#!/usr/bin/env bash
# One-time setup of an Ubuntu 24.04 Lightsail instance: Java, PostgreSQL, Caddy (automatic HTTPS), and a
# systemd service. deploy.sh runs it on the first deployment. Secrets are generated here and never leave
# the server. Usage on the server: sudo bash setup-server.sh <public-host>, e.g. 3-85-12-34.sslip.io
set -euo pipefail
HOST="${1:?Usage: sudo bash setup-server.sh <public-host>}"
# demo: test accounts test1-test50, demo text recognition, adjustable clock. Use "default" for a real launch.
PROFILE="${COURTWATCH_PROFILE:-demo}"

apt-get update
DEBIAN_FRONTEND=noninteractive apt-get install -y openjdk-21-jre-headless postgresql caddy

# 1 GB of swap so Java and PostgreSQL fit in a 1 GB instance without being killed.
if ! swapon --show | grep -q /swapfile; then
  fallocate -l 1G /swapfile && chmod 600 /swapfile && mkswap /swapfile && swapon /swapfile
  echo '/swapfile none swap sw 0 0' >> /etc/fstab
fi

id courtwatch >/dev/null 2>&1 || useradd --system --home /opt/courtwatch --shell /usr/sbin/nologin courtwatch
install -d -o courtwatch -g courtwatch -m 750 /opt/courtwatch /var/lib/courtwatch /var/lib/courtwatch/uploads
install -d -m 750 /etc/courtwatch

if [ ! -f /etc/courtwatch/courtwatch.env ]; then
  DB_PASSWORD="$(openssl rand -hex 24)"
  sudo -u postgres psql -v ON_ERROR_STOP=1 \
    -c "CREATE ROLE courtwatch LOGIN PASSWORD '$DB_PASSWORD'" \
    -c "CREATE DATABASE courtwatch OWNER courtwatch"
  cat > /etc/courtwatch/courtwatch.env <<EOF
COURTWATCH_DB_URL=jdbc:postgresql://localhost:5432/courtwatch
COURTWATCH_DB_USER=courtwatch
COURTWATCH_DB_PASSWORD=$DB_PASSWORD
COURTWATCH_PASSWORD_PEPPER=$(openssl rand -hex 12)
COURTWATCH_SHEET_SECRET=$(openssl rand -hex 16)
COURTWATCH_UPLOAD_DIR=/var/lib/courtwatch/uploads
COURTWATCH_PUBLIC_URL=https://$HOST
SPRING_PROFILES_ACTIVE=$PROFILE
# Only Caddy on this machine reaches the app; it tells the app that visitors use HTTPS.
SERVER_ADDRESS=127.0.0.1
SERVER_PORT=8080
SERVER_FORWARD_HEADERS_STRATEGY=native
EOF
  chown root:courtwatch /etc/courtwatch/courtwatch.env
  chmod 640 /etc/courtwatch/courtwatch.env
fi

cat > /etc/systemd/system/courtwatch.service <<'EOF'
[Unit]
Description=CourtWatch NYC
After=network.target postgresql.service
Requires=postgresql.service

[Service]
User=courtwatch
WorkingDirectory=/opt/courtwatch
EnvironmentFile=/etc/courtwatch/courtwatch.env
ExecStart=/usr/bin/java -Xmx400m -XX:+UseSerialGC -jar /opt/courtwatch/courtwatch.jar
SuccessExitStatus=143
Restart=on-failure
RestartSec=5

[Install]
WantedBy=multi-user.target
EOF

# Caddy gets and renews a Let's Encrypt certificate for the host by itself; SSE responses are streamed.
cat > /etc/caddy/Caddyfile <<EOF
$HOST {
	reverse_proxy 127.0.0.1:8080
}
EOF

systemctl daemon-reload
systemctl enable courtwatch
systemctl reload caddy || systemctl restart caddy
echo "Setup done for https://$HOST"
