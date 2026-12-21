#!/usr/bin/env python3
"""G2: platformun bulduğu bağımlılıkları ground truth ile karşılaştırır (precision / recall).

Testbed'e özgüdür (ground truth, S3 komutu, beklenen sayılar); ürün koduna girmez. Kök compose ile kalkmış
ortamda (proje adı depmap) çalışır. Yalnızca Python 3 standart kütüphanesi kullanılır.

Bulunan kaynaklar Neo4j'deki temel kenarlardan okunur (CALLS, PUBLISHES, CONSUMES). REST API Kafka ilişkisini
tek bir DEPENDS_ON kenarında birleştirir; PUBLISHES ve CONSUMES kaynakları orada ayrı görünmez.
API yalnızca çapraz kontrol için okunur: ingest sayıları, DEPENDS_ON kenarları, güven, callCount, p95.

Akış:
  1) Ölçüm 1: README'deki sıfırlama ve ilk tur sonrası. #9 yalnızca STATIC beklenir.
  2) S3: `docker compose run --rm high-amount-transfer`, ardından POST /ingest/refresh ve turun bitmesi.
  3) Ölçüm 2: #9 TRACE + STATIC beklenir; diğer beklentiler aynıdır.

Kullanım (ortam önce README'deki yöntemle sıfırlanmış olmalı):
  python testbed/scripts/e2e_verify.py --out docs/reports/g2-dogrulama.md
Neo4j parolası NEO4J_PASSWORD ortam değişkeninden, yoksa kökteki .env dosyasından okunur.
"""
import argparse
import base64
import json
import os
import re
import subprocess
import sys
import time
import urllib.error
import urllib.request
from dataclasses import dataclass, field
from datetime import datetime, timezone
from typing import Dict, FrozenSet, List, Optional, Sequence, Set, Tuple

REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))

PHASE_CLEAN = "temiz"
PHASE_S3 = "s3"
PHASE_TITLES = {
    PHASE_CLEAN: "Ölçüm 1: temiz ortam (sıfırlama ve ilk tur sonrası)",
    PHASE_S3: "Ölçüm 2: yüksek tutarlı transfer (S3) ve Yenile sonrası",
}

# S3'ün gizli bağımlılığı (Test Ortamı Tasarımı bölüm 2 ve 3): yüksek tutarlı transferden sonra TRACE kazanır.
S3_RELATION_ID = 9
# Hafta 3 kontrolündeki graf sayıları: servis, temel kenar, DEPENDS_ON (docs/reports/hafta3-kontrol.md).
EXPECTED_COUNTS = (8, 14, 12)
COUNT_KEYS = ("services", "edges", "dependsOn")

Ratio = Tuple[int, int]


# --- saf mantık -------------------------------------------------------------------------------

@dataclass(frozen=True)
class Relation:
    id: int
    type: str
    frm: str          # CALLS için çağıran, Kafka için yayınlayan veya dinleyen servis
    to: str           # CALLS için çağrılan servis, Kafka için topic
    expected: FrozenSet[str]
    external: bool = False

    @property
    def key(self) -> Tuple[str, str, str]:
        return (self.type, self.frm, self.to)

    def label(self) -> str:
        if self.type == "CALLS":
            return f"`{self.frm}` → `{self.to}`"
        return f"`{self.frm}` {self.type} `{self.to}`"


@dataclass(frozen=True)
class FoundEdge:
    type: str
    frm: str
    to: str
    sources: FrozenSet[str]

    @property
    def key(self) -> Tuple[str, str, str]:
        return (self.type, self.frm, self.to)


@dataclass(frozen=True)
class RowResult:
    relation: Relation
    expected: FrozenSet[str]
    found: Optional[FrozenSet[str]]

    @property
    def missing(self) -> Set[str]:
        return set(self.expected - (self.found or frozenset()))

    @property
    def extra(self) -> Set[str]:
        return set((self.found or frozenset()) - self.expected)

    @property
    def status(self) -> str:
        if self.found is None:
            return "bulunamadı"
        if self.missing and self.extra:
            return "eksik ve fazla kaynak"
        if self.missing:
            return "eksik kaynak"
        if self.extra:
            return "fazla kaynak"
        return "tam"


@dataclass(frozen=True)
class Comparison:
    rows: List[RowResult]
    extra_edges: List[FoundEdge]


@dataclass(frozen=True)
class Metrics:
    edge_precision: Ratio
    edge_recall: Ratio
    source_precision: Ratio
    source_recall: Ratio
    trace_success: Ratio


_ITEM = re.compile(r"^\s*-\s*\{(.*)\}\s*$")


def _parse_flow_map(body: str) -> Dict[str, str]:
    """`id: 1, from: a, expectedSources: [TRACE, STATIC]` biçimindeki tek satırlık YAML eşlemesi."""
    out: Dict[str, str] = {}
    for m in re.finditer(r"(\w+)\s*:\s*(\[[^\]]*\]|[^,]+)", body):
        out[m.group(1)] = m.group(2).strip()
    return out


def parse_relations(text: str) -> List[Relation]:
    """ground-truth.yaml içindeki `relations:` bölümü (PyYAML yok; dosya tek satırlık kayıtlar kullanır)."""
    relations: List[Relation] = []
    in_section = False
    for line in text.splitlines():
        if re.match(r"^\S", line):
            in_section = line.startswith("relations:")
            continue
        m = _ITEM.match(line) if in_section else None
        if not m:
            continue
        f = _parse_flow_map(m.group(1))
        sources = frozenset(s.strip() for s in f["expectedSources"].strip("[]").split(",") if s.strip())
        if f["type"] == "CALLS":
            frm, to = f["from"], f["to"]
        else:
            frm, to = f["service"], f["topic"]
        relations.append(Relation(int(f["id"]), f["type"], frm, to, sources, f.get("external") == "true"))
    return relations


def expectations(relations: Sequence[Relation], phase: str) -> Dict[int, FrozenSet[str]]:
    exp = {r.id: r.expected for r in relations}
    if phase == PHASE_S3:
        exp[S3_RELATION_ID] = exp[S3_RELATION_ID] | {"TRACE"}
    return exp


def compare(relations: Sequence[Relation], expected: Dict[int, FrozenSet[str]],
            found: Sequence[FoundEdge]) -> Comparison:
    by_key = {e.key: e for e in found}
    rows = []
    for r in relations:
        edge = by_key.get(r.key)
        rows.append(RowResult(r, expected[r.id], edge.sources if edge else None))
    known = {r.key for r in relations}
    extra = sorted((e for e in found if e.key not in known), key=lambda e: e.key)
    return Comparison(rows, extra)


def metrics(relations: Sequence[Relation], c: Comparison) -> Metrics:
    matched = [r for r in c.rows if r.found is not None]
    found_edges = len(matched) + len(c.extra_edges)
    correct_pairs = sum(len(r.expected & r.found) for r in matched)
    found_pairs = sum(len(r.found) for r in matched) + sum(len(e.sources) for e in c.extra_edges)
    expected_pairs = sum(len(r.expected) for r in c.rows)
    # Başarı ölçüsü (Test Ortamı bölüm 2): ground truth'ta TRACE bekleyen ilişkilerin hepsi trace'ten bulunur.
    gt = {r.id: r.expected for r in relations}
    traced = [r for r in c.rows if "TRACE" in gt[r.relation.id]]
    traced_found = sum(1 for r in traced if r.found is not None and "TRACE" in r.found)
    return Metrics(
        edge_precision=(len(matched), found_edges),
        edge_recall=(len(matched), len(c.rows)),
        source_precision=(correct_pairs, found_pairs),
        source_recall=(correct_pairs, expected_pairs),
        trace_success=(traced_found, len(traced)),
    )


def format_ratio(r: Ratio) -> str:
    n, d = r
    return f"{n}/{d} (tanımsız)" if d == 0 else f"{n}/{d} ({n / d:.2f})".replace(".", ",")


def check_counts(counts: Dict[str, int], expected: Tuple[int, int, int]) -> List[str]:
    return [f"{k}: beklenen {want}, bulunan {counts.get(k)}"
            for k, want in zip(COUNT_KEYS, expected) if counts.get(k) != want]


def few_samples(call_count: Optional[int], min_samples: int) -> bool:
    return call_count is not None and call_count < min_samples


def unreset_warning(clean: Comparison) -> bool:
    """Temiz ölçümde gizli bağımlılık TRACE taşıyorsa ortam sıfırlanmamıştır."""
    row = next(r for r in clean.rows if r.relation.id == S3_RELATION_ID)
    return row.found is not None and "TRACE" in row.found


def _sources(s: Optional[FrozenSet[str]]) -> str:
    order = ("TRACE", "STATIC", "MANUAL")
    return "-" if not s else " + ".join(x for x in order if x in s) + "".join(
        f" + {x}" for x in sorted(s) if x not in order)


def _set(s: Set[str]) -> str:
    return ", ".join(sorted(s)) or "-"


def _num(x) -> str:
    if x is None:
        return "-"
    return f"{x:.1f}".replace(".", ",") if isinstance(x, float) else str(x)


PhaseResult = Tuple[str, Dict[int, FrozenSet[str]], Comparison, Dict[Tuple[str, str], dict], List[str]]


def render_markdown(relations: Sequence[Relation], phases: Sequence[PhaseResult], min_samples: int,
                    warnings: Sequence[str]) -> str:
    out = ["## Uçtan uca doğrulama: ground truth karşılaştırması (G2)", ""]
    if warnings:
        out += ["**Uyarılar:**", ""] + [f"- {w}" for w in warnings] + [""]

    exps = {p[0]: p[1] for p in phases}
    out += ["### Beklentiler (ölçümden önce sabit)", "",
            "Kaynak: `config/ground-truth.yaml` (Test Ortamı Tasarımı bölüm 2). Ölçüm 2'de yalnızca #9 değişir: "
            "S3'teki yüksek tutarlı transfer bu yolu bir kez çağırır, TRACE eklenmesi beklenir.", "",
            "| # | İlişki | Tip | Ölçüm 1 beklentisi | Ölçüm 2 beklentisi |", "| --- | --- | --- | --- | --- |"]
    for r in relations:
        e1 = exps.get(PHASE_CLEAN, {}).get(r.id)
        e2 = exps.get(PHASE_S3, {}).get(r.id)
        out.append(f"| {r.id} | {r.label()} | {r.type}{' (dış)' if r.external else ''} "
                   f"| {_sources(e1)} | {_sources(e2) if e2 is not None else 'ölçülmedi'} |")
    for phase in (PHASE_CLEAN, PHASE_S3):
        if phase in exps:
            pairs = sum(len(v) for v in exps[phase].values())
            out.append("")
            out.append(f"{PHASE_TITLES[phase].split(':')[0]}: {len(relations)} ilişki, {pairs} (ilişki, kaynak) çifti.")
    out.append("")

    for phase, _, comp, calls, count_problems in phases:
        m = metrics(relations, comp)
        out += [f"### {PHASE_TITLES[phase]}", "",
                f"p95 yalnızca CALLS kenarlarında; `callCount` < {min_samples} ise \"az örnek\" işaretlenir "
                f"(eşik ölçümden önce sabit).", "",
                "| # | İlişki | Beklenen | Bulunan | Eksik | Fazla | Durum | callCount | p95 (ms) | Güven | Sınıf |",
                "| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |"]
        for row in comp.rows:
            r = row.relation
            d = calls.get((r.frm, r.to), {}) if r.type == "CALLS" else {}
            cc = d.get("callCount")
            p95 = _num(d.get("p95Ms"))
            if d.get("p95Ms") is not None and few_samples(cc, min_samples):
                p95 += f" (az örnek: {cc} < {min_samples})"
            out.append(f"| {r.id} | {r.label()} | {_sources(row.expected)} | {_sources(row.found)} "
                       f"| {_set(row.missing)} | {_set(row.extra)} | {row.status} | {_num(cc)} | {p95} "
                       f"| {_num(d.get('confidence'))} | {d.get('class', '-')} |")
        out.append("")
        if comp.extra_edges:
            out += ["Ground truth dışında bulunan kenarlar:", ""]
            out += [f"- `{e.frm}` {e.type} `{e.to}` ({_sources(e.sources)})" for e in comp.extra_edges]
        else:
            out.append("Ground truth dışında bulunan kenar yok.")
        out += ["", "| Ölçü | Değer |", "| --- | --- |",
                f"| Kenar precision (eşleşen / bulunan) | {format_ratio(m.edge_precision)} |",
                f"| Kenar recall (eşleşen / beklenen) | {format_ratio(m.edge_recall)} |",
                f"| Kaynak precision (doğru çift / bulunan çift) | {format_ratio(m.source_precision)} |",
                f"| Kaynak recall (doğru çift / beklenen çift) | {format_ratio(m.source_recall)} |",
                f"| Başarı ölçüsü: TRACE bekleyen ilişkilerden trace'ten bulunan | {format_ratio(m.trace_success)} |",
                ""]
        if count_problems:
            out += ["Sayı tutarlılığı (8 servis, 14 kenar, 12 bağımlılık): **tutmadı**", ""]
            out += [f"- {p}" for p in count_problems] + [""]
        else:
            out += ["Sayı tutarlılığı (8 servis, 14 kenar, 12 bağımlılık): tuttu.", ""]
    return "\n".join(out).rstrip() + "\n"


# --- ortamla konuşan kısım --------------------------------------------------------------------

def http_json(method: str, url: str, body: Optional[dict] = None, headers: Optional[dict] = None,
              timeout: float = 30) -> dict:
    data = json.dumps(body).encode() if body is not None else None
    h = {"Content-Type": "application/json", "Accept": "application/json"}
    h.update(headers or {})
    req = urllib.request.Request(url, data=data, method=method, headers=h)
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return json.loads(resp.read().decode() or "{}")


def neo4j_password() -> str:
    pw = os.environ.get("NEO4J_PASSWORD")
    if pw:
        return pw
    env_file = os.path.join(REPO_ROOT, ".env")
    if os.path.exists(env_file):
        with open(env_file, encoding="utf-8-sig") as f:
            for line in f:
                if line.startswith("NEO4J_PASSWORD="):
                    return line.split("=", 1)[1].strip().strip('"').strip("'")
    raise SystemExit("NEO4J_PASSWORD bulunamadı (ortam değişkeni veya kökteki .env)")


BASE_EDGES = """
MATCH (a:Service)-[r:CALLS|PUBLISHES|CONSUMES]->(b)
RETURN type(r) AS type, a.name AS frm, CASE WHEN b:Topic THEN b.key ELSE b.name END AS to, r.sources AS sources
"""


def topic_name(key: str) -> str:
    # Topic anahtarı `kafka:<ad>` biçimindedir (StaticAdapter, Mimari bölüm 4); ground truth yalnızca adı yazar.
    return key.split(":", 1)[1] if key.startswith("kafka:") else key


def read_base_edges(neo4j_url: str, user: str, password: str) -> List[FoundEdge]:
    token = base64.b64encode(f"{user}:{password}".encode()).decode()
    res = http_json("POST", f"{neo4j_url}/db/neo4j/tx/commit", {"statements": [{"statement": BASE_EDGES}]},
                    headers={"Authorization": f"Basic {token}"})
    if res.get("errors"):
        raise SystemExit(f"Neo4j sorgusu başarısız: {res['errors'][0].get('message')}")
    edges = []
    for item in res["results"][0]["data"]:
        typ, frm, to, sources = item["row"]
        to = topic_name(to) if typ != "CALLS" else to
        edges.append(FoundEdge(typ, frm, to, frozenset(sources or [])))
    return edges


def ingest_status(api: str) -> dict:
    return http_json("GET", f"{api}/ingest/status")


def wait_idle(api: str, timeout: float, after: Optional[str] = None) -> dict:
    """Tur bitene kadar bekler; `after` verilirse lastRunAt bu değerden farklı olmalıdır."""
    deadline = time.time() + timeout
    while True:
        st = ingest_status(api)
        done = st.get("state") != "RUNNING" and st.get("lastRunAt") and st.get("lastRunAt") != after
        if done and st.get("graphReady"):
            return st
        if time.time() > deadline:
            raise SystemExit(f"Toplama turu {timeout:.0f} sn içinde bitmedi: {st.get('state')}")
        time.sleep(5)


def refresh(api: str, timeout: float) -> dict:
    before = ingest_status(api).get("lastRunAt")
    deadline = time.time() + timeout
    while True:
        try:
            http_json("POST", f"{api}/ingest/refresh")
            break
        except urllib.error.HTTPError as e:
            if e.code != 409 or time.time() > deadline:
                raise
            time.sleep(5)  # tur zaten çalışıyor; bitince yeniden tetiklenir
    return wait_idle(api, timeout, after=before)


def graph_calls(api: str) -> Tuple[Dict[Tuple[str, str], dict], int]:
    g = http_json("GET", f"{api}/graph")
    calls = {(e["source"], e["target"]): e for e in g["edges"] if e["type"] == "CALLS"}
    return calls, len(g["edges"])


def status_warnings(st: dict, label: str) -> List[str]:
    w = [f"{label}: kaynak {k} durumu {v}" for k, v in (st.get("sources") or {}).items() if v != "OK"]
    w += [f"{label}: platform uyarısı: {x}" for x in st.get("warnings") or []]
    return w


def measure(api: str, neo4j_url: str, user: str, password: str, relations: List[Relation], phase: str,
            st: dict) -> PhaseResult:
    exp = expectations(relations, phase)
    comp = compare(relations, exp, read_base_edges(neo4j_url, user, password))
    calls, depends_on_edges = graph_calls(api)
    problems = check_counts(st.get("counts") or {}, EXPECTED_COUNTS)
    if depends_on_edges != EXPECTED_COUNTS[2]:
        problems.append(f"/graph kenar sayısı: beklenen {EXPECTED_COUNTS[2]}, bulunan {depends_on_edges}")
    return phase, exp, comp, calls, problems


def iso_now() -> str:
    return datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def main(argv: Optional[List[str]] = None) -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--api", default=os.environ.get("API_URL", "http://localhost:8088/api/v1"))
    p.add_argument("--neo4j", default=os.environ.get(
        "NEO4J_HTTP_URL", f"http://localhost:{os.environ.get('NEO4J_HTTP_HOST_PORT', '7474')}"))
    p.add_argument("--neo4j-user", default=os.environ.get("NEO4J_USER", "neo4j"))
    p.add_argument("--ground-truth", default=os.path.join(REPO_ROOT, "config", "ground-truth.yaml"))
    p.add_argument("--min-samples", type=int, default=20,
                   help="p95'in anlamlı sayıldığı en az callCount (varsayılan 20)")
    p.add_argument("--skip-s3", action="store_true", help="yalnızca ölçüm 1")
    p.add_argument("--settle-seconds", type=float, default=15,
                   help="S3 transferinden sonra Tempo'nun trace'i yazması için bekleme")
    p.add_argument("--timeout", type=float, default=600, help="bir toplama turu için en uzun bekleme (sn)")
    p.add_argument("--out", help="markdown çıktısının yazılacağı dosya (yoksa yalnızca stdout)")
    a = p.parse_args(argv)
    sys.stderr.reconfigure(encoding="utf-8")

    with open(a.ground_truth, encoding="utf-8") as f:
        relations = parse_relations(f.read())
    if len(relations) != 14:
        print(f"uyarı: ground truth'ta {len(relations)} ilişki var (14 bekleniyordu)", file=sys.stderr)
    password = neo4j_password()
    warnings: List[str] = []
    phases: List[PhaseResult] = []

    st = wait_idle(a.api, a.timeout)
    started = iso_now()
    print(f"ölçüm 1: tur {st.get('lastRunAt')}", file=sys.stderr)
    warnings += status_warnings(st, "Ölçüm 1")
    phases.append(measure(a.api, a.neo4j, a.neo4j_user, password, relations, PHASE_CLEAN, st))
    if unreset_warning(phases[0][2]):
        warnings.append("Ölçüm 1'de #9 TRACE taşıyor: ortam sıfırlanmamış. \"#9 yalnızca STATIC\" beklentisi bu "
                        "çalıştırmada doğrulanamaz; README'deki sıfırlamayla yeniden çalıştırın.")

    if not a.skip_s3:
        print("S3: yüksek tutarlı transfer gönderiliyor", file=sys.stderr)
        run = subprocess.run(["docker", "compose", "run", "--rm", "high-amount-transfer"], cwd=REPO_ROOT,
                             capture_output=True, text=True, encoding="utf-8", errors="replace")
        if run.returncode != 0:
            print(run.stdout[-2000:], run.stderr[-2000:], file=sys.stderr)
            raise SystemExit(f"high-amount-transfer başarısız (çıkış kodu {run.returncode})")
        time.sleep(a.settle_seconds)
        print("S3: Yenile (POST /ingest/refresh), tur bekleniyor", file=sys.stderr)
        st = refresh(a.api, a.timeout)
        print(f"ölçüm 2: tur {st.get('lastRunAt')}", file=sys.stderr)
        warnings += status_warnings(st, "Ölçüm 2")
        phases.append(measure(a.api, a.neo4j, a.neo4j_user, password, relations, PHASE_S3, st))

    md = render_markdown(relations, phases, a.min_samples, warnings)
    md = md.replace("\n", f"\n\nÇalıştırma: {started} (UTC), API `{a.api}`.\n", 1)
    if a.out:
        with open(a.out, "w", encoding="utf-8", newline="\n") as f:
            f.write(md)
    # Windows'ta yönlendirilmiş stdout yerel kod sayfasıyla açılır; tablodaki → karakteri için UTF-8.
    sys.stdout.reconfigure(encoding="utf-8")
    print(md)

    ok = not warnings and all(not p[4] and all(r.status == "tam" for r in p[2].rows) and not p[2].extra_edges
                              for p in phases)
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
