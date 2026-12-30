package com.almaateeq.kiboardi;
import android.app.Activity;import android.content.Context;import java.util.*;
final class Hand { interface Callback{void onStatus(String m);void onResult(List<String> c);} void prepare(boolean a,Callback c){} boolean isReady(){return false;} void recognize(List<List<float[]>> s,float w,float h,String p,Callback c){} void close(){} }