package com.almaateeq.kiboardi;
import android.graphics.*; import android.text.*; import android.view.*; import android.view.inputmethod.*;
import java.util.*; import org.junit.*; import org.junit.runner.RunWith; import org.robolectric.*; import org.robolectric.annotation.*;
import static org.junit.Assert.*;
/** سحب إبهام طبيعي، وأقواس كما يرسمها حقل أندرويد نفسه. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=35, qualifiers="ar-rKW-w411dp-h891dp-xhdpi") @GraphicsMode(GraphicsMode.Mode.NATIVE) @LooperMode(LooperMode.Mode.PAUSED)
public class NT extends KT {
  void ar(boolean on){ v.arabic=on; Prefs.setArabic(s,on); v.digitsArabic=on; v.rebuild(); lay(); e.setText(""); }
  /** قوس: طول رأسي dy، وانحراف أفقي dx (dp)، وتقوّس bow، وتمهل قبل البدء wait، ومدة ms. */
  boolean thumb(RectF a,double fx,float dy,float dx,float bow,int wait,int ms){ boolean was=v.arabic; Random q=new Random(7); float x0=a.left+(float)fx*a.width(),y0=a.centerY(); ev(0,x0,y0); if(wait>0){ idle(wait); }
    int n=Math.max(3,ms/12); for(int i=1;i<=n;i++){ idle(12); float t=i/(float)n; t=t*t*(3-2*t); ev(2,x0+(dx*t+bow*4*t*(1-t)+(q.nextFloat()-.5f)*1.5f)*dp,y0+(dy*t)*dp);} idle(8); ev(1,x0+dx*dp,y0+dy*dp); idle(80); boolean ok=was!=v.arabic; return ok; }
  @Test public void naturalThumbs(){ int all=0,ok=0; StringBuilder bad=new StringBuilder(); StringBuilder junk=new StringBuilder();
    String[][] ks={{"ج","ك","ة","ح","م","ض","ش","ظ","ص","س","ط"},{"p","@","o","l","m","q","a","w","s","z"}};
    for(int b=0;b<2;b++) for(String k:ks[b]) for(float dy:new float[]{40,60,90,-40,-60,-90}) for(float lean:new float[]{0,.25f,.45f}) for(int side:new int[]{-1,1}) for(int wait:new int[]{0,150,380}) for(int ms:new int[]{70,200,450}){
      if(lean==0&&side==1) continue; if(wait==380&&dy<0) continue;
      ar(b==0); RectF r=r(k); if(r.centerY()+dy*dp<4||r.centerY()+dy*dp>v.getHeight()-4) continue;
      float dx=side*lean*Math.abs(dy); if(r.centerX()+dx*dp<2||r.centerX()+dx*dp>v.getWidth()-2) continue;
      all++; boolean y=thumb(r,.5,dy,dx,side*4,wait,ms); if(y) ok++; else if(bad.length()<900) bad.append(k+" dy"+dy+" dx"+dx+" w"+wait+" ms"+ms+" | "); if(!txt().isEmpty()) junk.append(txt()+","); }
    System.out.println("THUMBS "+ok+"/"+all+" typed-by-mistake="+junk+"\n"+bad); if(!Boolean.getBoolean("old")) assertTrue(ok>=all*0.98); }
  @Test public void sloppyTaps(){ int sw=0,n=0; Random q=new Random(3); for(int b=0;b<2;b++) for(int i=0;i<600;i++){ ar(b==0); List<Layouts.Key> l=new ArrayList<>(); for(List<Layouts.Key> r:rows()) for(Layouts.Key k:r) if(k.isLetter()) l.add(k); Layouts.Key k=l.get(q.nextInt(l.size())); RectF r=new RectF(k.r);
      float x=r.left+q.nextFloat()*r.width(),y=r.top+q.nextFloat()*r.height(),dx=(float)q.nextGaussian()*6*dp,dy=(float)q.nextGaussian()*7*dp; boolean was=v.arabic; ev(0,x,y); for(int j=1;j<=4;j++){ idle(15); ev(2,x+dx*j/4,y+dy*j/4);} ev(1,x+dx,y+dy); idle(30); n++; if(was!=v.arabic) sw++; }
    System.out.println("TAPS switched "+sw+"/"+n); if(!Boolean.getBoolean("old")) assertTrue(sw<=1); }
  /** كلمات بالسحب: كم كلمة شائعة تبدّل اللغة خطأً. */
  @Test public void glideWords() throws Exception { for(boolean b:new boolean[]{true,false}){ int n=0; List<String> hit=new ArrayList<>(); ar(b); Map<Character,PointF> at=new HashMap<>(); for(List<Layouts.Key> r:rows()) for(Layouts.Key k:r) if(k.isLetter()&&k.text.length()==1) at.put(k.text.charAt(0),new PointF(k.r.centerX(),k.r.centerY()));
      for(String line:java.nio.file.Files.readAllLines(java.nio.file.Path.of(""+System.getProperty("app","android/app")+"/src/main/assets/dict_"+(b?"ar":"en")+".txt"))){ String w=line.split("[\\s,\\t]")[0]; if(w.length()<2) continue; boolean okk=true; for(char ch:w.toCharArray()) if(!at.containsKey(ch)) okk=false; if(!okk) continue; if(++n>4000) break; if(v.arabic!=b) ar(b);
        PointF p0=at.get(w.charAt(0)); ev(0,p0.x,p0.y); PointF pr=p0; for(int i=1;i<w.length();i++){ PointF p=at.get(w.charAt(i)); for(int j=1;j<=4;j++){ idle(6); ev(2,pr.x+(p.x-pr.x)*j/4,pr.y+(p.y-pr.y)*j/4);} pr=p; } ev(1,pr.x,pr.y); idle(5); if(v.arabic!=b) hit.add(w); }
      System.out.println("GLIDE "+(b?"ar":"en")+" "+n+" words, switched: "+hit.size()+" "+hit); if(!Boolean.getBoolean("old")) assertTrue(hit.size()<=n/100); } }
  @Test public void fromShapesAndMarks(){ ar(true); tap(code(Layouts.SYM)); RectF r=r(")"); assertTrue(thumb(r,.5,70,0,0,0,150)); lay(); assertFalse(v.symbols); assertFalse(v.arabic); ar(true); RectF m=r("ـ"); assertTrue(thumb(m,.5,80,5,0,0,150)); assertEquals("",txt());
    ar(true); assertFalse(thumb(r("ف"),.5,80,0,0,0,150)); }
  @Test public void popupStays(){ ar(true); assertFalse(thumb(r("ك"),.5,-45,0,0,450,150)); assertEquals(1,txt().length()); }

  // —— الأقواس: ما يُرى يُقرأ من تخطيط الحقل نفسه ——
  void field(boolean rtl,String text){ e.getContext().getApplicationInfo().flags|=android.content.pm.ApplicationInfo.FLAG_SUPPORTS_RTL; draw(); e.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR); e.setText(text); e.setSelection(text.length()); draw(); assertEquals(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR,e.getLayoutDirection()); EditorInfo ei=(EditorInfo)get(s,"mInputEditorInfo"); ei.packageName="t"+rtl+Math.random(); ei.fieldId=1; KT.set(s,"pendShape",(char)0); KT.set(s,"fieldRtl",null); KT.set(s,"fieldId",ei.packageName); }
  void draw(){ if(e.getLayoutParams()==null) e.setLayoutParams(new ViewGroup.LayoutParams(900,300)); e.measure(View.MeasureSpec.makeMeasureSpec(900,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(300,View.MeasureSpec.EXACTLY)); e.layout(0,0,900,300); }
  char seen(int at){ char c=txt().charAt(at); return e.getLayout().isRtlCharAt(at)?Brackets.mirror(c):c; }
  /** ما يرسله أندرويد بعد كل تعديل (TextView.getCursorAnchorInfo). */
  void anchor(){ draw(); boolean rtl=e.getLayout().isRtlCharAt(e.getSelectionStart()); s.onUpdateCursorAnchorInfo(new CursorAnchorInfo.Builder().setMatrix(new Matrix()).setInsertionMarkerLocation(5,1,8,9,CursorAnchorInfo.FLAG_HAS_VISIBLE_REGION|(rtl?CursorAnchorInfo.FLAG_IS_RTL:0)).build()); s.onUpdateSelection(0,0,e.getSelectionStart(),e.getSelectionEnd(),-1,-1); draw(); }
  void key(char c){ s.onText(""+c); anchor(); }
  int bad=0,cnt=0; void check(String n,boolean board,boolean rtl,String pre,String keys){ ar(board); field(rtl,pre); String out=""; boolean ok=true; for(char c:keys.toCharArray()){ key(c); if(Brackets.is(c)){ boolean g=seen(txt().length()-1)==c; if(!g) ok=false; } }
    // قوسان مكتملان: يحيطان بما بينهما
    cnt++; if(!ok) bad++; System.out.println((ok?"ok  ":"BAD ")+java.util.Locale.getDefault()+" board="+(board?"ar":"en")+" app="+(rtl?"rtl":"ltr")+" ["+pre+"]+"+keys+" → "+txt()); }
  void allBr(){ for(boolean app:new boolean[]{true,false}) for(boolean board:new boolean[]{false,true}) for(String pre:new String[]{"","-","محمد ","hello ","محمد hello "}) for(String k:new String[]{"(",")","[","{"}) check("",board,app,pre,k);
    for(boolean app:new boolean[]{true,false}) for(String pre:new String[]{"","محمد ","hello "}) for(String k:new String[]{"(abc)","(كلام)"}){ boolean board=k.charAt(1)>'z'; ar(board); field(app,pre); for(char c:k.toCharArray()) key(c); int o=pre.length(); boolean ok=txt().equals(pre+k); cnt++; if(!ok) bad++; System.out.println((ok?"ok  ":"BAD ")+"word app="+(app?"rtl":"ltr")+" "+txt()); }
    System.out.println("BRACKETS "+java.util.Locale.getDefault()+" bad="+bad+"/"+cnt); assertEquals(0,bad); }
  @Test public void brArabicPhone(){ allBr(); }
  @Test @Config(qualifiers="en-rUS-w411dp-h891dp-xhdpi") public void brEnglishPhone(){ allBr(); }
  @Test public void pickWordAfterBracket(){ ar(false); field(true,""); key('('); e.getText().append("hello "); e.setSelection(txt().length()); anchor(); assertEquals("(hello ",txt()); }
  @Test public void coachShot(){ Prefs.of(s).edit().putInt("coach_swipe",0).commit(); v.coach(); idle(700); shot("coach"); idle(4000); shot("space"); ar(false); shot("space_en"); }
}
