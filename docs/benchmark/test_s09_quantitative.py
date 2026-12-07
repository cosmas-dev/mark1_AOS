import csv
import hashlib
from datetime import date
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from s09_quantitative import FIELDS, checked_rows, compare


def sample(tag, split, ratio, ref, day):
    return dict(relative_path=tag + ".bin", sha256=hashlib.sha256(tag.encode()).hexdigest(), source_group=tag, specimen_id=tag,
                kit_id=tag, lot=tag, reader_id=tag, capture_date=day, split=split,
                reference_type="lc_ms_ms" if split == "test" else "spiked_standard", reference_id=tag,
                analyte="fixture", matrix="fixture", method_version="fixture", tc_ratio=ratio, reference_ng_ml=ref)


class PhysicalManifestTest(unittest.TestCase):
    def setUp(self):
        self.rows = [sample("a", "train", 0.2, 12, "2026-09-01"),
                     sample("b", "train", 0.6, 4, "2026-10-01"),
                     sample("c", "test", 0.4, 8, "2026-12-04")]

    def load(self, rows):
        with TemporaryDirectory() as d:
            path = Path(d) / "manifest.csv"
            for row in rows:
                filename = row["relative_path"]
                (path.parent / filename).write_bytes(Path(filename).stem.encode())
            with path.open("w", newline="") as f:
                writer = csv.DictWriter(f, FIELDS)
                writer.writeheader()
                writer.writerows(rows)
            return checked_rows(path, date(2026, 12, 4))

    def test_only_paired_in_range_values_enter_both_metrics(self):
        rows = self.rows + [sample("d", "test", "", 8, "2026-12-01"),
                            sample("e", "test", 1, 5, "2026-12-01")]
        got = compare(self.load(rows))
        self.assertEqual(2, got["test_measured"])
        group = got["by_reference"]["lc_ms_ms"]
        self.assertEqual((3, 1), (group["total"], group["paired"]))
        self.assertAlmostEqual(0, group["curve_mae_ng_ml"])
        self.assertAlmostEqual(0, group["linear_mae_ng_ml"])

    def test_leakage_and_missing_provenance_rejected(self):
        for field in ("sha256", "source_group", "specimen_id", "kit_id", "lot", "reader_id", "reference_id"):
            with self.subTest(field=field), self.assertRaises(ValueError):
                self.load([*self.rows[:2], dict(self.rows[2], **{field: self.rows[0][field]})])
        for changes in [dict(reference_type="lc_ms_ms"), dict(capture_date="2026-11-07"),
                        dict(kit_id=""), dict(reference_type="synthetic"), dict(tc_ratio="nan"), dict(sha256="0"*64)]:
            with self.subTest(changes=changes), self.assertRaises(ValueError):
                self.load([dict(self.rows[0], **changes), *self.rows[1:]])

    def test_latest_28_dates_and_insufficient_coverage(self):
        self.load([dict(self.rows[0], capture_date="2026-11-06"), *self.rows[1:]])
        got = compare(self.load(self.rows[1:]))
        self.assertEqual("insufficient_training_levels", got["status"])
        no_test = compare(self.load(self.rows[:2]))
        self.assertEqual({}, no_test["by_reference"])
        flat = compare(self.load([dict(self.rows[0], tc_ratio=0.6), *self.rows[1:]]))
        self.assertEqual("noninvertible_calibration", flat["status"])
