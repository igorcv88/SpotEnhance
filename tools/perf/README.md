# Frame timing

Target: p95 frame overrun with the module is at most native p95 + 0.5 ms.

```bash
tools/perf/collect_perfetto.sh baseline results   # module disabled, Spotify restarted
tools/perf/collect_perfetto.sh module results     # module and diagnostics enabled, restarted
tools/perf/collect_perfetto.sh idle results       # module enabled, screen left still
for t in results/*.pftrace; do trace_processor_shell -q tools/perf/frame_overrun.sql "$t" > "${t%.pftrace}.csv"; done
python tools/perf/analyze_overrun.py --baseline results/baseline[1-5].csv --module results/module[1-5].csv
trace_processor_shell -q tools/perf/backdrop_records.sql results/idle1.pftrace   # must print 0
```

`python test_analyze_overrun.py` (from this directory) checks the analyzer and the query against a
synthetic database. The collection script and both queries have not yet been run against a real
trace.
