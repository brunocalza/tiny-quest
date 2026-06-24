package io.tinyquest.part1;

import common.ColumnType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TableWriterTest {

    @TempDir
    Path root;

    @Test
    void writeThenReadBack() throws Exception {
        Schema schema = new Schema(
                "trades",
                List.of(
                        new Column("ts", ColumnType.TIMESTAMP),
                        new Column("price", ColumnType.DOUBLE),
                        new Column("sym", ColumnType.SYMBOL),
                        new Column("note", ColumnType.VARCHAR)),
                0);

        long t0 = micros("2026-06-10T10:00:00Z");
        long t1 = micros("2026-06-10T10:00:01Z");
        long t2 = micros("2026-06-10T10:00:02Z");
        long t3 = micros("2026-06-10T10:00:03Z");

        Engine db = new Engine(root.toString());
        db.createTable(schema);
        try (TableWriter w = db.getWriter("trades")) {
            w.row(t0).putDouble(1, 1.0).putSymbol(2, "BTC").putVarchar(3, "hi").append();
            w.row(t1).putDouble(1, 2.5).putSymbol(2, "ETH").putVarchar(3, "this note is too long to inline").append();
            w.row(t2).putDouble(1, -3.0).putSymbol(2, "BTC").putVarchar(3, "x").append();
        }

        try (TableWriter w = db.getWriter("trades")) {
            w.row(t3).putDouble(1, 4.0).putSymbol(2, "BTC").putVarchar(3, "more").append();
        }

        Reader r = Reader.open(root, "trades");
        assertEquals(4, r.rowCount());

        assertEquals(t0, r.getLong(0, 0));
        assertEquals(1.0, r.getDouble(0, 1));
        assertEquals("BTC", r.getSymbol(0, 2));
        assertEquals("hi", r.getVarchar(0, 3));

        assertEquals(t1, r.getLong(1, 0));
        assertEquals(2.5, r.getDouble(1, 1));
        assertEquals("ETH", r.getSymbol(1, 2));
        assertEquals("this note is too long to inline", r.getVarchar(1, 3));

        assertEquals(t2, r.getLong(2, 0));
        assertEquals(-3.0, r.getDouble(2, 1));
        assertEquals("BTC", r.getSymbol(2, 2));
        assertEquals("x", r.getVarchar(2, 3));

        assertEquals(t3, r.getLong(3, 0));
        assertEquals(4.0, r.getDouble(3, 1));
        assertEquals("BTC", r.getSymbol(3, 2));
        assertEquals("more", r.getVarchar(3, 3));
    }

    private static long micros(String iso) {
        Instant i = Instant.parse(iso);
        return i.getEpochSecond() * 1_000_000L + i.getNano() / 1_000;
    }
}
