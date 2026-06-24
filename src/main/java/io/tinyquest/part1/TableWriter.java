package io.tinyquest.part1;

import common.ColumnType;

import java.io.Closeable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class TableWriter implements Closeable {
    private static final String DEFAULT_PARTITION = "default";

    private final Schema schema;
    private final ColumnWriter[] cols;
    private final SymbolDictionary[] dicts;
    private long lastTs = Long.MIN_VALUE;
    private boolean rowOpen = false;

    private TableWriter(Schema schema, ColumnWriter[] cols, SymbolDictionary[] dicts) {
        this.schema = schema;
        this.cols = cols;
        this.dicts = dicts;
    }

    public static TableWriter open(Path root, Schema schema) throws IOException {
        Path tableDir = root.resolve(schema.tableName());
        Path partitionDir = tableDir.resolve(DEFAULT_PARTITION);
        Files.createDirectories(partitionDir);

        SymbolDictionary[] dicts = openDictionaries(tableDir, schema);
        ColumnWriter[] cols = new ColumnWriter[schema.columnCount()];
        for (int i = 0; i < schema.columnCount(); i++) {
            cols[i] = ColumnWriter.openForAppend(partitionDir, schema.column(i), dicts[i]);
        }
        return new TableWriter(schema, cols, dicts);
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

    public TableWriter row(long ts) throws IOException {
        if (rowOpen) {
            throw new IllegalStateException("row() called inside an open row; missing append()?");
        }
        if (ts < lastTs) {
            throw new IllegalStateException("out-of-order ts: row=" + ts + " last=" + lastTs);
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
        for (ColumnWriter col : cols) {
            try {
                col.close();
            } catch (IOException e) {
                if (first == null) first = e; else first.addSuppressed(e);
            }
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
