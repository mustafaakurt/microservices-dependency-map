"""loadconfig birim testleri. Locust imajı içinde çalışır (ek paket yok):
  docker compose -f testbed/docker-compose.load.yml run --rm --entrypoint python load-generator \
      -m unittest discover -s /mnt/locust -v
"""
import random
import unittest
from decimal import Decimal

import loadconfig
from loadconfig import ConfigError, load_config


class LoadConfigTest(unittest.TestCase):

    def test_defaults_stay_below_threshold(self):
        config = load_config({})
        self.assertEqual(config["threshold"], Decimal("50000"))
        self.assertLessEqual(config["max_amount"], config["threshold"])
        self.assertEqual(config["throughput_per_user"], 1.0)

    def test_max_amount_above_threshold_is_rejected(self):
        with self.assertRaises(ConfigError):
            load_config({"LOAD_MAX_AMOUNT": "50000.01"})

    def test_max_amount_equal_to_threshold_is_allowed(self):
        # transfer servisi "üzeri" kuralını uygular: eşiğe eşit tutar bildirim üretmez.
        self.assertEqual(load_config({"LOAD_MAX_AMOUNT": "50000"})["max_amount"], Decimal("50000"))

    def test_threshold_follows_environment(self):
        with self.assertRaises(ConfigError):
            load_config({"LOAD_NOTIFICATION_THRESHOLD": "1000", "LOAD_MAX_AMOUNT": "5000"})

    def test_invalid_values_are_rejected(self):
        for env in ({"LOAD_MIN_AMOUNT": "0"}, {"LOAD_MIN_AMOUNT": "6000"}, {"LOAD_MAX_AMOUNT": "abc"},
                    {"LOAD_THROUGHPUT_PER_USER": "0"}, {"LOAD_THROUGHPUT_PER_USER": "hızlı"}):
            with self.subTest(env=env), self.assertRaises(ConfigError):
                load_config(env)

    def test_throughput_from_environment(self):
        self.assertEqual(load_config({"LOAD_THROUGHPUT_PER_USER": "2.5"})["throughput_per_user"], 2.5)


class TransferRequestTest(unittest.TestCase):

    def test_generated_amounts_never_exceed_max(self):
        config = load_config({"LOAD_MIN_AMOUNT": "49999.98", "LOAD_MAX_AMOUNT": "50000"})
        rng = random.Random(42)
        for _ in range(10000):
            amount = Decimal(str(loadconfig.transfer_request(rng, config)["amount"]))
            self.assertGreaterEqual(amount, config["min_amount"])
            self.assertLessEqual(amount, config["threshold"])

    def test_only_active_customers_transfer_from_own_accounts(self):
        config = load_config({})
        rng = random.Random(7)
        for _ in range(1000):
            request = loadconfig.transfer_request(rng, config)
            self.assertIn((request["customerId"], request["fromAccountId"]), loadconfig.TRANSFER_SOURCES)
            self.assertNotEqual(request["fromAccountId"], request["toAccountId"])
            self.assertNotEqual(request["customerId"], "C3")


class HighAmountTest(unittest.TestCase):

    def test_default_high_amount_exceeds_threshold(self):
        self.assertEqual(loadconfig.high_amount({}), Decimal("100000"))

    def test_amount_not_above_threshold_is_rejected(self):
        with self.assertRaises(ConfigError):
            loadconfig.high_amount({"HIGH_AMOUNT": "50000"})


if __name__ == "__main__":
    unittest.main()
