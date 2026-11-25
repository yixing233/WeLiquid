package android.net;

public final class Uri {
    private final String text;
    private Uri(String text) { this.text = text; }
    public static Uri parse(String text) { return new Uri(text); }
    @Override public String toString() { return text; }
    @Override public boolean equals(Object other) { return other instanceof Uri && ((Uri) other).text.equals(text); }
    @Override public int hashCode() { return text.hashCode(); }
}
