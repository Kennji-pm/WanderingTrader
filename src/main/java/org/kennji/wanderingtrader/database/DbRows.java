package org.kennji.wanderingtrader.database;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

final class DbRows {
    private DbRows() {}

    static String str(ResultSet rs, String col) throws SQLException {
        String v = rs.getString(col);
        if (v == null) throw corrupt(col);
        return v;
    }

    static String nullableStr(ResultSet rs, String col) throws SQLException {
        return rs.getString(col);
    }

    static UUID uuid(ResultSet rs, String col) throws SQLException {
        String v = rs.getString(col);
        if (v == null) throw corrupt(col);
        return UUID.fromString(v);
    }

    static UUID nullableUuid(ResultSet rs, String col) throws SQLException {
        String v = rs.getString(col);
        return v == null ? null : UUID.fromString(v);
    }

    static int intVal(ResultSet rs, String col) throws SQLException {
        int v = rs.getInt(col);
        if (rs.wasNull()) throw corrupt(col);
        return v;
    }

    static long longVal(ResultSet rs, String col) throws SQLException {
        long v = rs.getLong(col);
        if (rs.wasNull()) throw corrupt(col);
        return v;
    }

    static double doubleVal(ResultSet rs, String col) throws SQLException {
        double v = rs.getDouble(col);
        if (rs.wasNull()) throw corrupt(col);
        return v;
    }

    static boolean boolVal(ResultSet rs, String col) throws SQLException {
        boolean v = rs.getBoolean(col);
        if (rs.wasNull()) throw corrupt(col);
        return v;
    }

    static byte[] bytes(ResultSet rs, String col) throws SQLException {
        byte[] b = rs.getBytes(col);
        if (b == null) throw corrupt(col);
        return b;
    }

    static byte[] nullableBytes(ResultSet rs, String col) throws SQLException {
        return rs.getBytes(col);
    }

    private static IllegalStateException corrupt(String col) {
        return new IllegalStateException("Corrupt/missing database column: " + col);
    }
}
