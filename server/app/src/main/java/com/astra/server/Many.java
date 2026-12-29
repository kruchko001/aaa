package com.astra.server;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Several rows with one question to the database. */
final class Many {
    private Many() {}

    /** {@code sql} ends with VALUES. */
    static void insert(JdbcClient db, String sql, List<Object[]> rows) {
        insert(db, sql, rows, "");
    }

    static void insert(JdbcClient db, String sql, List<Object[]> rows, String then) {
        if (rows.isEmpty()) {
            return;
        }
        List<Object> all = new ArrayList<>(); // some of them may be null
        rows.forEach(row -> Collections.addAll(all, row));
        String one = "(?" + ", ?".repeat(rows.get(0).length - 1) + ")";
        db.sql(sql + one + (", " + one).repeat(rows.size() - 1) + then).params(all).update();
    }
}
