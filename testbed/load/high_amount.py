"""S3: eşik üstü tek transfer gönderir; transfer -> notification (#9) trace'te görünür hale gelir.

Bilinen trace id ile (W3C traceparent) gönderilir ki Tempo/Grafana'da doğrudan aranabilsin.
Yalnızca standart kütüphane kullanır.
"""
import json
import os
import secrets
import sys
import urllib.error
import urllib.request

import loadconfig


def main():
    try:
        amount = loadconfig.high_amount()
    except loadconfig.ConfigError as e:
        print(f"HATA: {e}", file=sys.stderr)
        return 2

    target = os.environ.get("LOAD_TARGET_URL", "http://channel-api:8080").rstrip("/")
    trace_id = secrets.token_hex(16)
    body = json.dumps({"customerId": "C1", "fromAccountId": "A1", "toAccountId": "A3",
                       "amount": float(amount)}).encode()
    request = urllib.request.Request(
        f"{target}/api/transfers", data=body, method="POST",
        headers={"Content-Type": "application/json",
                 "traceparent": f"00-{trace_id}-{secrets.token_hex(8)}-01"})
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            status, payload = response.status, response.read().decode()
    except urllib.error.HTTPError as e:
        status, payload = e.code, e.read().decode()
    except urllib.error.URLError as e:
        print(f"HATA: {target} adresine ulaşılamadı: {e.reason}", file=sys.stderr)
        return 1

    print(f"HTTP {status}: {payload}")
    print(f"trace id: {trace_id}")
    if status != 200:
        return 1
    if not json.loads(payload).get("highAmount"):
        print("HATA: transfer yüksek tutarlı olarak işaretlenmedi; transfer servisindeki eşiği kontrol edin",
              file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
