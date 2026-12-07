package com.almaateeq.kiboardi;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** يعيد تشغيل النتوء بعد إعادة تشغيل الهاتف أو تحديث التطبيق. */
public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        FloatService.startIfEnabled(c);
    }
}
