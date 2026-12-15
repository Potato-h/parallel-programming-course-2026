package lab3;

final class IndexKeys {
    private IndexKeys() {}

    public record AirportTime(int airportId, int departureMinute) {}
    public record RouteTime(int fromAirportId, int toAirportId, int departureMinute) {}

    public static final Index.IndexKey<AirportTime> BY_AIRPORT_TIME = new Index.IndexKey<>() {
        @Override
        public int compare(Schedule s, int left, int right) {
            int c = Integer.compare(s.from(left), s.from(right));
            if (c == 0) c = Integer.compare(s.dep(left), s.dep(right));
            return c == 0 ? Integer.compare(left, right) : c;
        }

        @Override
        public int compareKey(Schedule s, int id, AirportTime key) {
            int c = Integer.compare(s.from(id), key.airportId());
            return c == 0 ? Integer.compare(s.dep(id), key.departureMinute()) : c;
        }
    };

    public static final Index.IndexKey<RouteTime> BY_ROUTE_TIME = new Index.IndexKey<>() {
        @Override
        public int compare(Schedule s, int left, int right) {
            int c = Integer.compare(s.from(left), s.from(right));
            if (c == 0) c = Integer.compare(s.to(left), s.to(right));
            if (c == 0) c = Integer.compare(s.dep(left), s.dep(right));
            return c == 0 ? Integer.compare(left, right) : c;
        }

        @Override
        public int compareKey(Schedule s, int id, RouteTime key) {
            int c = Integer.compare(s.from(id), key.fromAirportId());
            if (c == 0) c = Integer.compare(s.to(id), key.toAirportId());
            return c == 0 ? Integer.compare(s.dep(id), key.departureMinute()) : c;
        }
    };
}
