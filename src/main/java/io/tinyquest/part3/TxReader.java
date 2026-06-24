package io.tinyquest.part3;

import java.io.IOException;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.Map;

import static io.tinyquest.part3.TxFormat.HEADER_SIZE;
import static io.tinyquest.part3.TxFormat.OFF_VERSION;
import static io.tinyquest.part3.TxFormat.PART_ENTRY_SIZE;
import static io.tinyquest.part3.TxFormat.REC_HEAD_SIZE;
import static io.tinyquest.part3.TxFormat.REC_OFF_LAST_TS;
import static io.tinyquest.part3.TxFormat.REC_OFF_TXN;
import static io.tinyquest.part3.TxFormat.SLOT_OFFSET;
import static io.tinyquest.part3.TxFormat.SLOT_PART_SIZE;
import static io.tinyquest.part3.TxFormat.SLOT_SYM_SIZE;
import static io.tinyquest.part3.TxFormat.SYM_ENTRY_SIZE;
import static io.tinyquest.part3.TxFormat.slot;

public record TxReader(long txnNumber, long lastTs, int[] symbolCounts, Map<Long, Long> partitions) {

    public static final TxReader EMPTY = new TxReader(0, Long.MIN_VALUE, new int[0], Map.of());

    private static final int MAX_RETRIES = 64;

    public static TxReader read(Path tableDir) throws IOException {
        Path txnPath = tableDir.resolve("_txn");
        if (!Files.exists(txnPath)) return EMPTY;
        try (FileChannel ch = FileChannel.open(txnPath, StandardOpenOption.READ)) {
            MappedByteBuffer m = ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size());
            m.order(ByteOrder.LITTLE_ENDIAN);

            for (int attempt = 0; attempt < MAX_RETRIES; attempt++) {
                long v = m.getLong(OFF_VERSION);
                if (v == 0) return EMPTY;

                int slot     = slot(v);
                int off      = m.getInt(slot + SLOT_OFFSET);
                int symSize  = m.getInt(slot + SLOT_SYM_SIZE);
                int partSize = m.getInt(slot + SLOT_PART_SIZE);
                if (off < HEADER_SIZE || off + REC_HEAD_SIZE + symSize + partSize > m.capacity()) continue;

                long txn    = m.getLong(off + REC_OFF_TXN);
                long lastTs = m.getLong(off + REC_OFF_LAST_TS);

                int symOff = off + REC_HEAD_SIZE;
                int[] symbolCounts = new int[symSize / SYM_ENTRY_SIZE];
                for (int i = 0; i < symbolCounts.length; i++) {
                    symbolCounts[i] = m.getInt(symOff + i * SYM_ENTRY_SIZE);
                }

                int partOff = symOff + symSize;
                int n = partSize / PART_ENTRY_SIZE;
                Map<Long, Long> partitions = new LinkedHashMap<>(n * 2);
                for (int i = 0; i < n; i++) {
                    int base = partOff + i * PART_ENTRY_SIZE;
                    partitions.put(m.getLong(base), m.getLong(base + Long.BYTES));
                }

                if (m.getLong(OFF_VERSION) != v) continue;
                if (txn != v) continue;

                return new TxReader(txn, lastTs, symbolCounts, partitions);
            }
            throw new IOException("txn read lost the race with the writer after retries: " + txnPath);
        }
    }
}
