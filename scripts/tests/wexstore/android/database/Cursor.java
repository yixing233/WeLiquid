package android.database;

import java.util.List;

public final class Cursor implements AutoCloseable {
    private final List<String[]> rows;
    private int index = -1;

    public Cursor(List<String[]> rows) {
        this.rows = rows;
    }

    public boolean moveToNext() {
        index++;
        return index < rows.size();
    }

    public boolean moveToFirst() {
        index = 0;
        return !rows.isEmpty();
    }

    public String getString(int columnIndex) {
        return rows.get(index)[columnIndex];
    }

    @Override
    public void close() {
    }
}
