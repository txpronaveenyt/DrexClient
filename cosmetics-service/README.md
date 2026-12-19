# DrexClient website and Wardrobe panel

This release serves the redesigned public site and panel from the existing Flask service. The public site uses `drexclient.fun` and the Wardrobe and admin use `panel.drexclient.fun`. The dashboard queries the current SQLite records. The app API, Discord callback, game-link flow, and cosmetics CDN keep their established hosts and routes.

## Update the existing VPS

1. Copy and extract the ZIP into a new directory on the VPS. Enter the extracted folder that contains `update-vps.sh`, then run:

   ```bash
   sudo bash update-vps.sh
   ```

   This runs the service tests, backs up the existing application files and SQLite database, and restarts `drex-cosmetics`. It keeps your existing environment file, secrets, and data directory. If a local health check fails, it restores the previous application files.

2. In your **existing HTTPS Nginx server block** for `drexclient.fun`, replace its current `location /` block with the one in `website-nginx-location.conf.example`. Preserve the existing TLS and any specific locations the domain still needs. Save a copy of the edited Nginx config before applying it. Leave the panel, API, auth, and CDN host blocks in place.

   ```bash
   sudo nginx -t && sudo systemctl reload nginx
   curl -fsS -o /dev/null -w '%{http_code}\n' https://drexclient.fun/
   curl -fsS -o /dev/null -w '%{http_code}\n' https://panel.drexclient.fun/admin
   curl -sS -o /dev/null -w '%{redirect_url}\n' https://drexclient.fun/download
   ```

3. Open `https://panel.drexclient.fun/admin` and sign in with the existing authorized Discord account. The overview and directory should show the current database records. Staff can register accounts and issue keys. The owner manages staff roles and direct Premium changes. Unused keys can be revoked by their issuer or the owner.

The dashboard shows Discord and verified game profile IDs. The existing database stores those IDs and the login provider but does not store player names. Staff activity starts recording with this update. The public privacy page documents data flows from the included code. Review any server-side logging, retention, or support contact details specific to the deployed service before publishing it.

## Verify locally

With requirements installed in a virtual environment, run `python -m unittest -v test_service test_web`. Tests use a temporary database and simulated provider calls.

---

# Drex Wardrobe
Point the four DNS A records at the VPS IPv4. Register the exact Discord OAuth2 redirect `https://auth.drexclient.fun/discord/callback`. Scope is identify. Keep the Discord application secret on the server.
## Ubuntu installation
Extract this folder as /opt/drex-cosmetics. Use the following from that directory on the VPS.
```bash
sudo apt-get install -y python3-venv nginx certbot python3-certbot-nginx sqlite3
id drexcos >/dev/null 2>&1 || sudo useradd --system --no-create-home drexcos
python3 -m venv .venv
.venv/bin/pip install -r requirements.txt
sudo install -m 600 /dev/null /etc/drex-cosmetics.env
sudoedit /etc/drex-cosmetics.env
```
Set DISCORD_CLIENT_ID, DISCORD_CLIENT_SECRET and SESSION_KEY on separate lines using NAME=value. Generate SESSION_KEY with `openssl rand -hex 32`. Preserve it on updates. Place the service and nginx config below once. If these hostnames already have nginx blocks, merge the locations into those blocks.
```bash
sudo install -m 644 drex-cosmetics.service /etc/systemd/system/
sudo install -m 644 nginx.conf /etc/nginx/conf.d/drex-cosmetics.conf
sudo nginx -t && sudo systemctl reload nginx
sudo certbot --nginx --redirect -d panel.drexclient.fun -d auth.drexclient.fun -d api.drexclient.fun -d cdn.drexclient.fun
sudo systemctl daemon-reload
sudo systemctl enable --now drex-cosmetics
```
The SQLite database and normalized PNGs live in /var/lib/drex-cosmetics/closet.db. Back it up with SQLite's backup command. To grant premium run `sudo -u drexcos sqlite3 /var/lib/drex-cosmetics/closet.db "INSERT OR IGNORE INTO premium(owner) VALUES('DISCORD_NUMERIC_ID');"`. To revoke use DELETE with the same owner. Premium-only items are filtered on public reads as well as equip.
## Player flow
Sign in to DrexClient with Ely.by or Microsoft. Choose Cosmetics → Link. Sign in with Discord on panel.drexclient.fun/link, enter the code and confirm. Select Check link in-game. Equip catalog items from either screen. For a custom skin, cape or badge import in launcher Wardrobe and select Upload imported in-game, or upload and equip from the website. Public wardrobe rendering requires the Drex cosmetics companion and the verified player UUID from the game server. Offline aliases cannot claim another player's UUID. Install the companion in each supported Fabric profile and restart Minecraft once after installation.
## Service tests
Run `.venv/bin/python -m unittest -v test_service`. Provider calls use fixtures. All game and panel mutations authenticate independently. The device secret and grant are separate from the short pairing code shown to a user.

## Panel administration and Premium keys
Sign in with Discord and open /admin. The owner is Discord ID 436157415071940618. The owner can add or remove panel admins. Staff can register a user by Discord ID and generate a single-use account-wide Premium key. Copy the full key when generated. Subsequent views show only its suffix. A user signs in with their own Discord account to use the panel. Adding a user grants neither admin nor Premium. Redeem a key on the panel home page, or use Store in-game after linking.
For an existing VPS installation, update the application files, templates and static files in /opt/drex-cosmetics and restart the drex-cosmetics service. Preserve /etc/drex-cosmetics.env and /var/lib/drex-cosmetics. New tables are created at startup.

## Festival update
Extract the complete update ZIP in a new directory on your existing VPS and run `bash update-vps.sh` as root there. The update tests the new server, saves a database snapshot and previous application files, then restarts the existing service. DNS, TLS and the environment file carry over. Open /admin directly. Visitors see the staff sign-in page. User records, issued keys and all management actions require a staff session. Choose "Redeem within" for the unused key deadline, and "Premium duration" for the entitlement after redemption. Existing lifetime keys and existing premium accounts carry forward. Emotes require a linked account. G opens the in-world picker. A nearby DrexClient viewer with a compatible companion sees the selected emoji for six seconds.

## Drex Assistant

The APK sends chat requests to `https://api.drexclient.fun/v1/assistant`. Set the
following in the root-owned `/etc/drex-cosmetics.env` (mode 0600), then run
`sudo bash update-vps.sh` from the extracted server update directory. Keep the
other settings in the environment file.

```ini
DREX_NVIDIA_API_KEY=replace_with_your_rotated_server_key
DREX_AI_MODEL=nvidia/nemotron-3.5-bolt-e4b
DREX_AI_DAILY_LIMIT=300
```

Keep the existing API host's HTTPS proxy to Gunicorn on loopback. The provided
Nginx example shows the API host and the client IP header. If using a CDN, trust
only its verified real-IP ranges and keep the direct origin private. The API
limits requests by client network and caps total daily provider calls. It stores
quota counters in SQLite. Prompts, answers and hardware data are transient.
Device details accompany chat requests only when enabled in the launcher.
The NVIDIA credential exists only in the service environment.

Send one test request after deployment. An HTTP 200 response contains an answer
and a list of verified recommendations for the Minecraft version and loader.

```bash
curl --fail-with-body https://api.drexclient.fun/v1/assistant \
  -H 'Content-Type: application/json' \
  --data '{"messages":[{"role":"user","content":"Suggest two FPS mods for my Minecraft profile."}],"context":{"version":"1.21.1","loader":"fabric"}}'
```

## Partnered Servers

Open **Admin → Integrations** with a staff account. Add a Java server address
and choose **Published** to show it in the launcher. Lower display-order
numbers appear first. **Hidden** keeps an entry in the panel only.

The launcher reads `https://api.drexclient.fun/v1/partner-servers` and queries
Java server status from the Android device. The API publishes only the server
name and address. The existing HTTPS API proxy and SQLite database are reused.

Extract the update ZIP into a separate directory and run `sudo bash update-vps.sh`
from that directory. It tests the source, backs up the existing files and
database, restarts the service, and checks the website, panel, and partner API
locally. Failed deployments restore the previous service files.
