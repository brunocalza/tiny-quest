package io.tinyquest.part2;

import common.PartitionUnit;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

public record Partition(PartitionUnit unit, long lo) implements Comparable<Partition> {

    private static final long DAY_MICROS  = 86_400_000_000L;
    private static final long HOUR_MICROS =  3_600_000_000L;

    private static final DateTimeFormatter DAY_FMT  = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter HOUR_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd-HH");

    public long hi() {
        return switch (unit) {
            case DAY  -> lo + DAY_MICROS;
            case HOUR -> lo + HOUR_MICROS;
            default   -> throw new UnsupportedOperationException("unit not supported: " + unit);
        };
    }

    public String name() {
        LocalDateTime ldt = LocalDateTime.ofInstant(
                Instant.EPOCH.plus(lo, ChronoUnit.MICROS),
                ZoneOffset.UTC
        );
        return switch (unit) {
            case DAY  -> ldt.format(DAY_FMT);
            case HOUR -> ldt.format(HOUR_FMT);
            default   -> throw new UnsupportedOperationException("unit not supported: " + unit);
        };
    }

    public boolean contains(long ts) {
        return ts >= lo && ts < hi();
    }

    public Partition next() {
        return new Partition(unit, hi());
    }

    @Override
    public int compareTo(Partition o) {
        if (unit != o.unit) {
            throw new IllegalArgumentException("cannot compare partitions of different units: " + unit + " vs " + o.unit);
        }
        return Long.compare(lo, o.lo);
    }

    public static Partition of(long tsMicros, PartitionUnit unit) {
        long lo = switch (unit) {
            case DAY  -> Math.floorDiv(tsMicros, DAY_MICROS)  * DAY_MICROS;
            case HOUR -> Math.floorDiv(tsMicros, HOUR_MICROS) * HOUR_MICROS;
            default   -> throw new UnsupportedOperationException("unit not supported in M3: " + unit);
        };
        return new Partition(unit, lo);
    }

    public static Partition parse(String name, PartitionUnit unit) {
        Instant inst = switch (unit) {
            case DAY  -> LocalDate.parse(name, DAY_FMT).atStartOfDay(ZoneOffset.UTC).toInstant();
            case HOUR -> LocalDateTime.parse(name, HOUR_FMT).toInstant(ZoneOffset.UTC);
            default   -> throw new UnsupportedOperationException("unit not supported: " + unit);
        };
        return new Partition(unit, ChronoUnit.MICROS.between(Instant.EPOCH, inst));
    }
}
