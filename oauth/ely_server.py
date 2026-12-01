"""DrexClient Ely.by token exchange. Serve behind an HTTPS reverse proxy."""
import json
import os
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.error import HTTPError, URLError
from urllib.parse import parse_qs, urlencode
from urllib.request import Request, urlopen


class TokenExchange(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass  # Callback URLs can contain authorization codes.

    def send_json(self, status, result):
        body = json.dumps(result).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_POST(self):
        if self.path != "/token":
            return self.send_json(404, {"error": "not_found"})
        try:
            length = int(self.headers.get("Content-Length", 0))
            if not 0 < length <= 16384 or self.headers.get_content_type() != "application/x-www-form-urlencoded":
                raise ValueError()
            fields = parse_qs(self.rfile.read(length).decode(), strict_parsing=True, max_num_fields=2)
            grant, = fields["grant_type"]
            key = {"authorization_code": "code", "refresh_token": "refresh_token"}[grant]
            value, = fields[key]
        except (KeyError, ValueError):
            return self.send_json(400, {"error": "invalid_request"})

        data = {"grant_type": grant, key: value, "client_id": os.environ["DREX_ELY_CLIENT_ID"],
                "client_secret": os.environ["DREX_ELY_CLIENT_SECRET"],
                "redirect_uri": os.environ["DREX_ELY_BASE_URL"] + "/callback"}
        request = Request("https://account.ely.by/api/oauth2/v1/token", data=urlencode(data).encode())
        try:
            with urlopen(request, timeout=12) as response:
                result = json.load(response)
            self.send_json(200, {k: result[k] for k in ("access_token", "expires_in", "refresh_token", "token_type") if k in result})
        except HTTPError as error:
            self.send_json(error.code, {"error": "token_exchange_rejected"})
        except (URLError, OSError, ValueError):
            self.send_json(502, {"error": "provider_unavailable"})


if __name__ == "__main__":
    for name in ("DREX_ELY_CLIENT_ID", "DREX_ELY_CLIENT_SECRET", "DREX_ELY_BASE_URL"):
        if not os.environ.get(name):
            raise SystemExit("Missing " + name)
    ThreadingHTTPServer(("127.0.0.1", 8788), TokenExchange).serve_forever()
