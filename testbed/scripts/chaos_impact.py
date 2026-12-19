#!/usr/bin/env python3
"""G1 / S7: hata enjeksiyonu ile platformun etki tahminini gerçekte bozulan servislerle karşılaştırır.

Testbed'e özgüdür (servis portları, /admin/chaos ucu); ürün koduna girmez. Kök compose ile kalkmış
ortamda (proje adı depmap) çalışır. Yalnızca Python 3 standart kütüphanesi kullanılır.

Akış:
  1) chaos'tan önce GET /impact?service=X (KESIN / POTANSIYEL) ve GET /graph (X'in çağırdığı servisler)
  2) taban penceresi: enjeksiyondan önceki W sn, Tempo'dan servis başına trace ve hatalı trace sayısı
  3) X'e %100 hata enjekte edilir, chaos penceresi ölçülür
  4) chaos her durumda (hata, Ctrl+C dahil) kapatılır
  5) dönüş doğrulaması: sıfırlama cevabı 0/0, tüm servisler UP, hata oranı ve hacim tabana yakın

"Gözlenen etki": hata oranı en az E puan artar veya trace hacmi en az %H düşer. Eşikler çalıştırmadan
önce parametreyle verilir ve çıktıya yazılır.

Kullanım:
  python testbed/scripts/chaos_impact.py --service account --out docs/reports/chaos-account.md
"""
import argparse
import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import dataclass, field
from typing import Dict, Iterable, List, Optional, Set

OUT_OF_SCOPE = "model kapsamı dışı (aşağı akış)"
TARGET = "hedef (enjeksiyon)"

# Kök compose'daki host portları (testbed/docker-compose.services.yml); <AD>_HOST_PORT ile değiştirilebilir.
DEFAULT_PORTS = {
    "channel-api": 8081,
    "customer": 8082,
    "account": 8083,
    "transfer": 8084,
    "fraud": 8085,
    "notification": 8086,
    "ledger": 8087,
}


# --- saf mantık -------------------------------------------------------------------------------

@dataclass(frozen=True)
class Count:
    traces: int
    errors: int
    limited: bool = False

    @property
    def error_rate(self) -> float:
        return self.errors / self.traces if self.traces else 0.0


@dataclass(frozen=True)
class Thresholds:
    error_rise_points: float = 20.0
    volume_drop_percent: float = 50.0


@dataclass(frozen=True)
class Tolerance:
    error_points: float = 5.0
    min_volume_percent: float = 70.0


@dataclass(frozen=True)
class Observation:
    error_rise: bool
    volume_drop: bool
    invalid: bool
    error_delta_points: float
    volume_change_percent: Optional[float]

    @property
    def affected(self) -> bool:
        return not self.invalid and (self.error_rise or self.volume_drop)

    def label(self) -> str:
        if self.invalid:
            return "geçersiz"
        parts = []
        if self.error_rise:
            parts.append("hata artışı")
        if self.volume_drop:
            parts.append("trafik düşüşü")
        return " + ".join(parts) if parts else "yok"


def observe(base: Count, chaos: Count, th: Thresholds) -> Observation:
    delta = (chaos.error_rate - base.error_rate) * 100
    change = None
    if base.traces:
        change = (chaos.traces - base.traces) / base.traces * 100
    return Observation(
        error_rise=delta >= th.error_rise_points,
        volume_drop=change is not None and -change >= th.volume_drop_percent,
        invalid=base.limited or chaos.limited,
        error_delta_points=delta,
        volume_change_percent=change,
    )


def downstream_of(service: str, edges: Iterable[dict]) -> Set[str]:
    """Hedefin CALLS ile (geçişli) çağırdığı servisler. CONSUMES bir çağrı değildir."""
    calls: Dict[str, Set[str]] = {}
    for e in edges:
        if e.get("type") == "CALLS":
            calls.setdefault(e["source"], set()).add(e["target"])
    seen: Set[str] = set()
    stack = [service]
    while stack:
        for nxt in calls.get(stack.pop(), ()):
            if nxt not in seen:
                seen.add(nxt)
                stack.append(nxt)
    seen.discard(service)
    return seen


def predicted_classes(impact: dict) -> Dict[str, str]:
    return {i["service"]: i["class"] for i in impact.get("impacted", [])}


def outcome(predicted: Optional[str], obs: Observation, in_downstream: bool) -> str:
    if obs.invalid:
        return "geçersiz (sınır)"
    if obs.affected:
        if predicted:
            return "doğru"
        if obs.volume_drop and not obs.error_rise and in_downstream:
            return OUT_OF_SCOPE
        return "kaçırılan"
    return "gözlenmedi" if predicted else "doğru negatif"


@dataclass(frozen=True)
class Row:
    service: str
    predicted: Optional[str]
    downstream: bool
    base: Count
    chaos: Count
    observation: Observation
    outcome: str


def build_rows(target: str, services: List[str], predicted: Dict[str, str], downstream: Set[str],
               base: Dict[str, Count], chaos: Dict[str, Count], th: Thresholds) -> List[Row]:
    rows = []
    for s in services:
        obs = observe(base[s], chaos[s], th)
        result = TARGET if s == target else outcome(predicted.get(s), obs, s in downstream)
        rows.append(Row(s, predicted.get(s), s in downstream, base[s], chaos[s], obs, result))
    return rows


@dataclass(frozen=True)
class Summary:
    cls: str
    hits: int
    predicted: int
    observed: int


def summarize(rows: List[Row], cls: str) -> Summary:
    """Kesinlik = isabet / bu sınıfta tahmin; duyarlılık = isabet / gözlenen (kapsam dışı ve geçersiz hariç)."""
    scored = [r for r in rows if r.outcome not in (TARGET, OUT_OF_SCOPE) and not r.observation.invalid]
    predicted = [r for r in scored if r.predicted == cls]
    observed = [r for r in scored if r.observation.affected]
    hits = [r for r in predicted if r.observation.affected]
    return Summary(cls, len(hits), len(predicted), len(observed))


def format_ratio(n: int, d: int) -> str:
    return f"{n}/{d} (tanımsız)" if d == 0 else f"{n}/{d} (%{round(n / d * 100)})"


def recovered(base: Count, after: Count, tol: Tolerance) -> bool:
    if after.limited or base.limited:
        return False
    error_ok = abs(after.error_rate - base.error_rate) * 100 <= tol.error_points
    volume_ok = base.traces == 0 or after.traces >= base.traces * tol.min_volume_percent / 100
    return error_ok and volume_ok


def _pct(x: float) -> str:
    return f"%{x * 100:.1f}"


def render_markdown(target: str, rows: List[Row], th: Thresholds, limit: int, max_count: int) -> str:
    out = [
        f"### Etki karşılaştırması: `{target}` (%100 hata)",
        "",
        f"Eşikler (çalıştırmadan önce sabit): hata oranı artışı ≥ {th.error_rise_points:.1f} puan "
        f"veya trace hacmi düşüşü ≥ %{th.volume_drop_percent:.1f}.",
        f"Tempo arama limiti: {limit}; pencerelerde görülen en yüksek sonuç sayısı: {max_count}.",
        "",
        "| Servis | Tahmin | Taban trace | Taban hatalı | Taban hata oranı | Chaos trace | Chaos hatalı "
        "| Chaos hata oranı | Hata artışı (puan) | Hacim değişimi | Hedefin çağırdığı | Gözlenen | Sonuç |",
        "| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |",
    ]
    for r in rows:
        o = r.observation
        vol = "-" if o.volume_change_percent is None else f"{o.volume_change_percent:+.1f}%"
        out.append(
            f"| {r.service} | {r.predicted or '-'} | {r.base.traces} | {r.base.errors} | {_pct(r.base.error_rate)} "
            f"| {r.chaos.traces} | {r.chaos.errors} | {_pct(r.chaos.error_rate)} | {o.error_delta_points:+.1f} "
            f"| {vol} | {'evet' if r.downstream else 'hayır'} | {o.label()} | {r.outcome} |"
        )
    out += ["", "| Sınıf | Kesinlik (isabet / tahmin) | Duyarlılık (isabet / gözlenen) |", "| --- | --- | --- |"]
    for cls in ("KESIN", "POTANSIYEL"):
        s = summarize(rows, cls)
        out.append(f"| {cls} | {format_ratio(s.hits, s.predicted)} | {format_ratio(s.hits, s.observed)} |")
    return "\n".join(out) + "\n"


# --- ortamla konuşan kısım --------------------------------------------------------------------

def http_json(method: str, url: str, body: Optional[dict] = None, timeout: float = 30) -> dict:
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(url, data=data, method=method, headers={"Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return json.loads(resp.read().decode() or "{}")


def port_of(service: str) -> int:
    env = service.upper().replace("-", "_") + "_HOST_PORT"
    return int(os.environ.get(env, DEFAULT_PORTS[service]))


def set_chaos(service: str, error_rate: int) -> dict:
    return http_json("POST", f"http://localhost:{port_of(service)}/admin/chaos",
                     {"latencyMs": 0, "errorRatePercent": error_rate})


@dataclass
class Tempo:
    url: str
    limit: int
    max_seen: int = field(default=0)

    def _search(self, q: str, start: int, end: int) -> int:
        params = urllib.parse.urlencode({"q": q, "start": start, "end": end, "limit": self.limit, "spss": 1})
        n = len(http_json("GET", f"{self.url}/api/search?{params}").get("traces") or [])
        self.max_seen = max(self.max_seen, n)
        return n

    def count(self, service: str, start: int, end: int) -> Count:
        # Healthcheck trace'leri chaos'tan muaf; toplamda kalırsa hata oranını seyreltir.
        total = self._search(f'{{resource.service.name="{service}" && name !~ ".*actuator.*"}}', start, end)
        errors = self._search(f'{{resource.service.name="{service}" && status=error}}', start, end)
        return Count(total, errors, limited=total >= self.limit or errors >= self.limit)

    def window(self, services: List[str], start: int, end: int) -> Dict[str, Count]:
        return {s: self.count(s, start, end) for s in services}


def wait_until(ts: float) -> None:
    remaining = ts - time.time()
    if remaining > 0:
        time.sleep(remaining)


def health_up(service: str) -> bool:
    try:
        return http_json("GET", f"http://localhost:{port_of(service)}/actuator/health", timeout=10).get("status") == "UP"
    except (urllib.error.URLError, OSError, ValueError):
        return False


def iso(ts: float) -> str:
    return time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(ts))


def main(argv: Optional[List[str]] = None) -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--service", required=True, choices=sorted(DEFAULT_PORTS))
    p.add_argument("--api", default=os.environ.get("API_URL", "http://localhost:8088/api/v1"))
    p.add_argument("--tempo", default=os.environ.get("TEMPO_URL", "http://localhost:3200"))
    p.add_argument("--window", type=int, default=60, help="ölçüm penceresi (sn)")
    p.add_argument("--settle", type=int, default=10, help="durum değişince pencereye kadar bekleme (sn)")
    p.add_argument("--lag", type=int, default=15, help="Tempo'ya span ulaşma payı (sn)")
    p.add_argument("--limit", type=int, default=5000, help="Tempo arama limiti")
    p.add_argument("--error-rise", type=float, default=20.0, help="E: hata oranı artışı eşiği (puan)")
    p.add_argument("--volume-drop", type=float, default=50.0, help="H: hacim düşüşü eşiği (%%)")
    p.add_argument("--recovery-error", type=float, default=5.0, help="dönüş: hata oranı tabanın kaç puan içinde")
    p.add_argument("--recovery-volume", type=float, default=70.0, help="dönüş: hacim tabanın en az yüzde kaçı")
    p.add_argument("--out", help="markdown çıktının yazılacağı dosya")
    a = p.parse_args(argv)
    # Windows konsolu (cp1254) bazı işaretleri basamaz; çıktı her yerde UTF-8 olsun.
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")

    th = Thresholds(a.error_rise, a.volume_drop)
    tol = Tolerance(a.recovery_error, a.recovery_volume)
    tempo = Tempo(a.tempo, a.limit)
    target = a.service

    impact = http_json("GET", f"{a.api}/impact?service={urllib.parse.quote(target)}")
    graph = http_json("GET", f"{a.api}/graph")
    services = sorted(n["id"] for n in graph["nodes"] if not n.get("external") and n["id"] in DEFAULT_PORTS)
    predicted = predicted_classes(impact)
    downstream = downstream_of(target, graph["edges"])
    print(f"Tahmin ({target}): {predicted or 'boş'}; hedefin çağırdığı: {sorted(downstream) or 'yok'}")

    # Chaos ucu demo profili dışında 404 döner; o durumda ölçüm anlamsız.
    try:
        set_chaos(target, 0)
    except urllib.error.HTTPError as e:
        print(f"[HATA] {target} chaos ucu kullanılamıyor (HTTP {e.code}); demo profili açık mı?")
        return 1

    t0 = time.time()
    base_win = (int(t0) - a.lag - a.window, int(t0) - a.lag)
    base = tempo.window(services, *base_win)

    reset_snapshot = None
    try:
        print(f"{iso(time.time())} {target}: errorRatePercent=100")
        set_chaos(target, 100)
        t_inj = time.time()
        chaos_win = (int(t_inj) + a.settle, int(t_inj) + a.settle + a.window)
        wait_until(chaos_win[1] + a.lag)
        chaos = tempo.window(services, *chaos_win)
    finally:
        reset_snapshot = set_chaos(target, 0)
        t_reset = time.time()
        print(f"{iso(t_reset)} {target}: chaos kapatıldı -> {reset_snapshot}")

    rows = build_rows(target, services, predicted, downstream, base, chaos, th)

    rec_win = (int(t_reset) + a.settle, int(t_reset) + a.settle + a.window)
    wait_until(rec_win[1] + a.lag)
    after = tempo.window(services, *rec_win)
    health = {s: health_up(s) for s in services}
    reset_ok = reset_snapshot.get("latencyMs") == 0 and reset_snapshot.get("errorRatePercent") == 0

    md = [
        f"Çalıştırma: {iso(t0)}; taban {iso(base_win[0])}–{iso(base_win[1])}, "
        f"chaos {iso(chaos_win[0])}–{iso(chaos_win[1])}, dönüş {iso(rec_win[0])}–{iso(rec_win[1])}.",
        "",
        render_markdown(target, rows, th, a.limit, tempo.max_seen),
        f"### Dönüş doğrulaması: `{target}`",
        "",
        f"Tolerans: hata oranı tabanın {tol.error_points:.1f} puan içinde, hacim tabanın en az "
        f"%{tol.min_volume_percent:.1f}'i. Sıfırlama cevabı: `{json.dumps(reset_snapshot)}` "
        f"({'OK' if reset_ok else 'HATA'}).",
        "",
        "| Servis | Taban trace | Taban hata oranı | Dönüş trace | Dönüş hatalı | Dönüş hata oranı | Health | Sonuç |",
        "| --- | --- | --- | --- | --- | --- | --- | --- |",
    ]
    all_ok = reset_ok
    for s in services:
        ok = recovered(base[s], after[s], tol) and health[s]
        all_ok = all_ok and ok
        md.append(f"| {s} | {base[s].traces} | {_pct(base[s].error_rate)} | {after[s].traces} | {after[s].errors} "
                  f"| {_pct(after[s].error_rate)} | {'UP' if health[s] else 'DOWN'} | {'OK' if ok else 'HATA'} |")
    md.append("")
    md.append(f"Ortam eski hâline döndü mü: {'evet' if all_ok else 'HAYIR'}.")
    text = "\n".join(md) + "\n"
    if a.out:
        os.makedirs(os.path.dirname(os.path.abspath(a.out)), exist_ok=True)
        with open(a.out, "w", encoding="utf-8", newline="\n") as f:
            f.write(text)
        print(f"Yazıldı: {a.out}")
    print(text)
    return 0 if all_ok else 1


if __name__ == "__main__":
    sys.exit(main())
