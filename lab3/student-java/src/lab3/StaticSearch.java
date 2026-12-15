package lab3;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Fixed contiguous ranges of first flights, one range per worker. */
public final class StaticSearch implements Stage1Search {
    private final Schedule schedule;
    private final Index<IndexKeys.AirportTime> departures;
    private final Index<IndexKeys.RouteTime> segments;
    private final int threads;
    private final ExecutorService pool;
    private long[] workByWorker = new long[0];

    public StaticSearch(Schedule schedule, Index<IndexKeys.AirportTime> departures,
                        Index<IndexKeys.RouteTime> segments, int threads) {
        this.schedule = schedule;
        this.departures = departures;
        this.segments = segments;
        this.threads = threads;
        pool = Executors.newFixedThreadPool(threads);
    }

    @Override public Result search(Query query) {
        RouteDfs dfs = new RouteDfs(schedule, departures, segments, query, 0);
        int flights = dfs.firstFlights.size();
        List<Callable<Void>> jobs = new ArrayList<>(threads);
        for (int i = 0; i < threads; i++) {
            int begin = (int) ((long) flights * i / threads);
            int end = (int) ((long) flights * (i + 1) / threads);
            jobs.add(() -> {
                dfs.scan(begin, end);
                return null;
            });
        }
        try {
            for (var future : pool.invokeAll(jobs)) future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("stage 1 search interrupted", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("stage 1 worker failed", e.getCause());
        }
        workByWorker = dfs.workByWorker(threads);
        return dfs.result();
    }

    @Override public long[] workByWorker() { return workByWorker.clone(); }

    @Override public void close() { pool.close(); }
}
