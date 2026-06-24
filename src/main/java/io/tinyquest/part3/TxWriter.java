package io.tinyquest.part3;

import java.io.Closeable;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Map;

import static io.tinyquest.part3.TxFormat.*;

public final class TxWriter implements Closeable {

    private static final int INITIAL_FILE_SIZE = 1 << 16;
    private final FileChannel ch;
    private final Path tableDir;
    private final MappedByteBuffer txn;
    private long version;

    private TxWriter(Path tableDir, FileChannel ch, MappedByteBuffer txn, long version) {
        this.tableDir = tableDir;
        this.ch = ch;
        this.txn = txn;
        this.version = version;
    }

    public static TxWriter open(Path tableDir) throws IOException {
        Files.createDirectories(tableDir);
        Path txnPath = tableDir.resolve("_txn");
        FileChannel ch = FileChannel.open(txnPath, StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);
        boolean fresh = ch.size() == 0;
        if (ch.size() < INITIAL_FILE_SIZE) ch.write(ByteBuffer.allocate(1), INITIAL_FILE_SIZE - 1);
        MappedByteBuffer m = ch.map(FileChannel.MapMode.READ_WRITE, 0, INITIAL_FILE_SIZE);
        m.order(ByteOrder.LITTLE_ENDIAN);
        if (fresh) initHeader(m);
        return new TxWriter(tableDir, ch, m, m.getLong(OFF_VERSION));
    }

    @Override
    public void close() throws IOException {
        txn.force();
        ch.close();
    }

    public long commit(long lastTs, SymbolDictionary[] dicts, Map<Long, Long> partitions) throws IOException {
        int symCols = 0;
        for (SymbolDictionary d : dicts) if (d != null) symCols++;
        ByteBuffer sb = ByteBuffer.allocate(symCols * SYM_ENTRY_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        for (SymbolDictionary d : dicts) if (d != null) sb.putInt(d.count());
        byte[] symBytes = sb.array();
        int symSize = symBytes.length;

        ByteBuffer pb = ByteBuffer.allocate(partitions.size() * PART_ENTRY_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        for (Map.Entry<Long, Long> e : partitions.entrySet()) {
            pb.putLong(e.getKey());
            pb.putLong(e.getValue());
        }
        byte[] partBytes = pb.array();
        int partSize = partBytes.length;

        int writeOffset = calculateWriteOffset(txn, version, symSize, partSize);
        if (writeOffset + REC_HEAD_SIZE + symSize + partSize > INITIAL_FILE_SIZE) {
            throw new IOException("txn record does not fit; grow not implemented");
        }

        long newVersion = version + 1;
        int newSlot = slot(newVersion);

        txn.putLong(writeOffset + REC_OFF_TXN, newVersion);
        txn.putLong(writeOffset + REC_OFF_LAST_TS, lastTs);
        txn.position(writeOffset + REC_HEAD_SIZE);
        txn.put(symBytes);
        txn.put(partBytes);

        txn.putInt(newSlot + SLOT_OFFSET, writeOffset);
        txn.putInt(newSlot + SLOT_SYM_SIZE, symSize);
        txn.putInt(newSlot + SLOT_PART_SIZE, partSize);
        txn.force();

        txn.putLong(OFF_VERSION, newVersion);
        txn.force();

        version = newVersion;
        fsyncDir(tableDir);
        return newVersion;
    }

    public long txnNumber() {
        return version;
    }

    private static int calculateWriteOffset(MappedByteBuffer m, long version, int symSize, int partSize) {
        int curSlot = slot(version);
        int curOffset = m.getInt(curSlot + SLOT_OFFSET);
        int needed = REC_HEAD_SIZE + symSize + partSize;
        if (HEADER_SIZE + needed <= curOffset) return HEADER_SIZE;
        int curSym = m.getInt(curSlot + SLOT_SYM_SIZE);
        int curPart = m.getInt(curSlot + SLOT_PART_SIZE);
        return curOffset + REC_HEAD_SIZE + curSym + curPart;
    }

    private static void fsyncDir(Path dir) throws IOException {
        try (FileChannel ch = FileChannel.open(dir, StandardOpenOption.READ)) {
            ch.force(true);
        } catch (IOException ignored) {
        }
    }

    private static void initHeader(MappedByteBuffer m) {
        m.putLong(OFF_VERSION, 0);
        m.putInt(SLOT_A + SLOT_OFFSET, HEADER_SIZE);
        m.putInt(SLOT_A + SLOT_SYM_SIZE, 0);
        m.putInt(SLOT_A + SLOT_PART_SIZE, 0);
        m.putInt(SLOT_B + SLOT_OFFSET, HEADER_SIZE);
        m.putInt(SLOT_B + SLOT_SYM_SIZE, 0);
        m.putInt(SLOT_B + SLOT_PART_SIZE, 0);
    }
}
