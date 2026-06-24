package io.tinyquest.part2;

import common.ColumnType;

import java.io.Closeable;
import java.io.IOException;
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

    @Override
    void close() throws IOException;

    static ColumnWriter openForAppend(Path partitionDir, Column col, SymbolDictionary symbolDict) throws IOException {
        Path dPath = partitionDir.resolve(col.name() + ".d");

        if (col.type() == ColumnType.VARCHAR) {
            Path iPath = partitionDir.resolve(col.name() + ".i");
            return new VarcharColumnWriter(openBuffer(dPath), openBuffer(iPath));
        }

        if (col.type() == ColumnType.SYMBOL) {
            return new SymbolColumnWriter(openBuffer(dPath), symbolDict);
        }

        return new FixedColumnWriter(openBuffer(dPath), col.type().width());
    }

    private static MappedAppendBuffer openBuffer(Path path) throws IOException {
        FileChannel ch = FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);
        return new MappedAppendBuffer(ch, ch.size());
    }
}
