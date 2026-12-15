package lab3;

import java.util.List;

public interface Stage1Search extends AutoCloseable {
    Result search(Query query);

    /** Complete routes found by each worker during the most recent query. */
    long[] workByWorker();

    @Override default void close() {}

    record Query(int number, String from, String to, int day, int fromId, int toId) {}

    /// Missing second and third flight IDs are represented by -1.
    record Route(long price, int durationMinutes, int firstId, int secondId, int thirdId) {}

    record Result(long count, List<Route> top) {}
}
