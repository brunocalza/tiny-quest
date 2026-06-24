package io.tinyquest.part2;

import common.ColumnType;

import java.io.Closeable;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Comparator;
import java.util.stream.Stream;

public class TableWriter implements Closeable {

    private final Schema schema;
    private final Path tableDir;

    private Partition currentPartition;
    private ColumnWriter[] cols;
    private final SymbolDictionary[] dicts;
    private long lastTs;
    private boolean rowOpen = false;

    private TableWriter(Schema schema, Path tableDir, long lastTs, SymbolDictionary[] dicts) {
        this.schema = schema;
        this.tableDir = tableDir;
        this.lastTs = lastTs;
        this.dicts = dicts;
    }

    public static TableWriter open(Path root, Schema schema) throws IOException {
        Path tableDir = root.resolve(schema.tableName());
        long lastTs = lastCommittedTimestamp(tableDir, schema);
        return new TableWriter(schema, tableDir, lastTs, openDictionaries(tableDir, schema));
    }

    private static SymbolDictionary[] openDictionaries(Path tableDir, Schema schema) throws IOException {
        SymbolDictionary[] dicts = new SymbolDictionary[schema.columnCount()];
        for (int i = 0; i < schema.columnCount(); i++) {
            if (schema.column(i).type() == ColumnType.SYMBOL) {
                dicts[i] = SymbolDictionary.open(tableDir, schema.column(i).name());
            }
        }
        return dicts;
    }

    private static long lastCommittedTimestamp(Path tableDir, Schema schema) throws IOException {
        if (!Files.isDirectory(tableDir)) {
            return Long.MIN_VALUE;
        }
        Partition latest;
        try (Stream<Path> entries = Files.list(tableDir)) {
            latest = entries
                    .filter(Files::isDirectory)
                    .map(p -> Partition.parse(p.getFileName().toString(), schema.partitionBy()))
                    .max(Comparator.naturalOrder())
                    .orElse(null);
        }
        if (latest == null) {
            return Long.MIN_VALUE;
        }
        Path tsPath = tableDir.resolve(latest.name()).resolve(schema.column(schema.timestampIdx()).name() + ".d");
        long size = Files.size(tsPath);
        if (size < Long.BYTES) {
            return Long.MIN_VALUE;
        }
        ByteBuffer buf = ByteBuffer.allocate(Long.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        try (FileChannel ch = FileChannel.open(tsPath, StandardOpenOption.READ)) {
            ch.read(buf, size - Long.BYTES);
        }
        buf.flip();
        return buf.getLong();
    }

    public TableWriter row(long ts) throws IOException {
        if (rowOpen) {
            throw new IllegalStateException("row() called inside an open row; missing append()?");
        }
        if (ts < lastTs) {
            throw new IllegalStateException("out-of-order ts: row=" + ts + " last=" + lastTs);
        }
        Partition p = Partition.of(ts, schema.partitionBy());
        if (cols == null || !p.equals(currentPartition)) {
            switchPartition(p);
        }
        cols[schema.timestampIdx()].putLong(ts);
        lastTs = ts;
        rowOpen = true;
        return this;
    }

    public TableWriter putDouble(int col, double value) throws IOException {
        column(col, ColumnType.DOUBLE).putDouble(value);
        return this;
    }

    public TableWriter putSymbol(int col, String value) throws IOException {
        column(col, ColumnType.SYMBOL).putSymbol(value);
        return this;
    }

    public TableWriter putVarchar(int col, String value) throws IOException {
        ColumnWriter w = column(col, ColumnType.VARCHAR);
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        w.putVarchar(bytes, 0, bytes.length);
        return this;
    }

    public void append() {
        if (!rowOpen) throw new IllegalStateException("append() without row()");
        rowOpen = false;
    }

    @Override
    public void close() throws IOException {
        IOException first = null;
        try {
            closeColumns();
        } catch (IOException e) {
            first = e;
        }
        for (SymbolDictionary dict : dicts) {
            if (dict == null) continue;
            try {
                dict.close();
            } catch (IOException e) {
                if (first == null) first = e; else first.addSuppressed(e);
            }
        }
        if (first != null) throw first;
    }

    private void switchPartition(Partition p) throws IOException {
        closeColumns();
        Path partitionDir = tableDir.resolve(p.name());
        Files.createDirectories(partitionDir);
        ColumnWriter[] next = new ColumnWriter[schema.columnCount()];
        for (int i = 0; i < schema.columnCount(); i++) {
            next[i] = ColumnWriter.openForAppend(partitionDir, schema.column(i), dicts[i]);
        }
        cols = next;
        currentPartition = p;
    }

    private void closeColumns() throws IOException {
        if (cols == null) {
            return;
        }
        IOException first = null;
        for (ColumnWriter col : cols) {
            try {
                col.close();
            } catch (IOException e) {
                if (first == null) first = e; else first.addSuppressed(e);
            }
        }
        cols = null;
        if (first != null) throw first;
    }

    private ColumnWriter column(int col, ColumnType expected) {
        if (!rowOpen) {
            throw new IllegalStateException("put outside an open row");
        }
        if (col == schema.timestampIdx()) {
            throw new IllegalArgumentException("set timestamp via row(), not put on col " + col);
        }
        ColumnType t = schema.column(col).type();
        if (t != expected) {
            throw new IllegalArgumentException("col " + col + " is " + t + ", not " + expected);
        }
        return cols[col];
    }
}
