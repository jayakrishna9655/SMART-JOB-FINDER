package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HexFormat;

public class V7_1__Backfill_normalized_url_hash extends BaseJavaMigration {

    private static final int BATCH_SIZE = 500;

    @Override
    public void migrate(Context context) throws Exception {
        Connection connection = context.getConnection();
        MessageDigest sha256 = MessageDigest.getInstance("SHA-256");

        try (Statement select = connection.createStatement();
             ResultSet rows = select.executeQuery(
                     "SELECT id, normalized_url FROM job_postings WHERE normalized_url_hash IS NULL");
             PreparedStatement update = connection.prepareStatement(
                     "UPDATE job_postings SET normalized_url_hash = ? WHERE id = ?")) {

            int pending = 0;
            while (rows.next()) {
                String url = rows.getString(2);
                update.setString(1, HexFormat.of().formatHex(sha256.digest(url.getBytes(StandardCharsets.UTF_8))));
                update.setLong(2, rows.getLong(1));
                update.addBatch();
                if (++pending == BATCH_SIZE) {
                    update.executeBatch();
                    pending = 0;
                }
            }
            if (pending > 0) {
                update.executeBatch();
            }
        }
    }
}
