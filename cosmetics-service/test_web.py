import re
import unittest

import test_service

service = test_service.mod
SITE = service.SITE
PANEL = service.PANEL


class Website(unittest.TestCase):
    def client(self, owner=None):
        client = service.app.test_client()
        if owner:
            with client.session_transaction(base_url=PANEL) as session:
                session.update(owner=owner, csrf="test-token")
        return client

    def post(self, client, path, **form):
        return client.post(path, base_url=PANEL, data={"csrf": "test-token", **form})

    def test_public_pages_and_hosts(self):
        client = self.client()
        for path, title in (("/", b"Download DrexClient"), ("/about", b"About DrexClient"),
                            ("/privacy", b"Privacy Policy"), ("/terms", b"Terms of Service"),
                            ("/data-removal", b"Unlink a web profile")):
            with self.subTest(path=path):
                response = client.get(path, base_url=SITE)
                self.assertEqual(response.status_code, 200)
                self.assertIn(title, response.data)
                self.assertNotIn("Set-Cookie", response.headers)
        self.assertEqual(client.get("/download", base_url=SITE).location, service.GITHUB + "/releases/latest")
        self.assertEqual(client.get("/admin", base_url=SITE).location, PANEL + "/admin")
        self.assertEqual(client.get("/admin/premium", base_url=SITE).status_code, 404)
        for host in ("https://api.drexclient.fun", "https://cdn.drexclient.fun"):
            self.assertEqual(client.get("/admin", base_url=host).status_code, 404)
        self.assertEqual(client.get("/privacy", base_url="https://www.drexclient.fun").location, SITE + "/privacy")
        self.assertEqual(client.get("/privacy", base_url=PANEL).status_code, 404)

    def test_linked_accounts_and_premium_are_private(self):
        target = "900000000000000011"
        linked = "microsoft-72a4625f-9c70-45b6-a7cb-b99c95909bdc"
        with service.app.app_context(), service.db() as conn:
            conn.execute("INSERT INTO members VALUES(?)", (target,))
            conn.execute("INSERT INTO profiles VALUES(?,?,'{}')", (linked, target))
            conn.execute("INSERT INTO devices VALUES(?,?)", ("fixture-device", linked))
        owner = self.client(service.OWNER_ID)
        member = self.client(target)
        path = "/admin?tab=accounts&scope=linked&member=" + target
        private = owner.get(path, base_url=PANEL)
        self.assertEqual(private.status_code, 200)
        self.assertIn(linked.partition("-")[2].encode(), private.data)
        self.assertIn(b"1 linked device", private.data)
        self.assertNotIn(b"fixture-device", private.data)
        self.assertNotIn(linked.partition("-")[2].encode(), member.get(path, base_url=PANEL).data)
        self.assertEqual(self.post(member, "/admin/premium", discord_id=target, action="grant", days="7").status_code, 403)
        self.assertEqual(self.post(owner, "/admin/premium", discord_id=target, action="grant", days="7").status_code, 302)
        self.assertIn(b"Timed", owner.get(path, base_url=PANEL).data)
        self.assertEqual(self.post(owner, "/admin/premium", discord_id=target, action="grant", days="0").status_code, 302)
        self.assertIn(b"Lifetime", owner.get(path, base_url=PANEL).data)
        self.assertEqual(self.post(owner, "/admin/premium", discord_id=target, action="revoke").status_code, 302)
        self.assertIn(b"Free", owner.get(path, base_url=PANEL).data)
        log = owner.get("/admin?tab=activity", base_url=PANEL)
        self.assertIn(b"Premium revoked", log.data)
        self.assertEqual(log.headers["Cache-Control"], "no-store")

    def test_partner_directory_visibility_and_authorization(self):
        api = "https://api.drexclient.fun"
        path = "/v1/partner-servers"
        owner = self.client(service.OWNER_ID)
        member = self.client("900000000000000013")
        writer = "/admin/partner-server"
        form = {"action": "save", "name": "Example SMP", "address": "PLAY.EXAMPLE.NET:25570",
                "position": "3", "published": "0"}
        self.assertEqual(self.post(member, writer, **form).status_code, 403)
        self.assertEqual(self.post(owner, writer, csrf="incorrect", **form).status_code, 403)
        self.assertEqual(self.post(owner, writer, **form).status_code, 302)
        self.assertEqual(self.client().get(path, base_url=api).json, {"servers": []})
        self.assertEqual(self.client().get(path, base_url=PANEL).status_code, 404)
        with service.app.app_context(), service.db() as conn:
            record = conn.execute("SELECT id, address FROM partner_servers WHERE name=?",
                                  ("Example SMP",)).fetchone()
        self.assertEqual(record["address"], "play.example.net:25570")
        server_id = record["id"]
        self.assertEqual(self.post(owner, writer, server_id=server_id, **dict(form, published="1")).status_code, 302)
        result = self.client().get(path, base_url=api)
        self.assertEqual(result.json, {"servers": [{"name": "Example SMP", "address": "play.example.net:25570"}]})
        self.assertNotIn("Set-Cookie", result.headers)
        page = owner.get("/admin?tab=integrations", base_url=PANEL)
        self.assertIn(b"Example SMP", page.data)
        for invalid in ("https://example.net", "[example.org]", "host.test:0", "host.test:123456"):
            self.assertEqual(self.post(owner, writer, **dict(form, address=invalid, published="1")).status_code, 302)
            self.assertEqual(self.client().get(path, base_url=api).json, result.json)
        self.assertEqual(self.post(owner, writer, server_id=server_id, action="remove").status_code, 302)
        self.assertEqual(self.client().get(path, base_url=api).json, {"servers": []})

    def test_key_revocation(self):
        owner = self.client(service.OWNER_ID)
        member = self.client("900000000000000012")
        issued = self.post(owner, "/admin/key", days="30", valid="7")
        self.assertEqual(issued.status_code, 200)
        key = re.search(rb"DREX-[0-9A-F]{32}", issued.data).group().decode()
        with service.app.app_context():
            key_id = service.db().execute("SELECT rowid FROM redeem_keys WHERE hash=?", (service.digest(key),)).fetchone()[0]
        self.assertEqual(self.post(member, "/admin/key/revoke", key_id=key_id).status_code, 403)
        self.assertEqual(self.post(owner, "/admin/key/revoke", key_id=key_id, csrf="bad").status_code, 403)
        self.assertEqual(self.post(owner, "/admin/key/revoke", key_id=key_id).status_code, 302)
        history = owner.get("/admin?tab=keys", base_url=PANEL).data
        self.assertIn(b"Revoked", history)
        self.assertNotIn(key.encode(), history)
        self.assertEqual(self.post(member, "/redeem", key=key).status_code, 400)


if __name__ == "__main__":
    unittest.main()
