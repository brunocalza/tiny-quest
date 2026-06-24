package io.tinyquest.part3;

final class TxFormat {

    static final int HEADER_SIZE = 32;
    static final int OFF_VERSION = 0;
    static final int PART_ENTRY_SIZE = 16;
    static final int REC_HEAD_SIZE = 16;
    static final int REC_OFF_LAST_TS = 8;
    static final int REC_OFF_TXN = 0;
    static final int SLOT_A = 8;
    static final int SLOT_B = 20;
    static final int SLOT_OFFSET = 0;
    static final int SLOT_PART_SIZE = 8;
    static final int SLOT_SYM_SIZE = 4;
    static final int SYM_ENTRY_SIZE = 4;
    private TxFormat() {
    }

    static int slot(long version) {
        return (version & 1L) == 0L ? SLOT_A : SLOT_B;
    }
}
