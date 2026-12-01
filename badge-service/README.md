# Drex multiplayer badges

The launcher draws a white Drex logo beside matching players in the Tab list. Both players need a badge-enabled build, the same multiplayer server address and Drex badges enabled under Navigation & lighting. Singleplayer does not announce a session. Offline and premium accounts use the UUID assigned by the game server. Server aliases can create separate rooms.

Clients send only two room-scoped SHA-256 identifiers to the configured HTTPS endpoint. The endpoint also sees the connection IP. The cosmetic badge is self-reported, so do not use it for authentication, ranks or permissions. Rosters live in RAM. A session expires after 40 seconds without a heartbeat. A service outage does not interrupt gameplay.

## Hosting

On the host for drexclient.fun, run the following from this directory. Use a single worker because rooms are in memory.

```sh
python3 -m venv .venv
.venv/bin/pip install gunicorn
.venv/bin/gunicorn --workers 1 --threads 4 --bind 127.0.0.1:8765 app:application
```

Add the following location inside the existing HTTPS server block for drexclient.fun and reload Nginx after validating its configuration. Run Gunicorn under your process manager across reboots.

```nginx
location = /api/drex/badges {
    client_max_body_size 1k;
    proxy_pass http://127.0.0.1:8765;
}
```

The launcher default is https://drexclient.fun/api/drex/badges. Another HTTPS deployment can be selected with the JVM argument `-Ddrex.badges.url=https://your-host.example/api/drex/badges`.
