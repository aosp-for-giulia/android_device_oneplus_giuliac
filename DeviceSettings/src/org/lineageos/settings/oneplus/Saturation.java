/* SPDX-License-Identifier: Apache-2.0 */
package org.lineageos.settings.oneplus;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.os.UserHandle;
import android.util.Log;

final class Saturation {
    static final int DEFAULT = 100;
    private static final String KEY = "saturation";
    // SurfaceFlinger accepts a global factor from 0 to 2 via this transaction.
    private static final int SET_SATURATION_BOOST = 1022;

    private Saturation() {}

    private static SharedPreferences preferences(Context context) {
        return context.createDeviceProtectedStorageContext()
                .getSharedPreferences("device_settings", Context.MODE_PRIVATE);
    }

    static int getSaved(Context context) {
        return preferences(context).getInt(KEY, DEFAULT);
    }

    static boolean set(Context context, int level) {
        if (!apply(level)) {
            return false;
        }
        preferences(context).edit().putInt(KEY, level).apply();
        return true;
    }

    static void restore(Context context) {
        if (preferences(context).contains(KEY)) {
            apply(getSaved(context));
        }
    }

    private static boolean apply(int level) {
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM || level < 0 || level > 200) {
            return false;
        }
        IBinder surfaceFlinger = ServiceManager.getService("SurfaceFlinger");
        if (surfaceFlinger == null) {
            return false;
        }
        Parcel data = Parcel.obtain();
        try {
            data.writeInterfaceToken("android.ui.ISurfaceComposer");
            data.writeFloat(level / 100f);
            return surfaceFlinger.transact(SET_SATURATION_BOOST, data, null, 0);
        } catch (RemoteException | SecurityException e) {
            Log.w("OnePlusParts", "Cannot apply display saturation", e);
            return false;
        } finally {
            data.recycle();
        }
    }
}
