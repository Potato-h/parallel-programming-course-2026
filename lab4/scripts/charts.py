#!/usr/bin/env python3
"""Generate SVG charts from benchmark.py's CSV, using only the standard library."""

import argparse
import csv
from collections import defaultdict
from pathlib import Path
from statistics import mean
from xml.sax.saxutils import escape


HERE = Path(__file__).resolve().parent
COLORS = {1: '#2563eb', 2: '#e07a20', 4: '#0d9488'}


def label(x, y, text, size=14, anchor='middle', fill='#334155'):
    return (f'<text x="{x}" y="{y}" text-anchor="{anchor}" '
            f'font-size="{size}" fill="{fill}">{escape(str(text))}</text>')


def svg(content):
    return ('<svg xmlns="http://www.w3.org/2000/svg" width="800" height="480" '
            'viewBox="0 0 800 480" role="img">\n'
            '<rect width="800" height="480" fill="white"/>\n'
            '<g font-family="Arial, sans-serif">\n' + '\n'.join(content) + '\n</g>\n</svg>\n')


def axes(title, ylabel, ymax):
    items = [label(400, 35, title, 21), label(75, 65, ylabel, 13, 'start')]
    for tick in range(6):
        y = 390 - tick * 60
        items.append(f'<line x1="80" y1="{y}" x2="745" y2="{y}" stroke="#e2e8f0"/>')
        value = ymax * tick / 5
        items.append(label(70, y + 5, f'{value:g}', 12, 'end'))
    items.append('<line x1="80" y1="90" x2="80" y2="390" stroke="#64748b"/>')
    items.append('<line x1="80" y1="390" x2="745" y2="390" stroke="#64748b"/>')
    return items


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--input', type=Path, default=HERE / 'results.csv')
    parser.add_argument('--output-dir', type=Path, default=HERE)
    parser.add_argument('--traffic-partitions', type=int, default=4)
    args = parser.parse_args()
    with args.input.open(newline='', encoding='utf-8') as source:
        rows = list(csv.DictReader(source))

    timings = defaultdict(list)
    traffic = defaultdict(list)
    for row in rows:
        level, partitions = int(row['level']), int(row['partitions'])
        if level in (1, 2):
            timings[level, partitions].append(float(row['seconds']))
        if partitions == args.traffic_partitions and level in (1, 2, 4):
            traffic[level].append(int(row['shuffle']))
    parts = sorted({p for _, p in timings})
    if not parts or any(not timings[level, p] for level in (1, 2) for p in parts):
        parser.error('CSV must contain level 1 and 2 timings for every partition count')
    if any(not traffic[level] for level in (1, 2, 4)):
        parser.error('CSV must contain level 1, 2 and 4 at --traffic-partitions')

    ymax = max(mean(values) for values in timings.values()) * 1.15
    ymax = max(0.5, round(ymax * 2 + 0.499999) / 2)
    chart = axes('Масштабируемость', 'Время полного запуска стенда, с', ymax)
    for i, p in enumerate(parts):
        x = 115 + i * 595 / max(1, len(parts) - 1)
        chart.append(label(x, 413, p))
    chart.append(label(410, 450, 'Число Map-воркеров и партиций'))
    for level in (1, 2):
        points = []
        for i, p in enumerate(parts):
            x = 115 + i * 595 / max(1, len(parts) - 1)
            y = 390 - 300 * mean(timings[level, p]) / ymax
            points.append((x, y))
        coords = ' '.join(f'{x:.1f},{y:.1f}' for x, y in points)
        chart.append(f'<polyline points="{coords}" fill="none" stroke="{COLORS[level]}" stroke-width="3"/>')
        chart.extend(f'<circle cx="{x:.1f}" cy="{y:.1f}" r="5" fill="{COLORS[level]}"/>' for x, y in points)
        chart.append(label(580 + (level - 1) * 95, 65, f'Level {level}', 14, 'start', COLORS[level]))

    args.output_dir.mkdir(parents=True, exist_ok=True)
    (args.output_dir / 'scalability.svg').write_text(svg(chart), encoding='utf-8')

    totals = {level: mean(traffic[level]) for level in (1, 2, 4)}
    ymax = max(10000, int((max(totals.values()) * 1.15 + 9999) // 10000) * 10000)
    chart = axes(f'Записи shuffle (P={args.traffic_partitions})', 'Количество записей', ymax)
    for x, level in zip((210, 410, 610), (1, 2, 4)):
        value = totals[level]
        height = 300 * value / ymax
        y = 390 - height
        chart.append(f'<rect x="{x - 50}" y="{y:.1f}" width="100" height="{height:.1f}" fill="{COLORS[level]}"/>')
        chart.append(label(x, y - 10, f'{value:,.0f}', 15))
        chart.append(label(x, 415, f'Level {level}'))
    (args.output_dir / 'shuffle.svg').write_text(svg(chart), encoding='utf-8')
    print(f'Charts saved to {args.output_dir}')


if __name__ == '__main__':
    main()
