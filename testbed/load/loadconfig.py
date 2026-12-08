"""Yük üretecinin saf kuralları (Locust'a bağlı değil, birim testi bu dosyayı sınar).

Ana kural: varsayılan profil ground truth #9'u (transfer -> notification) tetiklememeli. transfer servisi
eşiğin *üzerindeki* tutarda bildirim gönderir (eşiğe eşit tutar göndermez), bu yüzden tutar üst sınırı
eşiğe eşit olabilir ama aşamaz.
"""
import os
import random
from decimal import Decimal, ROUND_DOWN

DEFAULT_THRESHOLD = Decimal("50000")
DEFAULT_MIN_AMOUNT = Decimal("10")
DEFAULT_MAX_AMOUNT = Decimal("5000")
DEFAULT_HIGH_AMOUNT = Decimal("100000")
DEFAULT_THROUGHPUT_PER_USER = 1.0

# C3 BLOCKED: fraud reddeder ve zincir #4, #10-#13'e ulaşmaz. Transferler yalnızca aktif müşterilerin
# kendi hesaplarından yapılır (account'taki in-memory veriyle aynı).
TRANSFER_SOURCES = (("C1", "A1"), ("C1", "A2"), ("C2", "A3"))
ACCOUNT_IDS = ("A1", "A2", "A3")
CUSTOMER_IDS = ("C1", "C2")


class ConfigError(ValueError):
    pass


def _decimal(env, name, default):
    raw = env.get(name)
    if raw is None or raw.strip() == "":
        return default
    try:
        return Decimal(raw.strip())
    except ArithmeticError:
        raise ConfigError(f"{name} sayı olmalı, gelen: {raw!r}") from None


def load_config(env=None):
    """Ortam değişkenlerini okur ve #9'u tetikleyebilecek ayarı reddeder."""
    env = os.environ if env is None else env
    threshold = _decimal(env, "LOAD_NOTIFICATION_THRESHOLD", DEFAULT_THRESHOLD)
    min_amount = _decimal(env, "LOAD_MIN_AMOUNT", DEFAULT_MIN_AMOUNT)
    max_amount = _decimal(env, "LOAD_MAX_AMOUNT", DEFAULT_MAX_AMOUNT)
    throughput_raw = env.get("LOAD_THROUGHPUT_PER_USER", "").strip()
    try:
        throughput = float(throughput_raw) if throughput_raw else DEFAULT_THROUGHPUT_PER_USER
    except ValueError:
        raise ConfigError(f"LOAD_THROUGHPUT_PER_USER sayı olmalı, gelen: {throughput_raw!r}") from None

    if min_amount <= 0:
        raise ConfigError("LOAD_MIN_AMOUNT sıfırdan büyük olmalı")
    if min_amount > max_amount:
        raise ConfigError("LOAD_MIN_AMOUNT, LOAD_MAX_AMOUNT değerinden büyük olamaz")
    if max_amount > threshold:
        raise ConfigError(
            f"LOAD_MAX_AMOUNT ({max_amount}) bildirim eşiğini ({threshold}) aşıyor: varsayılan yük "
            "gizli yolu (#9) tetiklememeli. Yüksek tutarlı transfer için high-amount-transfer komutunu kullanın.")
    if throughput <= 0:
        raise ConfigError("LOAD_THROUGHPUT_PER_USER sıfırdan büyük olmalı")
    return {"threshold": threshold, "min_amount": min_amount, "max_amount": max_amount,
            "throughput_per_user": throughput}


def random_amount(rng, min_amount, max_amount):
    """[min, max] aralığında kuruş hassasiyetli tutar; aşağı yuvarlama üst sınırı asla aşmaz."""
    value = Decimal(str(rng.uniform(float(min_amount), float(max_amount))))
    value = value.quantize(Decimal("0.01"), rounding=ROUND_DOWN)
    return min(max(value, min_amount), max_amount)


def transfer_request(rng, config):
    customer_id, from_account = rng.choice(TRANSFER_SOURCES)
    to_account = rng.choice([a for a in ACCOUNT_IDS if a != from_account])
    amount = random_amount(rng, config["min_amount"], config["max_amount"])
    return {"customerId": customer_id, "fromAccountId": from_account, "toAccountId": to_account,
            "amount": float(amount)}


def high_amount(env=None):
    """S3 için tek transferin tutarı; eşiği aşmayan değer #9'u tetiklemeyeceği için reddedilir."""
    env = os.environ if env is None else env
    threshold = _decimal(env, "LOAD_NOTIFICATION_THRESHOLD", DEFAULT_THRESHOLD)
    amount = _decimal(env, "HIGH_AMOUNT", DEFAULT_HIGH_AMOUNT)
    if amount <= threshold:
        raise ConfigError(f"HIGH_AMOUNT ({amount}) bildirim eşiğinin ({threshold}) üzerinde olmalı")
    return amount


def new_rng():
    return random.Random()
