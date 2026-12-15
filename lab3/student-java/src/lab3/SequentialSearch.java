package lab3;

public final class SequentialSearch implements Stage1Search {
    private final Schedule schedule;
    private final Index<IndexKeys.AirportTime> departures;
    private final Index<IndexKeys.RouteTime> segments;
    private long[] workByWorker = new long[0];

    public SequentialSearch(Schedule schedule, Index<IndexKeys.AirportTime> departures,
                            Index<IndexKeys.RouteTime> segments) {
        this.schedule = schedule;
        this.departures = departures;
        this.segments = segments;
    }

    @Override public Result search(Query query) {
        RouteDfs dfs = new RouteDfs(schedule, departures, segments, query, 0);
        dfs.scan(0, dfs.firstFlights.size());
        Result result = dfs.result();
        workByWorker = new long[] {result.count()};
        return result;
    }

    @Override public long[] workByWorker() { return workByWorker.clone(); }
}
