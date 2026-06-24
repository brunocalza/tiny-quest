package io.tinyquest.part3;

import common.ColumnType;

import java.io.IOException;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;

final class Reader {

    private static final int VARCHAR_AUX_WIDTH = 16;

    private final Schema schema;
    private final Path tableDir;
    private final Path partitionDir;
    private final int rowCount;

    private final Map<String, MappedByteBuffer> mapped = new HashMap<>();

    private Reader(Schema schema, Path tableDir, Path partitionDir, int rowCount) {
        this.schema = schema;
        this.tableDir = tableDir;
        this.partitionDir = partitionDir;
        this.rowCount = rowCount;
    }

    static Reader open(Path root, String table, String partition) throws IOException {
        Path tableDir = root.resolve(table);
        Schema schema = Schema.load(root, table);
        TxReader txn = TxReader.read(tableDir);
        long partitionLo = Partition.parse(partition, schema.partitionBy()).lo();
        long rows = txn.partitions().getOrDefault(partitionLo, 0L);
        return new Reader(schema, tableDir, tableDir.resolve(partition), Math.toIntExact(rows));
    }

    int rowCount() {
        return rowCount;
    }

    long getLong(int row, int col) throws IOException {
        expect(col, ColumnType.TIMESTAMP);
        return column(name(col) + ".d", ColumnType.TIMESTAMP.width()).getLong(row * 8);
    }

    double getDouble(int row, int col) throws IOException {
        expect(col, ColumnType.DOUBLE);
        return Double.longBitsToDouble(column(name(col) + ".d", ColumnType.DOUBLE.width()).getLong(row * 8));
    }

    String getSymbol(int row, int col) throws IOException {
        expect(col, ColumnType.SYMBOL);
        int key = column(name(col) + ".d", ColumnType.SYMBOL.width()).getInt(row * 4);
        MappedByteBuffer offsets = mapWhole(tableDir.resolve(name(col) + ".o"));
        MappedByteBuffer chars = mapWhole(tableDir.resolve(name(col) + ".c"));
        long strOffset = offsets.getLong(SymbolDictionary.HEADER_SIZE + key * 8);
        return readSymbolValue(chars, (int) strOffset);
    }

    String getVarchar(int row, int col) throws IOException {
        expect(col, ColumnType.VARCHAR);
        MappedByteBuffer aux = column(name(col) + ".i", VARCHAR_AUX_WIDTH);
        int base = row * VARCHAR_AUX_WIDTH;
        int b0 = aux.get(base) & 0xff;
        boolean inlined = (b0 & 1) != 0;
        if (inlined) {
            int size = (b0 >> 4) & 0x0f;
            return readString(aux, base + 1, size);
        }
        int header = (aux.get(base) & 0xff) | (aux.get(base + 1) & 0xff) << 8
                | (aux.get(base + 2) & 0xff) << 16 | (aux.get(base + 3) & 0xff) << 24;
        int size = header >>> 4;
        long off = 0;
        for (int b = 0; b < 6; b++) {
            off |= (long) (aux.get(base + 10 + b) & 0xff) << (8 * b);
        }
        MappedByteBuffer payload = mapSlice(partitionDir.resolve(name(col) + ".d"), off, size);
        return readString(payload, 0, size);
    }

    private MappedByteBuffer column(String fileName, int width) throws IOException {
        MappedByteBuffer cached = mapped.get(fileName);
        if (cached != null) return cached;
        MappedByteBuffer m = mapSlice(partitionDir.resolve(fileName), 0, (long) rowCount * width);
        mapped.put(fileName, m);
        return m;
    }

    private static MappedByteBuffer mapSlice(Path file, long offset, long length) throws IOException {
        try (FileChannel ch = FileChannel.open(file, StandardOpenOption.READ)) {
            MappedByteBuffer m = ch.map(FileChannel.MapMode.READ_ONLY, offset, length);
            m.order(ByteOrder.LITTLE_ENDIAN);
            return m;
        }
    }

    private static MappedByteBuffer mapWhole(Path file) throws IOException {
        try (FileChannel ch = FileChannel.open(file, StandardOpenOption.READ)) {
            MappedByteBuffer m = ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size());
            m.order(ByteOrder.LITTLE_ENDIAN);
            return m;
        }
    }

    private static String readString(MappedByteBuffer m, int off, int len) {
        byte[] bytes = new byte[len];
        for (int k = 0; k < len; k++) bytes[k] = m.get(off + k);
        return new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
    }

    private static String readSymbolValue(MappedByteBuffer chars, int off) {
        int len = chars.getInt(off);
        char[] out = new char[len];
        for (int k = 0; k < len; k++) {
            int lo = chars.get(off + 4 + 2 * k) & 0xff;
            int hi = chars.get(off + 4 + 2 * k + 1) & 0xff;
            out[k] = (char) (lo | (hi << 8));
        }
        return new String(out);
    }

    private String name(int col) {
        return schema.column(col).name();
    }

    private void expect(int col, ColumnType type) {
        ColumnType actual = schema.column(col).type();
        if (actual != type) {
            throw new IllegalArgumentException("col " + col + " is " + actual + ", not " + type);
        }
    }
}
