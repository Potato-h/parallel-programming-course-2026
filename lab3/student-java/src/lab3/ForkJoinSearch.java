package lab3;

import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinTask;
import java.util.concurrent.TimeUnit;

/** Splits large flight ranges at any depth of the DFS. */
public final class ForkJoinSearch implements Stage1Search {
    private final Schedule schedule;
    private final Index<IndexKeys.AirportTime> departures;
    private final Index<IndexKeys.RouteTime> segments;
    private final ForkJoinPool pool;
    private final int chunk;
    private long[] workByWorker = new long[0];

    public ForkJoinSearch(Schedule schedule, Index<IndexKeys.AirportTime> departures,
                          Index<IndexKeys.RouteTime> segments, int threads, int chunk) {
        this.schedule = schedule;
        this.departures = departures;
        this.segments = segments;
        this.chunk = chunk;
        // Keep the requested worker limit even if a join would normally add a spare.
        pool = new ForkJoinPool(threads, ForkJoinPool.defaultForkJoinWorkerThreadFactory, null,
                false, threads, threads, 1, saturated -> true, 60, TimeUnit.SECONDS);
    }

    @Override public Result search(Query query) {
        RouteDfs dfs = new RouteDfs(schedule, departures, segments, query, chunk);
        pool.invoke(ForkJoinTask.adapt(() -> dfs.scan(0, dfs.firstFlights.size())));
        workByWorker = dfs.workByWorker(pool.getParallelism());
        return dfs.result();
    }

    @Override public long[] workByWorker() { return workByWorker.clone(); }

    @Override public void close() { pool.close(); }
}
