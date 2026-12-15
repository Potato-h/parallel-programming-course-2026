
set terminal svg size 1200,500 dynamic enhanced font 'sans,11'
set output 'student-java/stage1-report-data/work-q6.svg'
set multiplot layout 1,2 title 'Q6: complete routes handled by each worker (16 threads)'
set style fill solid 0.8 border -1
set boxwidth 0.75
set xlabel 'Worker'
set ylabel 'Routes'
set yrange [0:48699719.64]
set xtics 0,2,15
set grid ytics
set key off
set title 'Static first-flight ranges'
plot 'student-java/stage1-report-data/work-static.dat' using 1:2 with boxes lc rgb '#4477aa'
set title 'Dynamic second-flight chunks (256)'
plot 'student-java/stage1-report-data/work-dynamic.dat' using 1:2 with boxes lc rgb '#ee7733'
unset multiplot
