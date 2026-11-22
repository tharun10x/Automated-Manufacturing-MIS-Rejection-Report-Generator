"""
Synthetic PMS data generator for the Manufacturing MIS prototype.

Writes two CSV files in the exact format the backend import expects:
    data/sample/production.csv
    data/sample/inspection.csv

The data has deliberate patterns so the dashboard and reports have a story to tell:
  * CB-1107 (Bearing Cap) is a chronic bad part in the foundry (~9-12% rejection).
  * One month has a blowhole (BH) spike in the foundry - a gas/degassing problem.
  * VMC-02 is down for 4 days in the most recent full month (no entries -> flagged as idle).
  * Shift C of the foundry is missing on one recent day -> shows in the data freshness banner.

Usage:
    python tools/generate_pms_data.py                 # last 180 days up to yesterday
    python tools/generate_pms_data.py --days 365 --seed 7 --out data/sample

Master data (parts, machines, defect codes) must match
backend/src/main/resources/db/migration/V2__master_data.sql.
"""
from __future__ import annotations

import argparse
import csv
import random
from datetime import date, timedelta
from pathlib import Path

PARTS = {  # part_no: unit weight kg
    "CB-1101": 18.5, "CB-1102": 9.2, "CB-1103": 7.8, "CB-1104": 6.4, "CB-1105": 11.0,
    "CB-1106": 14.2, "CB-1107": 2.1, "CB-1108": 3.5, "CB-1109": 12.6, "CB-1110": 8.9,
}
# Typical planned castings per shift, roughly inverse to weight
FOUNDRY_PLAN = {p: max(40, int(1400 / w) // 10 * 10) for p, w in PARTS.items()}
MACHINES = ["CNC-01", "CNC-02", "CNC-03", "VMC-01", "VMC-02", "HMC-01"]
MACHINE_PARTS = {
    "CNC-01": ["CB-1101", "CB-1102", "CB-1106"],
    "CNC-02": ["CB-1101", "CB-1103", "CB-1102"],
    "CNC-03": ["CB-1103", "CB-1104", "CB-1107"],
    "VMC-01": ["CB-1105", "CB-1109", "CB-1108"],
    "VMC-02": ["CB-1104", "CB-1110", "CB-1108"],
    "HMC-01": ["CB-1105", "CB-1109", "CB-1110"],
}
MACHINE_RATE = {"CNC": 55, "VMC": 40, "HMC": 30}  # pieces per shift
FOUNDRY_DEFECTS = {"BH": 0.24, "PO": 0.14, "SH": 0.20, "CR": 0.06, "SI": 0.20, "MR": 0.09, "CS": 0.07}
MCS_DEFECTS = {"DD": 0.35, "TH": 0.10, "SF": 0.20, "TM": 0.15, "CD": 0.20}
SHIFTS = ["A", "B", "C"]

PROD_COLS = ["date", "shift", "dept_code", "part_no", "machine_code", "work_order",
             "planned_qty", "produced_qty", "poured_weight_kg"]
INSP_COLS = ["date", "shift", "dept_code", "part_no", "stage", "work_order", "inspected_qty", "accepted_qty",
             "rejected_qty", "reworked_qty", "defect_code", "rejected_weight_kg"]


def pick_defects(rng: random.Random, weights: dict[str, float], total: int, boost: dict[str, float] | None = None) -> dict[str, int]:
    """Split `total` rejected pieces across 1-3 defect codes."""
    w = dict(weights)
    for code, factor in (boost or {}).items():
        w[code] = w[code] * factor
    codes = rng.choices(list(w), weights=list(w.values()), k=min(3, max(1, total)))
    split: dict[str, int] = {}
    for _ in range(total):
        c = rng.choice(codes)
        split[c] = split.get(c, 0) + 1
    return split


def inspection_rows(rng, day, shift, dept, part, stage, work_order, produced, rej_rate, rework_rate, weights, boost=None):
    """One lot = one 'good' row (accepted + reworked) plus one row per defect (rejected)."""
    rejected = sum(1 for _ in range(produced) if rng.random() < rej_rate)
    reworked = sum(1 for _ in range(produced - rejected) if rng.random() < rework_rate)
    accepted = produced - rejected - reworked
    rows = []
    if accepted + reworked:
        rows.append([day, shift, dept, part, stage, work_order, accepted + reworked, accepted, 0, reworked, "", ""])
    if rejected:
        for code, qty in pick_defects(rng, weights, rejected, boost).items():
            rows.append([day, shift, dept, part, stage, work_order, qty, 0, qty, 0, code, f"{qty * PARTS[part]:.3f}"])
    return rows


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--days", type=int, default=180, help="number of days of history (default 180)")
    ap.add_argument("--end", type=str, default=None, help="last date yyyy-mm-dd (default: yesterday)")
    ap.add_argument("--seed", type=int, default=42)
    ap.add_argument("--out", type=str, default=str(Path(__file__).resolve().parent.parent / "data" / "sample"))
    args = ap.parse_args()

    rng = random.Random(args.seed)
    end = date.fromisoformat(args.end) if args.end else date.today() - timedelta(days=1)
    start = end - timedelta(days=args.days - 1)

    # Pattern anchors
    spike_month = (end.replace(day=1) - timedelta(days=40)).replace(day=1)       # ~2 months back
    last_full_month_end = end.replace(day=1) - timedelta(days=1)
    vmc_down = {last_full_month_end.replace(day=d) for d in (10, 11, 12, 13)}
    missing_shift_day = end - timedelta(days=2)
    if missing_shift_day.weekday() == 6:
        missing_shift_day -= timedelta(days=1)

    production, inspection = [], []
    wo = 0
    day = start
    while day <= end:
        if day.weekday() == 6:  # Sunday: plant closed
            day += timedelta(days=1)
            continue
        ds = day.isoformat()
        in_spike = day.year == spike_month.year and day.month == spike_month.month

        for shift in SHIFTS:
            # ---------------- Foundry
            if not (day == missing_shift_day and shift == "C"):
                for part in rng.sample(list(PARTS), k=5):
                    wo += 1
                    planned = FOUNDRY_PLAN[part]
                    produced = int(planned * rng.uniform(0.86, 1.03))
                    poured = produced * PARTS[part] * rng.uniform(1.32, 1.45)  # casting + runners/risers
                    work_order = f"WO-F{wo:06d}"
                    production.append([ds, shift, "FDY", part, "", work_order, planned, produced, f"{poured:.3f}"])
                    rate = rng.uniform(0.025, 0.045)
                    if part == "CB-1107":
                        rate = rng.uniform(0.09, 0.12)
                    boost = None
                    if in_spike:
                        rate *= 1.8
                        boost = {"BH": 4.0}
                    inspection += inspection_rows(rng, ds, shift, "FDY", part, "Final Inspection", work_order, produced,
                                                  rate, rng.uniform(0.01, 0.02), FOUNDRY_DEFECTS, boost)

            # ---------------- Machine shop
            for machine in MACHINES:
                if machine == "VMC-02" and day in vmc_down:
                    continue
                if rng.random() < 0.04:  # occasional breakdown / no plan for that shift
                    continue
                wo += 1
                part = rng.choice(MACHINE_PARTS[machine])
                planned = MACHINE_RATE[machine[:3]]
                produced = int(planned * rng.uniform(0.82, 1.02))
                work_order = f"WO-M{wo:06d}"
                production.append([ds, shift, "MCS", part, machine, work_order, planned, produced, ""])
                rate = rng.uniform(0.012, 0.028)
                if machine == "CNC-03":
                    rate += 0.01  # older machine, more dimensional issues
                inspection += inspection_rows(rng, ds, shift, "MCS", part, "Final", work_order, produced,
                                              rate, rng.uniform(0.005, 0.015), MCS_DEFECTS)
        day += timedelta(days=1)

    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    for name, cols, rows in (("production.csv", PROD_COLS, production), ("inspection.csv", INSP_COLS, inspection)):
        with open(out / name, "w", newline="", encoding="utf-8") as f:
            w = csv.writer(f)
            w.writerow(cols)
            w.writerows(rows)

    print(f"Period        : {start} to {end}")
    print(f"production.csv: {len(production):,} rows")
    print(f"inspection.csv: {len(inspection):,} rows")
    print(f"Patterns      : BH spike in {spike_month:%b %Y}; CB-1107 chronic; VMC-02 down "
          f"{min(vmc_down)}..{max(vmc_down)}; FDY shift C missing on {missing_shift_day}")
    print(f"Written to    : {out}")


if __name__ == "__main__":
    main()
