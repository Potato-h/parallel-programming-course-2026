#!/usr/bin/env python3
"""Create stage 1 SVG charts from Stage1Bench CSV files (requires gnuplot)."""

import csv
import statistics
import subprocess
import sys
from collections import defaultdict
from pathlib import Path


def chart(directory: Path, name: str, script: str, size: str = "920,520", **series: str) -> None:
    data = "".join(f"${label} << EOD\n{rows}EOD\n" for label, rows in series.items())
    settings = f"set terminal svg size {size} dynamic enhanced font 'sans,12'\nset output '{name}.svg'\n"
    subprocess.run(["gnuplot"], cwd=directory, input=data + settings + script, text=True, check=True)


def main(directory: Path) -> None:
    meta = dict(line.split("=", 1) for line in (directory / "meta.txt").read_text().splitlines() if "=" in line)
    p = int(meta["logical_cpus"])
    samples = defaultdict(list)
    with (directory / "times.csv").open(newline="") as stream:
        for row in csv.DictReader(stream):
            key = (row["kind"], row["query"], row["impl"], int(row["threads"]), int(row["chunk"]))
            samples[key].append(float(row["ms"]))
    medians = {key: statistics.median(values) for key, values in samples.items()}
    variant = "forkjoin" if any(key[2] == "forkjoin" for key in medians) else "dynamic"
    label = "Fork/Join" if variant == "forkjoin" else "Dynamic"
    unit = "Split threshold, flights per range" if variant == "forkjoin" else "Second flights per chunk"
    default_chunk = int(meta["default_chunk"])

    for query in ("Q1", "Q2", "Q6", "Q11"):
        baseline = medians[("speed", query, "seq", 1, 0)]
        threads = sorted(t for kind, q, impl, t, _ in medians if kind == "speed" and q == query and impl == "static")
        speedup = "".join(
            f"{t} {baseline / medians[('speed', query, 'static', t, 0)]:.6f} "
            f"{baseline / medians[('speed', query, variant, t, default_chunk)]:.6f}\n"
            for t in threads
        )
        y_ticks = ", ".join(str(1 << i) for i in range(threads[-1].bit_length()))
        chart(directory, f"speedup-{query.lower()}", f"""
set title '{query}: speedup relative to sequential search'
set xlabel 'Threads'
set ylabel 'Speedup'
set key left top
set grid xtics ytics
set xtics ({', '.join(str(t) for t in threads)})
set logscale xy 2
set xrange [0.9:{threads[-1] * 1.15}]
set yrange [*:{threads[-1] * 1.15}]
set ytics ({y_ticks})
plot $speedup using 1:2 with linespoints lw 2 pt 7 lc rgb '#4477aa' title 'Static', \\
     $speedup using 1:3 with linespoints lw 2 pt 5 lc rgb '#ee7733' title '{label} (chunk {default_chunk})', \\
     $speedup using 1:1 with lines dt 2 lw 1 lc rgb '#777777' notitle, \\
     keyentry with lines dt 2 lw 1 lc rgb '#777777' title 'Ideal'
""", speedup=speedup)

    chunks = sorted(chunk for kind, q, impl, t, chunk in medians
                    if kind == "threshold" and q == "Q1" and impl == variant)
    threshold = "".join(
        f"{chunk} {medians[('threshold', 'Q1', variant, p, chunk)]:.3f}\n"
        for chunk in chunks
    )
    chart(directory, "threshold-q1", f"""
set title 'Q1: {label} threshold at {p} threads'
set xlabel '{unit} (log scale)'
set ylabel 'Median search time, ms'
set logscale x 2
set xrange [{chunks[0] / 1.5}:{chunks[-1] * 1.5}]
set xtics ({', '.join(str(chunk) for chunk in chunks)})
set grid
set key off
plot $threshold using 1:2 with linespoints lw 2 pt 7 lc rgb '#ee7733'
""", threshold=threshold)

    workers = defaultdict(dict)
    with (directory / "work.csv").open(newline="") as stream:
        for row in csv.DictReader(stream):
            workers[row["impl"]][int(row["worker"])] = int(row["routes"])
    maximum = max(value for implementation in workers.values() for value in implementation.values())
    worker_series = {
        label: "".join(f"{worker} {routes / 1e6}\n" for worker, routes in sorted(workers[impl].items()))
        for label, impl in (("static", "static"), ("parallel", variant))
    }
    chart(directory, "work-q6", f"""
set multiplot layout 1,2 title 'Q6: complete routes handled by each worker ({p} threads)'
set style fill solid 0.8 border -1
set boxwidth 0.75
set xlabel 'Worker'
set ylabel 'Routes, millions'
set yrange [0:{maximum * 1.08 / 1e6}]
set xtics 0,{max(1, p // 8)},{p - 1}
set grid ytics
set key off
set title 'Static first-flight ranges'
plot $static using 1:2 with boxes lc rgb '#4477aa'
set title '{label} (chunk {default_chunk})'
plot $parallel using 1:2 with boxes lc rgb '#ee7733'
unset multiplot
""", size="1200,500", **worker_series)


if __name__ == "__main__":
    main(Path(sys.argv[1] if len(sys.argv) > 1 else "student-java/stage1-forkjoin-data"))
