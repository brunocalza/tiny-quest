package io.tinyquest.part3;

import common.ColumnType;

import java.io.Closeable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;

public class TableWriter implements Closeable {

    private final Schema schema;
    private final Path tableDir;

    private Partition currentPartition;
    private long currentRows;
    private ColumnWriter[] cols;
    private final SymbolDictionary[] dicts;
    private long lastTs;
    private boolean rowOpen = false;

    private final TxWriter txWriter;
    private final LinkedHashMap<Long, Long> partitionRows = new LinkedHashMap<>();

    private TableWriter(Schema schema, Path tableDir, TxReader txn, TxWriter txWriter, SymbolDictionary[] dicts) {
        this.schema = schema;
        this.tableDir = tableDir;
        this.txWriter = txWriter;
        this.lastTs = txn.lastTs();
        partitionRows.putAll(txn.partitions());
        this.dicts = dicts;
    }

    public static TableWriter open(Path root, Schema schema) throws IOException {
        Path tableDir = root.resolve(schema.tableName());
        TxReader txn = TxReader.read(tableDir);
        TxWriter txWriter = TxWriter.open(tableDir);
        return new TableWriter(schema, tableDir, txn, txWriter, openDictionaries(tableDir, schema, txn.symbolCounts()));
    }

    private static SymbolDictionary[] openDictionaries(Path tableDir, Schema schema, int[] committedSymbolCounts) throws IOException {
        SymbolDictionary[] dicts = new SymbolDictionary[schema.columnCount()];
        int symIdx = 0;
        for (int i = 0; i < schema.columnCount(); i++) {
            if (schema.column(i).type() == ColumnType.SYMBOL) {
                int committed = symIdx < committedSymbolCounts.length ? committedSymbolCounts[symIdx] : 0;
                dicts[i] = SymbolDictionary.open(tableDir, schema.column(i).name(), committed);
                symIdx++;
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
        currentRows++;
        rowOpen = false;
    }

    public void commit() throws IOException {
        flushData();
        syncCurrentRows();
        txWriter.commit(lastTs, dicts, partitionRows);
    }

    private void syncCurrentRows() {
        if (currentPartition != null) {
            partitionRows.put(currentPartition.lo(), currentRows);
        }
    }

    private void flushData() throws IOException {
        for (SymbolDictionary dict : dicts) {
            if (dict != null) dict.flush();
        }
        if (cols != null) {
            for (ColumnWriter col : cols) col.flush();
        }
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
        try {
            txWriter.close();
        } catch (IOException e) {
            if (first == null) first = e; else first.addSuppressed(e);
        }
        if (first != null) throw first;
    }

    private void switchPartition(Partition p) throws IOException {
        closeColumns();
        syncCurrentRows();
        long committed = partitionRows.getOrDefault(p.lo(), 0L);
        currentRows = committed;
        Path partitionDir = tableDir.resolve(p.name());
        Files.createDirectories(partitionDir);
        ColumnWriter[] next = new ColumnWriter[schema.columnCount()];
        for (int i = 0; i < schema.columnCount(); i++) {
            next[i] = ColumnWriter.openForAppend(partitionDir, schema.column(i), dicts[i], committed);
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
