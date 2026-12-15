package lab3;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ForkJoinTask;

import lab3.IndexKeys.AirportTime;
import lab3.IndexKeys.RouteTime;
import lab3.Stage1Search.Query;
import lab3.Stage1Search.Result;
import lab3.Stage1Search.Route;

/** One query. Each worker accumulates its own routes until the search finishes. */
final class RouteDfs {
    private static final int MAX_EDGES = 3;
    private final Schedule schedule;
    private final Index<AirportTime> departures;
    private final Index<RouteTime> segments;
    private final Query query;
    private final int chunk; // Zero disables splitting.
    private final ConcurrentHashMap<Thread, TopRoutes> workers = new ConcurrentHashMap<>();
    final Index.Subset firstFlights;

    RouteDfs(Schedule schedule, Index<AirportTime> departures, Index<RouteTime> segments,
             Query query, int chunk) {
        this.schedule = schedule;
        this.departures = departures;
        this.segments = segments;
        this.query = query;
        this.chunk = chunk;
        int start = query.day() * 1440;
        int end = query.fromId() == query.toId() ? start : start + 1440;
        firstFlights = departures.find(new AirportTime(query.fromId(), start), new AirportTime(query.fromId(), end));
    }

    void scan(int begin, int end) {
        dfs(query.fromId(), firstFlights, begin, end, new int[MAX_EDGES], 0, 0, 0, worker());
    }

    private TopRoutes worker() {
        return workers.computeIfAbsent(Thread.currentThread(), thread -> new TopRoutes());
    }

    private void dfs(int airport, Index.Subset flights, int begin, int end,
                     int[] path, int depth, long price, int firstDeparture, TopRoutes out) {
        // Let other workers steal a range while keeping the local queue short.
        if (chunk > 0 && end - begin > chunk && ForkJoinTask.getSurplusQueuedTaskCount() <= 2) {
            int middle = begin + (end - begin) / 2;
            int[] otherPath = path.clone();
            var other = ForkJoinTask.adapt(() ->
                    dfs(airport, flights, middle, end, otherPath, depth, price, firstDeparture, worker())).fork();
            try {
                dfs(airport, flights, begin, middle, path, depth, price, firstDeparture, out);
            } finally {
                other.join();
            }
            return;
        }

        for (int i = begin; i < end; i++) {
            int flight = flights.get(i);
            // The index already restricts the last edge to the unvisited destination.
            int next = schedule.to(flight);
            if (next == query.fromId() || next == airport) continue;
            int arrival = schedule.arr(flight);
            int departure = depth == 0 ? schedule.dep(flight) : firstDeparture;
            long totalPrice = price + schedule.price(flight);
            path[depth] = flight;
            if (next == query.toId()) {
                out.count++;
                out.keep(totalPrice, arrival - departure, path[0],
                        depth >= 1 ? path[1] : -1, depth >= 2 ? path[2] : -1);
            } else {
                int lower = arrival + 60, upper = arrival + 361;
                Index.Subset nextFlights = depth == 0
                        ? departures.find(new AirportTime(next, lower), new AirportTime(next, upper))
                        : segments.find(new RouteTime(next, query.toId(), lower),
                                        new RouteTime(next, query.toId(), upper));
                dfs(next, nextFlights, 0, nextFlights.size(), path, depth + 1, totalPrice, departure, out);
            }
        }
    }

    Result result() {
        TopRoutes combined = new TopRoutes();
        for (TopRoutes worker : workers.values()) {
            combined.count += worker.count;
            for (int i = 0; i < worker.size; i++) {
                Route route = worker.top[i];
                combined.keep(route.price(), route.durationMinutes(), route.firstId(), route.secondId(), route.thirdId());
            }
        }
        return new Result(combined.count, List.of(Arrays.copyOf(combined.top, combined.size)));
    }

    long[] workByWorker(int threads) {
        long[] counts = workers.entrySet().stream()
                .sorted(Comparator.comparingLong(entry -> entry.getKey().threadId()))
                .mapToLong(entry -> entry.getValue().count)
                .toArray();
        return Arrays.copyOf(counts, threads);
    }

    private static final class TopRoutes {
        private final Route[] top = new Route[10];
        private int size;
        private long count;

        void keep(long price, int duration, int first, int second, int third) {
            if (size == top.length && compare(top[size - 1], price, duration, first, second, third) <= 0) return;
            int position = Math.min(size, top.length - 1);
            while (position > 0 && compare(top[position - 1], price, duration, first, second, third) > 0) {
                top[position] = top[position - 1];
                position--;
            }
            top[position] = new Route(price, duration, first, second, third);
            if (size < top.length) size++;
        }

        private static int compare(Route route, long price, int duration, int first, int second, int third) {
            int c = Long.compare(route.price(), price);
            if (c == 0) c = Integer.compare(route.durationMinutes(), duration);
            if (c == 0) c = Integer.compare(route.firstId(), first);
            if (c == 0) c = Integer.compare(route.secondId(), second);
            if (c == 0) c = Integer.compare(route.thirdId(), third);
            return c;
        }
    }
}
