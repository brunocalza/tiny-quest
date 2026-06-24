package io.tinyquest.part3;

import common.ColumnType;

import java.io.Closeable;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

interface ColumnWriter extends Closeable {

    default void putLong(long value) throws IOException {
        throw new UnsupportedOperationException("putLong");
    }

    default void putDouble(double value) throws IOException {
        throw new UnsupportedOperationException("putDouble");
    }

    default void putVarchar(byte[] src, int off, int len) throws IOException {
        throw new UnsupportedOperationException("putVarchar");
    }

    default void putSymbol(CharSequence value) throws IOException {
        throw new UnsupportedOperationException("putSymbol");
    }

    void flush() throws IOException;

    @Override
    void close() throws IOException;

    static ColumnWriter openForAppend(Path partitionDir, Column col, SymbolDictionary symbolDict, long committedRows) throws IOException {
        Path dPath = partitionDir.resolve(col.name() + ".d");

        if (col.type() == ColumnType.VARCHAR) {
            Path iPath = partitionDir.resolve(col.name() + ".i");
            long auxLen = committedRows * VarcharColumnWriter.AUX_WIDTH_BYTES;
            long dataLen = varcharDataLength(iPath, committedRows);
            return new VarcharColumnWriter(openBuffer(dPath, dataLen), openBuffer(iPath, auxLen));
        }

        if (col.type() == ColumnType.SYMBOL) {
            return new SymbolColumnWriter(openBuffer(dPath, committedRows * ColumnType.SYMBOL.width()), symbolDict);
        }

        int width = col.type().width();
        return new FixedColumnWriter(openBuffer(dPath, committedRows * width), width);
    }

    private static MappedAppendBuffer openBuffer(Path path, long startOffset) throws IOException {
        FileChannel ch = FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);
        return new MappedAppendBuffer(ch, startOffset);
    }

    private static long varcharDataLength(Path iPath, long committedRows) throws IOException {
        if (committedRows == 0) return 0;
        long entryOffset = (committedRows - 1) * VarcharColumnWriter.AUX_WIDTH_BYTES;
        ByteBuffer e = ByteBuffer.allocate(VarcharColumnWriter.AUX_WIDTH_BYTES);
        try (FileChannel ch = FileChannel.open(iPath, StandardOpenOption.READ)) {
            for (long pos = entryOffset; e.hasRemaining(); ) {
                int r = ch.read(e, pos + e.position());
                if (r < 0) break;
            }
        }
        byte[] b = e.array();
        long dataOffset = 0;
        for (int k = 0; k < 6; k++) dataOffset |= (long) (b[10 + k] & 0xff) << (8 * k);
        boolean inlined = (b[0] & 1) != 0;
        if (inlined) return dataOffset;
        int header = (b[0] & 0xff) | (b[1] & 0xff) << 8 | (b[2] & 0xff) << 16 | (b[3] & 0xff) << 24;
        int size = header >>> 4;
        return dataOffset + size;
    }
}
