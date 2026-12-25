package android.content;
public abstract class Context {
  public static final int MODE_PRIVATE = 0;
  public abstract SharedPreferences getSharedPreferences(String n, int m);
  public abstract Context getApplicationContext();
  public abstract android.content.res.AssetManager getAssets();
  public abstract java.io.File getFilesDir();
}
