# Deploy to AWS Lightsail (quick version)

One Ubuntu server runs everything: the Java app, PostgreSQL and the photo files, with Caddy in front getting the HTTPS certificate automatically. The address starts as the free `https://<IP with dashes>.sslip.io` (for example IP `3.85.12.34` → `https://3-85-12-34.sslip.io`).

## 1. On the AWS website (only you can do this)

1. **Sign up**: <https://aws.amazon.com> → Create an AWS Account → email, credit card and phone check → support plan Basic (Free). When asked Free or Paid plan, choose Free (it uses the credits); if Lightsail says it is not available, upgrade to Paid, and the credits still apply.
2. **Protect the account**: account name at the top right → Security credentials → Assign MFA device (an authenticator app).
3. **Budget alert**: search Budgets → Create budget → Monthly cost budget, with 15 USD and your email.
4. **Create the server**: <https://lightsail.aws.amazon.com> → Create instance
   - Region: Ohio (us-east-2) (new accounts only have this one open)
   - Linux/Unix → OS Only → Ubuntu 24.04 LTS
   - Plan: 1 GB memory, $7/month (with IPv4; new accounts are refused 2 GB)
   - Name: `courtwatch`
5. **Static IP and ports**: open `courtwatch` → Networking
   - Create static IP and attach it to `courtwatch`
   - IPv4 Firewall → Add rule → HTTPS (443); 22 and 80 are open by default
6. **Download the SSH key**: Account → SSH keys → download the default key for Ohio (`.pem`), then run `chmod 400 <key path>` once in a terminal. Keep it out of the project folder and never send it to anyone.

## 2. Upload and start (on your Mac, one command)

```bash
deploy/lightsail/deploy.sh <static IP> <key path>
```

It runs the tests and builds the app → removes the home page photo whose license is unknown → uploads to the server → on the first run installs Java, PostgreSQL and Caddy, and makes a database password and pepper (stored only on the server, in `/etc/courtwatch/courtwatch.env`) → starts the app. After a code change, the same command updates it. `SKIP_TESTS=1` skips the tests.

## 3. Everyday tasks

| Task | Command |
|---|---|
| Connect to the server | `ssh -i <key path> ubuntu@<static IP>` |
| Follow the app log (in demo mode, codes and emails are here too) | after connecting, `sudo journalctl -u courtwatch -f` |
| Restart the app | after connecting, `sudo systemctl restart courtwatch` |
| Take the site down for a while | after connecting, `sudo systemctl stop courtwatch`. A stopped Lightsail server is still billed |
| Delete everything and stop billing | delete the server in the Lightsail console, then the static IP (an unattached static IP is billed) |

## 4. Notes

- The server runs the **demo profile** by default (`test1`–`test50`, demo shortcuts, adjustable clock). Its passwords are in the docs, so anyone can sign in while it is online. For a real launch, change the test passwords first, or set `SPRING_PROFILES_ACTIVE` to `default` on the server and restart.
- The app listens only on the server itself (127.0.0.1); from outside it is reachable only through Caddy over HTTPS.
- The database and photos live on this server with no automatic backup; make a snapshot by hand in Lightsail (Snapshots) when needed.
