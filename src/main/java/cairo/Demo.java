package cairo;

import io.questdb.cairo.CairoConfiguration;
import io.questdb.cairo.CairoEngine;
import io.questdb.cairo.ColumnType;
import io.questdb.cairo.DefaultCairoConfiguration;
import io.questdb.cairo.PartitionBy;
import io.questdb.cairo.TableToken;
import io.questdb.cairo.TableWriter;
import io.questdb.cairo.security.AllowAllSecurityContext;
import io.questdb.cairo.vm.Vm;
import io.questdb.cairo.vm.api.MemoryMARW;
import io.questdb.std.str.Utf8StringSink;
import io.questdb.test.cairo.TableModel;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

public final class Demo {

    private static void appendRow(TableWriter w, Utf8StringSink note, long ts, double price, String sym, String text) {
        TableWriter.Row row = w.newRow(ts);
        row.putDouble(1, price);
        row.putSym(2, sym);
        note.clear();
        note.put(text);
        row.putVarchar(3, note);
        row.append();
    }

    private static long micros(String iso) {
        Instant i = Instant.parse(iso);
        return i.getEpochSecond() * 1_000_000L + i.getNano() / 1_000;
    }

    static void main(String[] args) throws Exception {
        Path root = args.length > 0 ? Path.of(args[0]) : Files.createTempDirectory("tinyquest-cairo-demo");

        CairoConfiguration config = new DefaultCairoConfiguration(root.toString());
        try (CairoEngine engine = new CairoEngine(config)) {
            TableToken token;
            try (io.questdb.std.str.Path path = new io.questdb.std.str.Path();
                 MemoryMARW mem = Vm.getCMARWInstance()) {
                TableModel model = new TableModel(config, "trades", PartitionBy.DAY)
                        .timestamp("ts")
                        .col("price", ColumnType.DOUBLE)
                        .col("sym", ColumnType.SYMBOL)
                        .col("note", ColumnType.VARCHAR);
                token = engine.createTable(AllowAllSecurityContext.INSTANCE, mem, path, false, model, false);
            }

            Utf8StringSink note = new Utf8StringSink();
            try (TableWriter w = engine.getWriter(token, "demo")) {
                appendRow(w, note, micros("2026-06-10T10:00:00Z"), 1.0, "BTC", "hi");
                appendRow(w, note, micros("2026-06-10T10:00:01Z"), 2.5, "ETH", "this note is too long to inline");
                appendRow(w, note, micros("2026-06-10T10:00:02Z"), -3.0, "BTC", "x");

                appendRow(w, note, micros("2026-06-11T10:00:00Z"), 4.0, "SOL", "next day");
                appendRow(w, note, micros("2026-06-11T10:00:01Z"), 5.5, "BTC", "y");
                appendRow(w, note, micros("2026-06-11T10:00:02Z"), -6.0, "ETH", "z");
                w.commit();
            }
        }

        System.out.println("trades written to " + root.resolve("trades"));
    }
}
