package io.tinyquest.part2;

import common.ColumnType;
import common.PartitionUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TableWriterTest {

    @TempDir
    Path root;

    @Test
    void writesAcrossTwoPartitions() throws Exception {
        Schema schema = new Schema(
                "trades",
                List.of(
                        new Column("ts", ColumnType.TIMESTAMP),
                        new Column("price", ColumnType.DOUBLE),
                        new Column("sym", ColumnType.SYMBOL),
                        new Column("note", ColumnType.VARCHAR)),
                0,
                PartitionUnit.DAY);

        long d10a = micros("2026-06-10T09:00:00Z");
        long d10b = micros("2026-06-10T23:00:00Z");
        long d11a = micros("2026-06-11T00:30:00Z");
        long d11b = micros("2026-06-11T05:00:00Z");

        Engine db = new Engine(root.toString());
        db.createTable(schema);
        try (TableWriter w = db.getWriter("trades")) {
            w.row(d10a).putDouble(1, 1.0).putSymbol(2, "BTC").putVarchar(3, "a").append();
            w.row(d10b).putDouble(1, 2.5).putSymbol(2, "ETH").putVarchar(3, "this note is too long to inline").append();
            w.row(d11a).putDouble(1, 3.0).putSymbol(2, "BTC").putVarchar(3, "b").append();
            w.row(d11b).putDouble(1, 4.0).putSymbol(2, "SOL").putVarchar(3, "c").append();
        }

        Path tableDir = root.resolve("trades");
        assertTrue(Files.isDirectory(tableDir.resolve("2026-06-10")), "first partition dir");
        assertTrue(Files.isDirectory(tableDir.resolve("2026-06-11")), "second partition dir");

        Reader d10 = Reader.open(root, "trades", "2026-06-10");
        assertEquals(2, d10.rowCount());

        assertEquals(d10a, d10.getLong(0, 0));
        assertEquals(1.0, d10.getDouble(0, 1));
        assertEquals("BTC", d10.getSymbol(0, 2));
        assertEquals("a", d10.getVarchar(0, 3));

        assertEquals(d10b, d10.getLong(1, 0));
        assertEquals(2.5, d10.getDouble(1, 1));
        assertEquals("ETH", d10.getSymbol(1, 2));
        assertEquals("this note is too long to inline", d10.getVarchar(1, 3));

        Reader d11 = Reader.open(root, "trades", "2026-06-11");
        assertEquals(2, d11.rowCount());

        assertEquals(d11a, d11.getLong(0, 0));
        assertEquals(3.0, d11.getDouble(0, 1));
        assertEquals("BTC", d11.getSymbol(0, 2));
        assertEquals("b", d11.getVarchar(0, 3));

        assertEquals(d11b, d11.getLong(1, 0));
        assertEquals(4.0, d11.getDouble(1, 1));
        assertEquals("SOL", d11.getSymbol(1, 2));
        assertEquals("c", d11.getVarchar(1, 3));
    }

    private static long micros(String iso) {
        Instant i = Instant.parse(iso);
        return i.getEpochSecond() * 1_000_000L + i.getNano() / 1_000;
    }
}
