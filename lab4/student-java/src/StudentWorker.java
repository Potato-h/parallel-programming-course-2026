import java.util.HashMap;
import java.util.HashSet;
import java.util.Optional;

final class StudentWorker {
    static int partition(String category, int partitions) {
        return Math.floorMod(category.hashCode(), partitions);
    }

    static void map(Broker.Chunk chunk, int partitions, int level, Broker broker) throws Exception {
        switch (level) {
            case 1 -> {
                for (var row : chunk.rows()) {
                    var purchase = Purchase.parse(row);
                    if (purchase.isPresent() && purchase.get().status == Status.PAID) {
                        var paid = purchase.get();
                        broker.append(
                            partition(paid.category, partitions), 
                            paid.orderId,
                            paid.category, 
                            paid.amount
                        );
                    }
                }
                broker.ack(chunk.tag());
            }
            case 2 -> {
                var combine = new HashMap<String, Long>();

                for (var row : chunk.rows()) {
                    var purchase = Purchase.parse(row);
                    if (purchase.isPresent() && purchase.get().status == Status.PAID) {
                        var paid = purchase.get();
                        var old = combine.computeIfAbsent(paid.category, key -> 0L);
                        combine.put(paid.category, old + paid.amount());
                    }
                }

                for (var entry : combine.entrySet()) {
                    var category = entry.getKey();
                    broker.append(
                        partition(category, partitions), 
                        "%s:%s".formatted(chunk.id(), category), 
                        category, 
                        entry.getValue()
                    );
                }

                broker.ack(chunk.tag());
            }
            case 3, 4 -> {
                var combine = new HashMap<String, Long>();

                events: for (var row : chunk.rows()) {
                    var purchase = Purchase.parse(row);
                    if (purchase.isEmpty()) {
                        broker.dlq(row);
                        continue events;
                    }

                    var event = purchase.get();
                    switch (event.status()) {
                        case PAID -> {
                            var old = combine.computeIfAbsent(event.category, key -> 0L);
                            combine.put(event.category, old + event.amount());    
                        }
                        case PENDING, CANCELLED -> { continue events; }
                    }
                }

                for (var entry : combine.entrySet()) {
                    var category = entry.getKey();
                    broker.append(
                        partition(category, partitions), 
                        "%s:%s".formatted(chunk.id(), category), 
                        category, 
                        entry.getValue()
                    );
                }

                broker.ack(chunk.tag());
            }
        }
    }

    static void reduce(int partition, int level, Broker broker) throws Exception {
        switch (level) {
            case 1, 2, 3 -> {
                var result = new HashMap<String, Long>();
                var offset = broker.offset(partition);

                handle: while (true) {
                    var batch = broker.read(partition, offset, 64);
                    switch (batch.state()) {
                        case RECORDS -> {
                            for (var r : batch.records()) {
                                var old = result.computeIfAbsent(r.category(), key -> 0L);
                                result.put(r.category(), old + r.value());
                                offset = r.offset() + 1;
                            }

                            broker.commit(partition, offset);
                        }
                        case WAIT -> {
                            Thread.sleep(10);
                        }
                        case EOF -> {
                            break handle;
                        }
                    }
                }

                for (var entry : result.entrySet()) {
                    if (entry.getValue() != 0) {
                        broker.result(partition, entry.getKey(), entry.getValue());
                    }
                }
            }
            case 4 -> {
                var keys = new HashSet<String>();
                var result = new HashMap<String, Long>();
                var offset = broker.offset(partition);

                handle: while (true) {
                    var batch = broker.read(partition, offset, 64);
                    switch (batch.state()) {
                        case RECORDS -> {
                            for (var r : batch.records()) {
                                if (!keys.contains(r.key())) {
                                    var old = result.computeIfAbsent(r.category(), key -> 0L);
                                    result.put(r.category(), old + r.value());
                                    keys.add(r.key());
                                }
                                offset = r.offset() + 1;
                            }

                            broker.commit(partition, offset);
                        }
                        case WAIT -> {
                            Thread.sleep(10);
                        }
                        case EOF -> {
                            break handle;
                        }
                    }
                }

                for (var entry : result.entrySet()) {
                    if (entry.getValue() != 0) {
                        broker.result(partition, entry.getKey(), entry.getValue());
                    }
                }
            }
        }
    }

    record Purchase(String orderId, String category, long amount, Status status) {
        static Optional<Purchase> parse(String str) {
            String[] fields = str.split(",", -1);
            if (fields.length != 4 
                || fields[0].isBlank() 
                || fields[1].isBlank() 
                || fields[2].isEmpty()
            ) {
                return Optional.empty();
            }

            for (int i = 0; i < fields[2].length(); i++) {
                char digit = fields[2].charAt(i);
                if (digit < '0' || digit > '9') { 
                    return Optional.empty();
                }
            }
            try {
                return Optional.of(new Purchase(
                    fields[0], 
                    fields[1],
                    Long.parseLong(fields[2]), 
                    Status.valueOf(fields[3]))
                );
            } catch (IllegalArgumentException invalid) {
                return Optional.empty();
            }
        }
    }

    enum Status {
        PAID,
        PENDING,
        CANCELLED,
    }
}
