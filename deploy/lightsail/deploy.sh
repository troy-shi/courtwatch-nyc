#!/usr/bin/env bash
# Builds the app, uploads it to the Lightsail server, and restarts it. The first run also sets up the server.
# Usage: deploy/lightsail/deploy.sh <static-ip> <ssh-key.pem>     (SKIP_TESTS=1 skips ./mvnw test)
set -euo pipefail
IP="${1:?Usage: deploy.sh <static-ip> <ssh-key.pem>}"
KEY="${2:?Usage: deploy.sh <static-ip> <ssh-key.pem>}"
HOST="${IP//./-}.sslip.io"
cd "$(dirname "$0")/../.."

./mvnw -q package ${SKIP_TESTS:+-DskipTests}
cp target/courtwatch-nyc-*.jar target/courtwatch.jar
# Photos with no known license stay on this computer (see .gitignore); the home page then uses a dark panel.
zip -q -d target/courtwatch.jar 'BOOT-INF/classes/static/img/hero.jpg' || true

SSH=(-i "$KEY" -o StrictHostKeyChecking=accept-new)
scp "${SSH[@]}" target/courtwatch.jar deploy/lightsail/setup-server.sh "ubuntu@$IP:/tmp/"
ssh "${SSH[@]}" "ubuntu@$IP" "
  set -e
  test -f /etc/courtwatch/courtwatch.env || sudo bash /tmp/setup-server.sh $HOST
  # Servers set up before the daily sheet QR code get its secret once.
  sudo grep -q '^COURTWATCH_SHEET_SECRET=' /etc/courtwatch/courtwatch.env \
    || echo \"COURTWATCH_SHEET_SECRET=\$(openssl rand -hex 16)\" | sudo tee -a /etc/courtwatch/courtwatch.env > /dev/null
  sudo install -o courtwatch -g courtwatch -m 640 /tmp/courtwatch.jar /opt/courtwatch/courtwatch.jar
  sudo systemctl restart courtwatch
  for i in \$(seq 1 60); do curl -fs -o /dev/null http://127.0.0.1:8080/api/public/config && break; sleep 2; done
  sudo systemctl --no-pager --lines=5 status courtwatch
"
echo "Open https://$HOST"
