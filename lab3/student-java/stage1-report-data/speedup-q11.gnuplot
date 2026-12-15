
set terminal svg size 920,520 dynamic enhanced font 'sans,12'
set output 'student-java/stage1-report-data/speedup-q11.svg'
set title 'Q11: speedup relative to sequential search'
set xlabel 'Threads'
set ylabel 'Speedup'
set key left top
set grid ytics
set xtics (1, 2, 4, 8, 16, 32)
set logscale y 2
set yrange [0.8:40]
set ytics (1, 2, 4, 8, 16, 32)
plot 'student-java/stage1-report-data/speedup-q11.dat' using 1:2 with linespoints lw 2 pt 7 title 'Static', \
     'student-java/stage1-report-data/speedup-q11.dat' using 1:3 with linespoints lw 2 pt 5 title 'Dynamic (chunk 256)', \
     'student-java/stage1-report-data/speedup-q11.dat' using 1:4 with lines dt 2 lw 1 title 'Ideal'
