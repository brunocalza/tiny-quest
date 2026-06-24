package io.tinyquest.part1;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class Engine {
    Path root;

    public Engine(String root) {
        this.root = Path.of(root);
    }

    public void createTable(Schema schema) throws Exception {
        Files.createDirectories(root);

        Path tableDir = root.resolve(schema.tableName());
        if (Files.exists(tableDir)) {
            throw new IOException("table already exists: " + schema.tableName());
        }
        Files.createDirectory(tableDir);

        Schema.save(root, schema);
    }

    public TableWriter getWriter(String table) throws IOException {
        Schema schema = Schema.load(root, table);
        return TableWriter.open(root, schema);
    }
}
