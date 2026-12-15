package lab3;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class Stage1Main {
    private Stage1Main() {}

    public static void main(String[] args) throws Exception {
        Options options = Options.parse(args);
        if (options.help) {
            System.out.println(Options.usage());
            return;
        }

        Schedule schedule = Schedule.open(options.schedule);
        Index<IndexKeys.AirportTime> departures = Index.build(schedule, IndexKeys.BY_AIRPORT_TIME);
        Index<IndexKeys.RouteTime> segments = Index.build(schedule, IndexKeys.BY_ROUTE_TIME);
        List<Stage1Search.Query> queries = readQueries(options.queries, schedule);
        if (options.queryNumber > queries.size()) {
            throw new IllegalArgumentException("query Q" + options.queryNumber + " does not exist");
        }
        try (Stage1Search search = createSearch(options, schedule, departures, segments)) {
            for (Stage1Search.Query query : queries) {
                if (options.queryNumber != -1 && query.number() != options.queryNumber) continue;
                long started = System.nanoTime();
                Stage1Search.Result result = search.search(query);
                double milliseconds = (System.nanoTime() - started) / 1_000_000.0;
                System.out.printf(Locale.ROOT, "Q%d %s %s %d count=%d ms=%.3f%n",
                        query.number(), query.from(), query.to(), query.day(), result.count(), milliseconds);
                for (Stage1Search.Route route : result.top()) {
                    System.out.printf(Locale.ROOT, "  %d %d %d%s%s%n", route.price(), route.durationMinutes(),
                            route.firstId(), route.secondId() < 0 ? "" : "-" + route.secondId(),
                            route.thirdId() < 0 ? "" : "-" + route.thirdId());
                }
                if (options.stats) {
                    long[] work = search.workByWorker();
                    for (int i = 0; i < work.length; i++) {
                        System.err.printf(Locale.ROOT, "WORK impl=%s query=Q%d worker=%d routes=%d%n",
                                options.impl, query.number(), i, work[i]);
                    }
                }
            }
        }
    }

    private static Stage1Search createSearch(Options options, Schedule schedule,
                                             Index<IndexKeys.AirportTime> departures,
                                             Index<IndexKeys.RouteTime> segments) {
        return switch (options.impl) {
            case "seq" -> {
                if (options.threads != 1) throw new IllegalArgumentException("seq requires --threads 1");
                yield new SequentialSearch(schedule, departures, segments);
            }
            case "static" -> new StaticSearch(schedule, departures, segments, options.threads);
            case "forkjoin" -> new ForkJoinSearch(schedule, departures, segments, options.threads, options.chunk);
            default -> throw new IllegalArgumentException("unknown --impl: " + options.impl
                    + " (available: seq, static, forkjoin)");
        };
    }

    static List<Stage1Search.Query> readQueries(Path file, Schedule schedule) throws Exception {
        List<Stage1Search.Query> queries = new ArrayList<>();
        for (String line : Files.readAllLines(file)) {
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] parts = line.split("\\s+");
            if (parts.length != 3) throw new IllegalArgumentException("invalid query: " + line);
            int fromId = schedule.airportId(parts[0]), toId = schedule.airportId(parts[1]);
            if (fromId < 0 || toId < 0) throw new IllegalArgumentException("unknown airport in query: " + line);
            int day = Integer.parseInt(parts[2]);
            if (day < 0 || day > 6) throw new IllegalArgumentException("invalid day in query: " + line);
            queries.add(new Stage1Search.Query(queries.size() + 1, parts[0], parts[1], day, fromId, toId));
        }
        return queries;
    }

    private static final class Options {
        String impl = "seq";
        Path schedule = Path.of("data/schedule.bin");
        Path queries = Path.of("data/queries.txt");
        int threads = 1;
        int chunk = 64;
        int queryNumber = -1;
        boolean help;
        boolean stats;

        static Options parse(String[] args) {
            Options o = new Options();
            for (int i = 0; i < args.length; i++) {
                if (args[i].equals("--help")) { o.help = true; continue; }
                if (args[i].equals("--stats")) { o.stats = true; continue; }
                if (i + 1 == args.length) throw new IllegalArgumentException("missing value for " + args[i]);
                String value = args[++i];
                switch (args[i - 1]) {
                    case "--impl" -> o.impl = value;
                    case "--schedule" -> o.schedule = Path.of(value);
                    case "--queries" -> o.queries = Path.of(value);
                    case "--threads" -> o.threads = Integer.parseInt(value);
                    case "--chunk" -> o.chunk = Integer.parseInt(value);
                    case "--query" -> o.queryNumber = Integer.parseInt(value.startsWith("Q") ? value.substring(1) : value);
                    default -> throw new IllegalArgumentException("unknown option: " + args[i - 1]);
                }
            }
            if (o.threads < 1 || o.chunk < 1 || o.queryNumber == 0 || o.queryNumber < -1) {
                throw new IllegalArgumentException("threads, chunk and query number must be positive");
            }
            return o;
        }

        static String usage() {
            return "Usage: java -cp student-java/out lab3.Stage1Main "
                    + "[--impl seq|static|forkjoin] [--threads N] [--chunk N] "
                    + "[--schedule data/schedule.bin] [--queries data/queries.txt] [--query Q1] [--stats]";
        }
    }
}
