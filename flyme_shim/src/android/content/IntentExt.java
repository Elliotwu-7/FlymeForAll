package android.content;

public class IntentExt {
    private static final IntentExt EMPTY = new IntentExt();
    public static IntentExt getIntentExt(Intent intent) { return EMPTY; }
    public String getAccessPackageName() { return ""; }
}
