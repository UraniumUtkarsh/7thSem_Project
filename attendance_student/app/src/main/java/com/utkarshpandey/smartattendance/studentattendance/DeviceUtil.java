package com.utkarshpandey.smartattendance.studentattendance;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import java.util.UUID;

public class DeviceUtil {
    private static final String KEY_DEVICE_ID = "dev_unique_id";

    public static String getDeviceId(Context ctx) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(ctx);
        String id = prefs.getString(KEY_DEVICE_ID, null);
        if (id == null) {
            id = "DEV-" + UUID.randomUUID().toString();
            prefs.edit().putString(KEY_DEVICE_ID, id).apply();
        }
        return id;
    }
}
