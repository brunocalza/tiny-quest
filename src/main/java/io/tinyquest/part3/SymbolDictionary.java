package io.tinyquest.part3;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;

final class SymbolDictionary implements AutoCloseable {

    static final int HEADER_SIZE = 64;
    static final int DEFAULT_CAPACITY = 256;

    private static final int HEADER_CAPACITY = 0;
    private static final int HEADER_CACHE_ENABLED = 4;
    private static final int HEADER_NULL_FLAG = 8;

    private final MappedAppendBuffer offset;
    private final MappedAppendBuffer chars;
    private final Map<String, Integer> keys = new HashMap<>();
    private int symbolCount;

    private SymbolDictionary(MappedAppendBuffer offset, MappedAppendBuffer chars) {
        this.offset = offset;
        this.chars = chars;
    }

    static SymbolDictionary createNew(MappedAppendBuffer offset, MappedAppendBuffer chars) throws IOException {
        SymbolDictionary dict = new SymbolDictionary(offset, chars);
        dict.writeHeader();
        offset.putLong(0L);
        return dict;
    }

    static SymbolDictionary load(Path oPath, Path cPath, byte[] offsetBytes, byte[] charBytes, int committedCount) throws IOException {
        long charLen = readLongLE(offsetBytes, HEADER_SIZE + (long) committedCount * 8);
        long offsetLen = HEADER_SIZE + (long) (committedCount + 1) * 8;
        SymbolDictionary dict = new SymbolDictionary(bufferAt(oPath, offsetLen), bufferAt(cPath, charLen));
        dict.symbolCount = committedCount;
        for (int key = 0; key < committedCount; key++) {
            long strOffset = readLongLE(offsetBytes, HEADER_SIZE + (long) key * 8);
            dict.keys.put(readValue(charBytes, (int) strOffset), key);
        }
        return dict;
    }

    static SymbolDictionary open(Path tableDir, String columnName, int committedCount) throws IOException {
        Path oPath = tableDir.resolve(columnName + ".o");
        Path cPath = tableDir.resolve(columnName + ".c");
        if (!Files.exists(oPath) || Files.size(oPath) == 0) {
            return createNew(bufferAt(oPath, 0), bufferAt(cPath, 0));
        }
        byte[] offsetBytes = Files.readAllBytes(oPath);
        byte[] charBytes = Files.readAllBytes(cPath);
        return load(oPath, cPath, offsetBytes, charBytes, committedCount);
    }

    private static MappedAppendBuffer bufferAt(Path path, long startOffset) throws IOException {
        FileChannel ch = FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);
        return new MappedAppendBuffer(ch, startOffset);
    }

    int count() {
        return symbolCount;
    }

    void flush() throws IOException {
        offset.force();
        chars.force();
    }

    int put(String value) throws IOException {
        Integer existing = keys.get(value);
        if (existing != null) {
            return existing;
        }

        int len = value.length();
        byte[] buf = new byte[4 + 2 * len];
        buf[0] = (byte) len;
        buf[1] = (byte) (len >>> 8);
        buf[2] = (byte) (len >>> 16);
        buf[3] = (byte) (len >>> 24);
        for (int k = 0; k < len; k++) {
            char ch = value.charAt(k);
            buf[4 + 2 * k] = (byte) ch;
            buf[4 + 2 * k + 1] = (byte) (ch >>> 8);
        }
        chars.putBytes(buf, 0, buf.length);
        offset.putLong(chars.offset());

        int key = symbolCount++;
        keys.put(value, key);
        return key;
    }

    private static String readValue(byte[] c, int off) {
        int len = (c[off] & 0xff) | (c[off + 1] & 0xff) << 8 | (c[off + 2] & 0xff) << 16 | (c[off + 3] & 0xff) << 24;
        char[] out = new char[len];
        for (int k = 0; k < len; k++) {
            int lo = c[off + 4 + 2 * k] & 0xff;
            int hi = c[off + 4 + 2 * k + 1] & 0xff;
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

    private void writeHeader() throws IOException {
        byte[] header = new byte[HEADER_SIZE];
        header[HEADER_CAPACITY] = (byte) DEFAULT_CAPACITY;
        header[HEADER_CAPACITY + 1] = (byte) (DEFAULT_CAPACITY >>> 8);
        header[HEADER_CACHE_ENABLED] = 1;
        header[HEADER_NULL_FLAG] = 0;
        offset.putBytes(header, 0, HEADER_SIZE);
    }

    @Override
    public void close() throws IOException {
        IOException first = null;
        try { offset.close(); } catch (IOException e) { first = e; }
        try { chars.close(); } catch (IOException e) {
            if (first == null) first = e; else first.addSuppressed(e);
        }
        if (first != null) throw first;
    }
}
