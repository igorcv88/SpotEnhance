SELECT ROUND((a.ts + a.dur - (e.ts + e.dur)) / 1e6, 3) AS overrun_ms, a.jank_type AS jank_type
FROM actual_frame_timeline_slice a
JOIN expected_frame_timeline_slice e
  ON e.upid = a.upid AND e.surface_frame_token = a.surface_frame_token
JOIN process p ON p.upid = a.upid
WHERE p.name = 'io.github.igorcv88.localmixlab'
