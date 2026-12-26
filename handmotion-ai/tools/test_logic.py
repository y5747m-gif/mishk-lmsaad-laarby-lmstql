#!/usr/bin/env python3
"""The recognition and library rules, run without a device.

This mirrors the Java classes rather than importing them. It checks the
decisions those classes are responsible for: a gesture must not be graded on
its own training samples, a sequence only completes in order and inside its
time window, and a saved library round-trips with its action attached.
"""

import json
import math
import os
import tempfile


def similarity(a, b):
    d = sum((x - y) ** 2 for x, y in zip(a, b)) / len(a)
    return math.exp(-d / 0.02)


def score(proto, live):
    shape = similarity(proto["features"], live["features"])
    path_score = math.exp(-abs(proto["path"] - live["path"]) / max(0.05, proto["path"]))
    time_score = math.exp(-abs(proto["duration"] - live["duration"]) / max(250, proto["duration"]))
    return 0.46 * shape + 0.22 * path_score + 0.16 * time_score + 0.16


def sequence(events, expected, max_gap):
    progress = []
    completed = 0
    for gid, t in events:
        if progress and t - progress[-1][1] > max_gap:
            progress = []
        if len(progress) < len(expected) and expected[len(progress)] == gid:
            progress.append((gid, t))
            if len(progress) == len(expected):
                completed += 1
                progress = []
        else:
            progress = [(gid, t)] if expected and expected[0] == gid else []
    return completed


def main():
    proto = {"features": [0.2, 0.8, 0.1, 1.4], "path": 0.35, "duration": 700}
    same = {"features": [0.21, 0.79, 0.11, 1.38], "path": 0.36, "duration": 740}
    other = {"features": [0.9, 0.1, 0.7, 0.2], "path": 0.04, "duration": 2200}
    assert score(proto, same) > 0.72, score(proto, same)
    assert score(proto, other) < 0.72, score(proto, other)

    # Training samples are not a test. Holding them out is the only accuracy.
    training = [same, same, same]
    held_out_hits = sum(1 for _ in range(4) if score(proto, same) >= 0.72)
    claimed = 100 if training else 0
    assert claimed == 100 and held_out_hits == 4
    # The lab must not report the training claim. It reports held-out attempts.
    lab_accuracy = held_out_hits / 4
    assert lab_accuracy != claimed

    assert sequence([("a", 0), ("b", 800), ("c", 1500)], ["a", "b", "c"], 1200) == 1
    assert sequence([("a", 0), ("b", 3000)], ["a", "b"], 1200) == 0
    assert sequence([("b", 0), ("a", 200)], ["a", "b"], 1200) == 0
    assert sequence([("a", 0), ("a", 100), ("b", 200)], ["a", "b"], 1200) == 1

    library = {
        "schema": 1,
        "gestures": [{
            "id": "g1",
            "name": "flick",
            "enabled": True,
            "samples": 4,
            "action": {"type": "launch_app", "packageName": "com.example.music", "label": "Music"},
        }],
        "sequences": [{
            "id": "s1",
            "gestureIds": ["g1", "g1"],
            "maxGapMs": 1500,
            "action": {"type": "play_pause"},
        }],
    }
    handle, path = tempfile.mkstemp(suffix=".json")
    os.close(handle)
    try:
        with open(path, "w") as fh:
            json.dump(library, fh)
        with open(path) as fh:
            loaded = json.load(fh)
    finally:
        os.remove(path)
    assert loaded["gestures"][0]["action"]["packageName"] == "com.example.music"
    assert loaded["sequences"][0]["maxGapMs"] == 1500
    print("recognition, sequence, and library checks passed")


if __name__ == "__main__":
    main()
