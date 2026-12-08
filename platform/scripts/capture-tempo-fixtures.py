"""TraceAdapter testleri için Tempo'dan gerçek fixture kaydeder (C3).

TraceAdapter ile aynı arama sorgusunu kullanır, dönen trace'leri tek tek çeker ve yanıtları
olduğu gibi yazar:
  <out>/search.json           Tempo arama yanıtı (yalnızca kaydedilen trace'ler)
  <out>/traces/<traceId>.json  /api/v2/traces/<traceId> yanıtı

Kullanım (testbed ayakta, kayıt yükten sonra yapılır; bkz. src/test/resources/tempo/README.md):
  python platform/scripts/capture-tempo-fixtures.py --out platform/src/test/resources/tempo/load --limit 30
Yalnızca standart kütüphane kullanır.
"""
import argparse
import json
import os
import sys
import time
import urllib.parse
import urllib.request

# TraceAdapter.SEARCH_QUERY ile aynı olmalı: servisler arası span'i olmayan trace'leri (health) eler.
SEARCH_QUERY = "{ kind = client || kind = producer || kind = consumer }"


def get_json(url):
    with urllib.request.urlopen(url, timeout=30) as response:
        return json.loads(response.read().decode("utf-8"))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--tempo", default=os.environ.get("TEMPO_URL", "http://localhost:3200"))
    parser.add_argument("--out", required=True)
    parser.add_argument("--limit", type=int, default=30)
    parser.add_argument("--window-seconds", type=int, default=300)
    # Son span'lerin Tempo'ya ulaşması için pencere sonu biraz geriden alınır; yarım trace kaydedilmez.
    parser.add_argument("--settle-seconds", type=int, default=20)
    args = parser.parse_args()

    end = int(time.time()) - args.settle_seconds
    start = end - args.window_seconds
    query = urllib.parse.urlencode({"q": SEARCH_QUERY, "start": start, "end": end, "limit": args.limit})
    search = get_json(f"{args.tempo.rstrip('/')}/api/search?{query}")
    traces = search.get("traces", [])
    if not traces:
        print("HATA: pencerede trace yok", file=sys.stderr)
        return 1

    os.makedirs(os.path.join(args.out, "traces"), exist_ok=True)
    for t in traces:
        trace_id = t["traceID"]
        body = get_json(f"{args.tempo.rstrip('/')}/api/v2/traces/{trace_id}")
        with open(os.path.join(args.out, "traces", f"{trace_id}.json"), "w", encoding="utf-8", newline="\n") as f:
            json.dump(body, f, ensure_ascii=False, separators=(",", ":"))
            f.write("\n")
    with open(os.path.join(args.out, "search.json"), "w", encoding="utf-8", newline="\n") as f:
        json.dump(search, f, ensure_ascii=False, indent=1)
        f.write("\n")
    roots = {}
    for t in traces:
        roots[t.get("rootTraceName", "?")] = roots.get(t.get("rootTraceName", "?"), 0) + 1
    print(f"{len(traces)} trace kaydedildi ({start}..{end}): {roots}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
