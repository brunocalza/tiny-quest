package io.tinyquest.part2;

import common.ColumnType;
import common.PartitionUnit;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

public record Schema(String tableName, List<Column> columns, int timestampIdx, PartitionUnit partitionBy) {
    public Schema {
        columns = List.copyOf(columns);
        if (timestampIdx < 0 || timestampIdx >= columns.size()) {
            throw new IllegalArgumentException("timestampIdx out of range");
        }
        if (columns.get(timestampIdx).type() != ColumnType.TIMESTAMP) {
            throw new IllegalArgumentException("timestampIdx must point at a TIMESTAMP column");
        }
        if (partitionBy == null) {
            throw new IllegalArgumentException("partitionBy must not be null");
        }
    }

    public Column column(int i) { return columns.get(i); }
    public int columnCount()    { return columns.size(); }

    public static Schema load(Path root, String tableName) throws IOException {
        Path metaPath = root.resolve(tableName).resolve("_meta");
        byte[] all = Files.readAllBytes(metaPath);

        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(all))) {
            String name           = in.readUTF();
            int timestampIdx       = in.readInt();
            PartitionUnit partBy   = PartitionUnit.valueOf(in.readUTF());
            int columnCount        = in.readInt();
            List<Column> cols = new ArrayList<>(columnCount);
            for (int i = 0; i < columnCount; i++) {
                String colName     = in.readUTF();
                ColumnType colType = ColumnType.valueOf(in.readUTF());
                cols.add(new Column(colName, colType));
            }
            return new Schema(name, cols, timestampIdx, partBy);
        }
    }

    public static void save(Path root, Schema schema) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(buf)) {
            out.writeUTF(schema.tableName());
            out.writeInt(schema.timestampIdx());
            out.writeUTF(schema.partitionBy().name());
            out.writeInt(schema.columnCount());
            for (Column c : schema.columns()) {
                out.writeUTF(c.name());
                out.writeUTF(c.type().name());
            }
        }
        byte[] payload = buf.toByteArray();

        Path metaPath = root.resolve(schema.tableName()).resolve("_meta");
        try (DataOutputStream out = new DataOutputStream(
                Files.newOutputStream(metaPath, StandardOpenOption.CREATE_NEW))) {
            out.write(payload);
        }
    }
}
