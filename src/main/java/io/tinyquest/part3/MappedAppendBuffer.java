package io.tinyquest.part3;

import java.io.IOException;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;

public final class MappedAppendBuffer implements AutoCloseable {

    private static final long GROW = 16L << 20;

    private final FileChannel ch;
    private MappedByteBuffer map;
    private long offset;

    public MappedAppendBuffer(FileChannel ch, long startOffset) throws IOException {
        this.ch = ch;
        this.offset = startOffset;
        remap(Math.max(GROW, startOffset + GROW));
    }

    public long offset() { return offset; }

    public void force() throws IOException {
        map.force();
        ch.force(true);
    }

    public void putLong(long v)   throws IOException { room(8); map.putLong(v);   offset += 8; }
    public void putInt(int v)     throws IOException { room(4); map.putInt(v);    offset += 4; }

    public void putFixed(long v, int width) throws IOException {
        room(width);
        for (int i = 0; i < width; i++) map.put((byte) (v >>> (8 * i)));
        offset += width;
    }

    public void putBytes(byte[] src, int from, int len) throws IOException {
        if (len == 0) return;
        room(len);
        map.put(src, from, len);
        offset += len;
    }

    private void room(int n) throws IOException {
        if (map.remaining() < n) {
            long cap = map.capacity();
            while (cap < offset + n) cap += GROW;
            remap(cap);
        }
    }

    private void remap(long capacity) throws IOException {
        if (map != null) map.force();
        map = ch.map(FileChannel.MapMode.READ_WRITE, 0, capacity);
        map.order(ByteOrder.LITTLE_ENDIAN);
        map.position((int) offset);
    }

    @Override
    public void close() throws IOException {
        try {
            map.force();
            map = null;
            ch.truncate(offset);
            ch.force(true);
        } finally {
            ch.close();
        }
    }
}
