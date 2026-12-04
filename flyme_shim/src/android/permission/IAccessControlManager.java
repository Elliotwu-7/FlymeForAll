package android.permission;

import android.os.IBinder;
import android.os.IInterface;

public interface IAccessControlManager extends IInterface {
    public static abstract class Stub implements IAccessControlManager {
        public static IAccessControlManager asInterface(IBinder binder) {
            return null;
        }
        @Override
        public IBinder asBinder() {
            return null;
        }
    }
}
