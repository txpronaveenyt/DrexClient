"""Read models for the staff dashboard. Callers authenticate before querying."""
from datetime import datetime, timezone

PAGE_SIZE = 20

MEMBERS = """
    WITH accounts(id) AS (
        SELECT id FROM members UNION SELECT owner FROM profiles UNION
        SELECT owner FROM premium UNION SELECT owner FROM timed_pass UNION SELECT id FROM admins
    ), roster AS (
        SELECT a.id,
               CASE WHEN permanent.owner IS NOT NULL THEN 'Lifetime'
                    WHEN timed.ends > :now THEN 'Timed' ELSE 'Free' END AS plan,
               timed.ends AS expires,
               staff.id IS NOT NULL AS admin,
               COALESCE(linked.total,0) AS profiles
        FROM accounts a
        LEFT JOIN premium permanent ON permanent.owner=a.id
        LEFT JOIN timed_pass timed ON timed.owner=a.id
        LEFT JOIN admins staff ON staff.id=a.id
        LEFT JOIN (SELECT owner,COUNT(*) total FROM profiles GROUP BY owner) linked ON linked.owner=a.id
    )
"""
FILTERS = {
    "all": "1", "premium": "plan != 'Free'", "free": "plan = 'Free'",
    "linked": "profiles > 0", "unlinked": "profiles = 0",
}


def utc_date(value):
    return datetime.fromtimestamp(value, timezone.utc).strftime("%d %b %Y · %H:%M UTC") if value else "—"


def overview(conn, now):
    totals = dict(conn.execute(MEMBERS + """
        SELECT COUNT(*) AS accounts,
               COUNT(CASE WHEN plan != 'Free' THEN 1 END) AS premium,
               COUNT(CASE WHEN plan = 'Lifetime' THEN 1 END) AS lifetime,
               COUNT(CASE WHEN plan = 'Timed' THEN 1 END) AS timed,
               COUNT(CASE WHEN profiles > 0 THEN 1 END) AS linked,
               COALESCE(SUM(profiles),0) AS profiles
        FROM roster
    """, {"now": now}).fetchone())
    totals["available"] = conn.execute("""
        SELECT COUNT(*) FROM redeem_keys k
        LEFT JOIN key_terms t ON t.hash=k.hash
        LEFT JOIN revoked_keys r ON r.hash=k.hash
        WHERE k.redeemed_by IS NULL AND r.hash IS NULL AND (COALESCE(t.deadline,0)=0 OR t.deadline>?)
    """, (now,)).fetchone()[0]
    return totals


def members(conn, now, query, scope, page, selected):
    args = {"now": now, "query": query, "limit": PAGE_SIZE + 1,
            "offset": (page - 1) * PAGE_SIZE, "selected": selected}
    where = FILTERS[scope]
    rows = conn.execute(MEMBERS + f"""
        SELECT * FROM roster
        WHERE ({where}) AND (instr(id, :query) > 0 OR EXISTS (
            SELECT 1 FROM profiles WHERE owner=roster.id AND instr(profiles.id, :query) > 0
        ))
        ORDER BY id DESC LIMIT :limit OFFSET :offset
    """, args).fetchall()
    details = conn.execute(MEMBERS + " SELECT * FROM roster WHERE id=:selected", args).fetchone() if selected else None
    profiles = conn.execute("""
        SELECT p.id, (SELECT COUNT(*) FROM devices d WHERE d.profile=p.id) AS devices
        FROM profiles p WHERE p.owner=? ORDER BY p.id
    """, (selected,)).fetchall() if details else []
    return rows[:PAGE_SIZE], len(rows) > PAGE_SIZE, details, profiles


def keys(conn, now):
    return conn.execute("""
        SELECT k.rowid AS id,k.suffix,k.issuer,k.issued,k.redeemed_by,k.redeemed_at,
               COALESCE(t.days,0) AS days,t.deadline,
               CASE WHEN r.hash IS NOT NULL THEN 'Revoked'
                    WHEN k.redeemed_by IS NOT NULL THEN 'Redeemed'
                    WHEN t.deadline>0 AND t.deadline<=? THEN 'Expired'
                    ELSE 'Available' END AS status
        FROM redeem_keys k LEFT JOIN key_terms t ON t.hash=k.hash
        LEFT JOIN revoked_keys r ON r.hash=k.hash
        ORDER BY k.rowid DESC LIMIT 50
    """, (now,)).fetchall()


def activity(conn, limit):
    return conn.execute("""
        SELECT actor,action,target,created FROM admin_audit ORDER BY id DESC LIMIT ?
    """, (limit,)).fetchall()
