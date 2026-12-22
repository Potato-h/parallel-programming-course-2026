#!/usr/bin/env python3
"""Run the Java worker through the harness and save raw measurements."""

import argparse
import csv
from pathlib import Path
import re
import subprocess
import sys
import time


ROOT = Path(__file__).resolve().parent.parent


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--repeats', type=int, default=3)
    parser.add_argument('--partitions', type=int, nargs='+', default=[1, 2, 4, 8, 16])
    parser.add_argument('--seed', type=int, default=404)
    parser.add_argument('--timeout', type=float, default=120)
    parser.add_argument('--output', type=Path, default=ROOT / 'scripts' / 'results.csv')
    args = parser.parse_args()
    if args.repeats < 1 or args.timeout <= 0 or any(p < 1 for p in args.partitions):
        parser.error('repeats, partitions and timeout must be positive')

    subprocess.run([str(ROOT / 'student-java' / 'build.sh')], cwd=ROOT, check=True)
    scenarios = [(level, p) for p in args.partitions for level in (1, 2)]
    scenarios.append((4, 4))
    rows = []
    for repetition in range(1, args.repeats + 1):
        for level, partitions in scenarios:
            command = [sys.executable, str(ROOT / 'harness.py'), '--level', str(level),
                       '--seed', str(args.seed), '--map-workers', str(partitions),
                       '--partitions', str(partitions), '--timeout', str(args.timeout),
                       '--cmd', 'java', '-cp', str(ROOT / 'student-java' / 'out'), 'Main']
            start = time.perf_counter()
            completed = subprocess.run(command, cwd=ROOT, text=True, capture_output=True)
            seconds = time.perf_counter() - start
            if completed.returncode:
                raise SystemExit(f'Benchmark failed: {command}\n{completed.stdout}\n{completed.stderr}')
            metrics = re.search(r'shuffle=(\d+).*?DLQ=(\d+).*?повторных выдач=(\d+)', completed.stdout)
            if not metrics or 'PASS' not in completed.stdout:
                raise SystemExit(f'Unexpected harness output:\n{completed.stdout}\n{completed.stderr}')
            shuffle, dlq, redeliveries = map(int, metrics.groups())
            rows.append({'level': level, 'partitions': partitions, 'map_workers': partitions,
                         'repetition': repetition, 'seconds': f'{seconds:.6f}',
                         'shuffle': shuffle, 'dlq': dlq, 'redeliveries': redeliveries,
                         'seed': args.seed})
            print(f'level={level} P={partitions} run={repetition}: '
                  f'{seconds:.3f}s shuffle={shuffle}', flush=True)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with args.output.open('w', newline='', encoding='utf-8') as output:
        writer = csv.DictWriter(output, fieldnames=rows[0].keys())
        writer.writeheader()
        writer.writerows(rows)
    print(f'Saved {len(rows)} measurements to {args.output}')


if __name__ == '__main__':
    main()
