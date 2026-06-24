package io.tinyquest.part2;

import common.ColumnType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

final class Reader {
    private final Schema schema;
    private final Path tableDir;
    private final Path partitionDir;

    private Reader(Schema schema, Path tableDir, Path partitionDir) {
        this.schema = schema;
        this.tableDir = tableDir;
        this.partitionDir = partitionDir;
    }

    static Reader open(Path root, String table, String partition) throws IOException {
        Path tableDir = root.resolve(table);
        return new Reader(Schema.load(root, table), tableDir, tableDir.resolve(partition));
    }

    int rowCount() throws IOException {
        Column ts = schema.column(schema.timestampIdx());
        return (int) (Files.size(partitionDir.resolve(ts.name() + ".d")) / ts.type().width());
    }

    long getLong(int row, int col) throws IOException {
        expect(col, ColumnType.TIMESTAMP);
        return readLongLE(read(name(col) + ".d"), (long) row * 8);
    }

    double getDouble(int row, int col) throws IOException {
        expect(col, ColumnType.DOUBLE);
        return Double.longBitsToDouble(readLongLE(read(name(col) + ".d"), (long) row * 8));
    }

    String getSymbol(int row, int col) throws IOException {
        expect(col, ColumnType.SYMBOL);
        int key = readIntLE(read(name(col) + ".d"), (long) row * 4);
        byte[] offsets = Files.readAllBytes(tableDir.resolve(name(col) + ".o"));
        byte[] chars = Files.readAllBytes(tableDir.resolve(name(col) + ".c"));
        long strOffset = readLongLE(offsets, SymbolDictionary.HEADER_SIZE + (long) key * 8);
        return readSymbolValue(chars, (int) strOffset);
    }

    String getVarchar(int row, int col) throws IOException {
        expect(col, ColumnType.VARCHAR);
        byte[] aux = read(name(col) + ".i");
        int base = row * 16;
        int b0 = aux[base] & 0xff;
        boolean inlined = (b0 & 1) != 0;
        if (inlined) {
            int size = (b0 >> 4) & 0x0f;
            return new String(aux, base + 1, size, StandardCharsets.UTF_8);
        }
        int header = (aux[base] & 0xff) | (aux[base + 1] & 0xff) << 8
                | (aux[base + 2] & 0xff) << 16 | (aux[base + 3] & 0xff) << 24;
        int size = header >>> 4;
        long off = 0;
        for (int b = 0; b < 6; b++) {
            off |= (long) (aux[base + 10 + b] & 0xff) << (8 * b);
        }
        return new String(read(name(col) + ".d"), (int) off, size, StandardCharsets.UTF_8);
    }

    private static String readSymbolValue(byte[] chars, int off) {
        int len = readIntLE(chars, off);
        char[] out = new char[len];
        for (int k = 0; k < len; k++) {
            int lo = chars[off + 4 + 2 * k] & 0xff;
            int hi = chars[off + 4 + 2 * k + 1] & 0xff;
            out[k] = (char) (lo | (hi << 8));
        }
        return new String(out);
    }

    private static long readLongLE(byte[] b, long off) {
        int o = (int) off;
        long v = 0;
        for (int k = 0; k < 8; k++) {
            v |= (long) (b[o + k] & 0xff) << (8 * k);
        }
        return v;
    }

    private static int readIntLE(byte[] b, long off) {
        int o = (int) off;
        return (b[o] & 0xff) | (b[o + 1] & 0xff) << 8 | (b[o + 2] & 0xff) << 16 | (b[o + 3] & 0xff) << 24;
    }

    private byte[] read(String fileName) throws IOException {
        return Files.readAllBytes(partitionDir.resolve(fileName));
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
