package io.tinyquest.part3;

import java.io.IOException;

final class FixedColumnWriter implements ColumnWriter {
    private final MappedAppendBuffer d;
    private final int width;

    FixedColumnWriter(MappedAppendBuffer d, int width) {
        this.d = d;
        this.width = width;
    }

    @Override
    public void putLong(long value) throws IOException {
        d.putFixed(value, width);
    }

    @Override
    public void putDouble(double value) throws IOException {
        d.putFixed(Double.doubleToLongBits(value), width);
    }

    @Override
    public void flush() throws IOException {
        d.force();
    }

    @Override
    public void close() throws IOException {
        d.close();
    }
}
