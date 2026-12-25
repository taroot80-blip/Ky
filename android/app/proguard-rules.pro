# أرقام السطور تبقى لقراءة تقارير الأعطال في Play Console، واسم الملف يُخفى
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# الكتابة بخط اليد (ML Kit) تُنشئ بعض أصنافها بالاسم وعبر المكتبة الأصلية: لا تُحذف ولا يتغير اسمها
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_** { *; }
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
-keepclasseswithmembernames class * { native <methods>; }
