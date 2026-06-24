package io.tinyquest.part3;

import java.io.IOException;
import java.util.Arrays;

final class VarcharColumnWriter implements ColumnWriter {

    static final int AUX_WIDTH_BYTES = 16;
    static final int MAX_BYTES_FULLY_INLINED = 9;
    private static final int PREFIX_BYTES = 6;

    private static final int FLAG_INLINED = 1;
    private static final int FLAG_ASCII = 2;

    private final MappedAppendBuffer d;
    private final MappedAppendBuffer i;
    private final byte[] aux = new byte[AUX_WIDTH_BYTES];

    VarcharColumnWriter(MappedAppendBuffer d, MappedAppendBuffer i) {
        this.d = d;
        this.i = i;
    }

    @Override
    public void putVarchar(byte[] src, int off, int len) throws IOException {
        Arrays.fill(aux, (byte) 0);

        int flags = isAscii(src, off, len) ? FLAG_ASCII : 0;
        long offset = d.offset();

        if (len <= MAX_BYTES_FULLY_INLINED) {
            aux[0] = (byte) ((len << 4) | flags | FLAG_INLINED);
            System.arraycopy(src, off, aux, 1, len);
        } else {
            d.putBytes(src, off, len);

            int header = (len << 4) | flags;
            aux[0] = (byte) header;
            aux[1] = (byte) (header >>> 8);
            aux[2] = (byte) (header >>> 16);
            aux[3] = (byte) (header >>> 24);
            System.arraycopy(src, off, aux, 4, PREFIX_BYTES);
        }

        for (int b = 0; b < 6; b++) {
            aux[10 + b] = (byte) (offset >>> (8 * b));
        }

        i.putBytes(aux, 0, AUX_WIDTH_BYTES);
    }

    private static boolean isAscii(byte[] b, int off, int len) {
        for (int k = 0; k < len; k++) {
            if ((b[off + k] & 0x80) != 0) {
                return false;
            }
        }
        return true;
    }

    @Override
    public void flush() throws IOException {
        d.force();
        i.force();
    }

    @Override
    public void close() throws IOException {
        IOException first = null;
        try { d.close(); } catch (IOException e) { first = e; }
        try { i.close(); } catch (IOException e) {
            if (first == null) first = e; else first.addSuppressed(e);
        }
        if (first != null) throw first;
    }
}
