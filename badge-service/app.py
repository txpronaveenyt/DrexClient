"""Single-process WSGI service for short-lived, cosmetic Drex badge announcements."""
import re
import threading
import time

rooms = {}
lock = threading.Lock()
next_cleanup = 0
TTL = 40
MAX_ROOMS = 2048
MAX_MEMBERS = 4096
MAX_TOTAL = 16384
pair = re.compile(rb"([0-9a-f]{64})\n([0-9a-f]{64})\n")


def application(env, start_response):
    def reply(status, data=b""):
        start_response(status, [("Content-Type", "text/plain"), ("Cache-Control", "no-store"),
                                ("X-Drex-Badges", "1"), ("Content-Length", str(len(data)))])
        return [data]

    if env.get("PATH_INFO") != "/api/drex/badges":
        return reply("404 Not Found")
    if env.get("REQUEST_METHOD") != "POST":
        return reply("405 Method Not Allowed")
    if env.get("CONTENT_LENGTH") != "130":
        return reply("400 Bad Request")
    record = pair.fullmatch(env["wsgi.input"].read(130))
    if record is None:
        return reply("400 Bad Request")
    room, tag = record.groups()
    now = time.monotonic()
    global next_cleanup
    with lock:
        if now >= next_cleanup:
            for key in list(rooms):
                members = rooms[key]
                for member in [member for member, deadline in members.items() if deadline <= now]:
                    del members[member]
                if not members:
                    del rooms[key]
            next_cleanup = now + 5
        members = rooms.get(room, {})
        if tag not in members and (len(members) >= MAX_MEMBERS or
                                   (not members and len(rooms) >= MAX_ROOMS) or
                                   sum(map(len, rooms.values())) >= MAX_TOTAL):
            return reply("503 Service Unavailable")
        members[tag] = now + TTL
        rooms[room] = members
        data = b"".join(key + b"\n" for key, deadline in members.items() if deadline > now)
    return reply("200 OK", data)
