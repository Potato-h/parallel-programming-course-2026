
set terminal svg size 920,520 dynamic enhanced font 'sans,12'
set output 'student-java/stage1-report-data/threshold-q1.svg'
set title 'Q1: dynamic chunk size at 16 threads'
set xlabel 'Second flights per chunk (log scale)'
set ylabel 'Median search time, ms'
set logscale x 2
set xtics (1, 16, 256, 4096, 65536)
set grid
set key off
plot 'student-java/stage1-report-data/threshold-q1.dat' using 1:2 with linespoints lw 2 pt 7
