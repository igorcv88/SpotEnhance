import os
import sqlite3
import tempfile
import unittest

import analyze_overrun as analyze

HERE = os.path.dirname(os.path.abspath(__file__))


def run_csv(directory, name, overruns, janky=0):
    path = os.path.join(directory, name)
    with open(path, "w", encoding="utf-8") as out:
        out.write('"overrun_ms","jank_type"\n')
        for index, value in enumerate(overruns):
            out.write('%s,"%s"\n' % (value, "App Deadline Missed" if index < janky else "None"))
    return path


class AnalyzeOverrunTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()

    def tearDown(self):
        self.tmp.cleanup()

    def runs(self, label, shift, count=5):
        return [run_csv(self.tmp.name, "%s%d.csv" % (label, i), [v / 10 + shift for v in range(-100, 100)])
                for i in range(count)]

    def test_percentiles_use_nearest_rank(self):
        stats = analyze.summarise(run_csv(self.tmp.name, "a.csv", range(1, 201), janky=20))
        self.assertEqual((200, 190, 198, 0.1),
                         (stats["frames"], stats["p95"], stats["p99"], stats["jank"]))

    def test_passes_within_half_a_millisecond_and_fails_beyond(self):
        base = self.runs("base", 0.0)
        self.assertEqual(0, analyze.main(["--baseline", *base, "--playing", *self.runs("ok", 0.4)]))
        self.assertEqual(1, analyze.main(["--baseline", *base, "--playing", *self.runs("slow", 0.8)]))

    def test_refuses_incomparable_input(self):
        base = self.runs("base", 0.0)
        self.assertEqual(2, analyze.main(["--baseline", *base, "--playing", *self.runs("few", 0, 4)]))
        short = [run_csv(self.tmp.name, "short%d.csv" % i, [1.0] * 10) for i in range(5)]
        self.assertEqual(2, analyze.main(["--baseline", *base, "--playing", *short]))

    def test_query_measures_actual_end_against_expected_end(self):
        db = sqlite3.connect(":memory:")
        db.executescript("""
            CREATE TABLE process(upid INT, name TEXT);
            CREATE TABLE expected_frame_timeline_slice(upid INT, surface_frame_token INT, ts INT, dur INT);
            CREATE TABLE actual_frame_timeline_slice(upid INT, surface_frame_token INT, ts INT, dur INT,
                                                     jank_type TEXT);
            INSERT INTO process VALUES (1, 'io.github.igorcv88.localmixlab'), (2, 'other.app');
            INSERT INTO expected_frame_timeline_slice VALUES (1, 7, 0, 8000000), (2, 7, 0, 8000000);
            INSERT INTO actual_frame_timeline_slice VALUES (1, 7, 1000000, 9000000, 'None'),
                                                           (2, 7, 0, 90000000, 'None');
        """)
        with open(os.path.join(HERE, "frame_overrun.sql"), encoding="utf-8") as query:
            self.assertEqual([(2.0, "None")], db.execute(query.read()).fetchall())


if __name__ == "__main__":
    unittest.main()
