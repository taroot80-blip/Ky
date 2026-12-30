package com.almaateeq.kiboardi;
import android.graphics.*; import android.os.*; import android.text.*; import android.view.*; import android.view.inputmethod.*; import android.widget.EditText;
import java.lang.reflect.*; import java.util.*; import org.junit.*; import org.junit.runner.RunWith; import org.robolectric.*; import org.robolectric.annotation.*; import org.robolectric.shadows.ShadowLooper;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=35, qualifiers="ar-rKW-w411dp-h891dp-xhdpi") @GraphicsMode(GraphicsMode.Mode.NATIVE) @LooperMode(LooperMode.Mode.PAUSED)
public class KT {
  static final String OUT=System.getProperty("shots","/tmp/kiboardi-shots/");
  KiboardService s; KeyboardView v; EditText e; float dp;
  static Object get(Object o,String f){ try{ Class<?> c=o.getClass(); while(c!=null){ try{ Field x=c.getDeclaredField(f); x.setAccessible(true); return x.get(o);}catch(NoSuchFieldException q){c=c.getSuperclass();} } throw new RuntimeException(f);}catch(IllegalAccessException q){throw new RuntimeException(q);} }
  static void set(Object o,String f,Object val){ try{ Class<?> c=o.getClass(); while(c!=null){ try{ Field x=c.getDeclaredField(f); x.setAccessible(true); x.set(o,val); return;}catch(NoSuchFieldException q){c=c.getSuperclass();} } throw new RuntimeException(f);}catch(IllegalAccessException q){throw new RuntimeException(q);} }
  @Before public void up(){ start(); }
  void start(){
    s=Robolectric.buildService(KiboardService.class).get(); I18n.init(s); Prefs.migrate(s);
    set(s,"words",Words.get(s)); set(s,"clips",new ClipStore(s));
    dp=s.getResources().getDisplayMetrics().density;
    v=new KeyboardView(s); set(s,"view",v);
    android.app.Activity a=Robolectric.buildActivity(android.app.Activity.class).get();
    e=new EditText(a); e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
    EditorInfo ei=new EditorInfo(); InputConnection ic=e.onCreateInputConnection(ei); ei.inputType=e.getInputType();
    set(s,"mInputConnection",ic); set(s,"mStartedInputConnection",ic); set(s,"mInputEditorInfo",ei);
    v.arabic=Prefs.arabic(s); v.digitsArabic=Caps.digitsArabic(s,v.arabic); v.setTheme(Theme.current(s)); v.rebuild(); set(v,"introT",1f); lay();
  }
  void lay(){ v.measure(View.MeasureSpec.makeMeasureSpec((int)(411*dp),View.MeasureSpec.EXACTLY),0); v.layout(0,0,v.getMeasuredWidth(),v.getMeasuredHeight()); }
  void idle(long ms){ ShadowLooper.idleMainLooper(ms, java.util.concurrent.TimeUnit.MILLISECONDS); lay(); }
  void ev(int act,float x,float y){ MotionEvent m=MotionEvent.obtain(SystemClock.uptimeMillis(),SystemClock.uptimeMillis(),act,x,y,0); v.dispatchTouchEvent(m); m.recycle(); }
  void tap(RectF r){ ev(0,r.centerX(),r.centerY()); idle(30); ev(1,r.centerX(),r.centerY()); idle(60); }
  void hold(RectF r,long ms){ ev(0,r.centerX(),r.centerY()); idle(ms); ev(1,r.centerX(),r.centerY()); idle(60); }
  void tap3(RectF r){ for(int i=0;i<3;i++) { tap(r); } }
  @SuppressWarnings("unchecked") List<List<Layouts.Key>> rows(){ return (List<List<Layouts.Key>>)get(v,"rows"); }
  Layouts.Key key(String l){ for(List<Layouts.Key> r:rows()) for(Layouts.Key k:r) if(l.equals(k.label)) return k; for(Layouts.Key k:(Layouts.Key[])get(v,"digKeys")) if(l.equals(k.label)) return k; for(Layouts.Key k:(Layouts.Key[])get(v,"markKeys")) if(l.equals(k.label)) return k; return null; }
  RectF r(String l){ Layouts.Key k=key(l); assertNotNull("no key "+l,k); return new RectF(k.r); }
  RectF code(int c){ for(List<Layouts.Key> r:rows()) for(Layouts.Key k:r) if(k.code==c) return new RectF(k.r); return null; }
  void swipe(float x0,float y0,float x1,float y1,int n){ ev(0,x0,y0); for(int i=1;i<=n;i++){ idle(12); ev(2,x0+(x1-x0)*i/n,y0+(y1-y0)*i/n);} idle(12); ev(1,x1,y1); idle(80); }
  String txt(){ return e.getText().toString(); }
  void shot(String n){ shot(v,n); }
  static void shot(View v,String n){ try{ Bitmap b=Bitmap.createBitmap(v.getWidth(),v.getHeight(),Bitmap.Config.ARGB_8888); v.draw(new Canvas(b)); new java.io.File(OUT).mkdirs(); try(java.io.FileOutputStream o=new java.io.FileOutputStream(OUT+n+".png")){ b.compress(Bitmap.CompressFormat.PNG,100,o);} }catch(java.io.IOException q){throw new RuntimeException(q);} }

  @Test public void shots(){ shot("ar"); s.setExtra(2); lay(); shot("ar_hamza"); s.setExtra(1); s.swipeLanguage(); lay(); idle(400); shot("en"); s.swipeLanguage(); lay();
    tap(code(Layouts.SYM)); shot("shapes"); tap(code(Layouts.EMOJI)); idle(400); shot("emoji"); tap(code(Layouts.ABC)); idle(400);
    v.setTheme(Theme.GOLD_DAY); shot("ar_day"); v.setTheme(Theme.TASWEEQ_DAY); shot("ar_green"); }

  @Test public void corner(){ for(boolean ar:new boolean[]{true,false}){ v.arabic=ar; v.rebuild(); lay(); assertTrue(code(Layouts.SYM).right<=code(Layouts.EMOJI).left); assertTrue(code(Layouts.SYM).left<10*dp);
      tap(code(Layouts.SYM)); assertTrue(code(Layouts.ABC).left<10*dp && code(Layouts.ABC).right<=code(Layouts.EMOJI).left); tap(code(Layouts.EMOJI)); assertTrue(code(Layouts.ABC).right<=code(Layouts.EMOJI).left); tap(code(Layouts.ABC)); } }

  @Test public void typing(){ tap(r("م")); tap(r("ا")); tap(r("٣")); assertEquals("ما٣",txt()); hold(r("ا"),500); assertEquals("ما٣أ",txt()); }

  @Test public void edges(){
    String[][] col={{"ض","ظ"},{"ظ","ض"},{"ض","ش"},{"ش","ظ"},{"ج","ك"},{"ك","ج"},{"١","ك"},{"٠","ش"},{"ش","٠"},{"ك","١"}};
    for(String[] c:col){ v.arabic=true; Prefs.setArabic(s,true); v.digitsArabic=true; v.rebuild(); lay(); RectF a=r(c[0]),b=r(c[1]);
      swipe(a.centerX(),a.centerY(),a.centerX()+(b.centerY()>a.centerY()?6:-6)*dp,b.centerY(),7); assertFalse(c[0]+"→"+c[1],v.arabic); assertEquals("",txt()); }
    String[][] en={{"q","a"},{"a","q"},{"p","@"},{"1","a"},{"0","p"},{"p","0"}};
    for(String[] c:en){ v.arabic=false; Prefs.setArabic(s,false); v.digitsArabic=false; v.rebuild(); lay(); RectF a=r(c[0]),b=r(c[1]);
      swipe(a.centerX(),a.centerY(),a.centerX(),b.centerY(),7); assertTrue(c[0]+"→"+c[1],v.arabic); assertEquals("",txt()); }
    // من زر الحروف الكبيرة، ومن الأعلى خارج اللوحة
    v.arabic=false; v.rebuild(); lay(); RectF sh=code(Layouts.SHIFT); swipe(sh.centerX(),sh.centerY(),sh.centerX(),sh.centerY()-90*dp,7); assertTrue("shift",v.arabic);
    v.arabic=true; v.rebuild(); lay(); RectF d=r("ض"); swipe(d.centerX(),d.centerY(),d.centerX(),-20*dp,9); assertFalse(v.arabic);
  }
  @Test public void notEdges(){ // ما ليس تبديلًا: كلمة بالسحب، ومؤشر، ولمسة، وعمود في الوسط، والمسافة
    RectF a=r("ض"),b=r("ص"); tap(a); assertEquals("ض",txt()); assertTrue(v.arabic);
    swipe(r("ل").centerX(),r("ل").centerY(),r("ل").centerX(),r("ذ").centerY(),7); assertTrue("middle",v.arabic);
    RectF sp=code(Layouts.SPACE); swipe(sp.centerX(),sp.centerY(),sp.right-5*dp,sp.centerY(),7); assertTrue("space",v.arabic);
    swipe(sp.centerX(),sp.centerY(),sp.left+5*dp,sp.centerY(),7); assertTrue("space",v.arabic);
    int n=txt().length(); swipe(r("ك").centerX(),r("ك").centerY(),r("ا").centerX(),r("ا").centerY(),9); assertTrue("cursor",v.arabic); assertEquals(n,txt().length());
    swipe(r("ش").centerX(),r("ش").centerY(),r("ط").centerX(),r("ط").centerY(),7); assertTrue("ش ط",v.arabic);
    swipe(r("ك").centerX(),r("ك").centerY(),r("ت").centerX(),r("ة").centerY(),9); assertTrue("ك.ة",v.arabic); }

  @Test public void langKey(){ tap(r("ـ")); assertFalse(v.arabic); assertEquals("",txt()); s.swipeLanguage(); lay(); hold(r("ـ"),700); assertTrue(v.arabic); assertEquals("ـ",txt()); }

  void swap(RectF from,Runnable go,java.util.function.Supplier<RectF> to){ hold(from,3200); assertNotNull("not picked",get(v,"moveId")); if(go!=null) go.run(); lay(); tap3(to.get()); assertNull("still moving",get(v,"moveId")); idle(400); }

  @Test public void moveAll(){
    // حرف مع حرف في اللوحة نفسها كما كان
    float x=r("ف").centerX(); swap(r("م"),null,()->r("ف")); assertEquals(x,r("م").centerX(),1f); assertEquals("",txt());
    // رقم مع رقم
    x=r("١").centerX(); swap(r("١"),null,()->r("٥")); assertTrue(r("١").centerX()<x); assertTrue("digits flipped",v.digitsArabic); assertNotNull(key("٥"));
    // رقم مع حرف
    swap(r("٢"),null,()->r("ق")); tap(r("٢")); tap(r("ق")); assertEquals("٢ق",txt()); assertTrue(r("٢").top>r("ق").top);
    // حركة مع حرف
    e.setText(""); String fatha="\u064E"; swap(r(fatha),null,()->r("ب")); tap(r("ب")); tap(r(fatha)); assertEquals("ب"+fatha,txt()); shot("moved_ar");
    // حركة إلى صف الهمزات
    swap(r("\u0650"),()->s.setExtra(2),()->r("أ")); assertNotNull(key("\u0650")); assertNull(key("أ")); s.setExtra(1); lay(); assertNotNull(key("أ"));
    // حرف إنجليزي إلى العربية وبالعكس
    e.setText(""); s.swipeLanguage(); lay(); swap(r("q"),()->s.swipeLanguage(),()->r("ش")); assertTrue(v.arabic); tap(r("q")); assertEquals("q",txt()); assertEquals("Q",key("q").alts[0]);
    s.swipeLanguage(); lay(); tap(r("ش")); assertEquals("qش",txt()); shot("moved_en");
    // رقم إنجليزي إلى حرف عربي
    swap(r("3"),()->s.swipeLanguage(),()->r("غ")); tap(r("3")); assertTrue(txt().endsWith("3"));
    // يبقى بعد إعادة التشغيل
    String all=dump(); start(); assertEquals(all,dump()); shot("moved_after");
    // كل حرف ورقم وحركة ما زال موجودًا مرة واحدة في اللوحتين
    List<String> now=all(); start0(); assertEquals(all(),now);
  }
  void start0(){ android.content.SharedPreferences.Editor ed=Prefs.of(s).edit(); for(String k:Prefs.of(s).getAll().keySet()) if(k.startsWith("order_")||k.startsWith("plan_order_")||k.startsWith("moves_")) ed.remove(k); ed.commit(); start(); }
  String dump(){ StringBuilder b=new StringBuilder(); boolean w=v.arabic; for(boolean ar:new boolean[]{true,false}) for(int x:new int[]{1,2}){ v.arabic=ar; v.digitsArabic=Caps.digitsArabic(s,ar); v.extra=x; v.rebuild(); lay(); for(List<Layouts.Key> r:rows()) for(Layouts.Key k:r) b.append(k.label).append(k.code).append(' '); for(String f:new String[]{"digKeys","markKeys"}) for(Layouts.Key k:(Layouts.Key[])get(v,f)) b.append(k.label).append(' '); b.append('\n'); } v.arabic=w; v.extra=1; v.digitsArabic=Caps.digitsArabic(s,w); v.rebuild(); lay(); return b.toString(); }
  List<String> all(){ List<String> l=new ArrayList<>(); String d=dump(); String[] ln=d.split("\n"); for(int i:new int[]{0,1,2}) l.addAll(Arrays.asList(ln[i].split(" "))); TreeSet<String> u=new TreeSet<>(); for(String q:l) u.add(q.replaceAll("(?<=.)-?\\d+$","")); return new ArrayList<>(u); }

  @Test public void cancels(){ String d=dump(); hold(r("ص"),3200); shot("picked"); assertNotNull(get(v,"moveId")); s.swipeLanguage(); lay(); idle(1700); shot("picked_en"); RectF st=(RectF)get(v,"stripRect"); tap(new RectF(st.centerX()-5,st.top,st.centerX()+5,st.bottom)); assertNull(get(v,"moveId"));
    s.swipeLanguage(); lay(); hold(r("ص"),3200); tap(r("ص")); assertNull(get(v,"moveId")); hold(r("٤"),3200); tap(code(Layouts.SPACE)); assertNull(get(v,"moveId")); assertEquals(d,dump()); assertEquals("",txt()); }

  @Test public void moveByEdge(){ hold(r("ص"),3200); RectF a=r("ض"),b=r("ظ"); swipe(a.centerX(),a.centerY(),a.centerX(),b.centerY(),7); assertFalse(v.arabic); assertNotNull(get(v,"moveId")); tap3(r("g")); assertNull(get(v,"moveId")); assertNotNull(key("ص")); assertNull(key("g")); assertEquals("",txt()); }

  @Test public void bigKeys(){ // المسح والإدخال مع حروف لوحتهما، ولا يخرجان منها
    hold(code(Layouts.ENTER),3200); assertEquals("x:-3",get(v,"moveId")); s.swipeLanguage(); lay(); assertNull(get(v,"moveId")); s.swipeLanguage(); lay();
    hold(r("٤"),3200); tap3(code(Layouts.DEL)); assertNotNull(get(v,"moveId")); tap(r("٤")); assertNull(get(v,"moveId"));
    hold(code(Layouts.ENTER),3200); tap3(r("م")); assertNull(get(v,"moveId")); assertTrue(code(Layouts.ENTER).top<code(Layouts.SPACE).top); shot("enter_moved"); String d=dump(); start(); assertEquals(d,dump()); }

  @Test public void host(){ hold(r("م"),3200); RectF hb=code(Layouts.HOST); assertNotNull(hb); tap3(hb); assertNull(get(v,"moveId")); assertTrue(r("م").top>=code(Layouts.SPACE).top-2); String d=dump(); start(); assertEquals(d,dump()); }

  @Test public void flip(){ hold(r("٤"),700); assertFalse(v.digitsArabic); assertNotNull(key("4")); hold(r("4"),700); assertTrue(v.digitsArabic); assertEquals("",txt()); }

  @Test public void oldPlan(){ // ترتيب محفوظ من 3.6.0: الوجوه في الركن
    hold(r("م"),3200); tap3(r("ف")); String p=Prefs.of(s).getString("plan_order_ar_main",null); assertNotNull(p);
    String f="\u0005-9:😊\u00041.1", y="\u0005-4:#؟\u00041.15"; assertTrue(p,p.contains(y+"\u0001"+f)); String old=p.replace(y+"\u0001"+f,f+"\u0001"+y);
    float x=r("م").centerX(); Prefs.of(s).edit().putString("plan_order_ar_main",old).remove("mig370").commit(); start(); assertTrue(code(Layouts.SYM).right<=code(Layouts.EMOJI).left); assertEquals(x,r("م").centerX(),1f); }

  @Test public void layouts(){ Prefs.of(s).edit().putString("layout_ar","windows").commit(); v.rebuild(); lay(); hold(r("ئ"),3200); s.swipeLanguage(); lay(); tap3(r("k")); assertNotNull(key("ئ")); Prefs.of(s).edit().putString("layout_ar","main").commit(); v.rebuild(); lay(); assertNotNull(key("k")); shot("en2"); }

  @Test public void langHint(){ RectF a=r("ض"),b=r("ظ"); ev(0,a.centerX(),a.centerY()); for(int i=1;i<=6;i++){ idle(12); ev(2,a.centerX(),a.centerY()+(b.centerY()-a.centerY())*i/6);} shot("hint"); ev(3,0,0); assertTrue(v.arabic); }

  @Test public void brackets(){ e.setText("محمد "); e.setSelection(5); s.swipeLanguage(); lay(); s.onText("("); assertEquals("محمد )",txt()); s.onText("a"); s.onText(")"); assertEquals("محمد (a)",txt());
    set(s,"rawField",true); e.setText(""); s.onText("("); assertEquals("(",txt()); }
}
