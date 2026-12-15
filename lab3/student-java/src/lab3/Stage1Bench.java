package lab3;

import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Reproducible stage 1 measurements. Run from the lab3 directory. */
public final class Stage1Bench {
    private static final int[] QUERY_NUMBERS = {1, 2, 6, 11};
    private static final int[] CHUNKS = {1, 16, 256, 4096, 65536};
    private static final int DEFAULT_CHUNK = 256;

    private Stage1Bench() {}

    public static void main(String[] args) throws Exception {
        Path scheduleFile = Path.of("data/schedule.bin");
        Path queryFile = Path.of("data/queries.txt");
        Path outputDir = Path.of("student-java/stage1-forkjoin-data");
        int warmups = 2, runs = 5;
        for (int i = 0; i < args.length; i++) {
            if (i + 1 == args.length) throw new IllegalArgumentException("missing value for " + args[i]);
            String name = args[i], value = args[++i];
            switch (name) {
                case "--schedule" -> scheduleFile = Path.of(value);
                case "--queries" -> queryFile = Path.of(value);
                case "--out" -> outputDir = Path.of(value);
                case "--warmups" -> warmups = Integer.parseInt(value);
                case "--runs" -> runs = Integer.parseInt(value);
                default -> throw new IllegalArgumentException("unknown option: " + name);
            }
        }
        if (warmups < 1 || runs < 5) throw new IllegalArgumentException("use at least one warmup and five runs");

        int p = Runtime.getRuntime().availableProcessors();
        List<Integer> threadCounts = threadCounts(p);
        Files.createDirectories(outputDir);
        Schedule schedule = Schedule.open(scheduleFile);
        Index<IndexKeys.AirportTime> departures = Index.build(schedule, IndexKeys.BY_AIRPORT_TIME);
        Index<IndexKeys.RouteTime> segments = Index.build(schedule, IndexKeys.BY_ROUTE_TIME);
        List<Stage1Search.Query> allQueries = Stage1Main.readQueries(queryFile, schedule);
        List<Stage1Search.Query> queries = new ArrayList<>();
        for (int number : QUERY_NUMBERS) queries.add(allQueries.get(number - 1));
        Map<Integer, Stage1Search.Result> reference = new HashMap<>();

        try (PrintWriter times = new PrintWriter(Files.newBufferedWriter(outputDir.resolve("times.csv")));
             PrintWriter work = new PrintWriter(Files.newBufferedWriter(outputDir.resolve("work.csv")))) {
            times.println("kind,query,impl,threads,chunk,run,ms,count");
            work.println("query,impl,threads,chunk,worker,routes");

            try (Stage1Search search = new SequentialSearch(schedule, departures, segments)) {
                for (Stage1Search.Query query : queries) {
                    measure("speed", "seq", 1, 0, query, search, warmups, runs, reference, times, null);
                }
            }
            for (int threads : threadCounts) {
                try (Stage1Search search = new StaticSearch(schedule, departures, segments, threads)) {
                    for (Stage1Search.Query query : queries) {
                        measure("speed", "static", threads, 0, query, search, warmups, runs,
                                reference, times, threads == p && query.number() == 6 ? work : null);
                    }
                }
                try (Stage1Search search = new ForkJoinSearch(schedule, departures, segments, threads, DEFAULT_CHUNK)) {
                    for (Stage1Search.Query query : queries) {
                        measure("speed", "forkjoin", threads, DEFAULT_CHUNK, query, search, warmups, runs,
                                reference, times, threads == p && query.number() == 6 ? work : null);
                    }
                }
            }
            Stage1Search.Query heavy = queries.get(0);
            for (int chunk : CHUNKS) {
                try (Stage1Search search = new ForkJoinSearch(schedule, departures, segments, p, chunk)) {
                    measure("threshold", "forkjoin", p, chunk, heavy, search, warmups, runs,
                            reference, times, null);
                }
            }
        }
        try (PrintWriter meta = new PrintWriter(Files.newBufferedWriter(outputDir.resolve("meta.txt")))) {
            meta.printf("logical_cpus=%d%nthreads=%s%nqueries=%s%nchunks=%s%n", p, threadCounts,
                    Arrays.toString(QUERY_NUMBERS), Arrays.toString(CHUNKS));
            meta.printf("warmups=%d%nruns=%d%ndefault_chunk=%d%njava=%s%nos=%s%n", warmups, runs,
                    DEFAULT_CHUNK, System.getProperty("java.version"), System.getProperty("os.name"));
        }
        System.err.println("wrote " + outputDir);
    }

    private static List<Integer> threadCounts(int p) {
        List<Integer> counts = new ArrayList<>();
        for (int n = 1; n < p; n *= 2) counts.add(n);
        if (counts.isEmpty() || counts.get(counts.size() - 1) != p) counts.add(p);
        counts.add(2 * p);
        return counts;
    }

    private static void measure(String kind, String impl, int threads, int chunk,
                                Stage1Search.Query query, Stage1Search search, int warmups, int runs,
                                Map<Integer, Stage1Search.Result> reference, PrintWriter times, PrintWriter work) {
        for (int i = 0; i < warmups; i++) verify(query, search.search(query), reference, impl);
        double[] samples = new double[runs];
        for (int i = 0; i < runs; i++) {
            long started = System.nanoTime();
            Stage1Search.Result result = search.search(query);
            samples[i] = (System.nanoTime() - started) / 1_000_000.0;
            verify(query, result, reference, impl);
            times.printf(Locale.ROOT, "%s,Q%d,%s,%d,%d,%d,%.3f,%d%n", kind, query.number(), impl,
                    threads, chunk, i + 1, samples[i], result.count());
        }
        times.flush();
        if (work != null) {
            long[] workers = search.workByWorker();
            for (int i = 0; i < workers.length; i++) {
                work.printf(Locale.ROOT, "Q%d,%s,%d,%d,%d,%d%n", query.number(), impl,
                        threads, chunk, i, workers[i]);
            }
            work.flush();
        }
        Arrays.sort(samples);
        double median = samples[runs / 2];
        if (runs % 2 == 0) median = (samples[runs / 2 - 1] + samples[runs / 2]) / 2;
        System.err.printf(Locale.ROOT, "%s Q%d %-7s threads=%2d chunk=%5d median=%.3f ms%n",
                kind, query.number(), impl, threads, chunk, median);
    }

    private static void verify(Stage1Search.Query query, Stage1Search.Result actual,
                               Map<Integer, Stage1Search.Result> reference, String impl) {
        if (impl.equals("seq")) {
            Stage1Search.Result previous = reference.putIfAbsent(query.number(), actual);
            if (previous != null && !actual.equals(previous)) {
                throw new IllegalStateException("unstable sequential result for Q" + query.number());
            }
        } else if (!actual.equals(reference.get(query.number()))) {
            throw new IllegalStateException("wrong result for Q" + query.number() + " in " + impl);
        }
    }
}
