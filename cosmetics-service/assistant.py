"""Drex prompt assistant. Provider authentication stays on the API server."""
import hashlib
import hmac
import ipaddress
import json
import os
import re
import time
from concurrent.futures import ThreadPoolExecutor
from urllib.error import URLError
from urllib.parse import urlencode
from urllib.request import HTTPRedirectHandler, Request, build_opener

from flask import jsonify, request
from werkzeug.exceptions import RequestEntityTooLarge

NVIDIA = "https://integrate.api.nvidia.com/v1/chat/completions"
DEFAULT_MODEL = "nvidia/nemotron-3.5-bolt-e4b"
MODRINTH = "https://api.modrinth.com/v2/"
LOADERS = {"fabric", "quilt", "forge", "neoforge", "vanilla"}
MOD_ID = re.compile(r"[A-Za-z0-9_-]{1,80}")
MC_VERSION = re.compile(r"[A-Za-z0-9_.+-]{1,48}")
SYSTEM = (
    "You are Drex Assistant inside an Android launcher for Minecraft Java Edition. "
    "Respond to the user's free-form requests, in their language, clearly and practically. "
    "You can help with mods, settings, controls, crashes, gameplay, general questions and coding. "
    "You can advise only. You cannot modify files, install mods, access the device or execute commands. "
    "Device information is optional and approximate. Available RAM is a snapshot, not a safe Java allocation. "
    "Use the exact Minecraft version and loader supplied. If the version is unknown, ask for it. "
    "For mod requests, put up to five exact Modrinth project slugs in the mods array. "
    "The launcher shows user-controlled install and remove actions for verified suggestions. "
    "Only the server verifies download availability. In answer, explain tradeoffs and setup, "
    "without promising a mod will work or including download URLs. "
    "Return only JSON of shape {\"answer\": \"plain text\", \"mods\": [\"slug\"]}. "
    "For topics unrelated to mods, use an empty mods array."
)


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


HTTP = build_opener(NoRedirect())


def _json(url, *, data=None, token=None, timeout=5, limit=1_000_000):
    headers = {"Accept": "application/json", "User-Agent": "DrexDevelopment/DrexClient (https://drexclient.fun)"}
    payload = None
    if data is not None:
        payload = json.dumps(data).encode()
        headers["Content-Type"] = "application/json"
    if token:
        headers["Authorization"] = "Bearer " + token
    with HTTP.open(Request(url, data=payload, headers=headers), timeout=timeout) as response:
        result = response.read(limit + 1)
        if len(result) > limit:
            raise ValueError("Response too large")
        return json.loads(result)


def _context(raw):
    if not isinstance(raw, dict):
        return {}
    result = {}
    version, loader = raw.get("version"), raw.get("loader")
    if isinstance(version, str) and MC_VERSION.fullmatch(version):
        result["minecraft"] = version
    if isinstance(loader, str) and loader in LOADERS:
        result["loader"] = loader
    device = raw.get("device")
    if not isinstance(device, dict):
        return result
    result["device"] = {
        key: value for key, value in device.items()
        if key in {"availableRamMiB", "totalRamMiB", "freeStorageMiB", "cpuThreads", "androidApi", "javaAllocationMiB"}
        and type(value) is int and 0 <= value <= 32_000_000
    }
    soc = device.get("processor")
    if isinstance(soc, str):
        result["device"]["processor"] = re.sub(r"[^a-zA-Z0-9+_. /()-]", "", soc[:80])
    return result


def _conversation(raw):
    if not isinstance(raw, list) or not 1 <= len(raw) <= 9:
        return None
    messages = []
    for index, item in enumerate(raw):
        expected = "user" if index % 2 == 0 else "assistant"
        if not isinstance(item, dict) or item.get("role") != expected:
            return None
        content = item.get("content")
        limit = 2000 if expected == "user" else 4500
        if not isinstance(content, str) or not content.strip() or len(content) > limit:
            return None
        messages.append({"role": expected, "content": content.strip()})
    return messages if messages[-1]["role"] == "user" else None


def _quota(db, signing_key):
    address = request.remote_addr or "unknown"
    if address in ("127.0.0.1", "::1"):
        address = request.headers.get("X-Drex-Client-IP", address)
    try:
        ip = ipaddress.ip_address(address)
        address = str(ipaddress.ip_network((ip, 64), strict=False)) if ip.version == 6 else str(ip)
    except ValueError:
        address = "unknown"
    subject = hmac.new(signing_key.encode(), address.encode(), hashlib.sha256).hexdigest()
    now = int(time.time())
    limits = [(subject + ":m", now // 60 * 60, 5), (subject + ":d", now // 86400 * 86400, 35),
              ("global:m", now // 60 * 60, 12),
              ("global:d", now // 86400 * 86400, max(1, int(os.getenv("DREX_AI_DAILY_LIMIT", "300"))))]
    with db:
        db.execute("BEGIN IMMEDIATE")
        db.execute("DELETE FROM assistant_quota WHERE window<?", (now - 90000,))
        for scope, window, maximum in limits:
            row = db.execute("SELECT calls FROM assistant_quota WHERE scope=? AND window=?", (scope, window)).fetchone()
            if row and row[0] >= maximum:
                return False
        for scope, window, _ in limits:
            db.execute("INSERT INTO assistant_quota VALUES(?,?,1) ON CONFLICT(scope,window) "
                       "DO UPDATE SET calls=calls+1", (scope, window))
    return True


def _mod(slug, version, loader):
    try:
        query = urlencode({"game_versions": json.dumps([version]), "loaders": json.dumps([loader])})
        versions = _json(MODRINTH + "project/" + slug + "/version?" + query, timeout=7)
        project = _json(MODRINTH + "project/" + slug, timeout=7)
        if project.get("project_type") != "mod" or project.get("client_side") == "unsupported":
            return None
        for release in versions:
            if release.get("project_id") != project.get("id"):
                continue
            if version not in release.get("game_versions", []) or loader not in release.get("loaders", []):
                continue
            files = [f for f in release.get("files", []) if f.get("filename", "").endswith(".jar")]
            if not files:
                continue
            selected = next((f for f in files if f.get("primary")), files[0])
            return {"id": project["id"], "slug": project["slug"], "title": project["title"],
                    "version": version, "loader": loader, "bytes": selected.get("size", 0)}
    except (URLError, TimeoutError, OSError, ValueError, TypeError, AttributeError, KeyError):
        pass
    return None


def _recommendations(slugs, context):
    if not isinstance(slugs, list):
        return []
    version, loader = context.get("minecraft"), context.get("loader")
    if not version or loader not in LOADERS - {"vanilla"}:
        return []
    ids = list(dict.fromkeys(slug for slug in slugs[:8] if isinstance(slug, str) and MOD_ID.fullmatch(slug)))[:5]
    with ThreadPoolExecutor(max_workers=5) as executor:
        results = list(executor.map(lambda slug: _mod(slug, version, loader), ids))
    return [mod for mod in results if mod]


def _answer(data):
    content = data["choices"][0]["message"]["content"].strip()
    if content.startswith("```") and content.endswith("```"):
        content = content.split("\n", 1)[-1].rsplit("```", 1)[0].strip()
    try:
        result = json.loads(content)
    except ValueError:
        return content[:4500], []
    if not isinstance(result, dict) or not isinstance(result.get("answer"), str) or not result["answer"].strip():
        raise ValueError("Invalid assistant result")
    return result["answer"][:4500], result.get("mods")


def register(app, db):
    @app.post("/v1/assistant")
    def drex_assistant():
        key = os.getenv("DREX_NVIDIA_API_KEY", "").strip()
        if not key:
            return jsonify(error="The Drex Assistant server is not configured yet."), 503
        try:
            request.max_content_length = 196608
            raw = request.get_json(silent=True)
        except RequestEntityTooLarge:
            return jsonify(error="This conversation is too long. Start a new chat."), 413
        messages = _conversation(raw.get("messages")) if isinstance(raw, dict) else None
        if messages is None:
            return jsonify(error="Send a question of at most 2,000 characters."), 400
        profile = _context(raw.get("context"))
        if not _quota(db(), app.secret_key):
            return jsonify(error="Assistant usage limit reached. Try again later."), 429
        prompt = SYSTEM + "\nCurrent profile and optional device context: " + json.dumps(profile)
        model = os.getenv("DREX_AI_MODEL", "").strip() or DEFAULT_MODEL
        payload = {"model": model,
                   "messages": [{"role": "system", "content": prompt}] + messages,
                   "temperature": 0.25, "max_tokens": 1000}
        if model == DEFAULT_MODEL:
            payload["chat_template_kwargs"] = {"enable_thinking": False}
        try:
            answer, slugs = _answer(_json(NVIDIA, data=payload, token=key, timeout=17))
        except (URLError, TimeoutError, OSError, ValueError, KeyError, IndexError, AttributeError, TypeError):
            return jsonify(error="Assistant is temporarily unavailable. Try again in a moment."), 502
        return jsonify(answer=answer, recommendations=_recommendations(slugs, profile))
