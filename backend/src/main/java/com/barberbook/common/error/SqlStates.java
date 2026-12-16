package com.barberbook.common.error;

import java.sql.SQLException;

/** Reads the PostgreSQL error code (SQLState) out of a wrapped exception. */
public final class SqlStates {

    /** "exclusion constraint violated": the no_overlap rule refused a booking. */
    public static final String EXCLUSION_VIOLATION = "23P01";
    /** "unique constraint violated". */
    public static final String UNIQUE_VIOLATION = "23505";

    private SqlStates() {
    }

    /** Walks the cause chain and returns the first SQLState found, or null. */
    public static String of(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql && sql.getSQLState() != null) {
                return sql.getSQLState();
            }
        }
        return null;
    }
}
