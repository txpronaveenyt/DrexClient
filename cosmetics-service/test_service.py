import io,os,tempfile,unittest,uuid
from unittest.mock import patch
from urllib.parse import urlsplit,parse_qs
from PIL import Image
tmp=tempfile.TemporaryDirectory()
os.environ.update(DREX_DATA=tmp.name,SESSION_KEY="test-only",DISCORD_CLIENT_ID="test",DISCORD_CLIENT_SECRET="fixture")
import app as mod
API="https://api.drexclient.fun";P=mod.PANEL;A=mod.AUTH
class Service(unittest.TestCase):
 def setUp(self):self.c=mod.app.test_client()
 def post(self,path,**kw):return self.c.post(path,base_url=API,**kw)
 def signin(self,owner):
    r=self.c.get("/login",base_url=P);state=parse_qs(urlsplit(r.location).query)["state"][0]
    with patch.object(mod,"remote",side_effect=[{"access_token":"fixture"},{"id":owner}]):
        callback=self.c.get("/discord/callback",query_string={"state":state,"code":"test"},base_url=A)
    self.assertEqual(callback.status_code,302)
    self.assertEqual(mod.app.test_client().get(callback.location).status_code,403)
    self.assertEqual(self.c.get(callback.location).status_code,302)
    with self.c.session_transaction(base_url=P) as sess:return sess["csrf"]
 def test_assistant_scope(self):
    import assistant
    request_json = {
        "messages": [{"role": "user", "content": "Suggest mobile FPS mods"}],
        "context": {"version": "1.21.1", "loader": "fabric",
                    "device": {"availableRamMiB": 1536, "processor": "Test CPU", "serial": "private"}},
    }
    device = assistant._context(request_json["context"])["device"]
    self.assertNotIn("serial", device)
    self.assertEqual(device["availableRamMiB"], 1536)
    backend_answer = {"choices": [{"message": {"content": '{"answer":"Try Sodium.","mods":["sodium"]}'}}]}
    valid_mod = {"id": "fixture", "title": "Sodium", "slug": "sodium", "version": "1.21.1", "loader": "fabric"}
    with patch.dict(os.environ, {"DREX_NVIDIA_API_KEY": "server-only-fixture"}):
        bad = self.post("/v1/assistant", json={"messages": [{"role": "system", "content": "Invalid role"}]})
        self.assertEqual(bad.status_code, 400)
        with patch.object(assistant, "_json", return_value=backend_answer) as upstream, \
                patch.object(assistant, "_mod", return_value=valid_mod) as catalog:
            reply = self.post("/v1/assistant", json=request_json, environ_overrides={"REMOTE_ADDR": "192.0.2.19"})
        self.assertEqual(reply.status_code, 200)
        self.assertEqual(reply.json["recommendations"], [valid_mod])
        self.assertNotIn(b"server-only-fixture", reply.data)
        self.assertEqual(upstream.call_args.kwargs["token"], "server-only-fixture")
        catalog.assert_called_once_with("sodium", "1.21.1", "fabric")
 def test_flow(self):
    uid=uuid.uuid4();q=self.post("/v1/link").json
    auth={"Authorization":"Bearer "+q["secret"]}
    self.assertEqual(self.post("/v1/link/claim",headers=auth).status_code,202)
    csrf=self.signin("123")
    link=lambda: self.c.post("/link",base_url=P,data={"csrf":csrf,"code":q["code"]})
    self.assertEqual(link().status_code,400)
    with patch.object(mod,"remote",return_value={"id":uid.hex,"name":"DrexGuest"}):
        self.assertEqual(self.post("/v1/link/prove",headers=auth,json={"provider":"ely","username":"DrexGuest"}).status_code,200)
    self.assertEqual(link().status_code,302)
    self.assertEqual(link().status_code,400)
    t=self.post("/v1/link/claim",headers=auth).json
    self.assertEqual(self.post("/v1/link/claim",headers=auth).status_code,410)
    dev={"Authorization":"Bearer "+t["token"]}
    equip=lambda k,i:self.post("/v1/equip",headers=dev,json={"kind":k,"item":i})
    self.assertEqual(equip("wings","phoenix").status_code,403)
    self.assertEqual(equip("pet","wisp").status_code,403)
    self.assertEqual(equip("wings","custom").status_code,400)
    self.assertEqual(self.post("/v1/upload/badge",headers=dev,data=b"fake").status_code,403)
    out=io.BytesIO();Image.new("RGBA",(32,32),"red").save(out,"PNG")
    self.assertEqual(self.post("/v1/upload/badge",headers=dev,data=out.getvalue()).status_code,403)
    self.assertEqual(equip("badge","custom").status_code,403)
    pub=lambda:self.c.get("/v1/profile/ely/"+str(uid),base_url=API).json
    self.assertEqual(self.c.get(pub()["badge"]["texture"]).status_code,200)
    self.assertEqual(pub()["badge"]["id"],"drex")
    self.assertEqual(equip("badge","none").status_code,200)
    self.assertEqual(pub()["badge"]["id"],"drex")
    for kind in ("skin","cape"):
        out=io.BytesIO();Image.new("RGBA",mod.SIZES[kind],"red").save(out,"PNG")
        self.assertEqual(self.post("/v1/upload/"+kind,headers=dev,data=out.getvalue()).status_code,200)
        self.assertEqual(equip(kind,"custom").status_code,200)
        self.assertEqual(pub()[kind]["id"],"custom")
    for kind,items in mod.CAT.items():
        for item in items:
            if mod.premium_item(kind,item):self.assertEqual(equip(kind,item).status_code,403)
    self.assertNotIn("owner",pub())
    for viewer in ("local","microsoft"):
        self.assertEqual(self.c.get("/v1/profile/"+viewer+"/"+str(uid),base_url=API).json,pub())
    with mod.app.app_context(),mod.db():
        mod.db().execute("INSERT OR IGNORE INTO premium VALUES('123')")
    self.assertEqual(equip("wings","phoenix").status_code,200)
    self.assertEqual(pub()["wings"]["id"],"phoenix")
    self.assertEqual(equip("wings","starfall").status_code,200)
    self.assertEqual(self.c.get(pub()["wings"]["texture"]).status_code,200)
    self.assertEqual(self.c.get("/",base_url=P).status_code,200)
    self.assertEqual(self.c.post("/unlink",base_url=P,data={"profile":t["profile"]}).status_code,403)
    other=self.signin("456")
    self.assertEqual(self.c.post("/unlink",base_url=P,data={"csrf":other,"profile":t["profile"]}).status_code,403)
    csrf=self.signin("123")
    self.assertEqual(self.c.post("/unlink",base_url=P,data={"csrf":csrf,"profile":t["profile"]}).status_code,302)
    self.assertEqual(equip("pet","wisp").status_code,401)
 def test_admin_redeem(self):
    import re
    from concurrent.futures import ThreadPoolExecutor
    admin="723456789012345679";user="823456789012345679"
    def form(path,csrf,**args):
        return self.c.post(path,base_url=P,data=dict(csrf=csrf,**args))
    self.assertEqual(self.c.get("/admin",base_url=P).status_code,200)
    csrf=self.signin(mod.OWNER_ID)
    self.assertEqual(form("/admin/role",csrf,discord_id=admin,action="add").status_code,302)
    csrf=self.signin(admin)
    self.assertEqual(form("/admin/role",csrf,discord_id=user,action="add").status_code,403)
    self.assertEqual(form("/admin/member",csrf,discord_id=user).status_code,302)
    self.assertEqual(form("/admin/key","wrong").status_code,403)
    def generate():
        return re.search(rb'DREX-[A-F0-9]{32}',form("/admin/key",csrf).data).group().decode()
    key=generate();second=generate()
    self.assertNotIn(key.encode(),self.c.get("/admin",base_url=P).data)
    csrf=self.signin(user)
    self.assertEqual(self.c.get("/admin",base_url=P).status_code,200)
    self.assertEqual(form("/redeem",csrf,key=key).status_code,302)
    self.assertEqual(form("/redeem",csrf,key=second).status_code,409)
    def device(uid):
        pid="ely-"+str(uuid.uuid4());tok=str(uuid.uuid4())
        with mod.app.app_context(),mod.db():
            mod.db().execute("INSERT INTO profiles VALUES(?,?,?)",(pid,uid,"{}"))
            mod.db().execute("INSERT INTO devices VALUES(?,?)",(mod.digest(tok),pid))
        return {"Authorization":"Bearer "+tok}
    devices=[device("race-a"),device("race-b")]
    def attempt(headers):
        return mod.app.test_client().post("/v1/redeem",base_url=API,headers=headers,json={"key":second}).status_code
    with ThreadPoolExecutor(2) as pool: statuses=list(pool.map(attempt,devices))
    self.assertEqual(sorted(statuses),[200,400])
    self.assertEqual(attempt(devices[statuses.index(200)]),200)
    self.assertEqual(self.post("/v1/redeem",json={"key":second}).status_code,401)
    with mod.app.app_context():
        self.assertEqual(mod.db().execute("SELECT count(*) FROM premium WHERE owner LIKE 'race-%'").fetchone()[0],1)
    csrf=self.signin(mod.OWNER_ID)
    self.assertEqual(form("/admin/role",csrf,discord_id=admin,action="remove").status_code,302)
    self.signin(admin)
    self.assertEqual(self.c.get("/admin",base_url=P).status_code,200)
 def test_emotes_and_timed_access(self):
    self.assertNotIn(b"Generate key",self.c.get("/admin",base_url=P).data)
    self.assertNotIn(b'href="/admin"',self.c.get("/",base_url=P).data)
    uid=str(uuid.uuid4());pid="ely-"+uid;dev={"Authorization":"Bearer emote-test"}
    with mod.app.app_context(),mod.db():
        mod.db().execute("INSERT INTO profiles VALUES(?,?,?)",(pid,"timed",'{}'))
        mod.db().execute("INSERT INTO devices VALUES(?,?)",(mod.digest("emote-test"),pid))
    send=lambda item:self.post("/v1/emote",headers=dev,json={"item":item})
    show=lambda:self.c.get("/v1/emotes?realm=ely&ids="+uid,base_url=API).json
    self.assertEqual(send("smile").status_code,403)
    self.assertEqual(send("heart").status_code,403)
    self.assertEqual(show(),{})
    self.assertEqual(send("flame").status_code,403)
    with patch.object(mod,"now",return_value=mod.now()+10):self.assertEqual(show(),{})
    token=self.signin(mod.OWNER_ID)
    import re
    form=lambda:self.c.post("/admin/key",base_url=P,data={"days":"7","valid":"1","csrf":token})
    key=lambda:re.search(rb"DREX-[A-F0-9]{32}",form().data).group().decode()
    first,second=key(),key()
    use=lambda k:self.post("/v1/redeem",headers=dev,json={"key":k})
    self.assertEqual(use(first).status_code,200)
    self.assertEqual(send("star").status_code,200)
    with patch.object(mod,"now",return_value=mod.now()+8*86400):
        self.assertEqual(use(second).status_code,400)
        self.assertEqual(send("star").status_code,403)
 def test_default_badge_presence(self):
    def pulse(room,tag):
        return self.c.post("/v1/presence",base_url=API,data=(room*64+"\n"+tag*64+"\n").encode())
    self.assertEqual(pulse("a","b").headers["X-Drex-Badges"],"1")
    self.assertIn(b"b"*64,pulse("a","c").data)
    self.assertNotIn(b"b"*64,pulse("d","c").data)
    self.assertEqual(self.c.post("/v1/presence",base_url=API,data=b"invalid").status_code,400)
 def test_hosts_and_catalog(self):
    self.assertEqual(self.c.get("/v1/link",base_url=P).status_code,404)
    for items in mod.CAT.values():
        for item in set(items)-{"custom"}:
            r=self.c.get(mod.CDN+"/assets/"+item+".png");self.assertEqual(r.status_code,200);r.close()
if __name__=="__main__":unittest.main()
