package com.almaateeq.kiboardi;
import java.util.*;
public class EngineTest{static Words w;static int fail;
static void ok(String n,boolean b){System.out.println((b?"PASS ":"FAIL ")+n);if(!b)fail++;}
static Map<Character,float[]> board(String[] rows){Map<Character,float[]> m=new HashMap<>();for(int r=0;r<rows.length;r++)for(int c=0;c<rows[r].length();c++){float u=r==2&&rows[r].length()==9?10f/10:10f/rows[r].length();m.put(rows[r].charAt(c),new float[]{(c+.5f)*u*100,r*170});}return m;}
static List<String> g(String word,Map<Character,float[]> k,Random rnd){String n=word;List<float[]> p=new ArrayList<>();for(int i=0;i<n.length();i++){float[] a=k.get(n.charAt(i));if(a==null)a=k.get(Words.norm(""+n.charAt(i),true).charAt(0));p.add(new float[]{a[0]+(float)rnd.nextGaussian()*18,a[1]+(float)rnd.nextGaussian()*18});}
 List<Float> x=new ArrayList<>(),y=new ArrayList<>();for(int i=1;i<p.size();i++)for(int s=0;s<=10;s++){x.add(p.get(i-1)[0]+(p.get(i)[0]-p.get(i-1)[0])*s/10);y.add(p.get(i-1)[1]+(p.get(i)[1]-p.get(i-1)[1])*s/10);}
 float[] xs=new float[x.size()],ys=new float[xs.length];for(int i=0;i<xs.length;i++){xs[i]=x.get(i);ys[i]=y.get(i);}return w.glide(xs,ys,xs.length,k,100,"","",true);}
public static void main(String[] a)throws Exception{new java.io.File("/tmp/wt/data").mkdirs();w=new Words(new android.content.Context());Thread.sleep(4000);
w.learn("","","المدرصة");ok("typo typed once is not suggested",!w.suggest("المدر","","",true).contains("المدرصة"));
w.learn("","","المعاتيق");w.learn("","","المعاتيق");w.learn("","","المعاتيق");ok("name typed 3x is suggested",w.suggest("المعات","","",true).contains("المعاتيق"));
String[][] t={{"المدرصة","المدرسة"},{"الحمدد","الحمد"},{"شكررا","شكرا"},{"الكتلب","الكتاب"},{"صباج","صباح"},{"السلم","السلام"},{"الضهر","الظهر"},{"مدرصة","مدرسة"},{"اللفة","اللغة"},{"العربيه","العربية"},{"التربيه","التربية"},{"الطلب","الطلاب"},{"محمظ","محمد"},{"الكويث","الكويت"},{"رمظان","رمضان"},{"استطيغ","أستطيع"},{"التعليمم","التعليم"},{"المسجذ","المسجد"},{"الواحب","الواجب"},{"مستشفا","مستشفى"},{"معلوامت","معلومات"},{"ازهب","اذهب"},{"العربيو","العربية"},{"السلتم","السلام"},{"ابتطبيق","التطبيق"},{"المستسفى","المستشفى"},{"الظابط","الضابط"},{"معلومت","معلومات"},{"الواجي","الواجب"},{"اختبرا","اختبار"}};
int hit=0;long ns=0;for(String[] x:t){long s=System.nanoTime();List<String> r=w.suggest(x[0],"","",true);ns=Math.max(ns,System.nanoTime()-s);boolean h=r.contains(x[1]);if(h)hit++;System.out.println((h?"  ":"X ")+x[0]+" -> "+r+"  auto="+w.correct(x[0],"",""));}
System.out.println("suggestion hits "+hit+"/"+t.length+" slowest ms "+ns/1e6);
int bad=0;for(String x:"وبمدرستهم فسيكتبونها والمعلمون سأرسلها كتابي لمدرستنا بالتطبيق شلونك وايد المعاتيق نرجو حسينية ومأتم للحسين بيوتهم أولادنا سيارتي أعطني يستعملونها فاستمعوا مكتبتك وأخوك الحسينية نواعي قصيدتي اشتريتها تاروت القلاف الرميثية استبيانات تطبيقاتي السالمية القطيف هالشي عشان باچر كيبوردي وبرامجنا الخطيب ليالي".split(" ")){String c=w.correct(x,"","");if(c!=null){bad++;System.out.println("  wrongly changed "+x+" -> "+c);}}
ok("valid words kept, changed="+bad,bad<=1);
for(String x:"الإمام شهر درس طلاب وزارة أريد صلاة اللغة مدرسة السلام كيف شكرا إن هل متى رقم".split(" "))System.out.println("next "+x+" -> "+w.suggest("",x,"",true));
w.forget("المعاتيق");ok("forgotten word gone",!w.suggest("المعات","","",true).contains("المعاتيق"));
Map<Character,float[]> k=board(new String[]{"ضصقفغعهخحج","شسيبلاتنمك","ظطذدزروثة"});Random r=new Random(4);int h1=0,h3=0,nn=0;long gs=0;
for(String x:"السلام المدرسة الكتاب محمد صباح الخير العربية درس الطلاب اليوم الواجب شكرا الحسين رمضان البيت الكويت الصلاة الاختبار مبارك التطبيق كيف الحمد قال يوم أستاذ المسجد الأسبوع القادم جديد رسالة".split(" ")){for(int q=0;q<3;q++){long s=System.nanoTime();List<String> o=g(x,k,r);gs=Math.max(gs,System.nanoTime()-s);nn++;String c=Words.norm(x,true);if(!o.isEmpty()&&Words.norm(o.get(0),true).equals(c))h1++;boolean f=false;for(String z:o)f|=Words.norm(z,true).equals(c);if(f)h3++;else System.out.println("  glide miss "+x+" -> "+o);}}
System.out.println("glide top1 "+h1+" top4 "+h3+" of "+nn+" slowest ms "+gs/1e6);
ok("suggestions "+hit,hit>=t.length-6);ok("glide "+h1+"/"+nn,h1>=nn*0.9);System.exit(fail);}}
