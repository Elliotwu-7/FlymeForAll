package android.os;

public class BuildExt {
    public static final boolean IS_TABLET = true;
    public static final boolean CHINAMOBILE_TEST = false;
    public static final boolean IS_CTA = false;
    public static final boolean IS_INTERNATIONAL = false;
    public static boolean isShopDemoVersion() { return false; }
    public static boolean isProductInternational() { return false; }
    public static boolean isTablet() { return true; }
}
