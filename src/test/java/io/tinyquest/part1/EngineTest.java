package io.tinyquest.part1;

import common.ColumnType;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

public class EngineTest {

    @TempDir
    Path tempRoot;

    @Test
    void testCreateTable(){
        List<Column> columns = List.of(
                new Column("ts", ColumnType.TIMESTAMP),
                new Column("price", ColumnType.DOUBLE),
                new Column("sym", ColumnType.SYMBOL),
                new Column("note", ColumnType.VARCHAR)
        );
        Schema schema = new Schema("trades", columns, 0);

        Engine db = new Engine(tempRoot.toString());

        Assertions.assertDoesNotThrow(() -> {
            db.createTable(schema);
        });

        assertTrue(Files.exists(tempRoot.resolve(schema.tableName())));

        IOException exception = Assertions.assertThrows(IOException.class, () -> {
            db.createTable(schema);
        });

        String actualMessage = exception.getMessage();
        assertTrue(actualMessage.contains("table already exists"));

        Assertions.assertDoesNotThrow(() -> {
            Schema loadedSchema = Schema.load(tempRoot, "trades");
            Assertions.assertEquals(schema, loadedSchema);
        });
    }

    @Test
    void testWriterApi() throws IOException {
        List<Column> columns = List.of(
                new Column("ts", ColumnType.TIMESTAMP),
                new Column("price", ColumnType.DOUBLE),
                new Column("sym", ColumnType.SYMBOL),
                new Column("note", ColumnType.VARCHAR)
        );
        Schema schema = new Schema("trades", columns, 0);

        Engine db = new Engine(tempRoot.toString());

        Assertions.assertDoesNotThrow(() -> {
            db.createTable(schema);
        });

        TableWriter writer = db.getWriter("trades");

        writer.row(1781085600)
                .putDouble(1, 1.0)
                .putSymbol(2, "BTC")
                .putVarchar(3, "hi")
                .append();

    }
}
