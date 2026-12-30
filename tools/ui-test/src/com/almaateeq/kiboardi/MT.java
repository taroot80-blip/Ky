package com.almaateeq.kiboardi;
import android.content.pm.*; import android.content.ComponentName; import android.view.*; import android.widget.*; import org.junit.*; import org.junit.runner.RunWith; import org.robolectric.*; import org.robolectric.annotation.*; import org.robolectric.shadows.ShadowLooper;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @LooperMode(LooperMode.Mode.PAUSED)
public class MT {
  MainActivity a;
  void go(String look){ android.content.Context c=RuntimeEnvironment.getApplication(); if(look!=null) Prefs.of(c).edit().putString("ui_look",look).commit();
    org.robolectric.android.controller.ActivityController<MainActivity> k=Robolectric.buildActivity(MainActivity.class); a=k.setup().get(); ShadowLooper.idleMainLooper(4,java.util.concurrent.TimeUnit.SECONDS); }
  static ScrollView scroll(View v){ if(v instanceof ScrollView) return (ScrollView)v; if(v instanceof ViewGroup) for(int i=0;i<((ViewGroup)v).getChildCount();i++){ ScrollView s=scroll(((ViewGroup)v).getChildAt(i)); if(s!=null) return s;} return null; }
  void shots(String n){ View d=((ViewGroup)a.findViewById(android.R.id.content)).getChildAt(0); KT.shot(d,n+"_top"); ScrollView s=scroll(d); View c=s.getChildAt(0); System.out.println(n+" content height "+c.getHeight()); KT.shot(c,n+"_all"); }
  @Test @Config(sdk=35, qualifiers="ar-rKW-w411dp-h891dp-xhdpi") public void day(){ go("day"); shots("set_day"); }
  @Test @Config(sdk=35, qualifiers="ar-rKW-w411dp-h891dp-xhdpi") public void night(){ go("night"); shots("set_night"); }
  @Test @Config(sdk=35, qualifiers="ar-rKW-w411dp-h891dp-night-xhdpi") public void autoNight(){ go(null); assertFalse((Boolean)KT.get(a,"day")); }
  @Test @Config(sdk=35, qualifiers="ar-rKW-w411dp-h891dp-notnight-xhdpi") public void autoDay(){ go(null); assertTrue((Boolean)KT.get(a,"day")); }
}
