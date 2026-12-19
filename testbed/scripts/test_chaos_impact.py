"""chaos_impact.py saf mantık testleri. Çalıştırma: python -m unittest discover -s testbed/scripts -p "test_*.py" """
import unittest

from chaos_impact import (
    OUT_OF_SCOPE,
    Count,
    Thresholds,
    Tolerance,
    downstream_of,
    format_ratio,
    observe,
    outcome,
    predicted_classes,
    recovered,
    render_markdown,
    summarize,
    build_rows,
)

TH = Thresholds(error_rise_points=20.0, volume_drop_percent=50.0)
TOL = Tolerance(error_points=5.0, min_volume_percent=70.0)


class ObserveTest(unittest.TestCase):
    def test_error_rise_at_threshold_counts(self):
        obs = observe(Count(100, 0), Count(100, 20), TH)
        self.assertTrue(obs.error_rise)
        self.assertFalse(obs.volume_drop)
        self.assertTrue(obs.affected)

    def test_error_rise_below_threshold_does_not_count(self):
        obs = observe(Count(100, 5), Count(100, 24), TH)
        self.assertFalse(obs.error_rise)
        self.assertFalse(obs.affected)

    def test_volume_drop_at_threshold_counts(self):
        obs = observe(Count(60, 0), Count(30, 0), TH)
        self.assertTrue(obs.volume_drop)
        self.assertFalse(obs.error_rise)
        self.assertTrue(obs.affected)

    def test_no_change_is_not_affected(self):
        obs = observe(Count(60, 1), Count(58, 1), TH)
        self.assertFalse(obs.affected)

    def test_zero_traffic_in_both_windows_is_not_affected(self):
        obs = observe(Count(0, 0), Count(0, 0), TH)
        self.assertFalse(obs.affected)
        self.assertFalse(obs.invalid)

    def test_new_errors_without_baseline_traffic_count_as_error_rise(self):
        obs = observe(Count(0, 0), Count(10, 10), TH)
        self.assertTrue(obs.error_rise)
        self.assertFalse(obs.volume_drop)

    def test_limit_reached_in_any_window_makes_row_invalid(self):
        self.assertTrue(observe(Count(5000, 0, limited=True), Count(10, 0), TH).invalid)
        self.assertTrue(observe(Count(10, 0), Count(10, 10, limited=True), TH).invalid)


class GraphTest(unittest.TestCase):
    EDGES = [
        {"source": "account", "target": "customer", "type": "CALLS"},
        {"source": "customer", "target": "account", "type": "CALLS"},
        {"source": "customer", "target": "audit", "type": "CALLS"},
        {"source": "transfer", "target": "account", "type": "CALLS"},
        {"source": "notification", "target": "ledger", "type": "CONSUMES"},
    ]

    def test_downstream_follows_calls_transitively_and_excludes_target(self):
        self.assertEqual(downstream_of("account", self.EDGES), {"customer", "audit"})

    def test_consumes_edge_is_not_a_call(self):
        self.assertEqual(downstream_of("notification", self.EDGES), set())

    def test_predicted_classes_from_impact(self):
        impact = {"impacted": [{"service": "a", "class": "KESIN"}, {"service": "b", "class": "POTANSIYEL"}]}
        self.assertEqual(predicted_classes(impact), {"a": "KESIN", "b": "POTANSIYEL"})


class OutcomeTest(unittest.TestCase):
    ERR = observe(Count(100, 0), Count(100, 90), TH)
    DROP = observe(Count(100, 0), Count(10, 0), TH)
    NONE = observe(Count(100, 0), Count(100, 0), TH)
    BAD = observe(Count(100, 0, limited=True), Count(100, 0), TH)

    def test_predicted_and_observed_is_hit(self):
        self.assertEqual(outcome("KESIN", self.ERR, False), "doğru")
        self.assertEqual(outcome("POTANSIYEL", self.DROP, True), "doğru")

    def test_predicted_not_observed(self):
        self.assertEqual(outcome("KESIN", self.NONE, False), "gözlenmedi")

    def test_observed_not_predicted_upstream_is_missed(self):
        self.assertEqual(outcome(None, self.DROP, False), "kaçırılan")
        self.assertEqual(outcome(None, self.ERR, True), "kaçırılan")

    def test_only_volume_drop_in_downstream_is_out_of_scope(self):
        self.assertEqual(outcome(None, self.DROP, True), OUT_OF_SCOPE)

    def test_neither(self):
        self.assertEqual(outcome(None, self.NONE, True), "doğru negatif")

    def test_invalid_row(self):
        self.assertEqual(outcome("KESIN", self.BAD, False), "geçersiz (sınır)")


class SummaryTest(unittest.TestCase):
    def test_ratio_format(self):
        self.assertEqual(format_ratio(6, 6), "6/6 (%100)")
        self.assertEqual(format_ratio(1, 3), "1/3 (%33)")
        self.assertEqual(format_ratio(0, 0), "0/0 (tanımsız)")

    def test_summary_separates_certain_and_potential_and_skips_out_of_scope(self):
        rows = build_rows(
            target="x",
            services=["x", "a", "b", "c", "d", "e"],
            predicted={"a": "KESIN", "b": "KESIN", "c": "POTANSIYEL"},
            downstream={"d"},
            base={s: Count(100, 0) for s in "xabcde"},
            chaos={"x": Count(100, 100), "a": Count(100, 100), "b": Count(100, 0),
                   "c": Count(100, 0), "d": Count(10, 0), "e": Count(100, 50)},
            th=TH,
        )
        by = {r.service: r.outcome for r in rows}
        self.assertEqual(by["x"], "hedef (enjeksiyon)")
        self.assertEqual(by["d"], OUT_OF_SCOPE)
        self.assertEqual(by["e"], "kaçırılan")
        certain = summarize(rows, "KESIN")
        self.assertEqual((certain.hits, certain.predicted, certain.observed), (1, 2, 2))
        potential = summarize(rows, "POTANSIYEL")
        self.assertEqual((potential.hits, potential.predicted, potential.observed), (0, 1, 2))


class RecoveryTest(unittest.TestCase):
    def test_within_tolerance(self):
        self.assertTrue(recovered(Count(100, 2), Count(80, 5), TOL))

    def test_error_rate_above_tolerance(self):
        self.assertFalse(recovered(Count(100, 2), Count(100, 8), TOL))

    def test_volume_below_tolerance(self):
        self.assertFalse(recovered(Count(100, 0), Count(69, 0), TOL))

    def test_zero_baseline_volume_needs_no_volume(self):
        self.assertTrue(recovered(Count(0, 0), Count(0, 0), TOL))

    def test_limited_window_is_not_recovered(self):
        self.assertFalse(recovered(Count(100, 0), Count(100, 0, limited=True), TOL))


class RenderTest(unittest.TestCase):
    def test_table_shows_raw_counts_thresholds_and_summary(self):
        rows = build_rows("x", ["x", "a"], {"a": "KESIN"}, set(),
                          {"x": Count(50, 0), "a": Count(40, 1)},
                          {"x": Count(50, 50), "a": Count(40, 30)}, TH)
        md = render_markdown("x", rows, TH, limit=5000, max_count=50)
        self.assertIn("| a | KESIN | 40 | 1 | %2.5 | 40 | 30 | %75.0 |", md)
        self.assertIn("20.0 puan", md)
        self.assertIn("%50.0", md)
        self.assertIn("1/1 (%100)", md)
        self.assertIn("5000", md)


if __name__ == "__main__":
    unittest.main()
