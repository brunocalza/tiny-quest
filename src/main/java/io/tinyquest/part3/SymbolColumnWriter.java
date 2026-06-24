package io.tinyquest.part3;

import java.io.IOException;

final class SymbolColumnWriter implements ColumnWriter {
    private final MappedAppendBuffer d;
    private final SymbolDictionary dictionary;

    SymbolColumnWriter(MappedAppendBuffer d, SymbolDictionary dictionary) {
        this.d = d;
        this.dictionary = dictionary;
    }

    @Override
    public void putSymbol(CharSequence value) throws IOException {
        int key = dictionary.put(value.toString());
        d.putInt(key);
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
