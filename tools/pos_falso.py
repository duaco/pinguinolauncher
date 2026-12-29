"""Un punto de venta de mentira para probar el widget de ventas: python3 tools/pos_falso.py [puerto]. Usuario y contraseña: demo."""
import datetime, json, sys, zoneinfo
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

HOURS = [0]*9 + [820, 1430, 2210, 2960, 3380, 2750, 2120, 2540, 3190, 3870, 2660, 940] + [0]*3

def day(date, now):
    today = date == now.date()
    k = 1.12 if today else 1.0
    return [(h, v*k) for h, v in enumerate(HOURS) if v and (not today or h <= max(now.hour, 10))]

def dashboard(p):
    now = datetime.datetime.now(zoneinfo.ZoneInfo("America/Mexico_City"))
    a, b = (datetime.date.fromisoformat(p[k]) for k in ("date_from", "date_to"))
    days = [a + datetime.timedelta(i) for i in range((b - a).days + 1)]
    by, hours = [], {}
    for d in days:
        l = day(d, now); by.append({"date": str(d), "total": sum(v for _, v in l) * (.8 + d.day % 5 / 10 if len(days) > 1 else 1), "orders": len(l) * 9, "weekday": d.weekday()})
        for h, v in l: hours[h] = hours.get(h, 0) + v
    t = sum(d["total"] for d in by); n = sum(d["orders"] for d in by)
    return {"kpis": {"total": t, "orders": n, "avgTicket": t / max(n, 1), "items": n * 4, "prev": None}, "byDay": by, "byHour": [{"hour": h, "total": v, "orders": 9} for h, v in sorted(hours.items())],
            "payments": [{"name": "Efectivo", "amount": t * .62, "is_cash": True, "count": 50}, {"name": "Tarjeta", "amount": t * .31, "count": 20}, {"name": "Transferencia", "amount": t * .07, "count": 4}],
            "topRevenue": [{"name": x, "revenue": t * r, "qty": q} for x, r, q in (("Chocolate surtido 1 kg", .11, 24), ("Paleta enchilada bolsa 40 pz", .08, 31), ("Gomita osito 5 kg", .06, 7), ("Mazapán caja 30 pz", .05, 19))],
            "expensesTotal": 640, "expensesCount": 2}

class H(BaseHTTPRequestHandler):
    def out(self, o, code=200, cookie=None):
        b = json.dumps(o).encode(); self.send_response(code); self.send_header("Content-Type", "application/json"); self.send_header("Content-Length", str(len(b)))
        if cookie: self.send_header("Set-Cookie", f"dlr_access={cookie}; Path=/; HttpOnly; SameSite=lax")
        self.end_headers(); self.wfile.write(b)
    def allowed(self): return "dlr_access=pase" in (self.headers.get("Cookie") or "") or self.out({"error": "Inicia sesión"}, 401)
    def do_GET(self):
        if self.allowed(): self.out({"ok": False, "issues": [{"title": "Caja abierta desde ayer", "detail": "POS/0042 sigue sin cerrar."}]})
    def do_POST(self):
        p = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        if self.path == "/api/auth/login":
            good = p["login"] == p["password"] == "demo"
            return self.out({"uid": 7, "session_id": "s", "refresh_token": "r", "user": {"name": "Demo"}} if good else {"error": "Credenciales inválidas"}, 200 if good else 401, "pase" if good else None)
        if self.path == "/api/auth/refresh":
            good = p["refresh_token"] == "r"
            return self.out({"ok": True, "session_id": "s2", "renewed": True} if good else {"ok": False, "reason": "credenciales"}, 200, "pase" if good else None)
        if not self.allowed(): return
        if self.path == "/api/asistente": return self.out({"success": True, "reply": "**Hoy** vas mejor que ayer.\n- Lo más vendido: chocolate surtido\n- Hora fuerte: 18:00"})
        self.out({"result": dashboard(p["params"])})
    def log_message(self, *a): pass

if __name__ == "__main__": ThreadingHTTPServer(("0.0.0.0", int(sys.argv[1]) if len(sys.argv) > 1 else 8098), H).serve_forever()
