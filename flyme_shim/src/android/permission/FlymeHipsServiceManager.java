package android.permission;

import java.util.Collections;
import java.util.Map;

public class FlymeHipsServiceManager {
    private static final FlymeHipsServiceManager INSTANCE = new FlymeHipsServiceManager();
    public static FlymeHipsServiceManager getInstance() { return INSTANCE; }
    public Map getSecurityMarginItems() { return Collections.emptyMap(); }
}
