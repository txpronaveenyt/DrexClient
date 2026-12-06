import hashlib
import hmac
import io
import json
import os
import re
import secrets
import sqlite3
import time
import uuid
from pathlib import Path
from urllib.parse import urlencode
from urllib.request import Request, urlopen
from urllib.error import HTTPError, URLError

from flask import Flask, abort, g, jsonify, redirect, render_template, request, send_file, session
from PIL import Image

app = Flask(__name__)
app.config.update(SECRET_KEY=os.environ["SESSION_KEY"], SESSION_COOKIE_SECURE=True,
                  SESSION_COOKIE_HTTPONLY=True, SESSION_COOKIE_SAMESITE="Lax", MAX_CONTENT_LENGTH=1048576)
DATA = Path(os.environ.get("DREX_DATA", "/var/lib/drex-cosmetics"))
DATA.mkdir(parents=True, exist_ok=True)
PANEL = "https://panel.drexclient.fun"
AUTH = "https://auth.drexclient.fun"
CDN = "https://cdn.drexclient.fun"
CALLBACK = AUTH + "/discord/callback"
CAT = {"skin":["ranger","astral","cinder","custom"],"cape":["ember","tide","eclipse","custom"],"badge":["drex","custom","crown","comet"],
       "wings":["phoenix","frost","aurora","onyx","starfall"],"pet":["wisp","fox","panda","bee"],"fist":["flare","spark"]}
OWNER_ID="436157415071940618"
EMOTES=("smile","heart","star","flame","rainbow")
def premium_item(kind,item):
    if item=="none":return False
    return (kind,item) not in {("badge","drex"),("skin","custom"),("cape","custom")}

SIZES={"cape":(64,32),"skin":(64,64),"badge":(32,32)}
def digest(value): return hashlib.sha256(value.encode()).hexdigest()
def now(): return int(time.time())
def db():
    if "db" not in g:
        g.db=sqlite3.connect(DATA/"closet.db", timeout=8)
        g.db.row_factory=sqlite3.Row
    return g.db
@app.teardown_appcontext
def close(exc):
    if "db" in g: g.db.close()
with app.app_context():
    db().executescript("""
    CREATE TABLE IF NOT EXISTS pairs(code TEXT PRIMARY KEY, secret TEXT UNIQUE NOT NULL, challenge TEXT, expires INTEGER, owner TEXT, profile TEXT);
    CREATE TABLE IF NOT EXISTS profiles(id TEXT PRIMARY KEY,owner TEXT NOT NULL,choices TEXT NOT NULL);
    CREATE TABLE IF NOT EXISTS devices(token TEXT PRIMARY KEY,profile TEXT NOT NULL);
    CREATE TABLE IF NOT EXISTS assets(profile TEXT,kind TEXT,hash TEXT NOT NULL,PRIMARY KEY(profile,kind));
    CREATE TABLE IF NOT EXISTS members(id TEXT PRIMARY KEY);
    CREATE TABLE IF NOT EXISTS admins(id TEXT PRIMARY KEY);
    CREATE TABLE IF NOT EXISTS redeem_keys(hash TEXT PRIMARY KEY, suffix TEXT, issuer TEXT, issued INTEGER, redeemed_by TEXT, redeemed_at INTEGER);
    INSERT OR IGNORE INTO members SELECT owner FROM profiles;
    CREATE TABLE IF NOT EXISTS premium(owner TEXT PRIMARY KEY);
    CREATE TABLE IF NOT EXISTS key_terms(hash TEXT PRIMARY KEY,days INTEGER,deadline INTEGER);
    CREATE TABLE IF NOT EXISTS timed_pass(owner TEXT PRIMARY KEY,ends INTEGER);
    CREATE TABLE IF NOT EXISTS emote(profile TEXT PRIMARY KEY,item TEXT,ends INTEGER);
    CREATE TABLE IF NOT EXISTS presence(room TEXT,tag TEXT,expires INTEGER,PRIMARY KEY(room,tag));
    CREATE INDEX IF NOT EXISTS presence_expiry ON presence(expires);
    CREATE TABLE IF NOT EXISTS oauth(state TEXT PRIMARY KEY,expires INTEGER,receipt TEXT UNIQUE,owner TEXT);
    """)
def paid(owner):
    return bool(db().execute("SELECT owner FROM premium WHERE owner=? UNION ALL SELECT owner FROM timed_pass WHERE owner=? AND ends>?",(owner,owner,now())).fetchone())

@app.post("/v1/emote")
def play_emote():
    profile=selected_profile();item=data().get("item")
    if item not in EMOTES:abort(400)
    owner=db().execute("SELECT owner FROM profiles WHERE id=?",(profile,)).fetchone()[0]
    if not paid(owner):abort(403)
    with db():
        db().execute("DELETE FROM emote WHERE ends<=?",(now(),))
        db().execute("INSERT OR REPLACE INTO emote VALUES(?,?,?)",(profile,item,now()+6))
    return jsonify(ok=True)

@app.get("/v1/emotes")
def visible_emotes():
    ids=request.args.get("ids","").split(",")
    if len(ids)>64 or any(not re.fullmatch(r"[0-9a-f-]{36}",v) for v in ids):abort(400)
    realm=request.args.get("realm")
    profiles=[p+"-"+v for p in ("ely","microsoft") for v in ids]
    marks=",".join("?" for _ in profiles)
    rows=db().execute("SELECT e.profile,e.item,e.ends FROM emote e JOIN profiles p ON p.id=e.profile WHERE e.ends>? AND e.profile IN ("+marks+")",(now(),*profiles))
    result={}
    for profile,item,end in rows:
        source,uid=profile.split("-",1)
        if uid not in result or source==realm:result[uid]=[item,max(0,end-now())]
    return jsonify(result)

def remote(url, data=None, headers=None):
    discord=url.startswith("https://discord.com/api/")
    stage="token" if url.endswith("/oauth2/token") else "account"
    outgoing=dict(headers or {})
    if discord:
        outgoing.update({"User-Agent":"DiscordBot (https://drexclient.fun, 1.0)", "Accept":"application/json"})
        if data is not None:outgoing["Content-Type"]="application/x-www-form-urlencoded"
    req=Request(url,data=None if data is None else urlencode(data).encode(),headers=outgoing)
    try:
        with urlopen(req, timeout=8) as r: return json.load(r)
    except HTTPError as exc:
        if not discord:abort(403,"Provider verification failed")
        try:
            payload=json.loads(exc.read(4096))
            reason=payload.get("error") if isinstance(payload,dict) else None
        except (ValueError,OSError): reason=None
        finally: exc.close()
        if reason not in ("invalid_client","invalid_grant","invalid_request","invalid_scope","access_denied"):
            reason="request_rejected"
        app.logger.warning("Discord OAuth stage=%s status=%s reason=%s",stage,exc.code,reason)
        abort(502,"Discord "+stage+" request failed (HTTP "+str(exc.code)+", "+reason+"). Start a fresh sign-in from the panel.")
    except (URLError,ValueError,TimeoutError,OSError) as exc:
        if not discord:abort(403,"Provider verification failed")
        app.logger.warning("Discord OAuth stage=%s reason=%s",stage,type(exc).__name__)
        abort(502,"Discord "+stage+" request failed ("+type(exc).__name__+").")
def panel_user():
    if not session.get("owner"): abort(401)
    return session["owner"]
def csrf():
    if not hmac.compare_digest(session.get("csrf","!"),request.form.get("csrf","")): abort(403)
def data():
    obj=request.get_json(silent=True)
    if not isinstance(obj,dict): abort(400)
    return obj
def ticket():
    header=request.headers.get("Authorization","")
    if not header.startswith("Bearer ") or len(header)>160: abort(401)
    return digest(header[7:])
def selected_profile():
    if request.host.split(':')[0]=="api.drexclient.fun":
        r=db().execute("SELECT profile FROM devices WHERE token=?",(ticket(),)).fetchone()
        if not r: abort(401)
        return r[0]
    csrf()
    p=request.form.get("profile","")
    if not db().execute("SELECT 1 FROM profiles WHERE owner=? AND id=?",(panel_user(),p)).fetchone(): abort(403)
    return p
@app.before_request
def isolate():
    host=request.host.split(":")[0]
    valid={"api.drexclient.fun":("/v1/",),"auth.drexclient.fun":("/discord/callback",),
           "cdn.drexclient.fun":("/assets/",),"panel.drexclient.fun":("/","/link","/login","/admin","/admin/member","/admin/role","/admin/key","/redeem","/finish","/logout","/equip","/upload","/unlink","/static/")}
    if host not in valid or not any(request.path.startswith(v) if v.endswith("/") and v!="/" else request.path==v for v in valid[host]):abort(404)
@app.after_request
def headers(r):
    r.headers.update({"Cache-Control":"no-store","X-Content-Type-Options":"nosniff","Referrer-Policy":"no-referrer","Content-Security-Policy":"default-src 'self'; img-src 'self' https://cdn.drexclient.fun; style-src 'self'; frame-ancestors 'none'; form-action 'self'; base-uri 'none'"})
    return r
@app.post("/v1/presence")
def announce():
    if request.content_length!=130:abort(400)
    pair=re.fullmatch(rb"([0-9a-f]{64})\n([0-9a-f]{64})\n",request.get_data())
    if not pair:abort(400)
    room,tag=(part.decode("ascii") for part in pair.groups())
    with db():
        db().execute("BEGIN IMMEDIATE")
        db().execute("DELETE FROM presence WHERE expires<=?",(now(),))
        found=db().execute("SELECT 1 FROM presence WHERE room=? AND tag=?",(room,tag)).fetchone()
        if not found and (db().execute("SELECT count(*) FROM presence").fetchone()[0]>=16384 or
                          db().execute("SELECT count(*) FROM presence WHERE room=?",(room,)).fetchone()[0]>=4096):abort(503)
        db().execute("INSERT OR REPLACE INTO presence VALUES(?,?,?)",(room,tag,now()+40))
        listed=db().execute("SELECT tag FROM presence WHERE room=?",(room,)).fetchall()
    return "".join(row[0]+"\n" for row in listed),200,{"X-Drex-Badges":"1","Content-Type":"text/plain"}
@app.post("/v1/link")
def begin():
    code=secrets.token_hex(5).upper()
    secret=secrets.token_urlsafe(32)
    challenge=secrets.token_hex(16)
    with db():
        db().execute("DELETE FROM pairs WHERE expires<?",(now(),))
        db().execute("INSERT INTO pairs VALUES(?,?,?,?,NULL,NULL)",(digest(code),digest(secret),challenge,now()+600))
    return jsonify(code=code,secret=secret,challenge=challenge,url=PANEL+"/link?code="+code)
@app.post("/v1/link/prove")
def prove():
    obj=data(); provider=obj.get("provider");name=obj.get("username","")
    if provider not in ("ely","microsoft") or not isinstance(name,str) or not re.fullmatch(r"[a-zA-Z0-9_]{1,16}",name): abort(400)
    token=ticket()
    r=db().execute("SELECT challenge FROM pairs WHERE secret=? AND expires>? AND profile IS NULL",(token,now())).fetchone()
    if not r:abort(410)
    base="https://authserver.ely.by/session/hasJoined" if provider=="ely" else "https://sessionserver.mojang.com/session/minecraft/hasJoined"
    verified=remote(base+"?"+urlencode(dict(username=name,serverId=r[0])))
    try: pid=str(uuid.UUID(verified["id"]))
    except (ValueError,KeyError,TypeError):abort(403)
    if verified.get("name","").lower()!=name.lower():abort(403)
    with db(): db().execute("UPDATE pairs SET profile=? WHERE secret=? AND expires>? AND profile IS NULL",(provider+"-"+pid,token,now()))
    return jsonify(ok=True)
@app.post("/v1/link/claim")
def claim():
    key=ticket()
    with db():
        db().execute("BEGIN IMMEDIATE")
        r=db().execute("SELECT * FROM pairs WHERE secret=? AND expires>?",(key,now())).fetchone()
        if not r:abort(410)
        if not r["owner"]:return jsonify(pending=True),202
        token=secrets.token_urlsafe(36)
        db().execute("INSERT INTO devices VALUES(?,?)",(digest(token),r["profile"]))
        db().execute("DELETE FROM pairs WHERE secret=?",(key,))
    return jsonify(token=token,profile=r["profile"])
@app.get("/login")
def login():
    session["admin_login"]=request.args.get("next")=="admin"
    state=secrets.token_urlsafe(32);session["state"]=state
    with db():
        db().execute("DELETE FROM oauth WHERE expires<?",(now(),))
        db().execute("INSERT INTO oauth VALUES(?,?,NULL,NULL)",(digest(state),now()+300))
    return redirect("https://discord.com/oauth2/authorize?"+urlencode(dict(client_id=os.environ["DISCORD_CLIENT_ID"],scope="identify",response_type="code",redirect_uri=CALLBACK,state=state)))
@app.get("/discord/callback")
def callback():
    key=digest(request.args.get("state",""))
    if not db().execute("SELECT 1 FROM oauth WHERE state=? AND expires>? AND receipt IS NULL",(key,now())).fetchone(): abort(403)
    if request.args.get("error") or not request.args.get("code"):abort(400,"Authorization incomplete. Start again from the panel.")
    token=remote("https://discord.com/api/v10/oauth2/token",dict(client_id=os.environ["DISCORD_CLIENT_ID"],client_secret=os.environ["DISCORD_CLIENT_SECRET"],redirect_uri=CALLBACK,grant_type="authorization_code",code=request.args.get("code","")))
    user=remote("https://discord.com/api/v10/users/@me",headers={"Authorization":"Bearer "+token["access_token"]})
    receipt=secrets.token_urlsafe(32)
    with db():
        if db().execute("UPDATE oauth SET receipt=?,owner=? WHERE state=? AND receipt IS NULL AND expires>?",(digest(receipt),user["id"],key,now())).rowcount!=1:abort(403)
    return redirect(PANEL+"/finish?"+urlencode(dict(receipt=receipt)))
@app.get("/finish")
def finish():
    with db():
        db().execute("BEGIN IMMEDIATE")
        r=db().execute("SELECT owner FROM oauth WHERE state=? AND receipt=? AND expires>?",(digest(session.get("state","")),digest(request.args.get("receipt","")),now())).fetchone()
        if not r:abort(403)
        db().execute("DELETE FROM oauth WHERE state=?",(digest(session["state"]),))
    admin_login=session.get("admin_login",False);code=session.get("pair","");link_page=session.get("link_page",False);session.clear();session.update(owner=r[0],csrf=secrets.token_urlsafe(),pair=code,link_page=link_page)
    with db():db().execute("INSERT OR IGNORE INTO members VALUES(?)",(r[0],))
    return redirect("/link" if code or session.pop("link_page",False) else "/admin" if admin_login else "/")
@app.route("/link",methods=["GET","POST"])
def link():
    if request.method=="GET":
        session["link_page"]=True
        if "code" in request.args:session["pair"]=request.args["code"][:10]
        return render_template("panel.html",page="link")
    csrf();owner=panel_user();key=digest(request.form.get("code","").strip().upper())
    with db():
        db().execute("BEGIN IMMEDIATE")
        r=db().execute("SELECT profile FROM pairs WHERE code=? AND expires>? AND owner IS NULL",(key,now())).fetchone()
        if not r or not r[0]:abort(400,"Code expired or game profile verification is incomplete")
        db().execute("INSERT OR IGNORE INTO profiles VALUES(?,?,?)",(r[0],owner,'{"badge":"drex"}'))
        if db().execute("SELECT owner FROM profiles WHERE id=?",(r[0],)).fetchone()[0]!=owner:abort(409,"Profile belongs to another account")
        db().execute("UPDATE pairs SET owner=? WHERE code=?",(owner,key))
    session.pop("pair",None);return redirect("/")
@app.get("/")
def home():
    profiles=db().execute("SELECT * FROM profiles WHERE owner=?",(session.get("owner",""),)).fetchall()
    return render_template("panel.html",page="home",profiles=profiles,cat=CAT,premium_item=premium_item,active_premium=paid(session.get("owner","")))
@app.post("/logout")
def logout():csrf();session.clear();return redirect("/")
@app.post("/unlink")
def unlink():
    p=selected_profile()
    with db():
        for table,key in [("devices","profile"),("pairs","profile"),("assets","profile"),("profiles","id")]:db().execute("DELETE FROM "+table+" WHERE "+key+"=?",(p,))
    return redirect("/")
@app.post("/equip")
@app.post("/v1/equip")
def equip():
    p=selected_profile();obj=data() if request.is_json else request.form
    kind=obj.get("kind","");item=obj.get("item","")
    if kind not in CAT or item not in ["none",*CAT[kind]]:abort(400)
    with db():
        db().execute("BEGIN IMMEDIATE")
        owner,raw=db().execute("SELECT owner,choices FROM profiles WHERE id=?",(p,)).fetchone()
        if kind=="badge" and item=="none":item="drex"
        if premium_item(kind,item) and not paid(owner):abort(403,"Premium required")
        if item=="custom" and not db().execute("SELECT 1 FROM assets WHERE profile=? AND kind=?",(p,kind)).fetchone():abort(400,"Upload a PNG first")
        choices=json.loads(raw);choices[kind]=item
        db().execute("UPDATE profiles SET choices=? WHERE id=?",(json.dumps(choices),p))
    return jsonify(ok=True) if request.is_json else redirect("/")
@app.post("/upload")
@app.post("/v1/upload/<slot>")
def upload(slot=None):
    p=selected_profile();kind=slot or request.form.get("kind")
    if kind not in SIZES:abort(400)
    if premium_item(kind,"custom"):
        owner=db().execute("SELECT owner FROM profiles WHERE id=?",(p,)).fetchone()[0]
        if not paid(owner):abort(403,"Premium required")
    stream=request.stream if slot else request.files["image"].stream
    try:
        with Image.open(stream) as im:
            if im.format!="PNG" or im.size!=SIZES[kind] or getattr(im,"n_frames",1)!=1:abort(400,"Check PNG dimensions")
            buf=io.BytesIO();im.convert("RGBA").save(buf,"PNG")
    except (OSError,ValueError,Image.DecompressionBombError):abort(400)
    blob=buf.getvalue();key=hashlib.sha256(blob).hexdigest()
    with db():
        db().execute("CREATE TABLE IF NOT EXISTS blobs(hash TEXT PRIMARY KEY, png BLOB NOT NULL)")
        db().execute("INSERT OR IGNORE INTO blobs VALUES(?,?)",(key,blob))
        db().execute("INSERT OR REPLACE INTO assets VALUES(?,?,?)",(p,kind,key))
        db().execute("DELETE FROM blobs WHERE hash NOT IN (SELECT hash FROM assets)")
    return jsonify(ok=True) if slot else redirect("/")
@app.get("/assets/<name>.png")
def asset(name):
    if re.fullmatch(r"[0-9a-f]{64}",name):
        if not db().execute("SELECT 1 FROM assets WHERE hash=?",(name,)).fetchone():abort(404)
        row=db().execute("SELECT png FROM blobs WHERE hash=?",(name,)).fetchone()
        if not row:abort(404)
        return send_file(io.BytesIO(row[0]),mimetype="image/png")
    if name not in {x for items in CAT.values() for x in items}-{"custom"}:abort(404)
    return send_file(Path(app.root_path)/"presets"/(name+".png"))
@app.get("/v1/profile/<provider>/<uuid:pid>")
def public(provider,pid):
    if provider not in ("ely","local","microsoft"):abort(404)
    ids=[realm+"-"+str(pid) for realm in ("ely","microsoft")]
    rows=db().execute("SELECT choices,owner,id FROM profiles WHERE id IN (?,?)",ids).fetchall()
    r=next((row for row in rows if row[2]==provider+"-"+str(pid)),None)
    if r is None and len(rows)==1:r=rows[0]
    if not r:abort(404)
    choices=json.loads(r[0]);entitled=paid(r[1])
    result={"badge":{"id":"drex","texture":CDN+"/assets/drex.png"}}
    for kind,item in choices.items():
        if item=="none" or (premium_item(kind,item) and not entitled):continue
        key=item
        if item=="custom":
            asset=db().execute("SELECT hash FROM assets WHERE profile=? AND kind=?",(r[2],kind)).fetchone()
            if not asset:continue
            key=asset[0]
        result[kind]={"id":item,"texture":CDN+"/assets/"+key+".png"}
    return jsonify(result)
@app.template_filter("choice")
def choice(raw,kind):
    value=json.loads(raw).get(kind,"none")
    return "drex" if kind=="badge" and value=="none" else value

def is_admin(uid):
    return uid==OWNER_ID or bool(db().execute("SELECT 1 FROM admins WHERE id=?",(uid,)).fetchone())

@app.context_processor
def staff_navigation():
    return {"staff":is_admin(session.get("owner","")),"is_owner":session.get("owner")==OWNER_ID}

def staff_only():
    uid=panel_user()
    if not is_admin(uid):abort(403)
    return uid

def discord_id():
    uid=request.form.get("discord_id","").strip()
    if not re.fullmatch(r"[1-9][0-9]{16,19}",uid):abort(400,"Enter a Discord user ID")
    return uid

def admin_page(generated=None):
    members=db().execute("SELECT m.id, a.id IS NOT NULL AS admin, (p.owner IS NOT NULL OR t.ends>unixepoch()) AS premium FROM members m LEFT JOIN admins a ON a.id=m.id LEFT JOIN premium p ON p.owner=m.id LEFT JOIN timed_pass t ON t.owner=m.id ORDER BY m.rowid DESC LIMIT 100").fetchall()
    keys=db().execute("SELECT k.suffix,k.redeemed_by,COALESCE(t.days,0) days,CASE WHEN t.deadline>0 THEN datetime(t.deadline,'unixepoch') END deadline FROM redeem_keys k LEFT JOIN key_terms t ON t.hash=k.hash ORDER BY k.rowid DESC LIMIT 20").fetchall()
    return render_template("admin.html",members=members,keys=keys,generated=generated,owner_id=OWNER_ID)

@app.get("/admin")
def admin_home():
    if is_admin(session.get("owner","")):return admin_page()
    return render_template("admin.html")

@app.post("/admin/member")
def member_add():
    csrf()
    with db():
        db().execute("BEGIN IMMEDIATE")
        staff_only()
        db().execute("INSERT OR IGNORE INTO members VALUES(?)",(discord_id(),))
    return redirect("/admin")

@app.post("/admin/role")
def change_role():
    csrf()
    if panel_user()!=OWNER_ID:abort(403)
    target=discord_id();action=request.form.get("action")
    if target==OWNER_ID or action not in ("add","remove"):abort(400)
    with db():
        db().execute("INSERT OR IGNORE INTO members VALUES(?)",(target,))
        if action=="add":db().execute("INSERT OR IGNORE INTO admins VALUES(?)",(target,))
        else:db().execute("DELETE FROM admins WHERE id=?",(target,))
    return redirect("/admin")

@app.post("/admin/key")
def issue_key():
    csrf()
    with db():
        db().execute("BEGIN IMMEDIATE")
        issuer=staff_only()
        days=request.form.get("days","0");valid=request.form.get("valid","0")
        if days not in ("0","1","7","30","90","365") or valid not in ("0","1","7","30","90"):abort(400)
        key="DREX-"+secrets.token_hex(16).upper()
        db().execute("INSERT INTO redeem_keys VALUES(?,?,?,?,NULL,NULL)",(digest(key),key[-6:],issuer,now()))
        db().execute("INSERT INTO key_terms VALUES(?,?,?)",(digest(key),int(days),now()+int(valid)*86400 if int(valid) else 0))
    return admin_page(key)

@app.post("/redeem")
@app.post("/v1/redeem")
def redeem():
    game=request.path.startswith("/v1/")
    if game:raw=data().get("key")
    else:csrf();raw=request.form.get("key","")
    if not isinstance(raw,str):abort(400)
    with db():
        db().execute("BEGIN IMMEDIATE")
        if game:
            pid=selected_profile()
            row=db().execute("SELECT owner FROM profiles WHERE id=?",(pid,)).fetchone()
            if not row:abort(401)
            uid=row[0]
        else:uid=panel_user()
        hashed=digest(raw.strip().upper())
        row=db().execute("SELECT redeemed_by FROM redeem_keys WHERE hash=?",(hashed,)).fetchone()
        if not row or row[0] not in (None,uid):abort(400,"Invalid or already used key")
        terms=db().execute("SELECT days,deadline FROM key_terms WHERE hash=?",(hashed,)).fetchone()
        if row[0] is None:
            if terms and terms[1] and terms[1]<=now():abort(400,"Key expired")
            if db().execute("SELECT 1 FROM premium WHERE owner=?",(uid,)).fetchone():abort(409,"Account already has Premium. Key is still unused.")
            db().execute("UPDATE redeem_keys SET redeemed_by=?,redeemed_at=? WHERE hash=?",(uid,now(),hashed))
            if terms and terms[0]:
                previous=db().execute("SELECT ends FROM timed_pass WHERE owner=?",(uid,)).fetchone()
                db().execute("INSERT OR REPLACE INTO timed_pass VALUES(?,?)",(uid,max(now(),previous[0] if previous else 0)+terms[0]*86400))
            else:db().execute("INSERT INTO premium VALUES(?)",(uid,))
        elif not paid(uid):abort(400,"Key already used")
    return jsonify(premium=True) if game else redirect("/")

