package lab3;

import java.util.Arrays;
import java.util.Objects;

public final class Index<K> {
    private final Schedule schedule;
    private final IndexKey<K> ordering;
    private final int[] flightIds;

    private Index(Schedule schedule, IndexKey<K> ordering, int[] flightIds) {
        this.schedule = schedule;
        this.ordering = ordering;
        this.flightIds = flightIds;
    }

    public static <K> Index<K> build(Schedule schedule, IndexKey<K> ordering) {
        Integer[] sorted = new Integer[schedule.nFlights];
        for (int id = 0; id < sorted.length; id++) sorted[id] = id;
        Arrays.sort(sorted, (left, right) -> ordering.compare(schedule, left, right));

        int[] ids = new int[sorted.length];
        for (int i = 0; i < ids.length; i++) ids[i] = sorted[i];
        return new Index<>(schedule, ordering, ids);
    }

    /// All ids of flights in range [lower, upper)
    public Subset find(K lower, K upper) {
        int begin = lowerBound(0, flightIds.length, lower);
        int end = lowerBound(begin, flightIds.length, upper);
        return new Subset(flightIds, begin, end);
    }

    private int lowerBound(int begin, int end, K key) {
        while (begin < end) {
            int middle = (begin + end) / 2;
            if (ordering.compareKey(schedule, flightIds[middle], key) < 0) {
                begin = middle + 1;
            }
            else {
                end = middle;
            }
        }
        return begin;
    }

    public static final class Subset {
        private final int[] flightIds;
        private final int begin;
        private final int end;

        private Subset(int[] flightIds, int begin, int end) {
            this.flightIds = flightIds;
            this.begin = begin;
            this.end = end;
        }

        public int size() { return end - begin; }

        public int get(int position) {
            Objects.checkIndex(position, size());
            return flightIds[begin + position];
        }
    }

    public interface IndexKey<K> {
        int compare(Schedule schedule, int leftFlightId, int rightFlightId);

        int compareKey(Schedule schedule, int flightId, K key);
    }
}
