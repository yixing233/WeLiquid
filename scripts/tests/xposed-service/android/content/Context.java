package android.content;

public class Context {
    public final ContentResolver resolver = new ContentResolver();
    public Context application;
    public Context getApplicationContext() { return application; }
    public ContentResolver getContentResolver() { return resolver; }
}
