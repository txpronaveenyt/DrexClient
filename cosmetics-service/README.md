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
