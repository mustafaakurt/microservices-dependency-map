"""Test ortamı için sürekli yük (B6). Tüm trafik channel-api üzerinden girer.

Senaryo -> üretilen ground truth kenarları:
  transfer          #3, #5, #6, #4, #7, #10-#13
  bakiye sorgusu    #2, #7
  müşteri sorgusu   #1, #8
#9 (yüksek tutar bildirimi) bilerek üretilmez; bkz. loadconfig.load_config.
"""
from locust import HttpUser, constant_throughput, events, task

import loadconfig

# Ayar hatası Locust başlamadan yakalanır; yanlış ayarla yük üretip #9'u kirletmektense hiç başlamamak doğrudur.
CONFIG = loadconfig.load_config()


@events.init.add_listener
def _log_config(environment, **_kwargs):
    print(f"Yük ayarı: tutar {CONFIG['min_amount']}-{CONFIG['max_amount']} TL "
          f"(eşik {CONFIG['threshold']}), kullanıcı başına {CONFIG['throughput_per_user']} istek/sn")


class ChannelUser(HttpUser):
    wait_time = constant_throughput(CONFIG["throughput_per_user"])

    def on_start(self):
        self.rng = loadconfig.new_rng()

    @task(2)
    def transfer(self):
        self.client.post("/api/transfers", json=loadconfig.transfer_request(self.rng, CONFIG),
                         name="POST /api/transfers")

    @task(1)
    def balance(self):
        account_id = self.rng.choice(loadconfig.ACCOUNT_IDS)
        self.client.get(f"/api/accounts/{account_id}/balance", name="GET /api/accounts/{id}/balance")

    @task(1)
    def customer(self):
        customer_id = self.rng.choice(loadconfig.CUSTOMER_IDS)
        self.client.get(f"/api/customers/{customer_id}", name="GET /api/customers/{id}")
