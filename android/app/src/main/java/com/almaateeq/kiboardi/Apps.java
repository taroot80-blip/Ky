package com.almaateeq.kiboardi;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import java.util.ArrayList;
import java.util.List;

/** زر التطبيقات في شريط الكلمات: تطبيق رئيسي على الزر، وحتى أربعة معه بالضغط المطوّل. */
final class Apps {
    static final int MAX = 5;
    private static final String KEY = "fav_apps";

    /** المفضّلة بالترتيب، والأول هو الذي على الزر. */
    static List<String> list(Context c) {
        ArrayList<String> l = new ArrayList<>();
        for (String s : Prefs.of(c).getString(KEY, "").split(",")) if (!s.isEmpty()) l.add(s);
        return l;
    }

    static void save(Context c, List<String> l) { Prefs.of(c).edit().putString(KEY, String.join(",", l)).apply(); }

    /** التطبيقات التي لها أيقونة في الهاتف: {الحزمة، الاسم} مرتبة بالاسم. */
    static List<String[]> installed(Context c) {
        PackageManager pm = c.getPackageManager();
        ArrayList<String[]> out = new ArrayList<>();
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            if (r.activityInfo == null || !seen.add(r.activityInfo.packageName)) continue;
            out.add(new String[]{r.activityInfo.packageName, String.valueOf(r.loadLabel(pm))});
        }
        java.text.Collator col = java.text.Collator.getInstance(new java.util.Locale("ar"));
        java.util.Collections.sort(out, (a, b) -> col.compare(a[1], b[1]));
        return out;
    }

    static String label(Context c, String pkg) {
        try {
            PackageManager pm = c.getPackageManager();
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (Exception e) {
            return pkg.substring(pkg.lastIndexOf('.') + 1);
        }
    }

    static Bitmap icon(Context c, String pkg, int px) {
        try {
            Drawable dr = c.getPackageManager().getApplicationIcon(pkg);
            Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
            dr.setBounds(0, 0, px, px);
            dr.draw(new Canvas(b));
            return b;
        } catch (Exception e) {
            return null;
        }
    }

    /** يشغّل التطبيق؛ يعيد false إن لم يعد مثبتًا أو لم يُسمح بفتحه. */
    static boolean launch(Context c, String pkg) {
        try {
            Intent i = c.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i == null) return false;
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private Apps() {}
}
