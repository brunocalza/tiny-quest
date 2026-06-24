package io.tinyquest.part3;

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

    private static long micros(String iso) {
        Instant i = Instant.parse(iso);
        return i.getEpochSecond() * 1_000_000L + i.getNano() / 1_000;
    }

    @Test
    void testUncommittedWriteIsNotVisibleToReader() throws Exception {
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

        Engine db = new Engine(root.toString());
        db.createTable(schema);
        try (TableWriter w = db.getWriter("trades")) {
            w.row(d10a).putDouble(1, 1.0).putSymbol(2, "BTC").putVarchar(3, "a").append();
            w.row(d10b).putDouble(1, 2.5).putSymbol(2, "ETH").putVarchar(3, "this note is too long to inline").append();
            w.commit();
        }

        Path tableDir = root.resolve("trades");
        assertTrue(Files.isDirectory(tableDir.resolve("2026-06-10")), "partition dir");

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

        long d10c = micros("2026-06-10T23:30:00Z");
        try (TableWriter w = db.getWriter("trades")) {
            w.row(d10c).putDouble(1, 9.0).putSymbol(2, "BTC").putVarchar(3, "uncommitted").append();
        }

        Path tsFile = tableDir.resolve("2026-06-10").resolve("ts.d");
        assertEquals(3L * Long.BYTES, Files.size(tsFile), "uncommitted row was written to disk");

        Reader after = Reader.open(root, "trades", "2026-06-10");
        assertEquals(2, after.rowCount());
        assertEquals(d10b, after.getLong(1, 0));
    }
}
