"""e2e_verify.py saf mantık testleri. Çalıştırma: python -m unittest discover -s testbed/scripts -p "test_*.py" """
import os
import unittest

from e2e_verify import (
    PHASE_CLEAN,
    PHASE_S3,
    FoundEdge,
    check_counts,
    compare,
    expectations,
    format_ratio,
    metrics,
    parse_relations,
    render_markdown,
    few_samples,
    unreset_warning,
)

GROUND_TRUTH = os.path.join(os.path.dirname(__file__), "..", "..", "config", "ground-truth.yaml")

TS = frozenset({"TRACE", "STATIC"})
S = frozenset({"STATIC"})
M = frozenset({"MANUAL"})


def load_relations():
    with open(GROUND_TRUTH, encoding="utf-8") as f:
        return parse_relations(f.read())


def found_as_expected(relations, expected):
    """Beklentiyle birebir aynı bulunan kenarlar."""
    return [FoundEdge(r.type, r.frm, r.to, expected[r.id]) for r in relations]


def replace(found, frm, to, sources):
    return [FoundEdge(e.type, e.frm, e.to, sources) if (e.frm, e.to) == (frm, to) else e for e in found]


class ParseTest(unittest.TestCase):
    def test_fourteen_relations_in_order(self):
        rels = load_relations()
        self.assertEqual([r.id for r in rels], list(range(1, 15)))

    def test_calls_relation(self):
        r = load_relations()[0]
        self.assertEqual((r.type, r.frm, r.to, r.expected, r.external), ("CALLS", "channel-api", "customer", TS, False))

    def test_kafka_relation_uses_service_and_topic(self):
        r = load_relations()[10]
        self.assertEqual((r.id, r.type, r.frm, r.to), (11, "CONSUMES", "ledger", "transfer.completed"))

    def test_external_and_single_source(self):
        rels = load_relations()
        self.assertEqual(rels[8].expected, S)
        self.assertEqual((rels[13].expected, rels[13].external), (M, True))

    def test_ignores_other_sections(self):
        text = "relations:\n  - {id: 1, from: a, to: b, type: CALLS, expectedSources: [TRACE]}\n" \
               "impact:\n  - changed: a\n    certain:\n      - {service: b, distance: 1}\n"
        rels = parse_relations(text)
        self.assertEqual(len(rels), 1)
        self.assertEqual(rels[0].expected, frozenset({"TRACE"}))


class ExpectationsTest(unittest.TestCase):
    def test_clean_phase_is_ground_truth(self):
        exp = expectations(load_relations(), PHASE_CLEAN)
        self.assertEqual(exp[9], S)
        self.assertEqual(exp[14], M)
        self.assertEqual(sum(len(v) for v in exp.values()), 26)

    def test_s3_phase_adds_trace_to_hidden_dependency_only(self):
        rels = load_relations()
        clean, s3 = expectations(rels, PHASE_CLEAN), expectations(rels, PHASE_S3)
        self.assertEqual(s3[9], TS)
        self.assertEqual({k for k in clean if clean[k] != s3[k]}, {9})
        self.assertEqual(sum(len(v) for v in s3.values()), 27)


class CompareTest(unittest.TestCase):
    def setUp(self):
        self.rels = load_relations()
        self.exp = expectations(self.rels, PHASE_CLEAN)

    def test_all_match(self):
        c = compare(self.rels, self.exp, found_as_expected(self.rels, self.exp))
        self.assertTrue(all(r.status == "tam" for r in c.rows))
        self.assertEqual(c.extra_edges, [])

    def test_missing_source(self):
        found = replace(found_as_expected(self.rels, self.exp), "fraud", "customer", S)
        row = compare(self.rels, self.exp, found).rows[5]
        self.assertEqual((row.status, row.missing, row.extra), ("eksik kaynak", {"TRACE"}, set()))

    def test_extra_source(self):
        found = replace(found_as_expected(self.rels, self.exp), "transfer", "notification", TS)
        row = compare(self.rels, self.exp, found).rows[8]
        self.assertEqual((row.status, row.extra), ("fazla kaynak", {"TRACE"}))

    def test_missing_and_extra_source(self):
        found = replace(found_as_expected(self.rels, self.exp), "ledger", "core-banking", S)
        row = compare(self.rels, self.exp, found).rows[13]
        self.assertEqual(row.status, "eksik ve fazla kaynak")

    def test_edge_not_found(self):
        found = [e for e in found_as_expected(self.rels, self.exp) if e.to != "ledger.posted" or e.type != "CONSUMES"]
        row = compare(self.rels, self.exp, found).rows[12]
        self.assertEqual((row.status, row.found), ("bulunamadı", None))

    def test_kafka_matched_by_type_service_topic(self):
        found = found_as_expected(self.rels, self.exp)
        found = [FoundEdge(e.type, e.frm, e.to, S) if (e.type, e.frm) == ("PUBLISHES", "transfer") else e for e in found]
        c = compare(self.rels, self.exp, found)
        self.assertEqual(c.rows[9].status, "eksik kaynak")
        self.assertEqual(c.rows[10].status, "tam")

    def test_extra_edge_outside_ground_truth(self):
        found = found_as_expected(self.rels, self.exp) + [FoundEdge("CALLS", "fraud", "account", S)]
        c = compare(self.rels, self.exp, found)
        self.assertEqual(c.extra_edges, [FoundEdge("CALLS", "fraud", "account", S)])


class MetricsTest(unittest.TestCase):
    def setUp(self):
        self.rels = load_relations()

    def test_perfect_clean(self):
        exp = expectations(self.rels, PHASE_CLEAN)
        m = metrics(self.rels, compare(self.rels, exp, found_as_expected(self.rels, exp)))
        self.assertEqual((m.edge_precision, m.edge_recall), ((14, 14), (14, 14)))
        self.assertEqual((m.source_precision, m.source_recall), ((26, 26), (26, 26)))
        self.assertEqual(m.trace_success, (12, 12))

    def test_perfect_after_s3_has_27_pairs(self):
        exp = expectations(self.rels, PHASE_S3)
        m = metrics(self.rels, compare(self.rels, exp, found_as_expected(self.rels, exp)))
        self.assertEqual((m.source_precision, m.source_recall), ((27, 27), (27, 27)))
        # #9 başarı ölçüsüne girmez: ölçü ground truth'ta TRACE bekleyen 12 ilişkidir.
        self.assertEqual(m.trace_success, (12, 12))

    def test_s3_not_happened_against_s3_expectation(self):
        exp = expectations(self.rels, PHASE_S3)
        found = found_as_expected(self.rels, expectations(self.rels, PHASE_CLEAN))
        m = metrics(self.rels, compare(self.rels, exp, found))
        self.assertEqual((m.source_precision, m.source_recall), ((26, 26), (26, 27)))

    def test_trace_on_hidden_dependency_in_clean_phase_is_extra(self):
        exp = expectations(self.rels, PHASE_CLEAN)
        found = replace(found_as_expected(self.rels, exp), "transfer", "notification", TS)
        m = metrics(self.rels, compare(self.rels, exp, found))
        self.assertEqual(m.source_precision, (26, 27))

    def test_one_edge_missing(self):
        exp = expectations(self.rels, PHASE_CLEAN)
        found = [e for e in found_as_expected(self.rels, exp) if (e.frm, e.to) != ("account", "customer")]
        m = metrics(self.rels, compare(self.rels, exp, found))
        self.assertEqual((m.edge_precision, m.edge_recall), ((13, 13), (13, 14)))
        self.assertEqual((m.source_precision, m.source_recall), ((24, 24), (24, 26)))
        self.assertEqual(m.trace_success, (11, 12))

    def test_extra_edge_lowers_precision(self):
        exp = expectations(self.rels, PHASE_CLEAN)
        found = found_as_expected(self.rels, exp) + [FoundEdge("CALLS", "fraud", "account", S)]
        m = metrics(self.rels, compare(self.rels, exp, found))
        self.assertEqual((m.edge_precision, m.edge_recall), ((14, 15), (14, 14)))
        self.assertEqual(m.source_precision, (26, 27))

    def test_format_ratio(self):
        self.assertEqual(format_ratio((13, 14)), "13/14 (0,93)")
        self.assertEqual(format_ratio((14, 14)), "14/14 (1,00)")
        self.assertEqual(format_ratio((0, 0)), "0/0 (tanımsız)")


class ChecksTest(unittest.TestCase):
    def test_counts_match(self):
        self.assertEqual(check_counts({"services": 8, "edges": 14, "dependsOn": 12}, (8, 14, 12)), [])

    def test_counts_mismatch(self):
        problems = check_counts({"services": 8, "edges": 15, "dependsOn": 12}, (8, 14, 12))
        self.assertEqual(len(problems), 1)
        self.assertIn("edges", problems[0])

    def test_few_samples_flag(self):
        self.assertTrue(few_samples(1, 20))
        self.assertTrue(few_samples(19, 20))
        self.assertFalse(few_samples(20, 20))
        self.assertFalse(few_samples(None, 20))

    def test_unreset_warning_when_hidden_dependency_has_trace(self):
        rels = load_relations()
        exp = expectations(rels, PHASE_CLEAN)
        found = replace(found_as_expected(rels, exp), "transfer", "notification", TS)
        self.assertTrue(unreset_warning(compare(rels, exp, found)))
        self.assertFalse(unreset_warning(compare(rels, exp, found_as_expected(rels, exp))))


class RenderTest(unittest.TestCase):
    def test_markdown_has_both_expectation_tables_and_ratios(self):
        rels = load_relations()
        exp1, exp2 = expectations(rels, PHASE_CLEAN), expectations(rels, PHASE_S3)
        c1 = compare(rels, exp1, found_as_expected(rels, exp1))
        c2 = compare(rels, exp2, found_as_expected(rels, exp2))
        calls = {("transfer", "notification"): {"callCount": 1, "p95Ms": 1717.6, "confidence": 8, "class": "KESIN"}}
        md = render_markdown(rels, [(PHASE_CLEAN, exp1, c1, {}, []), (PHASE_S3, exp2, c2, calls, [])],
                             min_samples=20, warnings=[])
        self.assertIn("Ölçüm 1", md)
        self.assertIn("Ölçüm 2", md)
        self.assertIn("26/26 (1,00)", md)
        self.assertIn("27/27 (1,00)", md)
        self.assertIn("12/12 (1,00)", md)
        self.assertIn("az örnek", md)
        self.assertIn("| 9 |", md)


if __name__ == "__main__":
    unittest.main()
