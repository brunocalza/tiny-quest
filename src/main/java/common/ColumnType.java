package common;

public enum ColumnType {
    DOUBLE,
    TIMESTAMP,
    VARCHAR,
    SYMBOL;

    public int width() {
        return switch (this) {
            case DOUBLE, TIMESTAMP, VARCHAR -> 8;
            case SYMBOL -> 4;
        };
    }
}
