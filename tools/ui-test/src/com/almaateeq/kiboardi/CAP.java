package com.almaateeq.kiboardi;
import android.graphics.*; import android.os.*; import android.view.*; import android.widget.EditText; import java.util.*; import java.io.*;
import org.junit.*; import org.junit.runner.RunWith; import org.robolectric.*; import org.robolectric.annotation.*;
/** يصوّر اللوحة الحقيقية وهي تُستعمل، إطارًا إطارًا (30 في الثانية)، بنص مخترع. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=35, qualifiers="ar-rKW-w411dp-h891dp-420dpi") @GraphicsMode(GraphicsMode.Mode.NATIVE) @LooperMode(LooperMode.Mode.PAUSED)
public class CAP {
  static final String OUT=System.getProperty("cap","/tmp/kiboardi-cap/"); static final String ONLY=System.getProperty("only","");
  static final int W=1080,TOP=430,H=1380; int KT_OFF=TOP;
  static class K extends KT {} K k; String clip; int n; float fx=540,fy=1500; boolean down; float fa=0; Bitmap bm; Canvas c; StringBuilder ev=new StringBuilder("{"); boolean day=false; int speedCut=0;
  Typeface bold,med;
  @Before public void up(){ k=new K(); k.start(); }
  void open(String name,String text,boolean ar){ k.start(); set("coachAt",0L); Prefs.of(k.s).edit().putInt("coach_swipe",9).commit(); lang(ar); field(text); clip=name; n=0; fa=0; down=false; fx=540; fy=TOP+700; new File(OUT+name).mkdirs(); for(File f:new File(OUT+name).listFiles()) f.delete();
    bold=Typeface.createFromAsset(k.s.getAssets(),"fonts/tajawal-700.ttf"); med=Typeface.createFromAsset(k.s.getAssets(),"fonts/tajawal-500.ttf"); }
  void set(String f,Object v){ KT.set(k.v,f,v); }
  void lang(boolean ar){ k.v.arabic=ar; Prefs.setArabic(k.s,ar); k.v.digitsArabic=Caps.digitsArabic(k.s,ar); k.v.rebuild(); k.lay(); }
  void field(String t){ EditText e=k.e; e.getContext().getApplicationInfo().flags|=android.content.pm.ApplicationInfo.FLAG_SUPPORTS_RTL; e.setLayoutDirection(View.LAYOUT_DIRECTION_RTL); e.setBackground(null); e.setTextSize(25); e.setTypeface(Typeface.createFromAsset(k.s.getAssets(),"fonts/tajawal-500.ttf")); e.setGravity(Gravity.TOP|Gravity.START); e.setPadding(0,0,0,0); e.setLayoutParams(new ViewGroup.LayoutParams(W-120,TOP-150)); e.setText(t); e.setSelection(t.length()); edl(); }
  void edl(){ k.e.measure(View.MeasureSpec.makeMeasureSpec(W-120,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(TOP-150,View.MeasureSpec.EXACTLY)); k.e.layout(0,0,W-120,TOP-150); }
  Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
  void draw(){ int h=H; KT_OFF=H-k.v.getMeasuredHeight(); if(bm==null||bm.getHeight()!=h){ bm=Bitmap.createBitmap(W,h,Bitmap.Config.ARGB_8888); c=new Canvas(bm); }
    int bg=day?0xFFFFFBF2:0xFF120C07, ink=day?0xFF2A1D12:0xFFFFF3DC, dim=day?0xFF8A7350:0xFFC9B38C; c.drawColor(bg);
    p.setStyle(Paint.Style.FILL); p.setColor(day?0xFFF1E2C3:0xFF1F150C); c.drawRect(0,0,W,104,p); p.setTypeface(bold); p.setTextSize(44); p.setColor(dim); p.setTextAlign(Paint.Align.RIGHT); c.drawText("ملاحظة جديدة",W-60,67,p); p.setTextAlign(Paint.Align.LEFT);
    edl(); k.e.setTextColor(ink); c.save(); c.translate(60,134); k.e.draw(c); android.text.Layout l=k.e.getLayout(); int s=Math.max(0,k.e.getSelectionStart()); int ln=l.getLineForOffset(s); float x=l.getPrimaryHorizontal(s); if(n%30<20||down){ p.setColor(0xFFF2B632); c.drawRect(x-3,l.getLineTop(ln)+6,x+3,l.getLineBottom(ln)-2,p);} c.restore();
    c.save(); c.translate(0,KT_OFF); k.v.draw(c); c.restore();
    if(fa>0){ float r=down?34:42; p.setColor(Color.argb((int)(fa*(down?205:120)),255,255,255)); c.drawCircle(fx,fy,r,p); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(7); p.setColor(Color.argb((int)(fa*255),242,182,50)); c.drawCircle(fx,fy,r,p); p.setStyle(Paint.Style.FILL); } }
  void frame(){ try{ Thread.sleep(3); }catch(Exception q){} k.idle(33); s2(); draw(); try(FileOutputStream o=new FileOutputStream(OUT+clip+String.format(Locale.US,"/%04d.jpg",n))){ bm.compress(Bitmap.CompressFormat.JPEG,93,o);}catch(IOException q){throw new RuntimeException(q);} n++; }
  void s2(){ k.s.onUpdateSelection(0,0,k.e.getSelectionStart(),k.e.getSelectionEnd(),-1,-1); }
  void wait(int f){ for(int i=0;i<f;i++) frame(); }
  void mark(String m){ if(ev.length()>1&&ev.charAt(ev.length()-1)!='{') ev.append(','); ev.append('"').append(m).append("\":").append(n); }
  int off(){ return H-k.v.getMeasuredHeight(); } void ev(int a){ k.ev(a,fx,fy-off()); }
  void go(float x,float y,int f){ float x0=fx,y0=fy; for(int i=1;i<=f;i++){ float t=i/(float)f; t=t*t*(3-2*t); fx=x0+(x-x0)*t; fy=y0+(y-y0)*t; fa=Math.min(1,fa+.34f); if(down) ev(2); frame(); } }
  void go(RectF r,int f){ go(r.centerX(),off()+r.centerY(),f); }
  void dn(){ down=true; ev(0); } void upp(){ ev(1); down=false; }
  void tap(RectF r,int mv,int hold){ go(r,mv); dn(); wait(hold); upp(); frame(); }
  RectF key(String s){ if(k.key(s)==null&&s.length()==1){ String u=k.key(s.toUpperCase())!=null?s.toUpperCase():s.toLowerCase(); return k.r(u);} return k.r(s); }
  void type(String t){ for(char ch:t.toCharArray()){ RectF r=ch==' '?k.code(Layouts.SPACE):key(""+ch); tap(r,2,2); } }
  void hide(int f){ for(int i=0;i<f;i++){ fa=Math.max(0,fa-.25f); frame(); } }
  void done(){ ev.append(ev.charAt(ev.length()-1)=='{'?"":",").append("\"frames\":"+n+",\"h\":"+bm.getHeight()+"}"); try(FileWriter w=new FileWriter(OUT+clip+".json")){ w.write(ev.toString()); }catch(IOException q){throw new RuntimeException(q);} ev=new StringBuilder("{"); System.out.println("CLIP "+clip+" "+n+" "+k.e.getText()); }
  boolean want(String s){ return ONLY.isEmpty()||(","+ONLY+",").contains(","+s+","); }
  void swipe(RectF a,float dy,int f){ go(a,7); dn(); wait(1); float x=fx,y=fy; go(x+18,y+dy,f); mark("lift"+n); upp(); }

  @Test public void lang(){ if(!want("lang")) return; open("lang","",true); wait(6); type("نلتقي في "); go(key("ك"),8); mark("s1"); swipe(key("ك"),-300,11); mark("en"); wait(12); tap(k.code(Layouts.SHIFT),3,2); type("Kuwait"); type(" "); mark("s2"); swipe(key("q"),310,11); mark("ar"); wait(10); type("الليلة"); hide(6); wait(40); done(); }
  void hold(RectF r){ go(r,8); dn(); mark("hold"+n); wait(92); upp(); mark("picked"+n); frame(); }
  void tap3(RectF r,int mv){ go(r,mv); for(int i=0;i<3;i++){ mark("t"+n); dn(); wait(3); upp(); wait(4); } mark("moved"+n); }
  @Test public void move(){ if(!want("move")) return; open("move","",true); wait(6); hold(key("ذ")); wait(8); tap3(key("ج"),14); wait(26); hide(5); wait(20); done(); }
  @Test public void move2(){ if(!want("move2")) return; open("move2","",true); wait(4); hold(key("٥")); tap3(key("ط"),12); wait(14); hold(key("ُ")); tap3(key("ظ"),12); wait(14); k.s.setExtra(2); k.lay(); wait(6); hold(key("ء")); tap3(key("ذ"),12); wait(16);
    k.s.setExtra(1); k.lay(); wait(3); hold(key("ض")); wait(3); swipe(key("ك"),-300,10); mark("cross"); wait(10); tap3(key("q"),10); wait(22); hide(5); wait(16); done(); }
  @Test public void br(){ if(!want("br")) return; open("br","",true); wait(6); type("قال "); shapes(")"); mark("b1"); abc(); type("نعم"); shapes("("); mark("b2"); hide(4); wait(16); abc(); k.e.setText(""); lang(false); wait(6); type("hello "); shapes("("); mark("b3"); abc(); type("world"); shapes(")"); mark("b4"); hide(4); wait(40); done(); }
  void shapes(String s){ if(!k.v.symbols) tap(k.code(Layouts.SYM),4,2); wait(2); k.lay(); tap(key(s),4,3); wait(2); }
  void abc(){ if(k.v.symbols) tap(k.code(Layouts.ABC),4,2); wait(2); k.lay(); }
  RectF mk(String s){ RectF r=k.r(s); return r; }
  @Test public void marks(){ if(!want("marks")) return; open("marks","",true); wait(6); mark("m0"); for(String s:new String[]{"م","ُ","ع","َ","ل","ّ","ِ","م","ٌ"}) tap(key(s),4,3); mark("m1"); hide(4); wait(24); k.s.setExtra(2); k.lay(); mark("hz"); wait(40); done(); }
  void glide(String w){ RectF a=key(""+w.charAt(0)); go(a,7); dn(); wait(1); for(int i=1;i<w.length();i++){ RectF b=key(""+w.charAt(i)); float d=(float)Math.hypot(b.centerX()-fx,b.centerY()+off()-fy); int f=Math.max(3,Math.round(d/60)); go(b,f); } String was=k.txt(); upp(); long t0=System.nanoTime(); while(k.txt().equals(was)&&System.nanoTime()-t0<4e9){ try{ Thread.sleep(15);}catch(Exception q){} org.robolectric.shadows.ShadowLooper.runUiThreadTasks(); } wait(4); }
  @Test public void glide(){ if(!want("glide")) return; open("glide","",true); for(int i=0;i<400&&k.txt().isEmpty();i++){ if(i%60==0) k.swipe(key("ص").centerX(),key("ص").centerY(),key("و").centerX(),key("و").centerY(),6); try{ Thread.sleep(20);}catch(Exception q){} org.robolectric.shadows.ShadowLooper.runUiThreadTasks(); } try{ Thread.sleep(1500);}catch(Exception q){} k.idle(3000); field(""); n=0; wait(8); for(String w:System.getProperty("words","صباح الخير").split(" ")) { glide(w); mark("w"+n); wait(5);} hide(4); wait(40); done(); }
  @Test public void shortcut(){ if(!want("shortcut")) return; open("shortcut","",true); wait(8); mark("s0"); tap(key("س"),4,3); wait(4); tap(key("ل"),6,3); wait(6); go(k.code(Layouts.SPACE),7); dn(); wait(3); upp(); mark("full"); hide(6); wait(60); done(); }
  @Test public void themes(){ if(!want("themes")) return; for(int i=0;i<4;i++){ int[] o={0,1,3,2}; open("theme"+i,"اكتب كما تحب",true); Theme t=Theme.ALL[o[i]]; day=!t.dark; k.v.setTheme(t); k.lay(); wait(40); done(); } day=false; }
}
