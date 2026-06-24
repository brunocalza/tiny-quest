package io.tinyquest.part2;

import common.ColumnType;
import common.PartitionUnit;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

public final class Demo {

    private static long micros(String iso) {
        Instant i = Instant.parse(iso);
        return i.getEpochSecond() * 1_000_000L + i.getNano() / 1_000;
    }

    static void main(String[] args) throws Exception {
        Path root = args.length > 0 ? Path.of(args[0]) : Files.createTempDirectory("tinyquest-demo");

        Schema schema = new Schema(
                "trades",
                List.of(
                        new Column("ts", ColumnType.TIMESTAMP),
                        new Column("price", ColumnType.DOUBLE),
                        new Column("sym", ColumnType.SYMBOL),
                        new Column("note", ColumnType.VARCHAR)),
                0,
                PartitionUnit.DAY);

        Engine db = new Engine(root.toString());
        db.createTable(schema);

        try (TableWriter w = db.getWriter("trades")) {
            w.row(micros("2026-06-10T10:00:00Z")).putDouble(1, 1.0).putSymbol(2, "BTC").putVarchar(3, "hi").append();
            w.row(micros("2026-06-10T10:00:01Z")).putDouble(1, 2.5).putSymbol(2, "ETH").putVarchar(3, "this note is too long to inline").append();
            w.row(micros("2026-06-10T10:00:02Z")).putDouble(1, -3.0).putSymbol(2, "BTC").putVarchar(3, "x").append();

            w.row(micros("2026-06-11T10:00:00Z")).putDouble(1, 4.0).putSymbol(2, "SOL").putVarchar(3, "next day").append();
            w.row(micros("2026-06-11T10:00:01Z")).putDouble(1, 5.5).putSymbol(2, "BTC").putVarchar(3, "y").append();
            w.row(micros("2026-06-11T10:00:02Z")).putDouble(1, -6.0).putSymbol(2, "ETH").putVarchar(3, "z").append();
        }

        System.out.println("trades written to " + root.resolve("trades"));
    }
}
