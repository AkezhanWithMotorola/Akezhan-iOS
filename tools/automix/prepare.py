"""Turns djmix/transitions and djmix/beats-tracks into one table: what a phone can know about two tracks, and what a DJ did.

python prepare.py DATA_DIR OUT.npz      (DATA_DIR holds t0..t7.parquet and beats.parquet)
"""
import sys
import numpy as np
import pyarrow as pa
import pyarrow.parquet as pq

FEATURES = ["bpm_prev", "bpm_next", "len_prev", "len_next", "swing_prev", "swing_next", "lead_prev", "lead_next"]
COLUMNS = ["mix_id", "track_id_prev", "track_id_next", "match_rate_prev", "match_rate_next", "cost_prev", "cost_next",
           "mix_cue_in_beat_next", "mix_cue_out_beat_prev", "mix_cue_in_time_next", "mix_cue_out_time_prev",
           "track_cue_in_time_next", "track_cue_out_time_prev", "track_cue_in_beat_next", "track_cue_out_beat_prev",
           "matched_time_mix_prev", "matched_time_mix_next", "matched_time_track_prev", "matched_time_track_next",
           "key_change_prev", "key_change_next"]


def describe(beats):
    """Tempo, length, how uneven the beats are, and when the first beat comes."""
    beats = np.asarray(beats, float)
    if len(beats) < 64:
        return None
    steps = np.diff(beats)
    step = np.median(steps)
    # The median snaps to the frames of the beat tracker; the mean of the regular steps does not.
    steady = steps[np.abs(steps - step) < .1 * step]
    if len(steady) < 32:
        return None
    return 60 / steady.mean(), beats[-1], np.mean(np.abs(steps - step) > .06 * step), beats[0]


def main(folder, out):
    table = pq.read_table(f"{folder}/beats.parquet")
    about = {i: d for i, b in zip(table["track_id"].to_pylist(), table["beats"].to_pylist()) if (d := describe(b))}
    rows = pa.concat_tables([pq.read_table(f"{folder}/t{i}.parquet", columns=COLUMNS) for i in range(8)]).to_pydict()
    c = {k: np.array(v) for k, v in rows.items()}
    known = np.array([a in about and b in about for a, b in zip(c["track_id_prev"], c["track_id_next"])])
    # Badly aligned pairs say nothing about the DJ.
    good = known & (c["match_rate_prev"] > .4) & (c["match_rate_next"] > .4) & (c["cost_prev"] < 1) & (c["cost_next"] < 1)
    c = {k: v[good] for k, v in c.items()}
    a = np.array([about[i] for i in c["track_id_prev"]]); b = np.array([about[i] for i in c["track_id_next"]])
    x = np.stack([a[:, 0], b[:, 0], a[:, 1], b[:, 1], a[:, 2], b[:, 2], a[:, 3], b[:, 3]], 1).astype(np.float32)
    beats = (c["mix_cue_out_beat_prev"] - c["mix_cue_in_beat_next"]).astype(np.float32)
    seconds = c["mix_cue_out_time_prev"] - c["mix_cue_in_time_next"]
    skipped_end = a[:, 1] - c["track_cue_out_time_prev"]
    skipped_start = c["track_cue_in_time_next"] - b[:, 3]
    speed_prev = c["matched_time_track_prev"] / c["matched_time_mix_prev"]
    speed_next = c["matched_time_track_next"] / c["matched_time_mix_next"]
    np.savez_compressed(out, x=x, beats=beats, seconds=seconds, skipped_end=skipped_end, skipped_start=skipped_start, speed_prev=speed_prev,
                        speed_next=speed_next, mix=c["mix_id"], prev=c["track_id_prev"], next=c["track_id_next"])
    print(f"{len(known)} transitions, {len(x)} well aligned, {len(set(c['mix_id']))} mixes, {len(about)} tracks")


if __name__ == "__main__":
    main(*sys.argv[1:])
